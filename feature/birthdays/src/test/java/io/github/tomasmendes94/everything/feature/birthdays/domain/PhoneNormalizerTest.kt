package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNormalizerTest {

    private fun pt(raw: String) = PhoneNormalizer.normalize(raw, "+351")

    @Test fun `national Portuguese mobile gets the default country code`() {
        assertEquals("351912345678", pt("912 345 678"))
        assertEquals("351912345678", pt("912-345-678"))
    }

    @Test fun `numbers with plus keep their own country code`() {
        assertEquals("351912345678", pt("+351 912 345 678"))
        assertEquals("34612345678", pt("+34 612 34 56 78"))
        assertEquals("15551234567", pt("+1 (555) 123-4567"))
    }

    @Test fun `double-zero international prefix`() {
        assertEquals("351912345678", pt("00351 912345678"))
        assertEquals("447911123456", pt("0044 7911 123456"))
    }

    @Test fun `country code already present without plus`() {
        assertEquals("351912345678", pt("351912345678"))
    }

    @Test fun `trunk zero is dropped for national numbers in other countries`() {
        assertEquals("447911123456", PhoneNormalizer.normalize("07911 123456", "+44"))
        assertEquals("442071234567", PhoneNormalizer.normalize("+44 (0)20 7123 4567", "+44"))
    }

    @Test fun `country code may be given without plus`() {
        assertEquals("351912345678", PhoneNormalizer.normalize("912345678", "351"))
    }

    @Test fun `extensions and dialer pauses are ignored`() {
        assertEquals("351212345678", pt("212 345 678 ext. 12"))
        assertEquals("351212345678", pt("212345678,,12"))
    }

    @Test fun `invalid numbers return null`() {
        assertNull(pt(""))
        assertNull(pt("abc"))
        assertNull(pt("+12"))
        assertNull(pt("+1234567890123456"))
        assertNull(PhoneNormalizer.normalize("912345678", ""))
    }

    @Test fun `display adds plus`() {
        assertEquals("+351912345678", PhoneNormalizer.display("351912345678"))
    }
}
