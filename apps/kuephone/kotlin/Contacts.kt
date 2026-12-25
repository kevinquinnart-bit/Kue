// v2026.12.25
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kue.parts.PhoneBook

/** The people in the iPhone's contacts. Read only when the person has said yes to contacts; nothing is kept. */
object Contacts {
    data class Person(val id: Long, val name: String, val number: String?)

    fun allowed(context: Context): Boolean = PhoneBook.allowed

    private fun PhoneBook.One.person() = Person(id, name, numbers.firstOrNull())

    /** Up to [max] people with a name that [typed] begins, in any of its words. Call off the main thread. */
    fun search(context: Context, typed: String, max: Int = 5): List<Person> {
        val t = typed.trim()
        if (t.isEmpty()) return emptyList()
        return PhoneBook.all()
            .filter { p -> p.name.startsWith(t, true) || p.name.split(' ').any { it.startsWith(t, true) } }
            .take(max)
            .map { it.person() }
    }

    fun person(context: Context, id: Long): Person? = PhoneBook.person(id)?.person()

    /** An iPhone tells no app who its favourites are. */
    fun starred(context: Context, max: Int): List<Long> = emptyList()

    /** Everyone with a phone number, A to Z. */
    fun everyone(context: Context): List<Person> =
        PhoneBook.all().filter { it.numbers.isNotEmpty() }.map { Person(it.id, it.name, null) }

    fun photo(context: Context, id: Long): ImageBitmap? = runCatching {
        PhoneBook.photo(id)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
        .getOrNull()

    /** The iPhone always asks before it rings, so ringing at once and making ready are the same here. */
    fun callNow(context: Context, number: String) = call(context, number)

    fun call(context: Context, number: String) = start(context, Intent.ACTION_DIAL, "tel:", number)

    fun text(context: Context, number: String) = start(context, Intent.ACTION_SENDTO, "smsto:", number)

    /** The person's own page. */
    fun show(context: Context, id: Long) = PhoneBook.show(id)

    private fun start(context: Context, action: String, door: String, number: String) {
        val plain = number.filter { it.isDigit() || it in "+*#," }
        runCatching { context.startActivity(Intent(action, Uri.parse(door + Uri.encode(plain, "+*,")))) }
            .onFailure { Report.note("contact: " + it.message) }
    }
}
