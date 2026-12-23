package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.time.LocalDate
import java.time.Year
import java.time.temporal.ChronoUnit

object BirthdayMath {

    /** The date the birthday is celebrated in [year]. Feb 29 moves to Feb 28 in non-leap years. */
    fun occurrenceIn(birthday: BirthdayDate, year: Int): LocalDate =
        if (birthday.month == 2 && birthday.day == 29 && !Year.isLeap(year.toLong())) {
            LocalDate.of(year, 2, 28)
        } else {
            LocalDate.of(year, birthday.month, birthday.day)
        }

    /** The next celebration on or after [today]; a birthday today counts as the next one. */
    fun nextOccurrence(birthday: BirthdayDate, today: LocalDate): LocalDate {
        val thisYear = occurrenceIn(birthday, today.year)
        return if (thisYear.isBefore(today)) occurrenceIn(birthday, today.year + 1) else thisYear
    }

    fun daysUntil(birthday: BirthdayDate, today: LocalDate): Int =
        ChronoUnit.DAYS.between(today, nextOccurrence(birthday, today)).toInt()

    /** The age reached on the birthday celebrated in [occurrenceYear]; null when the year is unknown. */
    fun ageTurning(birthday: BirthdayDate, occurrenceYear: Int): Int? =
        birthday.year?.let { occurrenceYear - it }?.takeIf { it > 0 }

    /** Completed years as of [today]; null when the year is unknown or in the future. */
    fun ageOn(birthday: BirthdayDate, today: LocalDate): Int? {
        val birthYear = birthday.year ?: return null
        val hadBirthdayThisYear = !occurrenceIn(birthday, today.year).isAfter(today)
        val age = today.year - birthYear - if (hadBirthdayThisYear) 0 else 1
        return age.takeIf { it >= 0 }
    }
}
