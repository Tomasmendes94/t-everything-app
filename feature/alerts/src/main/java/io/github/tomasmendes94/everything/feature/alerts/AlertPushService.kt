package io.github.tomasmendes94.everything.feature.alerts

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

/** The Application class. Android starts the service below by itself, and it reaches the module through this. */
interface AlertsHost {
    val alerts: AlertsModule
}

/** Google Play services hands over a push message here, also when T is closed. Android gives it a few seconds. */
class AlertPushService : FirebaseMessagingService() {
    private val module get() = (application as AlertsHost).alerts

    // It is called on a thread of its own, and the phone may go back to sleep once it returns.
    override fun onMessageReceived(message: RemoteMessage) {
        val alert = message.data["id"]?.let { Alert.from(it, message.data) } ?: return
        runBlocking { module.received(alert) }
    }

    override fun onNewToken(token: String) = module.registerAgain()
}
