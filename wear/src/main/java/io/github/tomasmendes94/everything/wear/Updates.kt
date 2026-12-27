package io.github.tomasmendes94.everything.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.util.Log
import androidx.core.content.IntentCompat
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.core.watch.APK_ASSET
import io.github.tomasmendes94.everything.core.watch.UPDATE_PATH
import io.github.tomasmendes94.everything.core.watch.VERSION_CODE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException

/** Installs the new version of this app that the phone sent. */
class Updates(private val context: Context, private val scope: CoroutineScope, private val phone: Phone) {
    private val busy = Mutex()

    private val _ready = MutableStateFlow(false)

    /** There is a newer version that did not go in by itself. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Android can only ask while T is on screen. */
    @Volatile
    var onScreen = false

    fun look() {
        scope.launch { _ready.value = waiting() != null }
    }

    fun installInBackground() {
        scope.launch { install() }
    }

    /** Android replaces this app and stops it when it works. Until then [ready] offers to try again. */
    suspend fun install() = busy.withLock {
        val apk = waiting() ?: return@withLock
        try {
            withContext(Dispatchers.IO) { commit(apk) }
        } catch (e: IOException) {
            failed(e.message ?: "The file is damaged")
        } catch (e: ApiException) {
            failed(e.message ?: "The file did not arrive")
        }
    }

    /** The app the phone sent, when it is newer than this one. */
    private suspend fun waiting(): Asset? = try {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(UPDATE_PATH).build()
        val items = Wearable.getDataClient(context).getDataItems(uri).await()
        try {
            items.map { DataMapItem.fromDataItem(it).dataMap }.firstOrNull { it.getInt(VERSION_CODE) > BuildConfig.VERSION_CODE }?.getAsset(APK_ASSET)
        } finally {
            items.release()
        }
    } catch (e: ApiException) {
        Log.i("Updates", "Cannot look for an update: ${e.message}")
        null
    }

    private suspend fun commit(apk: Asset) {
        val input = Wearable.getDataClient(context).getFdForAsset(apk).await().inputStream ?: throw IOException("The file did not arrive")
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("T.apk", 0, -1).use { out ->
                input.use { it.copyTo(out) }
                session.fsync(out)
            }
            // Mutable: Android adds the result to this intent.
            val result = PendingIntent.getBroadcast(
                context, sessionId, Intent(context, InstallResultReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(result.intentSender)
        }
    }

    /** Every outcome but success, which this process does not live to see. */
    internal fun onResult(status: Int, message: String?, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                if (onScreen && confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else failed("The watch wants to ask you first")
            else -> failed(message ?: "The watch refused it (code $status)")
        }
    }

    private fun failed(why: String) {
        Log.w("Updates", why)
        _ready.value = true
        phone.hello(problem = why)
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.watchT.updates.onResult(
        status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
        message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
        confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java),
    )
}

/** Being called is enough: T says hello to the phone whenever it starts. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
