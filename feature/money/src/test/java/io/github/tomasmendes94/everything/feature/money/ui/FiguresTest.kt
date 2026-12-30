package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Bill
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Due
import io.github.tomasmendes94.everything.feature.money.domain.DueState
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.Holding
import io.github.tomasmendes94.everything.feature.money.domain.Movement
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.PriceChange
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Suggestion
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FiguresTest {
    @Test fun amountsUsePortugueseSeparatorsRegardlessOfLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("1.234,56\u00a0€", 123456L.euros())
            assertEquals("−1.234.567,50\u00a0€", (-123456750L).euros())
            assertEquals("0,00\u00a0€", 0L.euros())
            assertEquals("−0,01\u00a0€", (-1L).euros())
            assertEquals("−92.233.720.368.547.758,08\u00a0€", Long.MIN_VALUE.euros())
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test fun aRunningMonthIsNotCalledCheap() {
        assertEquals("Usually 100,00\u00a0€ in a whole month", usualText(10000, running = true))
        assertEquals("Usually 100,00\u00a0€", usualText(10000, running = false))
        assertEquals("Usually nothing", usualText(0, running = false))
        assertNull(fromUsual(4000, 10000, running = true))
        assertEquals("+20,00\u00a0€", fromUsual(12000, 10000, running = true))
        assertEquals("−60,00\u00a0€", fromUsual(4000, 10000, running = false))
        assertEquals("+20,00\u00a0€", fromUsual(12000, 10000, running = false))
        assertNull(fromUsual(10000, 10000, running = false))
        assertNull(fromUsual(10000, 0, running = false))
    }

    @Test fun anAccountThatBeginsLaterIsNamed() {
        val march = LocalDate.of(2025, 3, 9)
        val sameMonth = mapOf(Account.CAIXA to march.withDayOfMonth(20), Account.TRADE_REPUBLIC to march)
        assertEquals("Caixa from 9 Mar 2025", startsText(mapOf(Account.CAIXA to march)))
        assertEquals("Trade Republic from 9 Mar 2025 · Caixa from 20 Mar 2025", startsText(sameMonth))
        assertNull(missingText(sameMonth))
        assertEquals(
            "What you paid from Caixa before then is missing, so those months look cheaper than they were. Transfers to and from it can count as spending or income there.",
            missingText(mapOf(Account.CAIXA to march.plusMonths(3), Account.TRADE_REPUBLIC to march)),
        )
    }

    @Test fun inputsAcceptEitherSeparatorAndKeepEveryCent() {
        assertEquals(123456L, cents(" 1234.56 "))
        assertEquals(123456L, cents("1234,56"))
        assertEquals(50L, cents(",5"))
        assertEquals(-1L, cents("−0,01"))
        assertEquals(1200L, cents("12"))
        for (value in listOf(Long.MIN_VALUE, -10L, 0L, 123456L, Long.MAX_VALUE)) {
            assertEquals(value, cents(value.amountInput()))
        }
        for (bad in listOf("", " ", "1.234", "1.2,3", "1e2", "abc", "92233720368547758.08")) {
            assertNull(bad, cents(bad))
        }
    }

    @Test fun quotesFromDifferentDaysShowTheRange() {
        val holdings = listOf(Holding("X", "One", 1.toBigDecimal(), 100), Holding("Y", "Two", 1.toBigDecimal(), 300))
        val prices = mapOf(
            "X" to Price("X", 120.toBigDecimal(), LocalDate.of(2026, 3, 2)),
            "Y" to Price("Y", 230.toBigDecimal(), LocalDate.of(2026, 2, 27)),
        )
        val snapshot = Valuation(holdings, prices)
        assertEquals("27 Feb 2026 – 2 Mar 2026", snapshot.dates)
        assertEquals(-50L, snapshot.gain)
        assertEquals(0, snapshot.missing)
    }

    @Test fun missingPricesUseCostAndFractionalPricesRoundOnlyAfterMultiplication() {
        val holdings = listOf(
            Holding("A", "Example fund", "2.5".toBigDecimal(), 2000),
            Holding("B", "Another fund", "3".toBigDecimal(), 1500),
        )
        val prices = mapOf("A" to Price("A", "1000.20".toBigDecimal(), LocalDate.of(2026, 2, 1)))
        val snapshot = Valuation(holdings, prices)
        assertEquals(4001L, snapshot.total)
        assertEquals(501L, snapshot.gain)
        assertEquals("14,3%", percent(snapshot.gain, snapshot.cost))
        assertEquals("37,5%", percent(snapshot.positions.last().value, snapshot.total))
        assertEquals(1, snapshot.missing)
        assertEquals("1 Feb 2026", snapshot.dates)
        val unpriced = Valuation(holdings, emptyMap())
        assertEquals(3500L, unpriced.total)
        assertNull(unpriced.dates)
        assertNull(percent(500L, 0L))
        assertEquals("−12,5%", percent(-1L, 8L))
    }

    @Test fun aBillSaysHowSoonItIsDue() {
        val today = LocalDate.of(2026, 12, 30)
        fun due(date: LocalDate, state: DueState = DueState.DUE) =
            Due(Bill("b", "Rent", 100, Account.CAIXA, date, Every.MONTH), date, state, null).whenDue(today)
        assertEquals(listOf("Due today", "Due tomorrow", "Due in 4 days", "Not seen yet"), listOf(0L, 1, 4, -1).map { due(today.plusDays(it)) })
        assertEquals("Overdue", due(today.minusDays(3), DueState.OVERDUE))
        assertEquals("30 Dec", today.column(today))
        assertEquals("30 Dec\n2025", today.minusYears(1).column(today))
    }

    @Test fun aSuggestionSaysWhy() {
        val today = LocalDate.of(2026, 2, 10)
        fun suggestion(steady: Boolean, vararg cents: Long) = Suggestion(
            "LOJA EXEMPLO", Every.MONTH,
            cents.mapIndexed { index, it ->
                Entry(Movement("$index", Account.CAIXA, LocalDate.of(2026, 2, 5).minusMonths(index.toLong()), -it, "LOJA EXEMPLO", Source.FILE), "Loja Exemplo", Category.LEISURE, false)
            },
            steady, null,
        )
        assertEquals("4 payments about a month apart, always the same amount", suggestion(true, 500, 500, 500, 500).why())
        assertEquals("3 payments about a month apart, with other amounts", suggestion(false, 500, 700, 600).why())
        assertEquals("Last paid 5 Feb, 5 Jan, 5 Dec 2025", suggestion(true, 500, 500, 500, 500).lastPaid(today))
        assertEquals("Went up from 9,99\u00a0€ to 11,99\u00a0€ on 3 Nov 2025", PriceChange(999, 1199, LocalDate.of(2025, 11, 3)).wentUp(today))
        suggestion(true, 500, 500, 500).toBill().run {
            assertEquals(listOf("Loja Exemplo", 500L, LocalDate.of(2026, 2, 5), Every.MONTH, "LOJA EXEMPLO"), listOf(name, cents, anchor, every, merchantKey))
            assertEquals("the same on both devices", suggestion(true, 500, 500, 500, 500).toBill().id, id)
        }
    }
}
