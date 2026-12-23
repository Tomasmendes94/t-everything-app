package io.github.tomasmendes94.everything.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.edit
import io.github.tomasmendes94.everything.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** Finds, downloads and installs new versions of T from its GitHub releases. */
class Updater(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val busy = Mutex()
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Volatile
    var appVisible = false

    /** When GitHub last answered, in epoch milliseconds; 0 = never. */
    val lastChecked: Long get() = prefs.getLong(LAST_CHECKED, 0)

    fun checkInBackground() {
        scope.launch { check() }
    }

    fun installInBackground() {
        scope.launch { install(evenIfVisible = true) }
    }

    /** Does nothing if a check or download is already running. */
    suspend fun check() = exclusively {
        _state.value = UpdateState.Checking
        val release = Release.parse(httpGet(Release.LATEST_URL) { it.readBytes().decodeToString() })
        prefs.edit { putLong(LAST_CHECKED, System.currentTimeMillis()) }
        _state.value =
            if (release.versionCode > BuildConfig.VERSION_CODE) UpdateState.Available(release) else UpdateState.UpToDate
    }

    /** Installs the version that [check] found. Android then closes T and replaces it. */
    suspend fun install(evenIfVisible: Boolean) = exclusively {
        val release = (_state.value as? UpdateState.Available)?.release ?: return@exclusively
        // Android wants a tap for this version, and it can only ask while T is on screen.
        if (!evenIfVisible && prefs.getInt(NEEDS_TAP, 0) == release.versionCode) return@exclusively

        _state.value = UpdateState.Installing(release)
        val apk = File(context.cacheDir, "updates/T-${release.versionCode}.apk")
        fetchVerified(apk, release.sha256) { target ->
            httpGet(release.apkUrl) { input -> target.outputStream().use(input::copyTo) }
        }
        if (!evenIfVisible && appVisible) {
            _state.value = UpdateState.Available(release)
            return@exclusively
        }
        commit(apk)
    }

    private suspend fun exclusively(block: suspend () -> Unit) {
        if (!busy.tryLock()) return
        try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            busy.unlock()
        }
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("T.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val result = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java),
                // Mutable: Android adds the result to this intent.
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(result.intentSender)
        }
    }

    /** Called with every outcome except success: by then Android has already replaced this process. */
    internal fun onInstallResult(status: Int, message: String?, confirm: Intent?) {
        val release = (_state.value as? UpdateState.Installing)?.release
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (release != null) prefs.edit { putInt(NEEDS_TAP, release.versionCode) }
                if (appVisible && confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    _state.value = release?.let(UpdateState::Available) ?: UpdateState.Idle
                }
            }
            // You said no in Android's dialog: keep offering it.
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                _state.value = release?.let(UpdateState::Available) ?: UpdateState.Idle
            else -> _state.value = UpdateState.Failed(message ?: "Android refused the update (code $status)")
        }
    }

    private companion object {
        const val LAST_CHECKED = "last_checked"
        const val NEEDS_TAP = "needs_tap_version"
    }
}
