package art.kquinn.kuephone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract

/**
 * Contacts found by the search box (v1, 9 December 2026), with Call and Text, as Niagara Pro does. Read only when the
 * person has said yes to contacts; nothing is kept.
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
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.HAS_PHONE_NUMBER),
                null, null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY + " ASC",
            )?.use { c ->
                while (c.moveToNext() && people.size < max) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: continue
                    val number = if (c.getInt(2) > 0) firstNumber(context, id) else null
                    people += Person(id, name, number)
                }
            }
        }.onFailure { Report.note("contacts search: " + it.message) }
        return people
    }

    private fun firstNumber(context: Context, id: Long): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?", arrayOf(id.toString()),
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC",
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun call(context: Context, number: String) = start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    fun text(context: Context, number: String) = start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))

    /** The person's own page in the contacts app. */
    fun show(context: Context, id: Long) =
        start(context, Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString())))

    private fun start(context: Context, i: Intent) {
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Report.note("contact: " + it.message) }
    }
}
