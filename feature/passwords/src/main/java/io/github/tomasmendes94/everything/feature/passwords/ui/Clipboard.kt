package io.github.tomasmendes94.everything.feature.passwords.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.os.SystemClock

private const val LABEL = "Copied from T"
private const val FORGET_AFTER = 60_000L

/** Android does not show it on the screen, and a minute later it is gone again. */
internal fun Context.copy(text: String) {
    val clip = ClipData.newPlainText(LABEL, text)
    // ClipDescription.EXTRA_IS_SENSITIVE, by its value because the name is newer than Android 12.
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

    // An alarm and not a timer: by then you are in another app, and Android may have stopped T.
    val alarms = getSystemService(AlarmManager::class.java)
    val pending = PendingIntent.getBroadcast(this, 0, Intent(this, ForgetClipReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val at = SystemClock.elapsedRealtime() + FORGET_AFTER
    try {
        alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
    } catch (_: SecurityException) { // on Android 12 you can forbid exact alarms
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pending)
    }
}

class ForgetClipReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        // Android only tells the app on the screen what was copied. When that is not T, this can be something newer of yours: better that than a password that stays.
        val now = clipboard.primaryClipDescription
        if (now == null || now.label == LABEL) clipboard.clearPrimaryClip()
    }
}
