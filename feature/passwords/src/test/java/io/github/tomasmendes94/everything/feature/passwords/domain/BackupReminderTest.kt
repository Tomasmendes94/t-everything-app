package io.github.tomasmendes94.everything.feature.passwords.domain

import java.time.LocalDate
import java.time.ZoneOffset.UTC
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupReminderTest {
    private val day = LocalDate.of(2027, 1, 1)
    private fun millis(date: LocalDate) = date.atTime(15, 0).toInstant(UTC).toEpochMilli()

    @Test
    fun `without logins nothing is due`() {
        assertNull(BackupTimes().due(UTC))
        assertNull(BackupTimes(firstLogin = 0, lastBackup = millis(day)).due(UTC))
        assertEquals(emptyList<LocalDate>(), BackupTimes().reminders(day, day.plusYears(1), UTC))
    }

    @Test
    fun `the first one is due a week after the first login, the next 90 days after the last`() {
        assertEquals(day.plusDays(7), BackupTimes(millis(day)).due(UTC))
        assertEquals(day.plusDays(110), BackupTimes(millis(day), millis(day.plusDays(20))).due(UTC))
    }

    @Test
    fun `it comes back every 30 days until there is one`() {
        val times = BackupTimes(millis(day))
        assertEquals(listOf(day.plusDays(7), day.plusDays(37)), times.reminders(day, day.plusDays(66), UTC))
        assertEquals(listOf(day.plusDays(37)), times.reminders(day.plusDays(8), day.plusDays(66), UTC))
    }
}
