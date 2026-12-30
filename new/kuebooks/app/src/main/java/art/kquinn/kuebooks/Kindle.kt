// v2026.12.29
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * Kindle books, on the shelf among the others. They are locked to the Kindle app, so that is where a tap opens them,
 * and where the place in each is kept. KueBooks has only their names, typed in or as Kindle shares them.
 */
object Kindle {
    const val KIND = "kindle"
    private const val APP = "com.amazon.kindle"

    /** How many times a short link may lead on to another. */
    private const val HOPS = 6

    /** A book as Kindle or Amazon tells of it when it is shared. [link]: where it is at Amazon, or "". */
    data class Told(val title: String, val author: String, val link: String)

    /** One just shared with KueBooks, for the Add books page to show. */
    var shared by mutableStateOf<Told?>(null)

    private val behind = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { Net.http.newBuilder().followRedirects(false).build() }

    /** Whether the Kindle app is on this phone. */
    fun here(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(APP) != null

    /** The book that shared [text] tells of; null when it tells of none. */
    fun told(text: String, subject: String = ""): Told? {
        val links = LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', '"', '”') }
        val link = links.firstOrNull(::atAmazon).orEmpty()
        val named = NAMED.find(text)
        if (named != null) return Told(named.groupValues[1].trim(), authorIn(named.groupValues[2]), link)
        if (link.isEmpty()) return null
        val lines = LINK.replace(text, " ").lines().map { it.trim(' ', ':', '-', '–') }
        val name = lines.firstOrNull { it.isNotEmpty() } ?: subject.substringBefore(" eBook :").trim()
        return Told(name.take(LONGEST), "", link)
    }

    /** The author at the start of [words]: up to the end of the sentence, which the stop of an initial isn't. */
    private fun authorIn(words: String): String =
        words.replace(LINK, "").split(SENTENCE).first().substringBefore(" Start reading").trim().removeSuffix(".")

    /** The number Amazon knows a Kindle book by, in its web address; "" when it isn't there. */
    fun number(link: String): String = NUMBER.find(link)?.groupValues?.get(1).orEmpty()

    /** Whether [link] is one of Amazon's own. */
    fun atAmazon(link: String): Boolean = AMAZON.containsMatchIn(link)

    private const val LONGEST = 200
    private val LINK = Regex("""https?://\S+""")
    private val NAMED = Regex("""["“]([^"“”\n]{1,$LONGEST})["”],?\s+by\s+([^\n]{1,$LONGEST})""")
    private val SENTENCE = Regex("""(?<=\p{L}{2})(?<!\b(?:Dr|St|Jr|Sr|Mr|Ms|Mrs))[.!]\s""")
    private val NUMBER = Regex("""(?:/(?:dp|product|ebook)/|[?&]asin=)(B[0-9A-Z]{9})(?![0-9A-Z])""")
    private val AMAZON =
        Regex(
            """^https?://(?:[\w-]+\.)*(?:a\.co|amzn\.(?:to|eu|com|asia)|amazon\.(?:com|""" +
                """ca|de|fr|it|es|nl|pl|se|ie|in|sg|ae|sa|eg|co\.(?:uk|jp|za)|com\.(?:au|br|mx|tr|be)))(?=[/?]|$)"""
        )

    /** Puts a book on the shelf; answers what to say. One there already is given what it lacked. */
    fun add(title: String, author: String, link: String): String {
        val number = number(link)
        val b =
            Book(
                Rules.kindleId(title, author),
                title.trim(),
                author.trim(),
                KIND,
                uri = number.ifEmpty { link },
                added = System.currentTimeMillis(),
                named = true,
            )
        val there =
            Shelf.books.firstOrNull {
                it.kind == KIND && ((number.isNotEmpty() && it.uri == number) || Rules.sameName(it, b))
            }
        if (there == null) Shelf.put(b)
        else
            Shelf.change(there.id) {
                it.copy(
                    author = it.author.ifBlank { b.author },
                    uri = if (IS_NUMBER.matches(it.uri)) it.uri else b.uri.ifEmpty { it.uri },
                )
            }
        findNumber(there?.id ?: b.id)
        return b.title + if (there == null) " added." else " is already on the shelf."
    }

    /** Follows a book's short link to its number, which opens it straight in Kindle. */
    private fun findNumber(id: String) {
        val link = Shelf.get(id)?.uri?.takeIf(::atAmazon) ?: return
        behind.launch {
            val number = runCatching {
                follow(link)
            }
                .onFailure { Report.note("Kindle link: " + it.message) }
                .getOrDefault("")
            if (number.isNotEmpty()) withContext(Dispatchers.Main) { Shelf.change(id) { it.copy(uri = number) } }
            else Report.note("Kindle link: no number in it")
        }
    }

    /** Only Amazon's own addresses are asked, and only for where they lead: no page of theirs is read. */
    private fun follow(link: String): String {
        var at = link
        repeat(HOPS) {
            number(at)
                .takeIf { it.isNotEmpty() }
                ?.let {
                    return it
                }
            if (!atAmazon(at)) return ""
            val url = at.toHttpUrlOrNull()?.newBuilder()?.scheme("https")?.build() ?: return ""
            val to =
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    r.header("Location")?.let { url.resolve(it) }
                }
            at = to?.toString() ?: return ""
        }
        return number(at)
    }

    private val IS_NUMBER = Regex("B[0-9A-Z]{9}")

    /** The address Kindle takes for one book. */
    fun address(number: String): String = "kindle://book/?action=open&book_id=AMZNID0/$number/0/&asin=$number"

    /** Opens Kindle: at the book, when its number is known and Kindle takes it, or else as it was left. */
    fun open(context: Context, b: Book) {
        val plain = context.packageManager.getLaunchIntentForPackage(APP)
        if (plain == null) {
            Shelf.told = "Kindle isn't on this phone."
            return
        }
        val number = b.uri.takeIf { IS_NUMBER.matches(it) }
        if (number == null) findNumber(b.id)
        val straight = number?.let { Intent(Intent.ACTION_VIEW, Uri.parse(address(it))).setPackage(APP) }
        fun went(go: Intent?): Boolean =
            go != null &&
                runCatching { context.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Report.note("Kindle didn't open: " + it.javaClass.simpleName) }
                    .isSuccess
        val how =
            when {
                went(straight) -> "asked for the book $number"
                went(plain) -> if (number == null) "no number for the book" else "it doesn't take a book's number"
                else -> {
                    Shelf.told = "Kindle didn't open."
                    return
                }
            }
        Report.note("Kindle opened: $how")
        Shelf.keep(b.id, Shelf.place(b.id).copy(at = System.currentTimeMillis(), done = false))
    }
}
