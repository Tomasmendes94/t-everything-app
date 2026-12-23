package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ReminderPlannerTest {

    private val nine = LocalTime.of(9, 0)
    private val noAdvance = ReminderSettings(nine, advanceDays = 0)

    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(y, m, d, h, min)

    private fun yearFrom(day: LocalDate, contact: PlannerContact, settings: ReminderSettings = noAdvance) =
        ReminderPlanner.events(listOf(contact), settings, day, day.plusYears(1))

    @Test fun `one reminder per birthday, at notification time`() {
        val event = yearFrom(LocalDate.of(2026, 10, 15), PlannerContact("a", BirthdayDate(11, 2))).single()
        assertEquals(at(2026, 11, 2, 9), event.at)
        assertEquals(at(2026, 11, 3), event.until)
    }

    @Test fun `both ends of the period count`() {
        val c = listOf(PlannerContact("a", BirthdayDate(11, 2)))
        val day = LocalDate.of(2026, 11, 2)
        assertEquals(1, ReminderPlanner.events(c, noAdvance, day, day).size)
        assertTrue(ReminderPlanner.events(c, noAdvance, day.plusDays(1), day.plusDays(2)).isEmpty())
    }

    @Test fun `advance reminder crosses the year boundary`() {
        val day = LocalDate.of(2026, 12, 20)
        val event = ReminderPlanner.events(listOf(PlannerContact("a", BirthdayDate(1, 2))), ReminderSettings(nine, 7), day, day.plusDays(10)).single()
        assertEquals(ReminderKind.ADVANCE, event.kind)
        assertEquals(at(2026, 12, 26, 9), event.at)
        assertEquals(LocalDate.of(2027, 1, 2), event.occurrence)
        assertEquals(at(2027, 1, 2), event.until)
    }

    @Test fun `scheduled message replaces the day-of notification for that year only`() {
        val c = PlannerContact("a", BirthdayDate(11, 2), ScheduledMessageTime(2026, LocalTime.of(20, 30)))
        val events = ReminderPlanner.events(listOf(c), noAdvance, LocalDate.of(2026, 10, 15), LocalDate.of(2027, 12, 31))
        assertEquals(listOf(ReminderKind.MESSAGE, ReminderKind.BIRTHDAY), events.map { it.kind })
        assertEquals(at(2026, 11, 2, 20, 30), events.first().at)
    }

    @Test fun `a scheduled message moved to another time is a new reminder`() {
        val message = ReminderEvent("a", ReminderKind.MESSAGE, LocalDate.of(2026, 11, 2), at(2026, 11, 2, 10))
        assertNotEquals(message.id, message.copy(at = at(2026, 11, 2, 20)).id)
    }

    @Test fun `handled years produce no events`() {
        val c = PlannerContact("a", BirthdayDate(11, 2), handledYears = setOf(2026))
        assertTrue(yearFrom(LocalDate.of(2026, 10, 15), c).none { it.occurrence.year == 2026 })
    }

    @Test fun `Feb 29 birthday notifies on Feb 28 in a non-leap year`() {
        assertEquals(at(2027, 2, 28, 9), yearFrom(LocalDate.of(2026, 10, 15), PlannerContact("a", BirthdayDate(2, 29))).single().at)
    }
}
