// v2026.12.30
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * Books bought from Amazon, on the shelf among the others: Kindle's ebooks and Audible's audiobooks. Each is locked to
 * its own app, so that is where a tap opens it, and where the place in it is kept. KueBooks has only their names, typed
 * in or as those apps share them.
 */
object Amazon {
    /** Kindle or Audible. [kind]: the [Book.kind] of its books. */
    enum class Shop(val kind: String, val title: String, val pkg: String) {
        KINDLE("kindle", "Kindle", "com.amazon.kindle"),
        AUDIBLE("audible", "Audible", "com.audible.application");

        val listened
            get() = this == AUDIBLE
    }

    /** Whose a book of this [kind] is; null for one that opens in KueBooks. */
    fun shopOf(kind: String): Shop? = Shop.entries.firstOrNull { it.kind == kind }

    /** How many times a short link may lead on to another. */
    private const val HOPS = 6

    /** A book as it is told of when it is shared. [link]: where it is at Amazon or Audible, or "". */
    data class Told(val title: String, val author: String, val link: String, val shop: Shop = Shop.KINDLE)

    /** One just shared with KueBooks, for the Add books page to show. */
    var shared by mutableStateOf<Told?>(null)

    private val behind = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { Net.http.newBuilder().followRedirects(false).build() }

    /** Whether the app of [shop] is on this phone. */
    fun here(context: Context, shop: Shop): Boolean =
        context.packageManager.getLaunchIntentForPackage(shop.pkg) != null

    /** The book that shared [text] tells of; null when it tells of none. */
    fun told(text: String, subject: String = ""): Told? {
        val links = LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', '"', '”') }
        val link = links.firstOrNull(::atAmazon).orEmpty()
        val shop = if (AT_AUDIBLE.containsMatchIn(link) || HEARD.containsMatchIn(text)) Shop.AUDIBLE else Shop.KINDLE
        val named = NAMED.find(text)
        if (named != null) return Told(named.groupValues[1].trim(), authorIn(named.groupValues[2]), link, shop)
        if (link.isEmpty()) return null
        // Audible's own address has the title in it, whatever words come with it.
        val inLink = PAGE.find(link)?.groupValues?.get(1).orEmpty().removeSuffix("-Audiobook").replace('-', ' ')
        val plain = runCatching { URLDecoder.decode(inLink, "UTF-8") }.getOrDefault(inLink)
        if (plain.isNotBlank()) return Told(plain.take(LONGEST), "", link, shop)
        val lines = LINK.replace(text, " ").lines().map { it.trim(' ', ':', '-', '–') }
        val name = lines.firstOrNull { it.isNotEmpty() } ?: subject.substringBefore(" eBook :").trim()
        return Told(name.take(LONGEST), "", link, shop)
    }

    /** The author at the start of [words]: up to the end of the sentence, which the stop of an initial isn't. */
    private fun authorIn(words: String): String =
        words.replace(LINK, "").split(SENTENCE).first().substringBefore(" Start reading").trim().removeSuffix(".")

    /** The number Amazon knows a Kindle book by, in its web address; "" when it isn't there. */
    fun number(link: String): String = NUMBER.find(link)?.groupValues?.get(1).orEmpty()

    /**
     * What opens a book of [shop]'s straight away, from its [link]: a Kindle book's number, or an audiobook's page at
     * Audible in the same country; "" when the link has neither.
     */
    fun straight(link: String, shop: Shop): String {
        if (!shop.listened) return number(link)
        val number = HEARD_NUMBER.find(link)?.groupValues?.get(1) ?: return ""
        val country = COUNTRY.find(link)?.groupValues?.get(1) ?: return ""
        return "https://www.audible.$country/pd/$number"
    }

    /** Whether [link] is one of Amazon's own, or Audible's, which is Amazon's too. */
    fun atAmazon(link: String): Boolean = AMAZON.containsMatchIn(link)

