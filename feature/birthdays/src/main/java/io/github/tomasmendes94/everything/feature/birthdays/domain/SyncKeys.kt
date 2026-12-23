package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.security.MessageDigest

/** What identifies a contact on every device, as opposed to Android's own IDs. */
data class ContactIdentity(val lookupKey: String, val name: String, val syncKeys: List<String>)

/**
 * Finds the cloud document that belongs to a contact.
 *
 * Android's lookup key can't be the document's ID: it contains row numbers of this device, and it
 * changes with the other accounts (WhatsApp...) linked to the contact. What both devices do agree on
 * is the ID Google gave the contact.
 */
object SyncKeys {
    fun of(googleIds: List<String>, name: String, numbers: List<String>): List<String> =
        googleIds.distinct().sorted().map { "g-" + it.replace('/', '_') } + named(name, numbers)

    /** For a contact that is not in Google, or not yet. The number tells apart two people with the same name. */
    private fun named(name: String, numbers: List<String>): String {
        val number = numbers.map { it.filter(Char::isDigit).takeLast(9) }.filter { it.isNotEmpty() }.minOrNull().orEmpty()
        val hash = MessageDigest.getInstance("SHA-256").digest("${Names.fold(name)}|$number".toByteArray())
        return "n-" + hash.take(10).joinToString("") { "%02x".format(it) }
    }

    /**
     * Document ID per lookup key, given the [names] stored in the documents. A document that no contact
     * claims goes to the contact with its name, if there is exactly one: that is what is left after
     * two contacts were merged, or when a contact is not in the same account on both devices.
     */
    fun match(contacts: List<ContactIdentity>, names: Map<String, String?>): Map<String, String> {
        val claimed = contacts.mapNotNull { c -> c.syncKeys.firstOrNull { it in names }?.let { c.lookupKey to it } }.toMap()
        val claimedDocuments = contacts.flatMapTo(HashSet()) { it.syncKeys }
        val unclaimed = names.entries
            .filter { (id, name) -> id !in claimedDocuments && !name.isNullOrBlank() }
            .groupBy({ Names.fold(it.value!!) }, { it.key })
        val byName = if (unclaimed.isEmpty()) emptyMap() else contacts.groupBy { Names.fold(it.name) }
        val inherited = unclaimed.mapNotNull { (name, documents) ->
            val document = documents.singleOrNull()
            val contact = byName[name]?.singleOrNull()
            if (document != null && contact != null && contact.lookupKey !in claimed) contact.lookupKey to document else null
        }
        return claimed + inherited
    }
}
