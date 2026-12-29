package io.github.tomasmendes94.everything.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.WearableListenerService
import io.github.tomasmendes94.everything.core.watch.DAY_PATH
import io.github.tomasmendes94.everything.core.watch.MONEY_PATH
import io.github.tomasmendes94.everything.core.watch.UPDATE_PATH
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import kotlinx.coroutines.runBlocking

/** Google Play services wakes T here when the phone sent something. */
class PhoneListener : WearableListenerService() {
    // It is called on a thread of its own, and T may be stopped once it returns.
    override fun onDataChanged(events: DataEventBuffer) = runBlocking {
        events.filter { it.type == DataEvent.TYPE_CHANGED }.forEach { event ->
            when (event.dataItem.uri.path) {
                DAY_PATH -> event.dataItem.data?.let { watchT.phone.received(WatchDay.from(it)) }
                MONEY_PATH -> event.dataItem.data?.let { watchT.phone.received(WatchMoney.from(it)) }
                UPDATE_PATH -> watchT.updates.install()
            }
        }
    }
}
