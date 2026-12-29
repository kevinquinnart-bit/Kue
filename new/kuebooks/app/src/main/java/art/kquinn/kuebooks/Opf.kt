// v2026.12.29
package art.kquinn.kuebooks

import java.io.ByteArrayInputStream
import java.io.StringReader
import java.net.URLDecoder
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/**
 * What an ebook says about itself: its title and author, its parts, the order its chapters are read in, and which
 * picture is its cover. [drawn]: every page of it is a picture of fixed size. [leftward]: its pages turn the other way,
 * as in Arabic, Hebrew and Japanese books.
 */
class Opf(
    val title: String,
    val author: String,
    val isbn: String,
    val items: Map<String, Item>,
    val chapters: List<Item>,
    val contents: Item?,
    val drawn: Boolean,
    val leftward: Boolean,
    private val coverName: String,
    private val coverPage: String,
) {
    /** One part of the book. [href]: where it is, from the folder this list is in. */
    data class Item(val id: String, val href: String, val type: String, val props: String) {
        val picture: Boolean
            get() = type.startsWith("image/") && "svg" !in type

        val page: Boolean
            get() = "html" in type
    }

    /**
     * Where the cover's picture is, from the folder this list is in: the one the book names, else the one on the page
     * it calls its cover, else one with a cover's name, else the only picture on a first page with next to no words.
     * [read] hands over a page of the book.
     */
    fun cover(read: (href: String) -> ByteArray?): String? {
        items.values
            .firstOrNull { "cover-image" in it.props.split(' ') && it.picture }
            ?.let {
                return it.href
            }
        val named = items[coverName] ?: items.values.firstOrNull { it.href == coverName }
        if (named != null && named.picture) return named.href
        for (page in listOfNotNull(named, items.values.firstOrNull { it.href == coverPage })) {
            if (page.picture) return page.href
            if (page.page)
                read(page.href)
                    ?.let { onlyPicture(page.href, it, Int.MAX_VALUE) }
                    ?.let {
                        return it
                    }
        }
        items.values
            .filter { it.picture && COVER.containsMatchIn(it.id + " " + it.href.substringAfterLast('/')) }
            .minByOrNull { it.href.length }
            ?.let {
                return it.href
            }
        val first = chapters.firstOrNull() ?: return null
        return read(first.href)?.let { onlyPicture(first.href, it, FEW_LETTERS) }
    }

    /** The first picture on [page], when there are no more than [letters] on it. */
    private fun onlyPicture(page: String, html: ByteArray, letters: Int): String? {
        val text = html.toString(Charsets.UTF_8)
        val body = text.substringAfter("<body", text)
        if (body.replace(TAG, "").count { it.isLetter() } > letters) return null
        val src = PICTURE.find(body)?.groupValues?.get(1) ?: return null
        val href = join(page.substringBeforeLast('/', ""), decoded(src))
        return href.takeIf { h -> items.values.any { it.href == h && it.picture } }
    }

    companion object {
        /** A first page with more letters than this isn't a cover. */
        private const val FEW_LETTERS = 200

        private val COVER = Regex("""(?i)(?<![a-z])(?:front)?cover(?!t)""")
        private val TAG = Regex("""(?s)<(?:style|script).*?</(?:style|script)>|<[^>]*>""")
        private val PICTURE = Regex("""(?s)<(?:\w+:)?(?:img|image)\b[^>]*?\b(?:src|href)\s*=\s*["']([^"']+)["']""")
        private val DIGITS = Regex("""97[89]\d{10}|\d{9}[\dXx]""")

        private fun local(name: String) = name.substringAfter(':')

        private fun decoded(href: String): String = runCatching {
            URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")
        }
            .getOrDefault(href)

        /** [href] as seen from [folder], with its steps up taken. */
        fun join(folder: String, href: String): String {
            val out = ArrayList<String>()
            for (step in (folder.split('/') + href.substringBefore('#').split('/'))) when (step) {
                "",
                "." -> {}
                ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                else -> out += step
            }
            return out.joinToString("/")
        }

        private fun elements(xml: ByteArray): List<Element> {
            val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            // Nothing the file points at outside itself is fetched.
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            builder.setErrorHandler(null)
            val all = builder.parse(ByteArrayInputStream(xml)).getElementsByTagName("*")
            return (0 until all.length).map { all.item(it) as Element }
        }

        /** Where the book's list of parts is, from its container.xml. */
        fun pathIn(container: ByteArray): String? = runCatching {
            elements(container).firstOrNull { local(it.tagName) == "rootfile" }?.getAttribute("full-path")
        }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }

        /** Reads the list of parts. Throws when it isn't one. */
        fun parse(xml: ByteArray): Opf {
            val all = elements(xml)
            fun named(name: String) = all.filter { local(it.tagName) == name }
            val items =
                named("item")
                    .map {
                        Item(
                            it.getAttribute("id"),
                            decoded(it.getAttribute("href")),
                            it.getAttribute("media-type"),
                            it.getAttribute("properties"),
                        )
                    }
                    .associateBy { it.id }
            val spine = named("spine").firstOrNull()
            val meta = named("meta")
            return Opf(
                title = named("title").firstOrNull()?.textContent.orEmpty().trim(),
                author = named("creator").firstOrNull()?.textContent.orEmpty().trim(),
                isbn =
                    named("identifier")
                        .firstNotNullOfOrNull { e ->
                            val said = e.textContent.replace("-", "").replace(" ", "")
                            val about = said + e.getAttribute("opf:scheme")
                            DIGITS.find(said)?.value?.takeIf { "isbn" in about.lowercase() || it.startsWith("97") }
                        }
                        .orEmpty(),
                items = items,
                chapters =
                    named("itemref")
                        .filter { it.getAttribute("linear") != "no" }
                        .mapNotNull { items[it.getAttribute("idref")] }
                        .filter { it.page },
                contents = items[spine?.getAttribute("toc").orEmpty()],
                drawn =
                    meta.any {
                        it.getAttribute("property") == "rendition:layout" && it.textContent.trim() == "pre-paginated"
                    },
                leftward = spine?.getAttribute("page-progression-direction") == "rtl",
                coverName = meta.firstOrNull { it.getAttribute("name") == "cover" }?.getAttribute("content").orEmpty(),
                coverPage =
                    named("reference")
                        .firstOrNull { "cover" in it.getAttribute("type").lowercase() }
                        ?.let { decoded(it.getAttribute("href")).substringBefore('#') }
                        .orEmpty(),
            )
        }
    }
}
