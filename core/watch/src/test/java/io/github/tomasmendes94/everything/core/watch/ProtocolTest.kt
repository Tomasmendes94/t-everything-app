package io.github.tomasmendes94.everything.core.watch

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class ProtocolTest {
    @Test
    fun `the other side reads what was sent`() {
        val day = WatchDay(LocalDate.of(2027, 1, 4), 1240, 1980, true, listOf(50, 100, 250), mapOf("a" to 1), sent = 123)
        assertEquals(day, WatchDay.from(day.toBytes()))
        assertEquals(day.copy(burned = null), WatchDay.from(day.copy(burned = null).toBytes()))
        val entry = QuickAdd("a", LocalDateTime.of(2027, 1, 4, 13, 0), 100, undone = true)
        assertEquals(entry, QuickAdd.from(entry.toBytes()))
        val meal = WatchMeal("m", "Oats", 420, "BREAKFAST")
        assertEquals(day.copy(meals = listOf(meal)), WatchDay.from(day.copy(meals = listOf(meal)).toBytes()))
        val eaten = entry.copy(mealId = "m", name = "Oats")
        assertEquals(eaten, QuickAdd.from(eaten.toBytes()))
        val money = WatchMoney(
            YearMonth.of(2027, 1), -1250, true, 90000, LocalDate.of(2027, 1, 3), false,
            listOf(WatchBill("Water", 2736, LocalDate.of(2027, 1, 9), overdue = true)), sent = 5,
        )
        assertEquals(money, WatchMoney.from(money.toBytes()))
        val nothing = WatchMoney(YearMonth.of(2027, 1), null, false, null, null, false)
        assertEquals(nothing, WatchMoney.from(nothing.toBytes()))
        val app = WatchApp(2000, "0.20", "No space")
        assertEquals(app, WatchApp.from(app.toBytes()))
        assertEquals(app.copy(problem = null), WatchApp.from(app.copy(problem = null).toBytes()))
    }

    @Test
    fun `a watch reads what a phone with 0_21 sends`() {
        val old = """{"date":"2027-01-04","eaten":5,"burnedEstimated":false,"buttons":[50,100,250],"handled":{},"sent":1}"""
        assertEquals(WatchDay(LocalDate.of(2027, 1, 4), 5, null, false, listOf(50, 100, 250), sent = 1), WatchDay.from(old.toByteArray()))
        val entry = """{"id":"a","at":"2027-01-04T13:00","kcal":100,"undone":false}"""
        assertEquals(QuickAdd("a", LocalDateTime.of(2027, 1, 4, 13, 0), 100), QuickAdd.from(entry.toByteArray()))
    }
}
