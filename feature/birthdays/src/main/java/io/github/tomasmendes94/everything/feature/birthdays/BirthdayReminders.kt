package io.github.tomasmendes94.everything.feature.birthdays

import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.feature.birthdays.data.BirthdayRepository
import io.github.tomasmendes94.everything.feature.birthdays.data.Contact
import io.github.tomasmendes94.everything.feature.birthdays.domain.PlannerContact
import io.github.tomasmendes94.everything.feature.birthdays.domain.ReminderEvent
import io.github.tomasmendes94.everything.feature.birthdays.domain.ReminderKind
import io.github.tomasmendes94.everything.feature.birthdays.domain.ReminderPlanner
import io.github.tomasmendes94.everything.feature.birthdays.domain.ReminderSettings
import io.github.tomasmendes94.everything.feature.birthdays.domain.ScheduledMessageTime
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val ON_THE_DAY = ReminderChannel("birthday", "Birthday reminders", "On the day of a birthday", Priority.HIGH)
private val IN_ADVANCE = ReminderChannel("advance", "Advance reminders", "Some days before a birthday", Priority.NORMAL)
private val MESSAGE = ReminderChannel(
    "scheduled_message", "Scheduled messages", "When it's time to send a scheduled birthday message", Priority.HIGH,
)

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE, d MMM")

internal fun birthdayReminders(
    snapshot: BirthdayRepository.Snapshot,
    from: LocalDate,
    to: LocalDate,
    today: LocalDate,
): List<Reminder> {
    val contacts = snapshot.contacts.filter { !it.hidden && it.birthday != null }.associateBy { it.documentId }
    val events = ReminderPlanner.events(
        contacts.map { (id, contact) ->
            PlannerContact(
                id = id,
                birthday = contact.birthday!!,
                scheduledMessage = contact.scheduledMessage?.let { ScheduledMessageTime(it.occurrenceYear, it.time) },
                handledYears = contact.statuses.keys,
            )
        },
        ReminderSettings(snapshot.settings.notifyTime, snapshot.settings.advanceDays),
        from,
        to,
    )
    return events.map { it.toReminder(contacts.getValue(it.contactId), today) }
}

private fun ReminderEvent.toReminder(contact: Contact, today: LocalDate): Reminder {
    val age = contact.ageTurning(occurrence.year)
    val (channel, title, text) = when (kind) {
        ReminderKind.BIRTHDAY -> Triple(
            ON_THE_DAY,
            "🎂 ${contact.name}'s birthday is today",
            if (age != null) "Turns $age today" else "Say happy birthday!",
        )
        ReminderKind.ADVANCE -> {
            val days = ChronoUnit.DAYS.between(today, occurrence)
            Triple(
                IN_ADVANCE,
                "${contact.name}'s birthday is ${if (days == 1L) "tomorrow" else "in $days days"}",
                occurrence.format(DAY_FORMAT) + (age?.let { " · turns $it" } ?: ""),
            )
        }
        ReminderKind.MESSAGE -> Triple(
            MESSAGE,
            "Time to wish ${contact.firstName ?: contact.name.substringBefore(' ')} a happy birthday",
            (age?.let { "Turns $it · " } ?: "") + contact.scheduledMessage?.text.orEmpty(),
        )
    }
    return Reminder(
        id = id,
        at = at,
        until = until,
        title = title,
        text = text,
        channel = channel,
        route = Routes.review(contact.lookupKey, occurrence.year),
        action = "Send message",
        pictureUri = contact.photoUri,
    )
}
