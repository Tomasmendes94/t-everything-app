package io.github.tomasmendes94.everything.feature.birthdays.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.core.content.ContextCompat
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayParser
import io.github.tomasmendes94.everything.feature.birthdays.domain.Names
import io.github.tomasmendes94.everything.feature.birthdays.domain.PhoneNormalizer
import io.github.tomasmendes94.everything.feature.birthdays.domain.SyncKeys

fun contactsAllowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

/** A contact as it is stored on this device. */
data class PhoneContact(
    val lookupKey: String,
    val contactId: Long,
    val name: String,
    val firstName: String?,
    val photoUri: String?,
    val birthday: BirthdayDate?,
    /** See [SyncKeys]; never empty. */
    val syncKeys: List<String>,
)

data class PhoneOption(val raw: String, val normalized: String?, val label: String) {
    companion object {
        /**
         * The number to message: the one chosen in the app if the contact still has it, else the
         * first usable one. With no options (e.g. no contacts permission) the stored choice is used.
         */
        fun pick(options: List<PhoneOption>, stored: String?): String? =
            if (options.isEmpty()) stored
            else options.firstOrNull { it.normalized != null && it.normalized == stored }?.normalized
                ?: options.firstNotNullOfOrNull { it.normalized }
    }
}

/**
 * Reads the device's contacts through the Contacts ContentProvider ([ContactsWriter] writes to it). Contacts are an aggregate of "raw contacts" (one per account, e.g. Google + SIM), and all
 * details live in the generic Data table, one row per detail, distinguished by MIMETYPE.
 * Blocking calls: run on a background dispatcher.
 */
class ContactsReader(private val context: Context) {

    fun hasPermission(): Boolean = contactsAllowed(context)

    /** In alphabetical order. */
    fun readAll(): List<PhoneContact> {
        val birthdays = readBirthdays()
        val givenNames = readGivenNames()
        val googleIds = readGoogleIds()
        val numbers = readNumbers()
        val result = ArrayList<PhoneContact>()
        context.contentResolver.query(
            Contacts.CONTENT_URI,
            arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_THUMBNAIL_URI),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val lookupKey = c.getString(1) ?: continue
                val name = c.getString(2)?.trim().orEmpty()
                if (name.isEmpty()) continue
                val syncKeys = SyncKeys.of(googleIds[id].orEmpty(), name, numbers[id].orEmpty())
                result += PhoneContact(lookupKey, id, name, givenNames[id], c.getString(3), birthdays[id], syncKeys)
            }
        }
        return result.map { Names.fold(it.name) to it }.sortedBy { it.first }.map { it.second }
    }

    private fun readBirthdays(): Map<Long, BirthdayDate> {
        val map = HashMap<Long, BirthdayDate>()
        val inGoogle = HashSet<Long>()
        context.contentResolver.query(
            Data.CONTENT_URI,
            arrayOf(Data.CONTACT_ID, Event.START_DATE, RawContacts.ACCOUNT_TYPE),
            "${Data.MIMETYPE} = ? AND ${Event.TYPE} = ?",
            arrayOf(Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString()),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val parsed = BirthdayParser.parse(c.getString(1)) ?: continue
                val existing = map[id]
                val google = c.getString(2) == GOOGLE_ACCOUNT
                // Several accounts may each store the birthday. Google's counts, because that is the one T
                // changes; otherwise prefer one that includes the year.
                val better = when {
                    existing == null -> true
                    google != (id in inGoogle) -> google
                    else -> existing.year == null && parsed.year != null
                }
                if (better) map[id] = parsed
                if (google) inGoogle += id
            }
        }
        return map
    }

    private fun readGivenNames(): Map<Long, String> {
        val map = HashMap<Long, String>()
        context.contentResolver.query(
            Data.CONTENT_URI,
            arrayOf(Data.CONTACT_ID, StructuredName.GIVEN_NAME),
            "${Data.MIMETYPE} = ?",
            arrayOf(StructuredName.CONTENT_ITEM_TYPE),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val given = c.getString(1)?.trim()
                if (!given.isNullOrEmpty()) map.putIfAbsent(c.getLong(0), given)
            }
        }
        return map
    }

    fun phoneNumbers(contactId: Long, countryCode: String): List<PhoneOption> {
        val options = LinkedHashMap<String, PhoneOption>()
        context.contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.NUMBER, Phone.TYPE, Phone.LABEL),
            "${Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            "${Phone.IS_SUPER_PRIMARY} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val raw = c.getString(0)?.trim().orEmpty()
                if (raw.isEmpty()) continue
                val normalized = PhoneNormalizer.normalize(raw, countryCode)
                val label = Phone.getTypeLabel(context.resources, c.getInt(1), c.getString(2)).toString()
                // The same number often appears once per account; keep the first.
                options.putIfAbsent(normalized ?: raw, PhoneOption(raw, normalized, label))
            }
        }
        return options.values.toList()
    }

    /** The ID Google gave each contact. It is the same on every device with that Google account. */
    private fun readGoogleIds(): Map<Long, List<String>> = readLists(
        RawContacts.CONTENT_URI, RawContacts.CONTACT_ID, RawContacts.SOURCE_ID,
        "${RawContacts.ACCOUNT_TYPE} = '$GOOGLE_ACCOUNT' AND ${RawContacts.DELETED} = 0",
    )

    private fun readNumbers(): Map<Long, List<String>> = readLists(Phone.CONTENT_URI, Phone.CONTACT_ID, Phone.NUMBER, null)

    private fun readLists(uri: Uri, idColumn: String, valueColumn: String, selection: String?): Map<Long, List<String>> {
        val map = HashMap<Long, MutableList<String>>()
        context.contentResolver.query(uri, arrayOf(idColumn, valueColumn), selection, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (!c.isNull(0) && !c.isNull(1)) map.getOrPut(c.getLong(0)) { ArrayList() } += c.getString(1)
            }
        }
        return map
    }
}
