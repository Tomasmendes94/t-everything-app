package io.github.tomasmendes94.everything.core.files

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.google.firebase.storage.StorageException
import io.github.tomasmendes94.everything.core.data.Cloud
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** [cloud] is not used itself, but creating it is what sets up Firebase. */
@Suppress("UNUSED_PARAMETER")
fun fileCloud(context: Context, cloud: Cloud): FileCloud {
    TransferWorker.connected.complete(Unit)
    return FirebaseFiles(context.applicationContext)
}

/**
 * Uploads and deletions are WorkManager jobs, one queue per path, so they also finish when T is closed. The calls
 * at most follow the job: when the caller goes away, the job goes on.
 */
private class FirebaseFiles(private val context: Context) : FileCloud {
    private val work = WorkManager.getInstance(context)
    private val queueing = Mutex()

    override suspend fun upload(path: String, file: File, onProgress: OnProgress) {
        reference(path)
        val id = queueing.withLock {
            val running = work.getWorkInfosForUniqueWorkFlow(path).first().lastOrNull { !it.state.isFinished && UPLOAD in it.tags }
            // After a deletion that is still waiting, not instead of it.
            running?.id ?: enqueue(path, file, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        follow(id, onProgress)
    }

    override suspend fun delete(path: String) {
        reference(path)
        // This also stops an upload of the same file.
        queueing.withLock { enqueue(path, null, ExistingWorkPolicy.REPLACE) }
    }

    override suspend fun download(path: String, to: File, onProgress: OnProgress) = withContext(Dispatchers.IO) {
        val from = reference(path)
        if (context.getSystemService(ConnectivityManager::class.java).activeNetwork == null) throw IOException(NO_CONNECTION)
        to.parentFile?.mkdirs()
        val part = File("${to.path}.part")
        try {
            val task = from.getFile(part)
            task.addOnProgressListener { state -> fraction(state.bytesTransferred, state.totalByteCount)?.let(onProgress) }
            try {
                task.await()
            } catch (e: CancellationException) {
                task.cancel()
                throw e
            }
            if (!part.renameTo(to)) throw IOException("The file could not be saved on this device.")
        } catch (e: StorageException) {
            throw readable(e.errorCode, e)
        } finally {
            part.delete()
        }
    }

    private suspend fun enqueue(path: String, file: File?, policy: ExistingWorkPolicy): UUID {
        val request: OneTimeWorkRequest = OneTimeWorkRequestBuilder<TransferWorker>()
            .setInputData(workDataOf(TransferWorker.PATH to path, TransferWorker.FILE to file?.path))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .apply { if (file != null) addTag(UPLOAD) }
            .build()
        work.enqueueUniqueWork(path, policy, request).await()
        return request.id
    }

    private suspend fun follow(id: UUID, onProgress: OnProgress = {}) {
        val end = work.getWorkInfoByIdFlow(id).first { info ->
            val progress = info?.progress?.getFloat(TransferWorker.PROGRESS, -1f) ?: -1f
            if (progress >= 0) onProgress(progress)
            info == null || info.state.isFinished
        }
        if (end?.state != WorkInfo.State.SUCCEEDED) {
            throw IOException(end?.outputData?.getString(TransferWorker.ERROR) ?: "The file transfer was stopped.")
        }
    }

    private companion object {
        const val UPLOAD = "upload"
    }
}
