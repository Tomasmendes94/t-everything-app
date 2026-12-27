package io.github.tomasmendes94.everything

import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.core.watch.DAY_PATH
import io.github.tomasmendes94.everything.core.watch.ENTRY_PATH
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WATCH_PATH
import io.github.tomasmendes94.everything.core.watch.WatchApp
import io.github.tomasmendes94.everything.core.watch.WatchDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.UUID

/**
 * The phone's side of the link, with this test as the watch. Google Play services only has that link on an emulator of a
 * watch, so this runs there: see scripts/watch-test.sh, which also needs the Firebase emulators.
 */
class WatchLinkTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TApp
    private val data = Wearable.getDataClient(app)

    @Test
    fun entriesAreSavedOnceAndUndone() = runBlocking {
        assumeTrue(app.packageManager.hasSystemFeature("android.hardware.type.watch"))
        app.cloud.account.signIn(app)
        put(WATCH_PATH, WatchApp(1, "0.0.1").toBytes())
        val before = day { true }.eaten

        val entry = QuickAdd(UUID.randomUUID().toString(), LocalDateTime.now(), 100)
        val other = QuickAdd(UUID.randomUUID().toString(), LocalDateTime.now(), 250)
        put(ENTRY_PATH + entry.id, entry.toBytes())
        put(ENTRY_PATH + other.id, other.toBytes())
        day { it.eaten == before + 350 && it.handled == mapOf(entry.id to 1, other.id to 1) }

        put(ENTRY_PATH + entry.id, entry.copy(undone = true).toBytes())
        day { it.eaten == before + 250 && it.handled[entry.id] == 2 }

        // Offered again, which must not bring it back or count it twice.
        repeat(3) { app.watchLink.sync() }
        day { it.eaten == before + 250 }
        data.deleteDataItems(android.net.Uri.parse("wear:$ENTRY_PATH${entry.id}")).await()
        data.deleteDataItems(android.net.Uri.parse("wear:$ENTRY_PATH${other.id}")).await()
        Unit
    }

    private suspend fun put(path: String, bytes: ByteArray) = data.putDataItem(PutDataRequest.create(path).setData(bytes).setUrgent()).await()

    /** Waits for figures that are as they should be. */
    private suspend fun day(right: (WatchDay) -> Boolean): WatchDay {
        var last: WatchDay? = null
        try {
            return withTimeout(20_000) {
                while (true) {
                    val items = data.dataItems.await()
                    last = items.firstOrNull { it.uri.path == DAY_PATH }?.data?.let(WatchDay::from)
                    items.release()
                    last?.takeIf(right)?.let { return@withTimeout it }
                    delay(200)
                }
                error("never")
            }
        } catch (e: Exception) {
            throw AssertionError("The watch was last told $last", e)
        }
    }
}
