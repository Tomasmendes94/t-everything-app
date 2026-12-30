package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Budget
import io.github.tomasmendes94.everything.feature.money.domain.caixa
import io.github.tomasmendes94.everything.feature.money.domain.history
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodTest {
    private fun month(year: Int, month: Int) = YearMonth.of(year, month)

    /** January 2024 until August 2026. */
    private val all = history(
        LocalDate.of(2026, 8, 20), listOf(caixa(LocalDate.of(2024, 1, 5), -1000, "COMPRA LIDL")), Budget(), emptyList(), { null }, emptyList(),
    )

    private fun shown(from: YearMonth? = null, to: YearMonth? = null, open: YearMonth? = null) =
        period(all, from, to, open).map { it.month }.let { Triple(it.first(), it.last(), it.size) }

    @Test fun `the last twelve months until you choose`() {
        assertEquals(Triple(month(2025, 9), month(2026, 8), 12), shown())
        assertEquals("fewer when there are no more", 5, period(all.takeLast(5), null, null, null).size)
    }

    @Test fun `the month that you came for is in it`() {
        assertEquals(Triple(month(2025, 9), month(2026, 8), 12), shown(open = month(2026, 3)))
        assertEquals(Triple(month(2025, 2), month(2026, 8), 19), shown(open = month(2025, 2)))
    }

    @Test fun `from and to are both in it`() {
        assertEquals(Triple(month(2024, 11), month(2026, 8), 22), shown(from = month(2024, 11)))
        assertEquals(Triple(month(2025, 1), month(2025, 12), 12), shown(month(2025, 1), month(2025, 12)))
        assertEquals(Triple(month(2024, 1), month(2024, 1), 1), shown(month(2024, 1), month(2024, 1), open = month(2026, 3)))
    }

    @Test fun `the year is there once when it is the same`() {
        assertEquals("Feb – Dec 2026", span(month(2026, 2), month(2026, 12)))
        assertEquals("Nov 2025 – Dec 2026", span(month(2025, 11), month(2026, 12)))
        assertEquals("Dec 2026", span(month(2026, 12), month(2026, 12)))
    }
}
