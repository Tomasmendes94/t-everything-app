package io.github.tomasmendes94.everything.feature.lisbon

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TipTest {
    private val tuesday = LocalDate.of(2027, 1, 5)

    private fun tip(vararg days: String, time: String? = null, big: Boolean = false, opinion: Opinion? = null, more: Map<String, Any?> = emptyMap()) = Tip.from(
        days.joinToString() + time + big + opinion,
        mapOf("title" to "A", "url" to "https://a.pt", "days" to days.toList(), "time" to time, "big" to big, "opinion" to opinion?.key) + more,
    )!!

    @Test
    fun `a tip needs a title, a web page and a day`() {
        val whole = mapOf("title" to "A", "url" to "https://a.pt", "days" to listOf("2027-01-09", "2027-01-08", "soon"), "time" to "evening")
        val tip = Tip.from("1", whole)!!
        assertEquals(listOf(LocalDate.of(2027, 1, 8), LocalDate.of(2027, 1, 9)), tip.days)
        assertNull(tip.time)
        assertNull(Tip.from("1", whole - "title"))
        assertNull(Tip.from("1", whole + ("url" to "javascript:alert(1)")))
        assertNull(Tip.from("1", whole + ("days" to emptyList<String>())))
    }

    @Test
    fun `this week ends on Sunday, and what is over is gone`() {
        val over = tip("2027-01-04")
        val evening = tip("2027-01-05", time = "21:00")
        val morning = tip("2027-01-05", time = "09:00")
        val sunday = tip("2027-01-04", "2027-01-10")
        val monday = tip("2027-01-11")
        val tips = listOf(over, evening, monday, sunday, morning).sorted(tuesday)
        assertEquals(mapOf(tuesday to listOf(morning, evening), LocalDate.of(2027, 1, 10) to listOf(sunday)), tips.thisWeek)
        assertEquals(listOf(monday), tips.later)
    }

    @Test
    fun `a big show is only in its own week when you marked it`() {
        val big = tip("2027-01-07", big = true)
        assertTrue(listOf(big).sorted(tuesday).thisWeek.isEmpty())
        assertEquals(1, listOf(big.copy(opinion = Opinion.INTERESTED)).sorted(tuesday).thisWeek.size)
        assertEquals(1, listOf(big).sorted(tuesday.minusWeeks(2)).later.size)
    }

    @Test
    fun `saved is what you marked, and what is not for you is nowhere`() {
        val yes = tip("2027-02-01", opinion = Opinion.INTERESTED)
        val tips = listOf(yes, tip("2027-01-06", opinion = Opinion.NO), tip("2027-01-06")).sorted(tuesday)
        assertEquals(listOf(yes), tips.saved)
        assertEquals(1, tips.thisWeek.values.flatten().size)
    }

    @Test
    fun `when and where in one line`() {
        val place = mapOf("place" to "Sala Um", "area" to "Mafra")
        assertEquals("Today · 21:00 · Sala Um · Mafra", tip("2027-01-05", time = "21:00", more = place).whenAndWhere(tuesday))
        assertEquals("Tomorrow · Sala Um", tip("2027-01-06", more = place + ("area" to "Lisboa")).whenAndWhere(tuesday))
        assertTrue(tip("2027-01-05", "2027-01-06", "2027-01-07").whenAndWhere(tuesday).startsWith("Today to "))
        assertTrue(tip("2027-01-05", "2027-01-07").whenAndWhere(tuesday).endsWith("and 1 more day"))
        assertEquals(LocalTime.of(21, 0), tip("2027-01-05", time = "21:00").time)
    }

    @Test
    fun `the ticket sale`() {
        assertEquals("Just announced", tip("2027-03-01", big = true).sale(tuesday))
        assertEquals("On sale now", tip("2027-03-01", more = mapOf("saleDay" to "2027-01-05")).sale(tuesday))
        assertTrue(tip("2027-03-01", more = mapOf("saleDay" to "2027-01-08")).sale(tuesday).startsWith("On sale from "))
    }

    @Test
    fun `a run that is going on has not failed`() {
        assertFalse(LastRun.from(mapOf("running" to true, "failures" to 1L)).failed)
        assertTrue(LastRun.from(mapOf("running" to false, "failures" to 1L)).failed)
        assertFalse(LastRun.from(null).failed)
        assertEquals(5L, LastRun.from(mapOf("succeededAt" to 5L, "failures" to 0L)).succeeded?.toEpochMilli())
    }
}
