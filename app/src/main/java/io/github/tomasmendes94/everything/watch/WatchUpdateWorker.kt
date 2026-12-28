package io.github.tomasmendes94.everything.watch

import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.BuildConfig
import io.github.tomasmendes94.everything.core.watch.APK_ASSET
import io.github.tomasmendes94.everything.core.watch.UPDATE_PATH
import io.github.tomasmendes94.everything.core.watch.VERSION_CODE
import io.github.tomasmendes94.everything.update.Release
import io.github.tomasmendes94.everything.update.fetchRelease
import io.github.tomasmendes94.everything.update.fetchVerified
import io.github.tomasmendes94.everything.update.httpGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Sends the watch the app of the same version as this T. The watch installs it by itself. */
class WatchUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (!alreadySent()) send()
            Result.success()
        } catch (e: IOException) {
            Log.i(WatchLink.TAG, "The update of the watch has to wait", e)
            Result.retry()
        } catch (e: ApiException) {
            Log.i(WatchLink.TAG, "The update of the watch has to wait", e)
            Result.retry()
        }
    }

    private suspend fun alreadySent(): Boolean {
        val items = Wearable.getDataClient(applicationContext).getDataItems(WatchLink.uri(UPDATE_PATH)).await()
        return try {
            items.any { DataMapItem.fromDataItem(it).dataMap.getInt(VERSION_CODE) == BuildConfig.VERSION_CODE }
        } finally {
            items.release()
        }
    }

    private suspend fun send() {
        val release = fetchRelease(Release.url(BuildConfig.VERSION_NAME))
        // A signature of another version is valid too, so what the signed file says it is counts.
        if (BuildConfig.SECOND_KEYS.isNotEmpty() &&
            (release.versionName != BuildConfig.VERSION_NAME || release.versionCode < BuildConfig.VERSION_CODE)
        ) {
            throw IOException("GitHub gave another version than asked for")
        }
        val sha256 = release.watchSha256 ?: return
        val apk = File(applicationContext.cacheDir, "watch/T-watch-${release.versionCode}.apk")
        fetchVerified(apk, sha256) { target -> httpGet(release.watchApkUrl) { input -> target.outputStream().use(input::copyTo) } }
        ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
            val request = PutDataMapRequest.create(UPDATE_PATH).apply {
                dataMap.putInt(VERSION_CODE, release.versionCode)
                dataMap.putAsset(APK_ASSET, Asset.createFromFd(file))
            }
            Wearable.getDataClient(applicationContext).putDataItem(request.asPutDataRequest()).await()
        }
        apk.delete()
    }

    companion object {
        fun runOnce(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "watch-update",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<WatchUpdateWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES).build(),
            )
        }
    }
}
