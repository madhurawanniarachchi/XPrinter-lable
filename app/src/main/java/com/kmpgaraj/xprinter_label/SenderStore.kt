package com.kmpgaraj.xprinter_label

import android.content.Context
import androidx.core.content.edit
import com.kmpgaraj.xprinter_label.printer.Sender

/**
 * Remembers the sender of Address labels between launches, so it does not have to be
 * typed again for every parcel. The details stay on this device, in the app's private
 * storage.
 */
class SenderStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The sender saved last time, or the default [Sender] when none was saved. */
    fun load(): Sender = Sender(
        // A name that was cleared on purpose is saved as empty and stays empty.
        name = prefs.getString(KEY_NAME, null) ?: Sender.DEFAULT_NAME,
        contact = prefs.getString(KEY_CONTACT, "").orEmpty()
    )

    fun save(sender: Sender) {
        prefs.edit {
            // Drop what earlier versions kept (address, postcode, country).
            clear()
            putString(KEY_NAME, sender.name)
            putString(KEY_CONTACT, sender.contact)
        }
    }

    private companion object {
        const val FILE = "sender"
        // Not "name": earlier versions kept a different name under that key, which must not show up here.
        const val KEY_NAME = "sender_name"
        const val KEY_CONTACT = "contact"
    }
}
