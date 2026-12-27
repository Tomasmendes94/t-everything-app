package io.github.tomasmendes94.everything.watch

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Google Play services wakes T here when the watch sent something, also when T is closed. */
class WatchListener : WearableListenerService() {
    private val link get() = (application as WatchHost).watchLink

    // Both are called on a thread of their own, and T may be stopped once they return.
    override fun onDataChanged(events: DataEventBuffer) {
        if (events.any { it.type == DataEvent.TYPE_CHANGED }) runBlocking { withTimeoutOrNull(PATIENCE) { link.sync() } }
    }

    override fun onMessageReceived(message: MessageEvent) {
        runBlocking { withTimeoutOrNull(PATIENCE) { link.refresh() } }
    }

    private companion object {
        const val PATIENCE = 20_000L
    }
}
