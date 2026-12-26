package com.yeehawitsjake.commexport.data

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

/**
 * Resolves phone numbers to contact names and vCards via the Contacts provider.
 * Requires READ_CONTACTS; if the permission is missing every lookup simply returns
 * an empty match, so the raw number is always preserved by callers.
 *
 * Lookups are cached for the lifetime of the instance to keep exports fast.
 */
class ContactsRepository(private val context: Context) {

    data class Match(val name: String?, val lookupKey: String?) {
        val found get() = lookupKey != null
    }

    private val cr get() = context.contentResolver
    private val cache = HashMap<String, Match>()

    fun lookup(number: String?): Match {
        val key = number?.trim().orEmpty()
        if (key.isEmpty()) return EMPTY
        cache[key]?.let { return it }
        val match = query(key)
        cache[key] = match
        return match
    }

    fun nameFor(number: String?): String? = lookup(number).name

    /** Raw vCard bytes for the contact behind [number], or null if unmatched. */
    fun vCardFor(number: String?): ByteArray? {
        val lookupKey = lookup(number).lookupKey ?: return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.Contacts.CONTENT_VCARD_URI, lookupKey
            )
            cr.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.createInputStream().use { it.readBytes() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun query(number: String): Match {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            cr.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.LOOKUP_KEY,
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    val keyIdx = c.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
                    Match(
                        name = if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() } else null,
                        lookupKey = if (keyIdx >= 0) c.getString(keyIdx) else null,
                    )
                } else EMPTY
            } ?: EMPTY
        } catch (_: SecurityException) {
            EMPTY
        } catch (_: Throwable) {
            EMPTY
        }
    }

    companion object {
        private val EMPTY = Match(null, null)
    }
}