    private const val LONGEST = 200
    private val LINK = Regex("""https?://\S+""")
    private val NAMED = Regex("""["“]([^"“”\n]{1,$LONGEST})["”],?\s+by\s+([^\n]{1,$LONGEST})""")
    private val SENTENCE = Regex("""(?<=\p{L}{2})(?<!\b(?:Dr|St|Jr|Sr|Mr|Ms|Mrs))[.!]\s""")
    private val NUMBER = Regex("""(?:/(?:dp|product|ebook)/|[?&]asin=)(B[0-9A-Z]{9})(?![0-9A-Z])""")
    private val HEARD_NUMBER = Regex("""(?:/(?:pd|dp|product)/(?:[^/?#]+/)?|[?&]asin=)([0-9A-Z]{10})(?![0-9A-Z])""")
    private val COUNTRY = Regex("""^https?://(?:[\w-]+\.)*(?:audible|amazon)\.([a-z.]+)""")
    private val AT_AUDIBLE = Regex("""^https?://(?:[\w-]+\.)*(?:audible\.|adbl\.co)""")
    private val PAGE = Regex("""/pd/([^/?#]*[a-z][^/?#]*)/[0-9A-Z]{10}""")
    private val HEARD = Regex("""(?i)\b(?:audible|audiobook|listen(?:ing)?)\b""")
    private val AMAZON =
        Regex(
            """^https?://(?:[\w-]+\.)*(?:a\.co|amzn\.(?:to|eu|com|asia)|adbl\.co|(?:amazon|audible)\.(?:com|""" +
                """ca|de|fr|it|es|nl|pl|se|ie|in|sg|ae|sa|eg|co\.(?:uk|jp|za)|com\.(?:au|br|mx|tr|be)))(?=[/?]|$)"""
        )

    /** Puts a book on the shelf; answers what to say. One there already is given what it lacked. */
    fun add(title: String, author: String, link: String, shop: Shop): String {
        val straight = straight(link, shop)
        val b =
            Book(
                Rules.shopId(shop, title, author),
                title.trim(),
                author.trim(),
                shop.kind,
                uri = straight.ifEmpty { link },
                added = System.currentTimeMillis(),
                named = true,
            )
        val there =
            Shelf.books.firstOrNull {
                it.kind == shop.kind && ((straight.isNotEmpty() && it.uri == straight) || Rules.sameName(it, b))
            }
        if (there == null) Shelf.put(b)
        else
            Shelf.change(there.id) {
                it.copy(
                    author = it.author.ifBlank { b.author },
                    uri = if (opens(it)) it.uri else b.uri.ifEmpty { it.uri },
                )
            }
        findOut(there?.id ?: b.id)
        return b.title + if (there == null) " added." else " is already on the shelf."
    }

    /** Whether what opens [b] straight away is known. */
    private fun opens(b: Book): Boolean = b.uri.isNotEmpty() && (IS_NUMBER.matches(b.uri) || IS_PAGE.matches(b.uri))

    /** Follows a book's short link to what opens it straight away. */
    private fun findOut(id: String) {
        val b = Shelf.get(id)?.takeIf { !opens(it) && atAmazon(it.uri) } ?: return
        val shop = shopOf(b.kind) ?: return
        behind.launch {
            val straight = runCatching {
                follow(b.uri, shop)
            }
                .onFailure { Report.note(shop.title + " link: " + it.message) }
                .getOrDefault("")
            if (straight.isNotEmpty()) withContext(Dispatchers.Main) { Shelf.change(id) { it.copy(uri = straight) } }
            else Report.note(shop.title + " link: no number in it")
        }
    }

    /** Only Amazon's own addresses are asked, and only for where they lead: no page of theirs is read. */
    private fun follow(link: String, shop: Shop): String {
        var at = link
        repeat(HOPS) {
            straight(at, shop)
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
        return straight(at, shop)
    }

    private val IS_NUMBER = Regex("B[0-9A-Z]{9}")
    private val IS_PAGE = Regex("""https://www\.audible\.[a-z.]+/pd/[0-9A-Z]{10}""")

    /** The address the book's own app takes for it: Kindle's own kind for a number, a page's as it is. */
    fun address(straight: String): String =
        if (IS_NUMBER.matches(straight)) "kindle://book/?action=open&book_id=AMZNID0/$straight/0/&asin=$straight"
        else straight

    /** Opens the book's own app: at the book, when it is known how and the app takes it, or else as it was left. */
    fun open(context: Context, b: Book) {
        val shop = shopOf(b.kind) ?: return
        val plain = context.packageManager.getLaunchIntentForPackage(shop.pkg)
        if (plain == null) {
            Shelf.told = shop.title + " isn't on this phone."
            return
        }
        val known = b.uri.takeIf { opens(b) }
        if (known == null) findOut(b.id)
        val straight = known?.let { Intent(Intent.ACTION_VIEW, Uri.parse(address(it))).setPackage(shop.pkg) }
        fun went(go: Intent?): Boolean =
            go != null &&
                runCatching { context.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Report.note(shop.title + " didn't open: " + it.javaClass.simpleName) }
                    .isSuccess
        val how =
            when {
                went(straight) -> "asked for the book $known"
                went(plain) -> if (known == null) "the book's number isn't known" else "it doesn't take one book"
                else -> {
                    Shelf.told = shop.title + " didn't open."
                    return
                }
            }
        Report.note(shop.title + " opened: $how")
        Shelf.keep(b.id, Shelf.place(b.id).copy(at = System.currentTimeMillis(), done = false))
    }
}
