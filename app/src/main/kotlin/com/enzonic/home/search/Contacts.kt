package com.enzonic.home.search

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts

/** [number] is the one to call or message, null when the contact has none. */
data class Contact(val id: Long, val lookup: String, val name: String, val number: String?) {
    val card: Uri get() = Contacts.getLookupUri(id, lookup)
}

/** Blocking provider queries. Call off the main thread. */
internal fun Context.findContacts(query: String, signal: CancellationSignal, limit: Int = 6): List<Contact> {
    val found = mutableListOf<Contact>()
    contentResolver.query(
        Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(query)),
        arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY),
        null, null, null, signal,
    )?.use { c ->
        while (found.size < limit && c.moveToNext()) {
            val lookup = c.getString(1) ?: continue
            val name = c.getString(2) ?: continue
            found += Contact(c.getLong(0), lookup, name, null)
        }
    }
    if (found.isEmpty()) return found
    val numbers = HashMap<Long, String>()
    contentResolver.query(
        Phone.CONTENT_URI,
        arrayOf(Phone.CONTACT_ID, Phone.NUMBER),
        "${Phone.CONTACT_ID} IN (${found.joinToString { "?" }})",
        found.map { it.id.toString() }.toTypedArray(),
        // The number the owner marked as the main one comes first.
        "${Phone.IS_SUPER_PRIMARY} DESC, ${Phone.IS_PRIMARY} DESC",
        signal,
    )?.use { c ->
        while (c.moveToNext()) c.getString(1)?.let { numbers.getOrPut(c.getLong(0)) { it } }
    }
    return found.distinctBy { it.id }.map { it.copy(number = numbers[it.id]) }
}
