package io.github.tomasmendes94.everything.feature.audiobooks.player

import org.junit.Assert.assertEquals
import org.junit.Test

class HeardPartsTest {
    @Test
    fun spansStayInOrderAndApart() {
        val spans = listOf(Span(50_000, 60_000), Span(0, 10_000), Span(20_000, 30_000)).fold(emptyList<Span>()) { all, it -> all.with(it) }
        assertEquals(listOf(Span(0, 10_000), Span(20_000, 30_000), Span(50_000, 60_000)), spans)
        assertEquals("Touches both sides", listOf(Span(0, 30_000), Span(50_000, 60_000)), spans.with(Span(10_000, 20_000)))
        assertEquals("Covers all", listOf(Span(0, 70_000)), spans.with(Span(0, 70_000)))
        assertEquals("Inside one", spans, spans.with(Span(52_000, 53_000)))
        assertEquals("Nothing", spans, spans.with(Span(40_000, 40_000)))
    }

    @Test
    fun gapsAreWhatYouSkippedOnTheWay() {
        val heard = listOf(Span(60_000, 100_000), Span(103_000, 200_000), Span(500_000, 600_000))
        assertEquals(listOf(Span(0, 60_000), Span(200_000, 500_000)), heard.gaps())
        assertEquals(Span(600_000, 900_000), heard.gaps(until = 900_000).last())
        assertEquals(emptyList<Span>(), emptyList<Span>().gaps())
    }
}
