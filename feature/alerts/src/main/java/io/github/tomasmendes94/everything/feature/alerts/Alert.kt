package io.github.tomasmendes94.everything.feature.alerts

import io.github.tomasmendes94.everything.core.data.Fields
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

// What is synced, and how it is written in Firestore:
//   modules/alerts/alerts/<id>      an alert. backend/agent writes it; T only adds "seen".
//   modules/alerts/devices/<id>     a device that shows alerts, with its address for push messages

data class Alert(
    val id: String,
    val title: String,
    val text: String,
    val priority: Priority,
    val link: String?,
    /** Which agent or job sent it. */
    val source: String?,
    val sent: Instant,
    /** You opened the list with it, on any device. */
    val seen: Boolean,
) {
    companion object {
        /** From the database, or from a push message, where everything is text. Null when it is not complete. */
        fun from(id: String, fields: Fields): Alert? {
            val at = fields["at"]
            return Alert(
                id = id,
                title = fields["title"] as? String ?: return null,
                text = fields["text"] as? String ?: "",
                // A newer server may know more of them than this version of T.
                priority = Priority.entries.firstOrNull { it.name.equals(fields["priority"] as? String, ignoreCase = true) } ?: Priority.NORMAL,
                link = (fields["link"] as? String)?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
                source = fields["source"] as? String,
                sent = Instant.ofEpochMilli((at as? Number)?.toLong() ?: (at as? String)?.toLongOrNull() ?: return null),
                seen = fields["seen"] == true,
            )
        }
    }
}

/** The same fields as backend/agent writes, so that it does not matter which of the two comes first. */
internal fun Alert.fields(): Fields = mapOf(
    "title" to title,
    "text" to text,
    "priority" to priority.name.lowercase(),
    "link" to link,
    "source" to source,
    "at" to sent.toEpochMilli(),
    "date" to sent.atOffset(ZoneOffset.UTC).toLocalDate().toString(),
).filterValues { it != null }

private val CHANNELS = mapOf(
    Priority.LOW to ReminderChannel("alert_low", "Alerts: low", "Silent, only in the list", Priority.LOW),
    Priority.NORMAL to ReminderChannel("alert_normal", "Alerts: normal", "With a sound", Priority.NORMAL),
    Priority.HIGH to ReminderChannel("alert_high", "Alerts: high", "Pops up on screen", Priority.HIGH),
    Priority.ALARM to ReminderChannel("alert_alarm", "Alerts: alarm", "Rings like an alarm clock, also on silent", Priority.ALARM),
)

/** Alerts go through the same engine as reminders: shown once, found later if the push message did not come, gone when seen. */
internal fun alertReminders(alerts: Collection<Alert>, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<Reminder> =
    alerts.filterNot { it.seen }.map { alert ->
        // The clock of the server can be a little ahead of this one.
        val at = minOf(alert.sent.atZone(zone).toLocalDateTime(), now)
        // One that comes long after it was sent, such as when the phone was off, does not have to wake you any more.
        val late = at.isBefore(now.minusHours(RINGS_WITHIN_HOURS))
        val priority = if (alert.priority == Priority.ALARM && late) Priority.HIGH else alert.priority
        Reminder(
            id = alert.id,
            at = at,
            until = at.plusDays(SHOWN_WITHIN_DAYS),
            title = alert.title,
            text = alert.text.ifEmpty { alert.source.orEmpty() },
            channel = CHANNELS.getValue(priority),
            route = Routes.HOME,
        )
    }

private const val RINGS_WITHIN_HOURS = 1L
private const val SHOWN_WITHIN_DAYS = 3L
