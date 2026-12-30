// v2026.12.30
package art.kquinn.kuebooks

import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/**
 * Books that aren't EPUBs, made into web pages once and then read as those are: Kindle files, FB2, Word, web pages,
 * text.
 */
internal object OtherBooks {
    val kinds = setOf("mobi", "fb2", "docx", "html", "txt")

    private class Kept(
        val title: String,
        val author: String,
        val parts: Int,
        val names: List<String>,
        val at: List<Int>,
        val cover: String?,
    )

    /** Changed when books are to be made again. */
    private const val MADE = 1

    /** Null when it isn't a book that can be read; throws [Locked] when it is another shop's to open. */
    fun open(b: Book, file: File, cache: File): Epub? {
        val dir = File(cache, "made/" + b.id.replace(Regex("[^A-Za-z0-9_-]"), "_"))
        val list = File(dir, "book-$MADE-${file.length()}.json")
        val gson = Gson()
        if (!list.exists()) {
            val made =
                try {
                    make(b.kind, file)
                } catch (e: Locked) {
                    throw e
                } catch (e: Exception) {
                    Report.note("a " + b.kind + " book couldn't be read: " + e)
                    null
                } ?: return null
            if (made.parts.isEmpty()) return null
            dir.deleteRecursively()
            dir.mkdirs()
            made.parts.forEachIndexed { i, p -> File(dir, Made.nameOf(i)).writeText(p) }
            for ((name, bytes) in made.files) File(dir, name).takeIf { it.parentFile == dir }?.writeBytes(bytes)
            val (names, at) = made.contents.unzip()
            list.writeText(gson.toJson(Kept(made.title, made.author, made.parts.size, names, at, made.cover)))
        }
        val k = gson.fromJson(list.readText(), Kept::class.java) ?: return null
        return Epub(
            dir,
            k.title.ifBlank { b.title },
            k.author.ifBlank { b.author },
            (0 until k.parts).map { File(dir, Made.nameOf(it)) },
            k.names.zip(k.at),
            k.cover?.let { File(dir, it) }?.takeIf { it.exists() },
        )
    }

    fun make(kind: String, file: File): Made? =
        when (kind) {
            "mobi" -> Mobi(file.readBytes()).read()
            "fb2" -> file.inputStream().use { Fb2().read(unzipped(it.buffered())) }
            "docx" -> ZipFile(file).use { Word(it).read() }
            "html" -> web(file)
            "txt" -> text(file.readBytes())
            else -> null
        }

    /** The one file in a zip, or the file itself when it isn't one. */
    private fun unzipped(s: InputStream): InputStream {
        s.mark(4)
        val zip = s.read() == 'P'.code && s.read() == 'K'.code
        s.reset()
        return if (zip) ZipInputStream(s).apply { nextEntry } else s
    }

    /** A text book: its chapters by their headings when it has them, else in stretches of about sixty paragraphs. */
    fun text(raw: ByteArray): Made {
        val s = decoded(raw).replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        val paras = s.split(Regex("\n[ \t]*\n+")).map { it.trim('\n') }.filter { it.isNotBlank() }
        val parts = ArrayList<ArrayList<String>>()
        val contents = ArrayList<Pair<String, Int>>()
        for (p in paras) {
            val one = p.trim()
            val heads = one.length < 90 && CHAPTER.matches(one.substringBefore('\n').trim())
            if (parts.isEmpty() || (heads && parts.last().isNotEmpty()) || parts.last().size >= 60)
                parts += ArrayList<String>()
            if (heads) contents += one.replace(Regex("\\s+"), " ") to parts.size - 1
            val words = Mobi.escaped(one).replace("\n", "<br>")
            parts.last() += if (heads) "<h2>$words</h2>" else "<p>$words</p>"
        }
        return Made("", "", parts.map { Mobi.page(it.joinToString("")) }, contents, emptyMap(), null)
    }

    private val CHAPTER =
        Regex(
            "(?i)(chapter|part|book|section|letter|canto|act)\\s+([ivxlc]+|\\d+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\\b.*|(prologue|epilogue|introduction|preface|foreword|afterword|appendix)\\b.{0,40}"
        )

