package io.github.tomasmendes94.everything.feature.birthdays.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SyncKeysTest {
    private fun contact(lookupKey: String, name: String, vararg googleIds: String, numbers: List<String> = emptyList()) =
        ContactIdentity(lookupKey, name, SyncKeys.of(googleIds.toList(), name, numbers))

    @Test fun `a Google contact is the same on both devices, whatever Android calls it`() {
        val document = mapOf("g-1a" to "Ana")
        assertEquals("g-1a", SyncKeys.match(listOf(contact("100i1a", "Ana", "1a")), document)["100i1a"])
        assertEquals("g-1a", SyncKeys.match(listOf(contact("100i1a.200r7-2B", "Ana", "1a")), document)["100i1a.200r7-2B"])
    }

    @Test fun `two contacts with the same name keep their own data`() {
        val contacts = listOf(contact("a", "João Silva", "1"), contact("b", "João Silva", "2"))
        assertEquals(mapOf("b" to "g-2"), SyncKeys.match(contacts, mapOf("g-2" to "João Silva")))
    }

    @Test fun `without Google, the phone number tells two people with the same name apart`() {
        val one = SyncKeys.of(emptyList(), "Rui", listOf("912 345 678")).single()
        assertNotEquals(one, SyncKeys.of(emptyList(), "Rui", listOf("913 000 000")).single())
        assertEquals(one, SyncKeys.of(emptyList(), "rui ", listOf("+351 912345678")).single())
    }

    @Test fun `data set before Google knew the contact is still found afterwards`() {
        val before = contact("a", "Rui", numbers = listOf("912345678"))
        val after = contact("b", "Rui", "5", numbers = listOf("912345678"))
        assertEquals(before.syncKeys.single(), SyncKeys.match(listOf(after), mapOf(before.syncKeys.single() to "Rui"))["b"])
    }

    @Test fun `contacts linked on one device only find the data under either ID`() {
        assertEquals("g-2", SyncKeys.match(listOf(contact("ab", "Ana", "1", "2")), mapOf("g-2" to "Ana"))["ab"])
    }

    @Test fun `data of a merged contact goes to the one contact with that name`() {
        assertEquals(mapOf("c" to "g-1"), SyncKeys.match(listOf(contact("c", "Joao Silva", "3")), mapOf("g-1" to "João Silva")))
    }

    @Test fun `a name that fits several contacts or documents is not guessed`() {
        val two = listOf(contact("a", "Ana", "1"), contact("b", "Ana", "2"))
        assertEquals(emptyMap<String, String>(), SyncKeys.match(two, mapOf("g-9" to "Ana")))
        assertEquals(emptyMap<String, String>(), SyncKeys.match(two.take(1), mapOf("g-8" to "Ana", "g-9" to "Ana")))
    }

    @Test fun `a contact with its own data does not take over someone else's`() {
        assertEquals(mapOf("a" to "g-1"), SyncKeys.match(listOf(contact("a", "Ana", "1")), mapOf("g-1" to "Ana", "g-9" to "Ana")))
    }
}
