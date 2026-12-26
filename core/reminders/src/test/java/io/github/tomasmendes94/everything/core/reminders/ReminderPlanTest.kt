package io.github.tomasmendes94.everything.core.reminders

import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ReminderPlanTest {
    private val nine = LocalDateTime.of(2027, 1, 4, 9, 0)
    private val midnight = nine.toLocalDate().plusDays(1).atStartOfDay()

    private fun reminder(id: String, at: LocalDateTime, until: LocalDateTime) =
        Reminder(id, at, until, "Title", "Text", ReminderChannel("c", "C", "", Priority.HIGH), route = "x")

    private val today = reminder("today", nine, midnight)
    private val later = reminder("later", nine.plusDays(3), midnight.plusDays(3))

    private fun due(now: LocalDateTime, shown: Set<String> = emptySet()) = dueNow(listOf(today, later), now, shown).map { it.id }

    @Test fun `a reminder is due from its minute on`() {
        assertEquals(emptyList<String>(), due(nine.minusMinutes(1)))
        assertEquals(listOf("today"), due(nine))
    }

    @Test fun `a missed reminder is shown late, until it no longer makes sense`() {
        assertEquals(listOf("today"), due(midnight.minusMinutes(1)))
        assertEquals(emptyList<String>(), due(midnight))
    }

    @Test fun `a reminder is shown once`() = assertEquals(emptyList<String>(), due(nine, shown = setOf("today")))

    @Test fun `the alarm is for the next reminder`() {
        assertEquals(nine, nextAlarm(listOf(later, today), nine.minusHours(1)))
        assertEquals(later.at, nextAlarm(listOf(later, today), nine))
        assertNull(nextAlarm(listOf(later, today), later.at))
    }
}
