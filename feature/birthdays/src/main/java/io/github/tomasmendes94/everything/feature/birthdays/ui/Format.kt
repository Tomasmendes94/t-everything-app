package io.github.tomasmendes94.everything.feature.birthdays.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
import java.time.format.DateTimeFormatter

object Format {
    private val dayMonthName = DateTimeFormatter.ofPattern("d MMMM")
    private val dayMonthShort = DateTimeFormatter.ofPattern("d MMM")
    private val weekdayDayMonthName = DateTimeFormatter.ofPattern("EEEE, d MMMM")
    private val weekdayDayMonth = DateTimeFormatter.ofPattern("EEE, d MMM")
    private val time24 = DateTimeFormatter.ofPattern("HH:mm")
    private val time12 = DateTimeFormatter.ofPattern("h:mm a")

    /** "12 May 1990" or "12 May" (MonthDay so that Feb 29 always formats). */
    fun birthday(b: BirthdayDate): String {
        val dm = MonthDay.of(b.month, b.day).format(dayMonthName)
        return if (b.year != null) "$dm ${b.year}" else dm
    }

    fun shortDate(date: LocalDate): String = date.format(weekdayDayMonth)

    /** "2 Jan", for a column of dates. */
    fun dayMonth(date: LocalDate): String = date.format(dayMonthShort)

    /** "Saturday, 2 January" */
    fun longDate(date: LocalDate): String = date.format(weekdayDayMonthName)

    fun relativeDays(days: Int): String = when (days) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> "In $days days"
    }

    /** Respects the phone's 12/24-hour setting. */
    fun time(context: Context, minuteOfDay: Int): String {
        val t = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        return t.format(if (DateFormat.is24HourFormat(context)) time24 else time12)
    }
}
