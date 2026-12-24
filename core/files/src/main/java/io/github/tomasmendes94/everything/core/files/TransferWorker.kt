package io.github.tomasmendes94.everything.core.files

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.IOException

/** Sends or deletes one file in the cloud, also when T is closed. */
internal class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val path = checkNotNull(inputData.getString(PATH))

    /** By path, the address where Google keeps a half-finished upload. It is valid for a week. */
    private val sessions = context.getSharedPreferences("uploads", Context.MODE_PRIVATE)

    override suspend fun doWork(): Result {
        // Android can start this before T has set up Firebase.
        connected.await()
        val session = sessions.getString(path, null)
        return try {
            val file = inputData.getString(FILE)?.let(::File)
            if (file == null) delete(reference(path)) else upload(reference(path), file, session)
            sessions.edit { remove(path) }
            Result.success()
        } catch (e: StorageException) {
            Log.i(TAG, "Transfer stopped: ${e.errorCode}, HTTP ${e.httpResultCode}")
            // The half-finished upload itself may be what the cloud refuses, so start over without it.
            val lost = session != null && e.errorCode != StorageException.ERROR_RETRY_LIMIT_EXCEEDED
            if (lost) sessions.edit { remove(path) }
            if (lost || canPass(e.errorCode)) Result.retry() else failure(readable(e.errorCode, e))
        } catch (e: IOException) {
            failure(e)
        }
    }

    private fun failure(e: IOException) = Result.failure(workDataOf(ERROR to e.message))

    private suspend fun upload(to: StorageReference, file: File, session: String?) {
        if (!file.exists()) throw IOException("The file is not on this device any more.")
        if (to.sizeOrNull() == file.length()) return
        coroutineScope {
            // Each step is written to WorkManager's database, so only whole percents and not every chunk.
            val percent = MutableStateFlow(0)
            val reporting = launch { percent.collect { setProgress(workDataOf(PROGRESS to it / 100f)) } }
            var saved = session
            val task = to.putFile(Uri.fromFile(file), StorageMetadata(), session?.let(Uri::parse))
            task.addOnProgressListener { state ->
                val address = state.uploadSessionUri?.toString()
                if (address != null && address != saved) {
                    saved = address
                    sessions.edit { putString(path, address) }
                }
                fraction(state.bytesTransferred, state.totalByteCount)?.let { percent.value = (it * 100).toInt() }
            }
            try {
                task.await()
            } catch (e: CancellationException) {
                // Not cancel(): that also throws away what is already in the cloud.
                task.pause()
                throw e
            } finally {
                reporting.cancel()
            }
        }
    }

    private suspend fun delete(file: StorageReference) {
        try {
            file.delete().await()
        } catch (e: StorageException) {
            if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
        }
    }

    private suspend fun StorageReference.sizeOrNull(): Long? = try {
        metadata.await().sizeBytes
    } catch (e: StorageException) {
        if (e.errorCode == StorageException.ERROR_OBJECT_NOT_FOUND) null else throw e
    }

    companion object {
        const val PATH = "path"

        /** What to upload. Without it, the file in the cloud is deleted. */
        const val FILE = "file"
        const val PROGRESS = "progress"
        const val ERROR = "error"
        private const val TAG = "Files"

        /** Done once core/data has set up Firebase. */
        val connected = CompletableDeferred<Unit>()
    }
}