    /** Letters as the file has them: UTF-8 when it is that, else the older Western kind. */
    fun decoded(raw: ByteArray): String {
        if (raw.size > 1 && raw[0] == 0xFF.toByte() && raw[1] == 0xFE.toByte()) return raw.toString(Charsets.UTF_16LE)
        if (raw.size > 1 && raw[0] == 0xFE.toByte() && raw[1] == 0xFF.toByte()) return raw.toString(Charsets.UTF_16BE)
        val s = raw.toString(Charsets.UTF_8)
        return if ('\uFFFD' in s) raw.toString(charset("windows-1252")) else s
    }

    private fun web(file: File): Made {
        val raw = file.readBytes()
        val named =
            Regex("(?i)charset=[\"']?([\\w-]+)").find(String(raw, 0, minOf(raw.size, 2_000), Charsets.ISO_8859_1))
        val s = named?.let { runCatching { raw.toString(charset(it.groupValues[1])) }.getOrNull() } ?: decoded(raw)
        val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(s)?.groupValues?.get(1)?.trim().orEmpty()
        val body =
            s.replace(Regex("(?is)<(script|style|iframe|object|form|noscript)\\b.*?</\\1>"), "")
                .replace(Regex("(?is)^.*?<body[^>]*>"), "")
                .replace(Regex("(?is)</body>.*$"), "")
        val page = Mobi.page(body)
        return Made(
            BookText.lines(title).joinToString(" "),
            "",
            listOf(page),
            Mobi.headed(listOf(page)),
            emptyMap(),
            null,
        )
    }

    fun parse(s: InputStream, to: DefaultHandler) {
        val f = SAXParserFactory.newInstance()
        f.isNamespaceAware = false
        f.isValidating = false
        // Nothing outside the file is ever fetched for it.
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        f.newSAXParser().parse(InputSource(s), to)
    }

    /** An FB2 book: one long file of sections, with its pictures written out as letters at its end. */
    private class Fb2 : DefaultHandler() {
        private val parts = ArrayList<StringBuilder>()
        private val contents = ArrayList<Pair<String, Int>>()
        private val files = LinkedHashMap<String, ByteArray>()
        private val path = ArrayList<String>()
        private val where = HashMap<String, Int>()
        private var title = ""
        private val authors = ArrayList<String>()
        private var author = StringBuilder()
        private var cover: String? = null
        private var picture = ""
        private val letters = StringBuilder()
        private var out: StringBuilder? = null
        private var deep = 0
        private var bodies = 0
        private var heading: StringBuilder? = null

        fun read(s: InputStream): Made {
            parse(s, this)
            val done = parts.map { p ->
                Mobi.page(
                    p.toString().replace(LINK) { m ->
                        "href=\"" +
                            where[m.groupValues[1]]?.let { Made.nameOf(it) }.orEmpty() +
                            "#" +
                            m.groupValues[1] +
                            "\""
                    }
                )
            }
            return Made(title.trim(), authors.joinToString(", "), done, contents, files, cover?.let(::name))
        }

        private fun name(id: String) = "picture-" + id.replace(Regex("[^A-Za-z0-9._-]"), "_")

        private fun Attributes.link(): String =
            (0 until length).firstOrNull { getQName(it).substringAfter(':') == "href" }?.let { getValue(it) }.orEmpty()

        private fun next() {
            if (out == null || out!!.isNotEmpty()) parts += StringBuilder()
            out = parts.last()
        }

