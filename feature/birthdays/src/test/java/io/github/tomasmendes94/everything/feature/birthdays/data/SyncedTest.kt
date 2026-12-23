package io.github.tomasmendes94.everything.feature.birthdays.data

import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncedTest {
    @Test fun `a contact document is read back as it was written`() {
        val message = ScheduledMessage(2027, 20 * 60 + 30, "Parabéns!")
        val data = ContactData.from(
            mapOf(
                "name" to "Ana",
                "birthday" to ContactData.fields(BirthdayDate(5, 12, 1990)).mapValues { (it.value as Int).toLong() },
                "hidden" to true,
                "phoneNumber" to "351912345678",
                "template" to "Hi {name}",
                "scheduledMessage" to ContactData.fields(message).mapValues { (_, v) -> if (v is Int) v.toLong() else v },
                "wishes" to mapOf("2026" to "SENT", "2025" to "SKIPPED"),
            ),
        )
        assertEquals(
            ContactData(
                "Ana", BirthdayDate(5, 12, 1990), true, "351912345678", "Hi {name}", message,
                mapOf(2026 to WishStatus.SENT, 2025 to WishStatus.SKIPPED),
            ),
            data,
        )
    }

    @Test fun `a birthday without a year has no year field`() =
        assertEquals(mapOf("month" to 5, "day" to 12), ContactData.fields(BirthdayDate(5, 12)))

    @Test fun `missing or odd fields fall back instead of crashing`() {
        assertEquals(ContactData(), ContactData.from(emptyMap()))
        val odd = ContactData.from(mapOf("birthday" to mapOf("month" to 13L, "day" to 1L), "scheduledMessage" to mapOf("year" to 2027L, "minute" to 9999L), "wishes" to mapOf("x" to "SENT", "2026" to "?")))
        assertNull(odd.birthday)
        assertNull(odd.scheduledMessage)
        assertEquals(emptyMap<Int, WishStatus>(), odd.statuses)
        assertEquals(BirthdaySettings(), BirthdaySettings.from(mapOf("notifyMinute" to -5L)))
        assertEquals(3, BirthdaySettings.from(mapOf("advanceDays" to 3L)).advanceDays)
    }
}
