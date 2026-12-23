package io.github.tomasmendes94.everything.feature.birthdays.data

import io.github.tomasmendes94.everything.core.data.ModuleStore
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.ContactIdentity
import io.github.tomasmendes94.everything.feature.birthdays.domain.SyncKeys
import io.github.tomasmendes94.everything.feature.birthdays.domain.TemplateEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** This device's contacts, together with what you set for them in T on any device. */
class BirthdayRepository(
    private val reader: ContactsReader,
    private val store: ModuleStore,
    scope: CoroutineScope,
) {
    /** One consistent moment of everything. */
    data class Snapshot(val contacts: List<Contact>, val settings: BirthdaySettings)

    private val readMutex = Mutex()

    /** Null until they were read. */
    private val phoneContacts = MutableStateFlow<List<PhoneContact>?>(null)

    /** Null while loading or signed out. */
    val snapshot: StateFlow<Snapshot?> = combine(phoneContacts, store.documents(CONTACTS), store.settings) { phone, documents, settings ->
        if (phone == null || documents == null || settings == null) return@combine null
        val data = documents.mapValues { ContactData.from(it.value) }
        val matches = SyncKeys.match(
            phone.map { ContactIdentity(it.lookupKey, it.name, it.syncKeys) },
            data.mapValues { it.value.name },
        )
        val contacts = phone.map { contact ->
            val document = matches[contact.lookupKey]
            contact.with(document ?: contact.syncKeys.first(), document?.let(data::get) ?: ContactData())
        }
        Snapshot(contacts, BirthdaySettings.from(settings))
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, null)

    val contacts: Flow<List<Contact>> = snapshot.filterNotNull().map { it.contacts }

    val settings: StateFlow<BirthdaySettings> =
        snapshot.map { it?.settings ?: BirthdaySettings() }.stateIn(scope, SharingStarted.Eagerly, BirthdaySettings())

    fun contact(lookupKey: String): Flow<Contact?> = contacts.map { list -> list.firstOrNull { it.lookupKey == lookupKey } }

    fun hasContactsPermission(): Boolean = reader.hasPermission()

    /** Re-reads the device's contacts. Returns false when T may not read them. */
    suspend fun readContacts(): Boolean = readMutex.withLock {
        withContext(Dispatchers.IO) {
            val allowed = reader.hasPermission()
            phoneContacts.value = if (allowed) reader.readAll() else emptyList()
            allowed
        }
    }

    /** Sends and fetches changes. Suspends for as long as there is no connection. */
    suspend fun syncCloud() = store.sync(CONTACTS)

    /** For reminders: waits for the data, but not forever, since an alarm has only a few seconds. */
    suspend fun loaded(): Snapshot? {
        if (phoneContacts.value == null) readContacts()
        return withTimeoutOrNull(3_000) { snapshot.filterNotNull().first() }
    }

    suspend fun phoneNumbers(contact: Contact): List<PhoneOption> = withContext(Dispatchers.IO) {
        if (reader.hasPermission()) reader.phoneNumbers(contact.contactId, settings.value.countryCode) else emptyList()
    }

    fun setBirthday(contact: Contact, birthday: BirthdayDate?) = save(contact, ContactData.BIRTHDAY, birthday?.let(ContactData::fields))

    fun setHidden(contact: Contact, hidden: Boolean) = save(contact, ContactData.HIDDEN, if (hidden) true else null)

    fun setPhoneNumber(contact: Contact, normalized: String?) = save(contact, ContactData.PHONE_NUMBER, normalized)

    fun setCustomTemplate(contact: Contact, template: String?) =
        save(contact, ContactData.TEMPLATE, template?.takeIf { it.isNotBlank() })

    fun setScheduledMessage(contact: Contact, message: ScheduledMessage?) =
        save(contact, ContactData.SCHEDULED, message?.let(ContactData::fields))

    /** Marks the celebration in [year] as sent/skipped, or clears the mark when [status] is null. */
    fun setWishStatus(contact: Contact, year: Int, status: WishStatus?) =
        save(contact, listOf(ContactData.WISHES, year.toString()), status?.name)

    fun setNotifyMinute(minuteOfDay: Int) = store.saveSettings(BirthdaySettings.NOTIFY_MINUTE to minuteOfDay)

    fun setAdvanceDays(days: Int) = store.saveSettings(BirthdaySettings.ADVANCE_DAYS to days)

    fun setDefaultTemplate(template: String) = store.saveSettings(BirthdaySettings.DEFAULT_TEMPLATE to template)

    fun setCountryCode(code: String) = store.saveSettings(BirthdaySettings.COUNTRY_CODE to code)

    /** The message for [contact]'s celebration in [occurrenceYear], from its custom or the default template. */
    fun composeMessage(contact: Contact, occurrenceYear: Int): String = TemplateEngine.render(
        template = contact.customTemplate ?: settings.value.defaultTemplate,
        name = contact.name,
        firstName = contact.firstName,
        age = contact.ageTurning(occurrenceYear),
    )

    private fun save(contact: Contact, field: String, value: Any?) = save(contact, listOf(field), value)

    private fun save(contact: Contact, path: List<String>, value: Any?) =
        store.save(CONTACTS, contact.documentId, mapOf(listOf(ContactData.NAME) to contact.name, path to value))

    private companion object {
        const val CONTACTS = "contacts"
    }
}
