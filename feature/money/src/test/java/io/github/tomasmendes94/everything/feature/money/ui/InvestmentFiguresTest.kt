package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Movement
import io.github.tomasmendes94.everything.feature.money.domain.Price
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.Trade
import io.github.tomasmendes94.everything.feature.money.domain.investments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class InvestmentFiguresTest {
    private val today = LocalDate.of(2026, 8, 20)
    private val june = YearMonth.of(2026, 6)
    private val july = YearMonth.of(2026, 7)

    private fun buy(date: LocalDate, cents: Long, shares: String, isin: String) =
        Movement("$date $isin", Account.TRADE_REPUBLIC, date, cents, isin, Source.FILE, Category.INVESTMENT, trade = Trade(isin, "Fund $isin", shares.toBigDecimal()))

    private val movements = listOf(buy(LocalDate.of(2026, 6, 5), -10000, "2", "A"), buy(LocalDate.of(2026, 7, 5), -3000, "1", "B"))
    private val data = investments(movements, today)
    private val now = Valuation(data.portfolio.holdings, listOf("A" to "6000", "B" to "2900.5").associate { (isin, cents) -> isin to Price(isin, cents.toBigDecimal(), today) })
    private val pricesOfA = mapOf(june to "5100".toBigDecimal(), july to "5500.25".toBigDecimal())

    @Test fun `the last month is the same as the tile`() {
        val past = PastValue(data, now, mapOf("A" to pricesOfA, "B" to mapOf(july to "3100".toBigDecimal())))
        assertEquals(listOf(10000L, 13000L, 13000L), past.cost)
        assertEquals(listOf(10200L, 14101L, now.total), past.value)
        assertEquals(now.cost, past.cost.last())
        assertNull(past.why)
    }

    @Test fun `a month without all the prices has no value`() {
        val unknown = PastValue(data, now, mapOf("A" to pricesOfA, "B" to emptyMap()))
        assertEquals(listOf(10200L, null, now.total), unknown.value)
        assertEquals("Months with a dash have no value: there is no usable old price for Fund B.", unknown.why)
        assertTrue(PastValue(data, now, mapOf("A" to pricesOfA)).why!!.startsWith("Some months have no value yet"))
        val nothing = PastValue(data, Valuation(data.portfolio.holdings, emptyMap()), mapOf("A" to pricesOfA, "B" to mapOf(july to "3100".toBigDecimal())))
        assertNull(nothing.value.last())
        assertEquals("This month has no value: a holding has no price.", nothing.why)
    }

    @Test fun `a return per year only when everything is known`() {
        val short = YearlyReturn(data, now, today)
        assertNull(short.figure)
        assertEquals("From 5 Jun 2027, a year after your first purchase.", short.why)

        val later = LocalDate.of(2027, 6, 5)
        fun of(value: Long, vararg more: Movement): YearlyReturn {
            val one = investments(listOf(movements.first()) + more, later)
            return YearlyReturn(one, Valuation(one.portfolio.holdings, one.portfolio.holdings.associate { it.isin to Price(it.isin, value.toBigDecimal(), later) }), later)
        }
        assertEquals("7,1%", of(5355).figure)
        assertEquals("In total 7,10\u00a0€ since 5 Jun 2026", of(5355).gain)
        assertEquals("−10,0%", of(4500).figure)
        assertNull(of(5355, buy(LocalDate.of(2026, 7, 1), 0, "1", "C")).figure)
        assertNull(of(5355, buy(LocalDate.of(2026, 7, 1), 100, "-1", "C")).figure)
        val one = investments(movements, later)
        assertEquals("Not known while a holding has no price.", YearlyReturn(one, Valuation(one.portfolio.holdings, emptyMap()), later).why)
    }

    @Test fun `the largest holdings, and the rest together`() {
        val many = investments((1..7).map { buy(LocalDate.of(2026, 7, it), -100L * it, "1", "F$it") }, today)
        val spread = Spread(Valuation(many.portfolio.holdings, emptyMap()))
        assertEquals(listOf("F7", "F6", "F5", "F4", "F3"), spread.largest.map { it.holding.isin })
        assertEquals(300L, spread.restCents)
        assertEquals(emptyList<Position>(), Spread(now).rest)
    }
}
