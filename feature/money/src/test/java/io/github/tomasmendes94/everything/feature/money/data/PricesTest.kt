package io.github.tomasmendes94.everything.feature.money.data

import io.github.tomasmendes94.everything.feature.money.domain.Price
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PricesTest {
    @Test fun `only the security that was asked for`() {
        val answer = """[{"isin":"IE00TEST0028","instrumentId":1},{"isin":"IE00TEST0010","instrumentId":44}]"""
        assertEquals(44L, instrumentId(answer, "IE00TEST0010"))
        assertNull(instrumentId("[]", "IE00TEST0010"))
    }

    @Test fun `the daily prices, in cents`() {
        val answer = """{"series":{"history":{"data":[[1797984000000,131.845],[1798000000000,null],[1798063199000,132.1475]]}}}"""
        val days = dailyPrices(answer, "IE00TEST0010")
        assertEquals(2, days.size)
        assertEquals(0, "13214.75".toBigDecimal().compareTo(days.last().cents))
        assertEquals(LocalDate.of(2026, 12, 23), days.last().date)
        assertEquals(emptyList<Price>(), dailyPrices("""{"series":{"history":{"data":[]}}}""", "IE00TEST0010"))
    }

    @Test fun `the last trading day of a month counts, if it was in its last week`() {
        fun price(month: Int, day: Int, cents: String) = Price("X", cents.toBigDecimal(), LocalDate.of(2026, month, day))
        val days = listOf(price(5, 23, "90"), price(6, 22, "100"), price(7, 24, "110"), price(8, 28, "115"), price(8, 31, "120"), price(9, 30, "130"))
        // The 23rd and 24th are 8 and 7 days before the end. September is not over.
        assertEquals(
            mapOf(YearMonth.of(2026, 7) to "110".toBigDecimal(), YearMonth.of(2026, 8) to "120".toBigDecimal()),
            lastOfMonths(days, LocalDate.of(2026, 9, 30)),
        )
        assertEquals(YearMonth.of(2026, 9), lastOfMonths(days, LocalDate.of(2026, 10, 1)).keys.last())
    }

    @Test fun `what is kept can be read again`() {
        val months = mapOf(YearMonth.of(2026, 7) to "2156.0000".toBigDecimal(), YearMonth.of(2026, 8) to "0.1235".toBigDecimal())
        val text = monthsText(LocalDate.of(2026, 9, 1), months)
        assertEquals(LocalDate.of(2026, 9, 1), askedOn(text))
        assertEquals(months, monthsFrom(text))
        val none = monthsText(LocalDate.of(2026, 9, 1), emptyMap())
        assertEquals(LocalDate.of(2026, 9, 1), askedOn(none))
        assertEquals(emptyMap<YearMonth, Any>(), monthsFrom(none))
    }
}
