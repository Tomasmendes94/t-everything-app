package io.github.tomasmendes94.everything.feature.lisbon

import java.time.Instant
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
    fun `a special event has its own tab until it is over, also after midnight`() {
        val special = Special.from("party", mapOf("title" to "Festa", "until" to Instant.parse("2027-01-06T06:00:00Z").toEpochMilli()))!!
        val more = mapOf("special" to "party")
        val ball = tip("2027-01-05", time = "22:00", big = true, more = more)
        val late = tip("2027-01-06", time = "00:30", opinion = Opinion.INTERESTED, more = more)
        val fair = tip("2027-01-05")
        val all = listOf(late, fair, ball, tip("2027-01-05", opinion = Opinion.NO, more = more))
        val evening = all.sorted(tuesday, listOf(special))
        assertEquals(mapOf(special to listOf(ball, late)), evening.specials)
        assertEquals(mapOf(tuesday to listOf(fair)), evening.thisWeek)
        assertEquals(listOf(late), evening.saved)
        assertEquals(listOf(late, fair), evening.next())
        val afterMidnight = all.sorted(tuesday.plusDays(1), listOf(special))
        assertEquals(listOf(ball, late), afterMidnight.specials[special])
        assertEquals(tuesday, ball.day(tuesday.plusDays(1)))
        // Over: the tab is gone, and its tips do not turn up among the others.
        val over = all.sorted(tuesday.plusDays(1))
        assertTrue(over.specials.isEmpty() && over.thisWeek.isEmpty() && over.later.isEmpty() && over.saved.isEmpty())
        assertNull(Special.from("party", mapOf("title" to "Festa")))
    }

    @Test
    fun `when and where`() {
        val place = mapOf("place" to "Sala Um", "area" to "Mafra")
        assertEquals("Hoje · 21:00", tip("2027-01-05", time = "21:00").whenText(tuesday))
        assertEquals("Amanhã", tip("2027-01-06").whenText(tuesday))
        assertTrue(tip("2027-01-05", "2027-01-06", "2027-01-07").whenText(tuesday).startsWith("Hoje até "))
        assertEquals("Hoje e mais 1 dia", tip("2027-01-05", "2027-01-07").whenText(tuesday))
        assertEquals("Sala Um · Mafra", tip("2027-01-05", more = place).whereText())
        assertEquals("Sala Um", tip("2027-01-05", more = place + ("area" to "Lisboa")).whereText())
        assertNull(tip("2027-01-05", more = mapOf("area" to "Lisboa")).whereText())
    }

    @Test
    fun `the price in Portuguese`() {
        fun price(price: String?) = tip("2027-01-05", more = mapOf("price" to price)).priceText()
        assertEquals("Grátis", price("free"))
        assertEquals("Desde 7,00\u00a0€", price("from €7"))
        assertEquals("5,50\u00a0€", price("€5.5"))
        assertEquals("12,00\u00a0€ a 20,00\u00a0€", price("€12 to €20"))
        assertEquals("45€ sócios", price("45€ sócios"))
        assertEquals("5,00\u00a0€, preço normal", price("5, preço normal"))
        assertNull(price(null))
    }

    @Test
    fun `the kind and the picture`() {
        val tip = tip("2027-01-05", more = mapOf("kind" to "music", "image" to "https://a.pt/1.jpg"))
        assertEquals(Kind.MUSIC to "https://a.pt/1.jpg", tip.kind to tip.image)
        val other = tip("2027-01-05", more = mapOf("kind" to "new sort", "image" to "http://a.pt/1.jpg"))
        assertEquals(Kind.OTHER to null, other.kind to other.image)
    }

    @Test
    fun `the place on the map`() {
        val point = mapOf("lat" to 38.71, "lng" to -9.14)
        assertEquals(Spot(38.71, -9.14, isNear = false), tip("2027-01-05", more = point + ("near" to false)).spot)
        assertEquals(true, tip("2027-01-05", more = point + ("near" to true)).spot?.isNear)
        assertNull(tip("2027-01-05", more = point - "lng").spot)
    }

    @Test
    fun `the ticket sale`() {
        assertEquals("Acabado de anunciar", tip("2027-03-01", big = true).sale(tuesday))
        assertEquals("Bilhetes já à venda", tip("2027-03-01", more = mapOf("saleDay" to "2027-01-05")).sale(tuesday))
        assertTrue(tip("2027-03-01", more = mapOf("saleDay" to "2027-01-08")).sale(tuesday).startsWith("Bilhetes à venda a partir de "))
    }

    @Test
    fun `a run that is going on has not failed`() {
        assertFalse(LastRun.from(mapOf("running" to true, "failures" to 1L)).failed)
        assertTrue(LastRun.from(mapOf("running" to false, "failures" to 1L)).failed)
        assertFalse(LastRun.from(null).failed)
        assertEquals(5L, LastRun.from(mapOf("succeededAt" to 5L, "failures" to 0L)).succeeded?.toEpochMilli())
    }
}
