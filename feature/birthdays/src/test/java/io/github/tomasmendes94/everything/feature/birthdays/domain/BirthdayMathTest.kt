package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BirthdayMathTest {

    private fun date(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)

    @Test fun `next occurrence later this year`() {
        val b = BirthdayDate(month = 12, day = 25)
        assertEquals(date(2026, 12, 25), BirthdayMath.nextOccurrence(b, date(2026, 10, 15)))
    }

    @Test fun `birthday today counts as next occurrence with zero days`() {
        val b = BirthdayDate(month = 10, day = 15)
        assertEquals(date(2026, 10, 15), BirthdayMath.nextOccurrence(b, date(2026, 10, 15)))
        assertEquals(0, BirthdayMath.daysUntil(b, date(2026, 10, 15)))
    }

    @Test fun `passed birthday rolls over to next year`() {
        val b = BirthdayDate(month = 1, day = 3)
        assertEquals(date(2027, 1, 3), BirthdayMath.nextOccurrence(b, date(2026, 10, 15)))
    }

    @Test fun `year rollover on New Year's Eve`() {
        val b = BirthdayDate(month = 1, day = 1)
        assertEquals(1, BirthdayMath.daysUntil(b, date(2026, 12, 31)))
        assertEquals(date(2027, 1, 1), BirthdayMath.nextOccurrence(b, date(2026, 12, 31)))
    }

    @Test fun `yesterday's birthday is a full year away`() {
        val b = BirthdayDate(month = 10, day = 14)
        assertEquals(364, BirthdayMath.daysUntil(b, date(2026, 10, 15)))
    }

    @Test fun `days until counts across a leap day`() {
        val b = BirthdayDate(month = 3, day = 1)
        assertEquals(2, BirthdayMath.daysUntil(b, date(2028, 2, 28))) // 2028 is a leap year
        assertEquals(1, BirthdayMath.daysUntil(b, date(2027, 2, 28)))
    }

    @Test fun `Feb 29 is observed on Feb 28 in non-leap years`() {
        val b = BirthdayDate(month = 2, day = 29, year = 2000)
        assertEquals(date(2027, 2, 28), BirthdayMath.occurrenceIn(b, 2027))
        assertEquals(date(2028, 2, 29), BirthdayMath.occurrenceIn(b, 2028))
        assertEquals(date(2027, 2, 28), BirthdayMath.nextOccurrence(b, date(2026, 10, 15)))
    }

    @Test fun `Feb 29 next occurrence when today is Feb 28 of a non-leap year`() {
        val b = BirthdayDate(month = 2, day = 29)
        assertEquals(0, BirthdayMath.daysUntil(b, date(2027, 2, 28)))
    }

    @Test fun `Feb 29 next occurrence from Mar 1 jumps to next year's Feb 28 or 29`() {
        val b = BirthdayDate(month = 2, day = 29)
        assertEquals(date(2028, 2, 29), BirthdayMath.nextOccurrence(b, date(2027, 3, 1)))
        assertEquals(date(2029, 2, 28), BirthdayMath.nextOccurrence(b, date(2028, 3, 1)))
    }

    @Test fun `age turning on the occurrence`() {
        val b = BirthdayDate(month = 5, day = 12, year = 1990)
        assertEquals(37, BirthdayMath.ageTurning(b, 2027))
    }

    @Test fun `age turning is null without a year or for non-positive ages`() {
        assertNull(BirthdayMath.ageTurning(BirthdayDate(5, 12), 2027))
        assertNull(BirthdayMath.ageTurning(BirthdayDate(5, 12, 2027), 2027))
    }

    @Test fun `current age before and after the birthday`() {
        val b = BirthdayDate(month = 10, day = 20, year = 1990)
        assertEquals(35, BirthdayMath.ageOn(b, date(2026, 10, 19)))
        assertEquals(36, BirthdayMath.ageOn(b, date(2026, 10, 20)))
    }

    @Test fun `current age for Feb 29 birthday on Feb 28 of a non-leap year`() {
        val b = BirthdayDate(month = 2, day = 29, year = 2000)
        assertEquals(26, BirthdayMath.ageOn(b, date(2026, 2, 28)))
        assertEquals(25, BirthdayMath.ageOn(b, date(2026, 2, 27)))
    }

    @Test fun `current age unknown or future year is null`() {
        assertNull(BirthdayMath.ageOn(BirthdayDate(1, 1), date(2026, 1, 1)))
        assertNull(BirthdayMath.ageOn(BirthdayDate(1, 1, 2030), date(2026, 1, 1)))
    }
}
