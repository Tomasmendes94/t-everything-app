package io.github.tomasmendes94.everything.feature.passwords.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What this device remembers for the reminder, which also has to come while the vault is locked. In epoch milliseconds; 0 = never. */
internal data class BackupTimes(val firstLogin: Long = 0, val lastBackup: Long = 0) {
    /** The day from which a backup is due. Null when there is nothing to back up. */
    fun due(zone: ZoneId): LocalDate? = when {
        firstLogin == 0L -> null
        lastBackup == 0L -> firstLogin.day(zone).plusDays(7)
        else -> lastBackup.day(zone).plusDays(90)
    }

    /** The days to say so from [from] to [to]: when it is due, and every 30 days after that until there is one. */
    fun reminders(from: LocalDate, to: LocalDate, zone: ZoneId): List<LocalDate> =
        due(zone)?.let { due -> generateSequence(due) { it.plusDays(30) }.dropWhile { it < from }.takeWhile { it <= to }.toList() }.orEmpty()
}

internal fun Long.day(zone: ZoneId): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
