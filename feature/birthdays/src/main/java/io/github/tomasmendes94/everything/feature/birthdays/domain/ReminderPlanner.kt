package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class ReminderKind { ADVANCE, BIRTHDAY, MESSAGE }

/** One notification to show at [at], about the birthday celebrated on [occurrence]. */
data class ReminderEvent(
    val contactId: String,
    val kind: ReminderKind,
    val occurrence: LocalDate,
    val at: LocalDateTime,
) {
    /**
     * Stable identity used to remember that this exact reminder was already shown. A scheduled message
     * includes its time, so one that you move to later the same day is announced again.
     */
    val id: String get() = "$contactId|$kind|$occurrence" + if (kind == ReminderKind.MESSAGE) "|${at.toLocalTime()}" else ""

    /** Shown late, a reminder still makes sense until the birthday is over; an advance one until it starts. */
    val until: LocalDateTime
        get() = when (kind) {
            ReminderKind.ADVANCE -> occurrence.atStartOfDay()
            ReminderKind.BIRTHDAY, ReminderKind.MESSAGE -> occurrence.plusDays(1).atStartOfDay()
        }
}

data class ScheduledMessageTime(val occurrenceYear: Int, val time: LocalTime)

data class PlannerContact(
    val id: String,
    val birthday: BirthdayDate,
    val scheduledMessage: ScheduledMessageTime? = null,
    /** Years already marked "Message sent" or "Skipped": no more reminders for those. */
    val handledYears: Set<Int> = emptySet(),
)

data class ReminderSettings(val notifyTime: LocalTime, val advanceDays: Int)

/** Which reminders there are. When they are shown is up to core/reminders. */
object ReminderPlanner {

    /** Every reminder from [from] to [to], both included. */
    fun events(contacts: List<PlannerContact>, settings: ReminderSettings, from: LocalDate, to: LocalDate): List<ReminderEvent> =
        contacts.flatMap { c ->
            // A reminder on 28 December can be about a birthday in January.
            (from.year..to.year + 1).filter { it !in c.handledYears }.flatMap { year -> eventsIn(year, c, settings) }
        }.filter { it.at.toLocalDate() in from..to }

    private fun eventsIn(year: Int, c: PlannerContact, settings: ReminderSettings): List<ReminderEvent> = buildList {
        val occurrence = BirthdayMath.occurrenceIn(c.birthday, year)
        if (settings.advanceDays > 0) {
            val day = occurrence.minusDays(settings.advanceDays.toLong())
            add(ReminderEvent(c.id, ReminderKind.ADVANCE, occurrence, day.atTime(settings.notifyTime)))
        }
        val message = c.scheduledMessage?.takeIf { it.occurrenceYear == year }
        if (message != null) {
            // A scheduled message replaces the regular day-of notification.
            add(ReminderEvent(c.id, ReminderKind.MESSAGE, occurrence, occurrence.atTime(message.time)))
        } else {
            add(ReminderEvent(c.id, ReminderKind.BIRTHDAY, occurrence, occurrence.atTime(settings.notifyTime)))
        }
    }
}