        override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
            val t = q.substringAfter(':').lowercase()
            path += t
            val id = a.getValue("id")?.let { Mobi.escaped(it) }
            if (t == "binary") {
                picture = a.getValue("id").orEmpty()
                letters.clear()
            }
            if (t == "image" && "coverpage" in path && cover == null) cover = a.link().removePrefix("#")
            if (t == "author" && "title-info" in path) author = StringBuilder()
            if (t == "body") {
                bodies++
                deep = 0
                next()
            }
            val o = out
            if ("body" !in path || o == null) return
            if (t == "section") {
                deep++
                // The first levels of a book are its parts and chapters; notes at the end stay together.
                if (deep <= 2 && bodies == 1) next()
            }
            val to = out!!
            if (id != null) where[id] = parts.size - 1
            val mark = if (id != null) " id=\"$id\"" else ""
            when (t) {
                "title" -> {
                    heading = StringBuilder()
                    to.append(if (deep <= 1) "<h2$mark>" else "<h3$mark>")
                }
                "p",
                "v",
                "subtitle",
                "text-author" ->
                    if ("title" in path) {
                        if (heading?.isNotEmpty() == true) {
                            to.append("<br>")
                            heading?.append(' ')
                        }
                    } else
                        to.append(
                            if (t == "subtitle") "<h4$mark>"
                            else if (t == "text-author") "<p$mark style=\"text-align:right\">" else "<p$mark>"
                        )
                "image" ->
                    a.link().removePrefix("#").let {
                        if (it.isNotEmpty()) to.append("<img src=\"").append(name(it)).append("\">")
                    }
                "a" ->
                    to.append(if (a.getValue("type") == "note") "<a epub:type=\"noteref\" " else "<a ")
                        .append("href=\"")
                        .append(Mobi.escaped(a.link()))
                        .append("\">")
                "empty-line" -> to.append("<p>&nbsp;</p>")
                else -> TAGS[t]?.let { to.append("<$it$mark>") } ?: if (id != null) to.append("<a$mark></a>") else {}
            }
        }

        override fun characters(c: CharArray, from: Int, n: Int) {
            val t = path.lastOrNull() ?: return
            if (t == "binary") {
                letters.append(c, from, n)
                return
            }
            if ("title-info" in path) {
                if (t == "book-title") title += String(c, from, n)
                if (t in NAMES && "author" in path) author.append(c, from, n).append(' ')
                return
            }
            if ("body" !in path) return
            val s = String(c, from, n)
            if ("title" in path) heading?.append(s)
            if (s.isNotBlank() || t in WORDS) out?.append(Mobi.escaped(s))
        }

        override fun endElement(uri: String?, local: String?, q: String) {
            val t = q.substringAfter(':').lowercase()
            if (t == "binary" && picture.isNotEmpty())
                runCatching { files[name(picture)] = Base64.getMimeDecoder().decode(letters.toString()) }
            if (t == "author" && "title-info" in path)
                author.toString().trim().replace(Regex("\\s+"), " ").let { if (it.isNotEmpty()) authors += it }
            val to = out
            if ("body" in path && to != null)
                when (t) {
                    "title" -> {
                        to.append(if (deep <= 1) "</h2>" else "</h3>")
                        val h = heading?.toString()?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
                        if (h.isNotEmpty() && deep <= 2 && contents.lastOrNull()?.second != parts.size - 1)
                            contents += h to parts.size - 1
                        heading = null
                    }
                    "p",
                    "v",
                    "text-author" -> if ("title" !in path) to.append("</p>")
                    "subtitle" -> if ("title" !in path) to.append("</h4>")
                    "a" -> to.append("</a>")
                    "section" -> {
                        deep--
                        // What comes after a chapter that was cut off isn't put into it.
                        if (deep < 2 && bodies == 1) next()
                    }
                    else -> TAGS[t]?.let { to.append("</$it>") }
                }
            path.removeAt(path.size - 1)
        }

