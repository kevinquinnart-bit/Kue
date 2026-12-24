// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Contacts found by the search box, with Call and Text. Read only when the person has said yes to contacts; nothing is
 * kept.
 */
object Contacts {
    data class Person(val id: Long, val name: String, val number: String?)

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Up to [max] people whose name matches [typed]. Call off the main thread. */
    fun search(context: Context, typed: String, max: Int = 5): List<Person> {
        if (!allowed(context) || typed.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(typed.trim()))
        val people = ArrayList<Person>()
        runCatching {
            context.contentResolver
                .query(
                    uri,
                    arrayOf(
                        ContactsContract.Contacts._ID,
                        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                        ContactsContract.Contacts.HAS_PHONE_NUMBER,
                    ),
                    null,
                    null,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC",
                )
                ?.use { c ->
                    while (c.moveToNext() && people.size < max) {
                        val id = c.getLong(0)
                        val name = c.getString(1) ?: continue
                        val number = if (c.getInt(2) > 0) firstNumber(context, id) else null
                        people += Person(id, name, number)
                    }
                }
        }
            .onFailure { Report.note("contacts search: " + it.message) }
        return people
    }

    private fun firstNumber(context: Context, id: Long): String? = runCatching {
        context.contentResolver
            .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ),
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                arrayOf(id.toString()),
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC",
            )
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }
        .getOrNull()

    /** One person by id, with their first number. Call off the main thread. */
    fun person(context: Context, id: Long): Person? = runCatching {
        context.contentResolver
            .query(
                Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()),
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.HAS_PHONE_NUMBER),
                null,
                null,
                null,
            )
            ?.use { c ->
                if (c.moveToFirst())
                    Person(id, c.getString(0) ?: "", if (c.getInt(1) > 0) firstNumber(context, id) else null)
                else null
            }
    }
        .getOrNull()

    /** The phone's own favourites (starred in the Contacts app), up to [max]. Call off the main thread. */
    fun starred(context: Context, max: Int): List<Long> = runCatching {
        if (!allowed(context)) return emptyList()
        context.contentResolver
            .query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                ContactsContract.Contacts.STARRED + " = 1 AND " + ContactsContract.Contacts.HAS_PHONE_NUMBER + " = 1",
                null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC",
            )
            ?.use { c ->
                val out = ArrayList<Long>()
                while (c.moveToNext() && out.size < max) out += c.getLong(0)
                out
            } ?: emptyList()
    }
        .getOrDefault(emptyList())

    /**
     * Everyone in the contacts with a phone number, A to Z, without their numbers (for quick dial's tick list). Call
     * off the main thread.
     */
    fun everyone(context: Context): List<Person> = runCatching {
        if (!allowed(context)) return emptyList()
        context.contentResolver
            .query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                ContactsContract.Contacts.HAS_PHONE_NUMBER + " = 1",
                null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC",
            )
            ?.use { c ->
                val out = ArrayList<Person>()
                while (c.moveToNext()) {
                    val n = c.getString(1) ?: continue
                    out += Person(c.getLong(0), n, null)
                }
                out
            } ?: emptyList()
    }
        .getOrDefault(emptyList())

    /** A person's photo, or null. Call off the main thread. */
    fun photo(context: Context, id: Long): ImageBitmap? = runCatching {
        ContactsContract.Contacts.openContactPhotoInputStream(
                context.contentResolver,
                Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()),
                true,
            )
            ?.use { BitmapFactory.decodeStream(it) }
            ?.let { it.asImageBitmap() }
    }
        .getOrNull()

    /** Rings [number] straight away when calling is allowed, else opens the dialer with it ready. */
    fun callNow(context: Context, number: String) {
        val can = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        start(
            context,
            Intent(if (can) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))),
        )
    }

    fun call(context: Context, number: String) =
        start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))

    fun text(context: Context, number: String) =
        start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))

    /** The person's own page in the contacts app. */
    fun show(context: Context, id: Long) =
        start(
            context,
            Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString())),
        )

    private fun start(context: Context, i: Intent) {
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Report.note("contact: " + it.message) }
    }
}
