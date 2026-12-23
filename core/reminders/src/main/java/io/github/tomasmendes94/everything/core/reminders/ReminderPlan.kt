package io.github.tomasmendes94.everything.core.reminders

import io.github.tomasmendes94.everything.core.module.Reminder
import java.time.LocalDateTime

/** Reminders whose time has come (or passed while the device was off) and that were not shown yet. */
internal fun dueNow(reminders: List<Reminder>, now: LocalDateTime, shown: Set<String>): List<Reminder> =
    reminders.filter { !it.at.isAfter(now) && now.isBefore(it.until) && it.id !in shown }

/** When the single alarm has to go off. */
internal fun nextAlarm(reminders: List<Reminder>, now: LocalDateTime): LocalDateTime? =
    reminders.filter { it.at.isAfter(now) }.minOfOrNull { it.at }
