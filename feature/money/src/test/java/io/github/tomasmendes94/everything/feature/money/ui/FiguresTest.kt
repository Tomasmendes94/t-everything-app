package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Holding
import io.github.tomasmendes94.everything.feature.money.domain.Price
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
            assertEquals("−1.234.568\u00a0€", (-123456750L).euros(whole = true))
            assertEquals("0,00\u00a0€", 0L.euros())
            assertEquals("−0,01\u00a0€", (-1L).euros())
            assertEquals("−92.233.720.368.547.758,08\u00a0€", Long.MIN_VALUE.euros())
        } finally {
            Locale.setDefault(original)
        }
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
}
