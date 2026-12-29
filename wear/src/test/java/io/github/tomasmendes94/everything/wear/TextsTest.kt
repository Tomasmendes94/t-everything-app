package io.github.tomasmendes94.everything.wear

import io.github.tomasmendes94.everything.core.watch.WatchMoney
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class TextsTest {
    private val today = LocalDate.of(2027, 1, 4)
    private val money = WatchMoney(YearMonth.of(2027, 1), 41250, false, 90000, LocalDate.of(2027, 1, 3), old = false)

    @Test
    fun `money is written as on the phone`() {
        assertEquals("1.235\u00a0€", euros(123450))
        assertEquals("−12,50\u00a0€", euros(-1250, whole = false))
        assertEquals("0\u00a0€", euros(-20))
    }

    @Test
    fun `the budget says what is left, of what, and as of when`() {
        assertEquals(BudgetText("Left to spend", "413\u00a0€", "of 900\u00a0€ this month", "As of 3 Jan", false), budgetText(money, today))
        assertEquals("Old: as of 3 Jan", budgetText(money.copy(old = true), today).asOf)
        assertEquals("Over the limit" to true, budgetText(money.copy(leftCents = -100), today).let { it.title to it.warn })
        assertEquals("Cash shortfall", budgetText(money.copy(leftCents = -100, leftByCash = true), today).title)
    }

    @Test
    fun `it does not show the month before, or what it does not know`() {
        val nothing = BudgetText("Budget", null, "Open T on your phone", null, false)
        assertEquals(nothing, budgetText(null, today))
        assertEquals(nothing, budgetText(money, today.plusMonths(1)))
        assertEquals("Set a monthly limit on your phone", budgetText(money.copy(leftCents = null, limitCents = null), today).note)
    }
}
