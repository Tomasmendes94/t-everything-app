package io.github.tomasmendes94.everything.feature.codes

import android.app.AppOpsManager
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.launch

/** The Application class, so that what Android starts by itself reaches the module. */
interface CodesHost {
    val codes: CodesModule
}

private val Context.codes get() = (applicationContext as CodesHost).codes

/** Every SMS that arrives, also when T is closed. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        // A long SMS comes in parts.
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty().filterNotNull()
        val message = CodeMessage.from(
            sender = parts.firstOrNull()?.displayOriginatingAddress.orEmpty(),
            text = parts.joinToString("") { it.displayMessageBody.orEmpty() },
            at = System.currentTimeMillis(), // the time in the SMS is the network's, and can be off
        ) ?: return
        val module = context.codes
        val pending = goAsync()
        module.scope.launch {
            try {
                module.arrived(message)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Every notification, once you allow it in Android's settings. Looks only for codes, and only while the switch in T is on. */
class NotificationReader : NotificationListenerService() {
    /**
     * Android looks only when it connects this whether codes have to be hidden from it. So once you allow T to see them, or
     * no longer do, it has to connect again.
     */
    private val reconnect = AppOpsManager.OnOpChangedListener { _, _ ->
        requestUnbind()
        requestRebind(ComponentName(this, NotificationReader::class.java))
    }

    override fun onCreate() {
        super.onCreate()
        if (CodeAccess.CAN_BE_HIDDEN) getSystemService(AppOpsManager::class.java).startWatchingMode(CodeAccess.HIDDEN_CODES, packageName, reconnect)
    }

    override fun onDestroy() {
        if (CodeAccess.CAN_BE_HIDDEN) getSystemService(AppOpsManager::class.java).stopWatchingMode(reconnect)
        super.onDestroy()
    }

    /** Also after T was stopped: what still shows was maybe not read yet. */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull().orEmpty().forEach(::read)
    }

    override fun onNotificationPosted(notification: StatusBarNotification) = read(notification)

    private fun read(shown: StatusBarNotification) {
        val module = codes
        if (!module.enabled.value || shown.packageName == packageName) return
        val extras = shown.notification.extras
        val text = listOf(Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString() }.distinct().joinToString("\n")
        // An app can show an old message again.
        val at = shown.notification.`when`.takeIf { it in 1..shown.postTime } ?: shown.postTime
        val message = CodeMessage.from(extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(), text, at, app = nameOf(shown.packageName)) ?: return
        module.scope.launch { module.arrived(message) }
    }

    /** T does not see every app, and then its package has to do, such as com.whatsapp. */
    private fun nameOf(app: String): String =
        runCatching { packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
}
