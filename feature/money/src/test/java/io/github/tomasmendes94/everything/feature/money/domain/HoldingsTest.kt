package io.github.tomasmendes94.everything.feature.money.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldingsTest {
    private val a = "IE00TEST0010"
    private val b = "IE00TEST0028"

    private fun move(day: Int, cents: Long, shares: String, isin: String = a) =
        trade(day(day), cents, "X", Category.INVESTMENT, Trade(isin, "X", shares.toBigDecimal()))

    private fun holdings(vararg movements: Movement) =
        portfolio(movements.toList(), day(30)).holdings.map { Triple(it.isin, it.shares.toPlainString(), it.costCents) }

    @Test fun `the oldest are sold first`() {
        // Of the first 2 for 100 € half a share is left: 25 €. The next one cost 110 €.
        assertEquals(listOf(Triple(a, "1.5", 13500L)), holdings(move(3, 9000, "-1.5"), move(1, -10000, "2"), move(2, -11000, "1")))
        assertEquals(emptyList<Any>(), holdings(move(1, -10000, "2.0000004"), move(2, 9000, "-2")))
    }

    @Test fun `a split, free shares and a new ISIN`() {
        assertEquals(listOf(Triple(a, "20", 10000L)), holdings(move(1, -10000, "2"), move(2, 0, "18")))
        assertEquals("sold after it", 5000L, holdings(move(1, -10000, "2"), move(2, 0, "2"), move(3, 1, "-2")).single().third)
        assertEquals("old out and new in", listOf(Triple(a, "20", 10000L)), holdings(move(1, -10000, "2"), move(2, 0, "-2"), move(2, 0, "20")))
        assertEquals("fewer", listOf(Triple(a, "1", 10000L)), holdings(move(1, -10000, "10"), move(2, 0, "-9")))
        assertEquals(listOf(Triple(a, "1", 0L)), holdings(move(1, 0, "1")))
        assertEquals(listOf(Triple(b, "4", 10000L)), holdings(move(1, -10000, "2"), move(2, 0, "-2"), move(2, 0, "4", b)))
        assertEquals("paid apart", listOf(Triple(a, "5", 10000L)), holdings(move(1, -10000, "0"), move(2, 0, "5")))
    }

    @Test fun `older movements are missing`() {
        assertTrue(portfolio(listOf(move(1, 100, "-1")), day(30)).incomplete)
        assertFalse("bought and sold on one day", portfolio(listOf(move(1, 100, "-1"), move(1, -100, "1")), day(30)).incomplete)
    }

    @Test fun `interest and dividends of this year`() {
        val interest = trade(day(1), 34, "Interest", Category.RETURNS)
        val portfolio = portfolio(listOf(interest, interest.copy(date = day(1).minusYears(1)), interest.copy(date = day(31)), interest.copy(cents = -4)), day(30))
        assertEquals(30L, portfolio.returnsThisYearCents)
        assertEquals(emptyList<Holding>(), portfolio.holdings)
    }
}