        private companion object {
            val LINK = Regex("href=\"#([^\"]+)\"")
            val NAMES = setOf("first-name", "middle-name", "last-name", "nickname")
            val WORDS =
                setOf(
                    "p",
                    "v",
                    "subtitle",
                    "text-author",
                    "emphasis",
                    "strong",
                    "a",
                    "style",
                    "sub",
                    "sup",
                    "code",
                    "strikethrough",
                    "td",
                    "th",
                    "date",
                )
            val TAGS =
                mapOf(
                    "emphasis" to "em",
                    "strong" to "strong",
                    "strikethrough" to "s",
                    "sub" to "sub",
                    "sup" to "sup",
                    "code" to "code",
                    "epigraph" to "blockquote",
                    "cite" to "blockquote",
                    "poem" to "blockquote",
                    "stanza" to "div",
                    "annotation" to "blockquote",
                    "table" to "table",
                    "tr" to "tr",
                    "td" to "td",
                    "th" to "th",
                )
        }
    }

    /** A Word document: its paragraphs, headings, lists, tables, pictures and footnotes. */
    private class Word(private val zip: ZipFile) {
        private val files = LinkedHashMap<String, ByteArray>()

        private fun entry(name: String): InputStream? = zip.getEntry(name)?.let { zip.getInputStream(it) }

        private inner class Said(
            val links: Map<String, String>,
            val levels: Map<String, Int>,
            val notes: Map<String, String>,
        ) : DefaultHandler() {
            /** Each paragraph or table, and how high a heading it is (0 for none). */
            val blocks = ArrayList<Pair<String, Int>>()
            private val out = StringBuilder()
            private val run = StringBuilder()
            private var level = 0
            private var list = false
            private var centre = false
            private var bold = false
            private var slant = false
            private var line = false
            private var raise = ""
            private var inRun = false
            private var words = false
            private var tables = 0
            private var href = ""
            val byId = HashMap<String, String>()
            private var note = ""

            private fun on(a: Attributes) = a.getValue("w:val").let { it != "0" && it != "false" && it != "none" }

            override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                when (q) {
                    "w:footnote",
                    "w:endnote" -> {
                        note = a.getValue("w:id").orEmpty()
                        blocks.clear()
                    }
                    "w:tbl" -> {
                        tables++
                        out.append("<table>")
                    }
                    "w:tr" -> out.append("<tr>")
                    "w:tc" -> out.append("<td>")
                    "w:p" -> {
                        if (tables == 0) out.clear()
                        level = 0
                        list = false
                        centre = false
                    }
                    "w:pStyle" -> level = levels[a.getValue("w:val")] ?: 0
                    "w:numPr" -> list = true
                    "w:jc" -> centre = a.getValue("w:val") == "center"
                    "w:hyperlink" -> {
                        href = links[a.getValue("r:id")].orEmpty()
                        if (href.isNotEmpty()) out.append("<a href=\"").append(Mobi.escaped(href)).append("\">")
                    }
                    "w:r" -> {
                        inRun = true
                        bold = false
                        slant = false
                        line = false
                        raise = ""
                        run.clear()
                    }
                    "w:b" -> if (inRun) bold = on(a)
                    "w:i" -> if (inRun) slant = on(a)
                    "w:u" -> if (inRun) line = on(a)
                    "w:vertAlign" ->
                        raise =
                            when (a.getValue("w:val")) {
                                "superscript" -> "sup"
                                "subscript" -> "sub"
                                else -> ""
                            }
                    "w:t" -> words = true
                    "w:tab" -> if (inRun) run.append(' ')
                    "w:br" -> if (inRun && a.getValue("w:type") != "page") run.append("<br>")
                    "w:footnoteReference",
                    "w:endnoteReference" -> {
                        val id = a.getValue("w:id").orEmpty()
                        if (id in notes)
                            run.append("<a epub:type=\"noteref\" href=\"NOTES#note$id\"><sup>$id</sup></a>")
                    }
                    "a:blip" ->
                        links[a.getValue("r:embed")]?.let { to ->
                            val name = "picture-" + to.substringAfterLast('/')
                            if (name !in files)
                                entry("word/" + to.removePrefix("/word/"))?.use { files[name] = it.readBytes() }
                            if (name in files) run.append("<img src=\"").append(Mobi.escaped(name)).append("\">")
                        }
                }
            }

            override fun characters(c: CharArray, from: Int, n: Int) {
                if (words) run.append(Mobi.escaped(String(c, from, n)))
            }

            override fun endElement(uri: String?, local: String?, q: String) {
                when (q) {
                    "w:t" -> words = false
                    "w:r" -> {
                        inRun = false
                        if (run.isEmpty()) return
                        var s = run.toString()
                        if (level == 0) {
                            if (bold) s = "<b>$s</b>"
                            if (slant) s = "<i>$s</i>"
                            if (line) s = "<u>$s</u>"
                        }
                        if (raise.isNotEmpty()) s = "<$raise>$s</$raise>"
                        out.append(s)
                    }
                    "w:hyperlink" ->
                        if (href.isNotEmpty()) {
                            out.append("</a>")
                            href = ""
                        }
                    "w:tc" -> out.append("</td>")
                    "w:tr" -> out.append("</tr>")
                    "w:tbl" -> {
                        out.append("</table>")
                        if (--tables == 0) blocks += out.toString() to 0
                    }
                    "w:p" ->
                        if (tables > 0) out.append("<br>")
                        else if (out.isNotBlank()) {
                            val t = if (level > 0) "h" + level.coerceAtMost(6) else if (list) "li" else "p"
                            val css = if (centre) " style=\"text-align:center\"" else ""
                            blocks += "<$t$css>$out</$t>" to level
                        }
                    "w:footnote",
                    "w:endnote" -> byId[note] = blocks.joinToString("") { it.first }
                }
            }
        }

        fun read(): Made {
            val links = HashMap<String, String>()
            entry("word/_rels/document.xml.rels")?.use { s ->
                parse(
                    s,
                    object : DefaultHandler() {
                        override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                            if (q == "Relationship") links[a.getValue("Id")] = a.getValue("Target").orEmpty()
                        }
                    },
                )
            }
            // Which of the document's own styles are headings, and how high.
            val levels = HashMap<String, Int>()
            entry("word/styles.xml")?.use { s ->
                parse(
                    s,
                    object : DefaultHandler() {
                        var id = ""

                        override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                            when (q) {
                                "w:style" -> id = a.getValue("w:styleId").orEmpty()
                                "w:name" -> {
                                    val n = a.getValue("w:val").orEmpty().lowercase()
                                    if (n == "title") levels[id] = 1
                                    Regex("heading (\\d)").matchEntire(n)?.let {
                                        levels[id] = it.groupValues[1].toInt()
                                    }
                                }
                                "w:outlineLvl" ->
                                    a.getValue("w:val")?.toIntOrNull()?.let {
                                        if (it < 6) levels.putIfAbsent(id, it + 1)
                                    }
                            }
                        }
                    },
                )
            }
            val notes = HashMap<String, String>()
            entry("word/footnotes.xml")?.use { s ->
                notes +=
                    Said(emptyMap(), emptyMap(), emptyMap()).also { parse(s, it) }.byId.filterValues { it.isNotBlank() }
            }
            val said = Said(links, levels, notes)
            (entry("word/document.xml") ?: return Made("", "", emptyList(), emptyList(), emptyMap(), null)).use {
                parse(it, said)
            }
            // Cut at its highest headings when there are a few of them, and where it goes on long without.
            val top = (1..3).firstOrNull { l -> said.blocks.count { it.second == l } > 1 } ?: 1
            val parts = ArrayList<StringBuilder>()
            val contents = ArrayList<Pair<String, Int>>()
            var n = 0
            for ((html, level) in said.blocks) {
                if (parts.isEmpty() || (level in 1..top && n > 0) || n >= 150) {
                    parts += StringBuilder()
                    n = 0
                }
                n++
                if (level in 1..top + 1)
                    BookText.lines(html).joinToString(" ").let { if (it.isNotBlank()) contents += it to parts.size - 1 }
                parts.last().append(html)
            }
            if (notes.isNotEmpty()) {
                parts += StringBuilder("<h2>Notes</h2>")
                for ((id, words) in notes.entries.sortedBy { it.key.toIntOrNull() ?: 0 }) parts
                    .last()
                    .append("<div id=\"note$id\">")
                    .append(words)
                    .append("</div>")
                contents += "Notes" to parts.size - 1
            }
            var title = ""
            var author = ""
            entry("docProps/core.xml")?.use { s ->
                parse(
                    s,
                    object : DefaultHandler() {
                        var q = ""

                        override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                            this.q = q
                        }

                        override fun characters(c: CharArray, from: Int, n: Int) {
                            if (q == "dc:title") title += String(c, from, n)
                            if (q == "dc:creator") author += String(c, from, n)
                        }

                        override fun endElement(uri: String?, local: String?, q: String) {
                            this.q = ""
                        }
                    },
                )
            }
            val last = Made.nameOf(parts.size - 1)
            return Made(
                title.trim(),
                author.trim(),
                parts.map { Mobi.page(it.toString().replace("href=\"NOTES#", "href=\"$last#")) },
                contents,
                files,
                null,
            )
        }
    }
}
