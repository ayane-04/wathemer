// The name under a status circle: the address-book name WhatsApp shows for a saved contact, else the number as WhatsApp formats it.
package com.wathemer.app.hooks.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal class StatusNames(private val app: Context) {

    private val known = ConcurrentHashMap<String, String>()

    /** The name for the number [digits] (a jid's user part): called off the main thread, remembered for the process. */
    fun of(digits: String): String {
        known[digits]?.let { return it }
        val name = fromAddressBook(digits) ?: formatted(digits)
        known[digits] = name
        return name
    }

    /** What the phone's address book calls this number; WhatsApp copies that name into its own contact row. */
    private fun fromAddressBook(digits: String): String? {
        if (app.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode("+$digits"))
        return try {
            app.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.trim()?.takeIf { it.isNotEmpty() } else null
            }
        } catch (t: Throwable) {
            null
        }
    }

    /** An unsaved contact shows as its number. */
    private fun formatted(digits: String): String =
        try {
            PhoneNumberUtils.formatNumber("+$digits", Locale.getDefault().country)
        } catch (t: Throwable) {
            null
        } ?: "+$digits"
}
