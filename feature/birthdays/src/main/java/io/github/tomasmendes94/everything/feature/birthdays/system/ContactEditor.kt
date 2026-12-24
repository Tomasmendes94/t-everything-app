package io.github.tomasmendes94.everything.feature.birthdays.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract

/**
 * Opens the phone's Contacts app on a contact. T itself only changes birthdays,
 * see [io.github.tomasmendes94.everything.feature.birthdays.data.ContactsWriter].
 */
object ContactEditor {

    /** Returns false if no app on the phone can show the contact. */
    fun open(context: Context, contactId: Long, lookupKey: String): Boolean {
        // A lookup URI still resolves if the numeric contact ID changed since the last sync.
        val uri = ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
        val edit = Intent(Intent.ACTION_EDIT)
            .setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
            // Makes the Contacts app return here after Save instead of staying on the contact.
            .putExtra("finishActivityOnSaveCompleted", true)
        return start(context, edit) || start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
