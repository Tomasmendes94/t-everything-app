package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.Weight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeightsTest {
    private val monday = LocalDate.of(2027, 1, 4)
    private val thursday = monday.plusDays(3)

    private fun days(vararg weighed: LocalDate, settings: DietSettings = DietSettings()) =
        weightReminders(settings, weighed.map { Weight(it, 80.0) }, monday, monday.plusDays(6), "x").map { it.at.toLocalDate() }

    @Test fun `Monday and Thursday by default`() {
        assertEquals(listOf(monday, thursday), days())
        assertEquals(emptyList<LocalDate>(), days(settings = DietSettings(weightDays = emptySet())))
    }

    @Test fun `skipped when you weighed yourself in the last two days`() {
        assertEquals(listOf(thursday), days(monday.minusDays(2)))
        assertEquals(listOf(monday, thursday), days(monday.minusDays(3)))
        assertEquals(listOf(monday), days(monday.plusDays(1)))
        assertEquals(listOf(monday), days(thursday))
    }

    @Test fun `it can come late, but only on the same day`() {
        val reminder = weightReminders(DietSettings(weightMinuteOfDay = 450), emptyList(), monday, monday, "x").single()
        assertEquals(monday.atTime(7, 30), reminder.at)
        assertEquals(monday.plusDays(1).atStartOfDay(), reminder.until)
    }

    @Test fun `a typed weight`() {
        assertEquals(80.4, parseKg("80,4")!!, 0.0)
        assertEquals(80.4, parseKg(" 80.42 KG ")!!, 0.0)
        assertEquals(80.0, parseKg("80")!!, 0.0)
        listOf("", "abc", "8", "804", "NaN", "8 0").forEach { assertNull(it, parseKg(it)) }
    }
}
