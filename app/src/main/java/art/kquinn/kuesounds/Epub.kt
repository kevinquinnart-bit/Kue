// v2026.12.24
package art.kquinn.kuesounds

import android.util.Xml
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser

/**
 * An EPUB opened for reading: unpacked once into the phone's cache, its chapters in reading order, the contents list
 * with each entry's chapter, the title, author and cover from inside the book.
 */
class Epub(
    val dir: File,
    val title: String,
    val author: String,
    val chapters: List<File>,
    val toc: List<Pair<String, Int>>,
    val cover: File?,
) {
    companion object {
        /** Unpacks [file] (once) and reads it. Null when it isn't a book KueSounds can read. */
        fun open(id: String, file: File, cache: File): Epub? = runCatching {
            val dir = File(cache, "epub/" + id.replace(Regex("[^A-Za-z0-9_-]"), "_"))
            val marker = File(dir, ".kue-" + file.length())
            if (!marker.exists()) {
                dir.deleteRecursively()
                dir.mkdirs()
                unzip(file, dir)
                marker.createNewFile()
            }
            read(dir)
        }
            .getOrNull()

        fun unzip(file: File, dir: File) {
            val root = dir.canonicalPath + File.separator
            ZipFile(file).use { z ->
                for (e in z.entries()) {
                    val out = File(dir, e.name)
                    // Never outside the book's own folder.
                    if (!out.canonicalPath.startsWith(root)) continue
                    if (e.isDirectory) {
                        out.mkdirs()
                        continue
                    }
                    out.parentFile?.mkdirs()
                    z.getInputStream(e).use { i -> out.outputStream().use { i.copyTo(it) } }
                }
            }
        }

        private fun parser(f: File): XmlPullParser =
            Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(f.inputStream().reader(Charsets.UTF_8))
            }

        private fun local(name: String) = name.substringAfter(':')

        fun read(dir: File): Epub? {
            val container = File(dir, "META-INF/container.xml")
            var opfPath = ""
            if (container.exists()) {
                val p = parser(container)
                while (p.next() != XmlPullParser.END_DOCUMENT) {
                    if (p.eventType == XmlPullParser.START_TAG && local(p.name) == "rootfile") {
                        opfPath = p.getAttributeValue(null, "full-path").orEmpty()
                        break
                    }
                }
            }
            val opf =
                if (opfPath.isNotEmpty()) File(dir, opfPath)
                else dir.walkTopDown().firstOrNull { it.extension.equals("opf", true) } ?: return null
            if (!opf.exists()) return null
            val base = opf.parentFile ?: dir
            data class Item(val href: String, val type: String, val props: String)
            val items = HashMap<String, Item>()
            val spine = ArrayList<String>()
            var title = ""
            var author = ""
            var coverId = ""
            var tocId = ""
            val p = parser(opf)
            var text: String? = null
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG ->
                        when (local(p.name)) {
                            "item" ->
                                items[p.getAttributeValue(null, "id").orEmpty()] =
                                    Item(
                                        URLDecoder.decode(
                                            p.getAttributeValue(null, "href").orEmpty().replace("+", "%2B"),
                                            "UTF-8",
                                        ),
                                        p.getAttributeValue(null, "media-type").orEmpty(),
                                        p.getAttributeValue(null, "properties").orEmpty(),
                                    )
                            "itemref" ->
                                if (p.getAttributeValue(null, "linear") != "no")
                                    spine += p.getAttributeValue(null, "idref").orEmpty()
                            "spine" -> tocId = p.getAttributeValue(null, "toc").orEmpty()
                            "meta" ->
                                if (p.getAttributeValue(null, "name") == "cover")
                                    coverId = p.getAttributeValue(null, "content").orEmpty()
                            "title",
                            "creator" -> text = local(p.name)
                        }
                    XmlPullParser.TEXT -> {
                        if (text == "title" && title.isEmpty()) title = p.text.trim()
                        if (text == "creator" && author.isEmpty()) author = p.text.trim()
                    }
                    XmlPullParser.END_TAG -> text = null
                }
            }
            val chapters =
                spine
                    .mapNotNull { items[it] }
                    .filter { it.type.contains("html") }
                    .map { File(base, it.href) }
                    .filter { it.exists() }
            if (chapters.isEmpty()) return null
            val coverItem =
                items.values.firstOrNull { it.props.contains("cover-image") }
                    ?: items[coverId]?.takeIf { it.type.startsWith("image/") }
            val cover = coverItem?.let { File(base, it.href) }?.takeIf { it.exists() }
            val index = chapters.withIndex().associate { (i, f) -> f.canonicalPath to i }
            fun chapterOf(from: File, href: String): Int? =
                index[File(from.parentFile ?: base, href.substringBefore('#')).canonicalPath]
            // The contents: EPUB 3's list (nav), else EPUB 2's (toc.ncx).
            val toc = ArrayList<Pair<String, Int>>()
            items.values
                .firstOrNull { it.props.contains("nav") }
                ?.let { File(base, it.href) }
                ?.takeIf { it.exists() }
                ?.let { nav ->
                    runCatching {
                        val q = parser(nav)
                        var inToc = false
                        var href = ""
                        val words = StringBuilder()
                        var inA = false
                        while (q.next() != XmlPullParser.END_DOCUMENT) {
                            when (q.eventType) {
                                XmlPullParser.START_TAG ->
                                    when (local(q.name)) {
                                        "nav" ->
                                            inToc = (q.getAttributeValue(null, "epub:type") ?: "toc").contains("toc")
                                        "a" ->
                                            if (inToc) {
                                                inA = true
                                                href = q.getAttributeValue(null, "href").orEmpty()
                                                words.clear()
                                            }
                                    }
                                XmlPullParser.TEXT -> if (inA) words.append(q.text)
                                XmlPullParser.END_TAG ->
                                    when (local(q.name)) {
                                        "a" ->
                                            if (inA) {
                                                inA = false
                                                chapterOf(nav, href)?.let {
                                                    toc += words.toString().trim().replace(Regex("\\s+"), " ") to it
                                                }
                                            }
                                        "nav" -> if (inToc && toc.isNotEmpty()) inToc = false
                                    }
                            }
                        }
                    }
                }
            if (toc.isEmpty())
                items[tocId]
                    ?.let { File(base, it.href) }
                    ?.takeIf { it.exists() }
                    ?.let { ncx ->
                        runCatching {
                            val q = parser(ncx)
                            var label = ""
                            var inText = false
                            while (q.next() != XmlPullParser.END_DOCUMENT) {
                                when (q.eventType) {
                                    XmlPullParser.START_TAG ->
                                        when (local(q.name)) {
                                            "text" -> inText = true
                                            "content" ->
                                                chapterOf(ncx, q.getAttributeValue(null, "src").orEmpty())?.let {
                                                    toc += label.trim() to it
                                                }
                                        }
                                    XmlPullParser.TEXT -> if (inText) label = q.text
                                    XmlPullParser.END_TAG -> if (local(q.name) == "text") inText = false
                                }
                            }
                        }
                    }
            return Epub(
                dir,
                title,
                author,
                chapters,
                toc.filter { it.first.isNotEmpty() }.distinctBy { it.second to it.first },
                cover,
            )
        }
    }

    /** The name of chapter [i]: from the contents, else "Part i". */
    fun nameOf(i: Int): String = toc.lastOrNull { it.second <= i }?.first ?: ("Part " + (i + 1))
}
