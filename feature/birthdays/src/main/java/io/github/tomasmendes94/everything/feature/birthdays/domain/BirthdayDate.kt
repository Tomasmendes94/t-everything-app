package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.time.Month

/** A birthday: day and month are always known, the year only sometimes. */
data class BirthdayDate(val month: Int, val day: Int, val year: Int? = null) {
    init {
        require(month in 1..12) { "month out of range: $month" }
        require(day in 1..maxDayOf(month)) { "day out of range: $day for month $month" }
    }

    companion object {
        /** Longest possible length of [month]; Feb allows 29 because the year may be unknown. */
        fun maxDayOf(month: Int): Int = Month.of(month).maxLength()

        fun orNull(month: Int, day: Int, year: Int?): BirthdayDate? =
            if (month in 1..12 && day in 1..maxDayOf(month)) BirthdayDate(month, day, year) else null
    }
}
