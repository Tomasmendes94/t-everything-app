package io.github.tomasmendes94.everything

import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.core.watch.DAY_PATH
import io.github.tomasmendes94.everything.core.watch.ENTRY_PATH
import io.github.tomasmendes94.everything.core.watch.MONEY_PATH
import io.github.tomasmendes94.everything.core.watch.QuickAdd
import io.github.tomasmendes94.everything.core.watch.WATCH_PATH
import io.github.tomasmendes94.everything.core.watch.WatchApp
import io.github.tomasmendes94.everything.core.watch.WatchBill
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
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

    @Test
    fun aSavedMealIsLoggedWithItsFoods() = runBlocking {
        assumeTrue(app.packageManager.hasSystemFeature("android.hardware.type.watch"))
        app.cloud.account.signIn(app)
        put(WATCH_PATH, WatchApp(1, "0.0.1").toBytes())
        val diet = app.cloud.module("diet")
        val foods = listOf(mapOf("name" to "Oats", "grams" to 60, "kcal" to 220), mapOf("name" to "Milk", "kcal" to 100))
        diet.save("saved", "watchtest", mapOf("date" to "2026-11-02", "slot" to "BREAKFAST", "name" to "Watch oats", "foods" to foods, "added" to 5L).mapKeys { listOf(it.key) })
        val before = day { day -> day.meals.any { it == WatchMeal("watchtest", "Watch oats", 320, "BREAKFAST") } }

        val entry = QuickAdd(UUID.randomUUID().toString(), LocalDateTime.now(), 320, mealId = "watchtest", name = "Watch oats")
        put(ENTRY_PATH + entry.id, entry.toBytes())
        day { it.eaten == before.eaten + 320 && it.handled[entry.id] == 1 && it.meals.first().id == "watchtest" }
        val meal = diet.documents("meals").filterNotNull().first().getValue(entry.id)
        assertEquals("Watch oats", meal["name"])
        assertEquals(listOf("Oats", "Milk"), (meal["foods"] as List<*>).map { (it as Map<*, *>)["name"] })

        put(ENTRY_PATH + entry.id, entry.copy(undone = true).toBytes())
        day { it.eaten == before.eaten && it.handled[entry.id] == 2 }
        diet.delete("saved", "watchtest")
        day { day -> day.meals.none { it.id == "watchtest" } }
        data.deleteDataItems(android.net.Uri.parse("wear:$ENTRY_PATH${entry.id}")).await()
        Unit
    }

    @Test
    fun theBudgetArrivesWithoutBalances() = runBlocking {
        assumeTrue(app.packageManager.hasSystemFeature("android.hardware.type.watch"))
        app.cloud.account.signIn(app)
        put(WATCH_PATH, WatchApp(1, "0.0.1").toBytes())
        val money = app.cloud.module("money")
        val budgetBefore = money.settings.filterNotNull().first()["budget"]
        val due = LocalDate.now().plusDays(3)
        money.saveSettings("budget" to mapOf("limit" to 91234L, "keep" to 0L))
        money.save(
            "bills", "watchtest",
            mapOf("name" to "Watch bill", "cents" to 2736L, "account" to "CAIXA", "anchor" to due.toString(), "every" to "MONTH", "category" to "BILLS").mapKeys { listOf(it.key) },
        )
        try {
            val sent = item(MONEY_PATH, WatchMoney::from) { it.limitCents == 91234L && WatchBill("Watch bill", 2736, due, false) in it.bills }
            assertNotNull(sent.leftCents)
            assertEquals(YearMonth.now(), sent.month)
        } finally {
            money.delete("bills", "watchtest")
            money.saveSettings("budget" to budgetBefore)
        }
        item(MONEY_PATH, WatchMoney::from) { money -> money.bills.none { it.name == "Watch bill" } }
        Unit
    }

    private suspend fun put(path: String, bytes: ByteArray) = data.putDataItem(PutDataRequest.create(path).setData(bytes).setUrgent()).await()

    /** Waits for figures that are as they should be. */
    private suspend fun day(right: (WatchDay) -> Boolean): WatchDay = item(DAY_PATH, WatchDay::from, right)

    private suspend fun <T : Any> item(path: String, from: (ByteArray) -> T, right: (T) -> Boolean): T {
        var last: T? = null
        try {
            return withTimeout(20_000) {
                while (true) {
                    val items = data.dataItems.await()
                    last = items.firstOrNull { it.uri.path == path }?.data?.let(from)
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
