package io.github.tomasmendes94.everything.core.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

/** The Application class. Android starts the service below by itself, and it reaches the modules through this. */
interface PushHost {
    val pushReceivers: List<PushReceiver>
}

/** A module that backend/agent can wake. */
interface PushReceiver {
    /** Of the module. A message says in its field `module` who it is for. */
    val id: String

    /** A message for this module, also when T is closed. Android gives it a few seconds. */
    suspend fun pushed(data: Map<String, String>)

    /** Google gave this device another address: see [PushAddress.register]. */
    fun addressChanged()
}

/** Google Play services hands over a push message here, also when T is closed. */
class PushService : FirebaseMessagingService() {
    private val receivers get() = (application as PushHost).pushReceivers

    // It is called on a thread of its own, and the phone may go back to sleep once it returns.
    override fun onMessageReceived(message: RemoteMessage) {
        val module = message.data["module"] ?: "alerts" // the first ones there were do not say it
        val receiver = receivers.firstOrNull { it.id == module } ?: return
        runBlocking { receiver.pushed(message.data) }
    }

    override fun onNewToken(token: String) = receivers.forEach { it.addressChanged() }
}
