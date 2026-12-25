package io.github.tomasmendes94.everything.feature.money.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class InvestmentsTest {
    private val a = "IE00TEST0010"
    private val b = "IE00TEST0028"
    private val today = day(20, 8)

    private fun move(date: LocalDate, cents: Long, shares: String, isin: String = a, name: String = "World") =
        trade(date, cents, name, Category.INVESTMENT, Trade(isin, name, shares.toBigDecimal()))

    private fun month(month: Int) = YearMonth.of(2026, month)
    private fun Investments.at(month: Int) = months.single { it.month == month(month) }.holdings.map { Triple(it.isin, it.shares.stripTrailingZeros().toPlainString(), it.costCents) }

    @Test fun `what you had at the end of each month`() {
        val data = investments(
            listOf(move(day(3, 5), -10000, "2"), move(day(31, 5), -6000, "1"), move(day(1, 7), 9000, "-2"), move(day(5, 8), -500, "1", b), move(day(21, 8), -500, "1", b)),
            today,
        )
        assertEquals(listOf(5, 6, 7, 8).map(::month), data.months.map { it.month })
        assertEquals(listOf(Triple(a, "3", 16000L)), data.at(5))
        assertEquals(data.at(5), data.at(6))
        assertEquals(listOf(Triple(a, "1", 6000L)), data.at(7))
        assertEquals("today, not the end of the month", data.portfolio.holdings, data.months.last().holdings)
        assertEquals(2, data.portfolio.holdings.size)
        assertEquals(mapOf(a to day(31, 7)), data.pricesUntil())
        assertEquals(emptyList<Any>(), investments(emptyList(), today).months)
    }

    @Test fun `the units of before a split are counted like today's`() {
        val data = investments(
            listOf(
                move(day(3, 5), -10000, "2"), move(day(3, 6), 0, "2"), move(day(10, 7), 0, "36"), move(day(10, 7), 0, "0.5", b),
                // Out and in on one day is nothing.
                move(day(12, 7), 0, "-40"), move(day(12, 7), 0, "40"),
            ),
            today,
        )
        assertEquals(listOf(Triple(a, "40", 10000L)), data.at(5))
        assertEquals(listOf(Triple(a, "40", 10000L)), data.at(6))
        assertEquals(Triple(a, "40", 10000L), data.at(7).first())
        assertEquals("asked again after the split", day(31, 7), data.pricesUntil()[a])
        assertEquals("a trade in units of now", 0, "250".toBigDecimal().compareTo(data.paid.getValue(a).cents))
        assertTrue("came from elsewhere", data.portfolio.free)
        val fewer = investments(listOf(move(day(3, 5), -10000, "10"), move(day(3, 6), 0, "-9")), today)
        assertEquals(listOf(Triple(a, "1", 10000L)), fewer.at(5))
        assertFalse(fewer.portfolio.free)
    }

    @Test fun `bought on the day of a split`() {
        val data = investments(listOf(move(day(3, 6), -100, "1"), move(day(10, 7), -10000, "1"), move(day(10, 7), 0, "2")), today)
        assertEquals("in units of now", 0, "5000".toBigDecimal().compareTo(data.paid.getValue(a).cents))
    }

    @Test fun `old prices are asked again after a later split`() {
        val data = investments(listOf(move(day(3, 6), -10000, "2"), move(day(10, 8), 0, "2")), today)
        assertEquals(mapOf(a to day(10, 8)), data.pricesUntil())
    }

    @Test fun `prices of other units than you had are not used`() {
        // Sold in July. Ten for one after that is in the prices, but not in the movements.
        val data = investments(listOf(move(day(3, 6), -10000, "2"), move(day(10, 7), 11000, "-2")), today)
        fun priceIn(june: String) = data.pricesOf(month(6), mapOf(a to mapOf(month(5) to june.toBigDecimal(), month(6) to june.toBigDecimal(), month(7) to june.toBigDecimal())))
        assertEquals("5100".toBigDecimal(), priceIn("5100").getValue(a).cents)
        assertEquals(emptyMap<String, Price>(), priceIn("510"))
        assertEquals("three for two", emptyMap<String, Price>(), priceIn("3600"))
        assertEquals("no price at all", emptyMap<String, Price>(), data.pricesOf(month(6), emptyMap()))
        // Without a price around the trade there is nothing to compare with.
        assertEquals(emptyMap<String, Price>(), data.pricesOf(month(6), mapOf(a to mapOf(month(1) to BigDecimal.TEN))))
    }

    @Test fun `dividends and interest apart, each in its month`() {
        fun received(date: LocalDate, cents: Long, text: String) = trade(date, cents, text, Category.RETURNS)
        val data = investments(
            listOf(
                move(day(1, 5), -10000, "1", name = "Interest Rate Fund"), move(day(1, 5), 9000, "-1", name = "Interest Rate Fund"),
                move(day(2, 5), -10000, "1"),
                received(LocalDate.of(2025, 12, 1), 700, "Interest payment Booking"),
                received(day(1, 6), 40, "Interest payment for payout collection 00000000"), received(day(2, 6), -4, "INTEREST_PAYMENT_CANCELLED"),
                received(day(3, 6), 300, "World"), received(day(4, 6), 11, "Interest Rate Fund"), received(day(5, 6), 5, "CREDITO JUROS"),
                received(day(1, 8), -20, "World"), received(day(2, 8), 3, "TAX_OPTIMIZATION"),
                received(day(3, 8), 9, "World").copy(chosen = Category.INCOME), received(day(25, 8), 99, "World"),
            ),
            today,
        )
        assertEquals(9, data.returns.size)
        assertEquals(Returns(YearMonth.of(2025, 12), 0, 700, 0), data.returns.first())
        assertEquals(Returns(month(6), 311, 41, 0), data.returns[6])
        assertEquals(Returns(month(7), 0, 0, 0), data.returns[7])
        assertEquals(Returns(month(8), -20, 0, 3), data.returns[8])
        val thisYear = data.returns.filter { it.month.year == 2026 }.sumOf { it.dividendCents + it.interestCents + it.otherCents }
        assertEquals(data.portfolio.returnsThisYearCents, thisYear)
        assertEquals("no interest", listOf(-10000L, 9000L, -10000L, 300L, 11L, -20L), data.flows.map { it.cents })
    }

    @Test fun `the return per year`() {
        val start = LocalDate.of(2025, 1, 1)
        val end = start.plusDays(730)
        fun of(value: Long, vararg flows: Pair<Long, Long>) = returnPerYear(flows.map { (days, cents) -> CashFlow(start.plusDays(days), cents) }, value, end)
        // By hand: 1.1 x 1.1, and 1000 x 1.2 x 1.2 + 500 x 1.2.
        assertEquals(0.1, of(12100, 0L to -10000L)!!, 1e-9)
        assertEquals(0.2, of(204000, 0L to -100000L, 365L to -50000L)!!, 1e-9)
        // 100 g² - 60 g - 60 = 0, solved with the formula for a square.
        assertEquals((60 + Math.sqrt(3600.0 + 24000.0)) / 200 - 1, of(6000, 0L to -10000L, 365L to 6000L)!!, 1e-9)
        assertEquals("a loss", -0.5, of(2500, 0L to -10000L)!!, 1e-9)
        assertEquals("a big one", 9.0, of(1000000, 0L to -10000L)!!, 1e-7)
        assertEquals("nothing left, all sold after a year", 0.05, of(0, 0L to -10000L, 365L to 10500L)!!, 1e-9)
        assertEquals(0.0, of(10000, 0L to -10000L)!!, 1e-9)
        assertNull("everything lost", of(0, 0L to -10000L))
        assertNull(of(0))
    }

    /** The example in Excel's help for XIRR, which gives 0.373362535. */
    @Test fun `the same as a spreadsheet`() {
        val flows = listOf(
            LocalDate.of(2008, 1, 1) to -1000000L, LocalDate.of(2008, 3, 1) to 275000L,
            LocalDate.of(2008, 10, 30) to 425000L, LocalDate.of(2009, 2, 15) to 325000L,
        ).map { (date, cents) -> CashFlow(date, cents) }
        assertEquals(0.373362535, returnPerYear(flows, 275000L, LocalDate.of(2009, 4, 1))!!, 1e-8)
    }
}
