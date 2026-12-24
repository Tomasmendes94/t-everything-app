package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BirthdayParserTest {
    @Test
    fun `writes dates the way Google does, and reads them back`() {
        val dates = mapOf(BirthdayDate(5, 4, 1990) to "1990-05-04", BirthdayDate(12, 31) to "--12-31")
        for ((date, text) in dates) {
            assertEquals(text, BirthdayParser.format(date))
            assertEquals(date, BirthdayParser.parse(text))
        }
    }


    @Test fun `no-year format`() {
        assertEquals(BirthdayDate(4, 15), BirthdayParser.parse("--04-15"))
        assertEquals(BirthdayDate(4, 15), BirthdayParser.parse("--0415"))
    }

    @Test fun `full ISO date`() {
        assertEquals(BirthdayDate(4, 15, 1990), BirthdayParser.parse("1990-04-15"))
    }

    @Test fun `ISO date with time part`() {
        assertEquals(BirthdayDate(4, 15, 1990), BirthdayParser.parse("1990-04-15T00:00:00.000Z"))
    }

    @Test fun `compact and day-first formats`() {
        assertEquals(BirthdayDate(4, 15, 1990), BirthdayParser.parse("19900415"))
        assertEquals(BirthdayDate(4, 15, 1990), BirthdayParser.parse("15/04/1990"))
        assertEquals(BirthdayDate(4, 15, 1990), BirthdayParser.parse("15.04.1990"))
    }

    @Test fun `placeholder years are treated as unknown`() {
        assertEquals(BirthdayDate(4, 15), BirthdayParser.parse("1604-04-15"))
        assertEquals(BirthdayDate(4, 15), BirthdayParser.parse("1900-04-15"))
    }

    @Test fun `Feb 29 without a year is valid`() {
        assertEquals(BirthdayDate(2, 29), BirthdayParser.parse("--02-29"))
    }

    @Test fun `garbage and impossible dates return null`() {
        assertNull(BirthdayParser.parse(null))
        assertNull(BirthdayParser.parse(""))
        assertNull(BirthdayParser.parse("next tuesday"))
        assertNull(BirthdayParser.parse("--13-01"))
        assertNull(BirthdayParser.parse("1990-04-31"))
    }
}
