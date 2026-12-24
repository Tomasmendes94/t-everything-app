package io.github.tomasmendes94.everything.feature.birthdays.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayDate
import io.github.tomasmendes94.everything.feature.birthdays.domain.BirthdayParser

const val GOOGLE_ACCOUNT = "com.google"

fun contactsWritable(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED

/**
 * Saves birthdays in the Google part of a contact; Android then syncs them to the Google account.
 * T changes nothing else in the contacts. Blocking calls: run on a background dispatcher.
 */
class ContactsWriter(private val context: Context) {

    fun hasPermission(): Boolean = contactsWritable(context)

    /** Returns false, with nothing changed, when T may not write or the contact is not in Google. */
    fun saveBirthday(contactId: Long, lookupKey: String, birthday: BirthdayDate): Boolean {
        if (!hasPermission()) return false
        return try {
            // The numeric ID may have moved on since the contacts were read.
            val uri = Contacts.lookupContact(context.contentResolver, Contacts.getLookupUri(contactId, lookupKey)) ?: return false
            val rawContacts = googleRawContacts(ContentUris.parseId(uri))
            if (rawContacts.isEmpty()) return false
            val rows = birthdayRows(rawContacts)
            val changes = ArrayList<ContentProviderOperation>()
            val date = BirthdayParser.format(birthday)
            rows.mapTo(changes) {
                ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, it)).withValue(Event.START_DATE, date).build()
            }
            if (rows.isEmpty()) {
                changes += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValue(Data.RAW_CONTACT_ID, rawContacts.first())
                    .withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE)
                    .withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                    .withValue(Event.START_DATE, date)
                    .build()
            }
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, changes)
            true
        } catch (e: Exception) {
            // The contacts app decides what it accepts; the caller then keeps the birthday in T.
            Log.w("ContactsWriter", "Birthday not saved in the contacts", e)
            false
        }
    }

    private fun googleRawContacts(contactId: Long): List<Long> = ids(
        RawContacts.CONTENT_URI, RawContacts._ID,
        "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.ACCOUNT_TYPE} = ? AND ${RawContacts.DELETED} = 0",
        arrayOf(contactId.toString(), GOOGLE_ACCOUNT),
    )

    private fun birthdayRows(rawContacts: List<Long>): List<Long> = ids(
        Data.CONTENT_URI, Data._ID,
        "${Data.RAW_CONTACT_ID} IN (${rawContacts.joinToString()}) AND ${Data.MIMETYPE} = ? AND ${Event.TYPE} = ?",
        arrayOf(Event.CONTENT_ITEM_TYPE, Event.TYPE_BIRTHDAY.toString()),
    )

    private fun ids(uri: Uri, column: String, selection: String, args: Array<String>): List<Long> =
        context.contentResolver.query(uri, arrayOf(column), selection, args, column)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }.orEmpty()
}
