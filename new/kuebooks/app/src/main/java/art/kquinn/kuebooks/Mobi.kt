// v2026.12.30.2
package art.kquinn.kuebooks

import java.io.ByteArrayOutputStream

/** A book of another kind made into web pages, for the ebook reader. */
class Made(
    val title: String,
    val author: String,
    /** The words, a web page for each chapter. */
    val parts: List<String>,
    /** The contents: a name, and the part it is in. */
    val contents: List<Pair<String, Int>>,
    /** Pictures and styles the pages use, by the name they are used under. */
    val files: Map<String, ByteArray>,
    val cover: String?,
) {
    companion object {
        /** The name of the file part [i] is kept in. */
        fun nameOf(i: Int) = "part%04d.html".format(i)
    }
}

/** The book is locked to its seller's own apps. */
class Locked : Exception()

/**
 * A Kindle or Mobipocket book file (MOBI, AZW, AZW3, PRC) read into web pages. Such a file is a row of records: one
 * that says how the rest are to be read, the words pressed small in some, and the pictures. A newer one has its words
 * cut up into skeletons and what goes into them (KF8); many have the book in both ways, and the newer is taken.
 */
internal class Mobi(private val all: ByteArray) {
    private val records: IntArray

    init {
        val n = u16(all, 76)
        records = IntArray(n + 1) { if (it < n) u32(all, 78 + 8 * it) else all.size }
        require(n > 1 && (0 until n).all { records[it] in 78..records[it + 1] }) { "not a book of this kind" }
    }

    private fun record(i: Int): ByteArray =
        if (i !in 0 until records.size - 1) ByteArray(0) else all.copyOfRange(records[i], records[i + 1])

    /** What the record at the head of the book, number [at], says of it. */
    private inner class Head(val at: Int) {
        val r = record(at)
        val packed = u16(r, 0)
        val texts = u16(r, 8)
        val locked = u16(r, 12) != 0
        val full = r.size > 20 && ascii(r, 16, 4) == "MOBI"
        val long = if (full) u32(r, 20) else 0
        val version = if (full) u32(r, 36) else 0
        val letters = if (full && u32(r, 28) == 65001) Charsets.UTF_8 else charset("windows-1252")
        val pictures = if (full) u32(r, 108) else NONE
        val huff = if (full) u32(r, 112) else 0
        val huffs = if (full) u32(r, 116) else 0
        val extras = if (long >= 228 && r.size > 243) u16(r, 242) else 0
        val contents = if (long >= 232 && r.size > 247) u32(r, 244) else NONE
        val name =
            if (full)
                String(
                    r,
                    u32(r, 84).coerceIn(0, r.size),
                    u32(r, 88).coerceIn(0, 2_000).coerceAtMost(r.size - u32(r, 84).coerceIn(0, r.size)),
                    letters,
                )
            else ""

        /** What is told of the book beside: its author, title and cover, by number. */
        val told: Map<Int, ByteArray> = buildMap {
            var p = 16 + long
            if (!full || u32(r, 128) and 0x40 == 0 || p + 12 > r.size || ascii(r, p, 4) != "EXTH") return@buildMap
            val n = u32(r, p + 8)
            p += 12
            repeat(n) {
                if (p + 8 > r.size) return@buildMap
                val size = u32(r, p + 4)
                if (size < 8 || p + size > r.size) return@buildMap
                val key = u32(r, p)
                // More than one author, each told of by itself.
                if (key == AUTHOR && key in this)
                    put(key, getValue(key) + ", ".toByteArray() + r.copyOfRange(p + 8, p + size))
                else if (key !in this) put(key, r.copyOfRange(p + 8, p + size))
                p += size
            }
        }

        fun words(key: Int): String = told[key]?.let { String(it, letters) }.orEmpty().trim()

        fun number(key: Int): Int = told[key]?.takeIf { it.size == 4 }?.let { u32(it, 0) } ?: NONE
    }

    fun read(): Made {
        val first = Head(0)
        val second = first.number(NEWER).takeIf { it != NONE && it in 1 until records.size - 1 }?.let { Head(it) }
        val head = second?.takeIf { it.full && it.version == 8 } ?: first
        if (head.locked) throw Locked()
        val raw = words(head)
        // Pictures are counted from the first of them in the whole file.
        val base = first.pictures.takeIf { it != NONE && it > 0 } ?: head.pictures
        val used = LinkedHashMap<String, ByteArray>()
        fun picture(n: Int): String? {
            if (base == NONE || n < 1) return null
            val at = base + n - 1
            val end = kindOf(at) ?: return null
            val name = "picture%05d.%s".format(n, end)
            if (name !in used) used[name] = record(at)
            return name
        }
        val made =
            when {
                !head.full -> Pages(listOf(plain(String(raw, head.letters))), emptyList())
                head.version == 8 -> newer(head, raw, used, ::picture)
                else -> older(head, raw, ::picture)
            }
        val cover = first.number(COVER).takeIf { it != NONE }?.let { picture(it + 1) }
        val title = first.words(TITLE).ifEmpty { first.name.trim() }
        return Made(title, first.words(AUTHOR), made.parts, made.contents, used, cover)
    }

    private class Pages(val parts: List<String>, val contents: List<Pair<String, Int>>)

    /** Which kind of picture record [i] is, by how it begins; null when it is none. */
    private fun kindOf(i: Int): String? {
        if (i !in 0 until records.size - 1 || records[i + 1] - records[i] < 12) return null
        val p = records[i]
        return when {
            all[p] == 0xFF.toByte() && all[p + 1] == 0xD8.toByte() -> "jpg"
            ascii(all, p + 1, 3) == "PNG" -> "png"
            ascii(all, p, 3) == "GIF" -> "gif"
            ascii(all, p, 4) == "RIFF" && ascii(all, p + 8, 4) == "WEBP" -> "webp"
            ascii(all, p, 2) == "BM" -> "bmp"
            else -> null
        }
    }

    // The words, as they were before they were pressed

    private fun words(h: Head): ByteArray {
        val out = ByteArrayOutputStream()
        val huff = if (h.packed == HUFF) Huff((0 until h.huffs).map { record(h.at + h.huff + it) }) else null
        for (i in 1..h.texts) {
            val r = trimmed(record(h.at + i), h.extras)
            when (h.packed) {
                1 -> out.write(r)
                2 -> out.write(unpressed(r))
                HUFF -> out.write(huff!!.unpack(r))
                else -> error("pressed in an unknown way")
            }
        }
        return out.toByteArray()
    }

    /** A record of words without what is hung on its end. */
    private fun trimmed(r: ByteArray, extras: Int): ByteArray {
        var end = r.size
        repeat(Integer.bitCount(extras shr 1)) {
            var n = 0
            for (i in maxOf(0, end - 4) until end) {
                val v = r[i].toInt() and 0xFF
                if (v and 0x80 != 0) n = 0
                n = (n shl 7) or (v and 0x7F)
            }
            end = (end - n).coerceAtLeast(0)
        }
        if (extras and 1 != 0 && end > 0) end = (end - (r[end - 1].toInt() and 3) - 1).coerceAtLeast(0)
        return if (end == r.size) r else r.copyOf(end)
    }

    /** The usual way of pressing: letters said before are told of by how far back they are. */
    private fun unpressed(r: ByteArray): ByteArray {
        var out = ByteArray(8_192)
        var n = 0
        fun put(b: Int) {
            if (n == out.size) out = out.copyOf(n * 2)
            out[n++] = b.toByte()
        }
        var i = 0
        while (i < r.size) {
            val c = r[i++].toInt() and 0xFF
            when {
                c in 1..8 -> repeat(c) { if (i < r.size) put(r[i++].toInt()) }
                c < 0x80 -> put(c)
                c >= 0xC0 -> {
                    put(' '.code)
                    put(c xor 0x80)
                }
                i < r.size -> {
                    val pair = (c shl 8) or (r[i++].toInt() and 0xFF)
                    val back = pair shr 3 and 0x7FF
                    if (back in 1..n) repeat((pair and 7) + 3) { put(out[n - back].toInt()) }
                }
            }
        }
        return out.copyOf(n)
    }

    /** The other way: a book of phrases, and codes of different lengths for them. */
    private class Huff(all: List<ByteArray>) {
        private val short = LongArray(256)
        private val least = LongArray(33)
        private val most = LongArray(33)
        private val phrases = ArrayList<ByteArray?>()
        private val whole = ArrayList<Boolean>()

        init {
            val h = all.first()
            require(ascii(h, 0, 4) == "HUFF")
            val a = u32(h, 8)
            val b = u32(h, 12)
            for (i in 0 until 256) short[i] = u32(h, a + 4 * i).toLong() and 0xFFFFFFFFL
            for (i in 1..32) {
                least[i] = (u32(h, b + 8 * (i - 1)).toLong() and 0xFFFFFFFFL) shl (32 - i)
                most[i] = (((u32(h, b + 8 * (i - 1) + 4).toLong() and 0xFFFFFFFFL) + 1) shl (32 - i)) - 1
            }
            for (c in all.drop(1)) {
                require(ascii(c, 0, 4) == "CDIC")
                val n = minOf(1 shl u32(c, 12), u32(c, 8) - phrases.size)
                for (i in 0 until n) {
                    val at = 16 + u16(c, 16 + 2 * i)
                    val size = u16(c, at)
                    phrases += c.copyOfRange(at + 2, at + 2 + (size and 0x7FFF))
                    whole += size and 0x8000 != 0
                }
            }
        }

        fun unpack(r: ByteArray, deep: Int = 0): ByteArray {
            require(deep < 40)
            val out = ByteArrayOutputStream()
            var left = r.size * 8
            var bit = 0
            while (true) {
                // The next 32 bits.
                var code = 0L
                val from = bit shr 3
                for (k in 0 until 5) code = (code shl 8) or (r.getOrElse(from + k) { 0 }.toLong() and 0xFF)
                code = code shr (8 - (bit and 7)) and 0xFFFFFFFFL
                val said = short[(code shr 24).toInt()]
                var size = (said and 0x1F).toInt()
                val top: Long
                if (said and 0x80 != 0L) top = (((said shr 8) + 1) shl (32 - size)) - 1
                else {
                    while (size < 32 && code < least[size]) size++
                    top = most[size]
                }
                if (size == 0) break
                bit += size
                left -= size
                if (left < 0) break
                val n = ((top - code) shr (32 - size)).toInt()
                if (n !in phrases.indices) break
                if (!whole[n]) {
                    val packed = phrases[n] ?: break
                    phrases[n] = null
                    phrases[n] = unpack(packed, deep + 1)
                    whole[n] = true
                }
                out.write(phrases[n] ?: break)
            }
            return out.toByteArray()
        }
    }

    // The tables a book has of its parts

    /** A line of a table: its name, and the numbers it holds under each tag. */
    private class Row(val name: String, val has: Map<Int, List<Int>>) {
        fun get(tag: Int, i: Int = 0): Int? = has[tag]?.getOrNull(i)
    }

    private class Table(val rows: List<Row>, val names: Map<Int, ByteArray>)

    private fun table(at: Int): Table {
        val head = record(at)
        if (head.size < 56 || ascii(head, 0, 4) != "INDX") return Table(emptyList(), emptyMap())
        val count = u32(head, 24)
        val names = HashMap<Int, ByteArray>()
        for (j in 0 until u32(head, 52)) {
            val r = record(at + count + 1 + j)
            var p = 0
            while (p < r.size && r[p].toInt() != 0) {
                val start = p
                val (size, used) = number(r, p)
                p += used
                if (p + size > r.size) break
                names[start + j * 0x10000] = r.copyOfRange(p, p + size)
                p += size
            }
        }
        val tags = u32(head, 4)
        if (tags + 12 > head.size || ascii(head, tags, 4) != "TAGX") return Table(emptyList(), names)
        val controls = u32(head, tags + 8)
        val marks =
            (tags + 12 until tags + u32(head, tags + 4) step 4).map { p ->
                IntArray(4) { head[p + it].toInt() and 0xFF }
            }
        val rows = ArrayList<Row>()
        for (i in at + 1..at + count) {
            val r = record(i)
            if (r.size < 28) continue
            val list = u32(r, 20)
            val n = u32(r, 24)
            for (j in 0 until n) {
                val from = u16(r, list + 4 + 2 * j)
                val size = r[from].toInt() and 0xFF
                rows += Row(String(r, from + 1, size, Charsets.UTF_8), held(r, from + 1 + size, controls, marks))
            }
        }
        return Table(rows, names)
    }

    private fun held(r: ByteArray, at: Int, controls: Int, marks: List<IntArray>): Map<Int, List<Int>> {
        class Tag(val id: Int, val times: Int, val bytes: Int, val each: Int)
        val tags = ArrayList<Tag>()
        var control = 0
        var p = at + controls
        for ((id, each, mask, end) in marks) {
            if (end == 1) {
                control++
                continue
            }
            val v = r[at + control].toInt() and mask
            if (v == 0) continue
            if (v != mask) tags += Tag(id, v shr Integer.numberOfTrailingZeros(mask), 0, each)
            else if (Integer.bitCount(mask) == 1) tags += Tag(id, 1, 0, each)
            else {
                val (n, used) = number(r, p)
                p += used
                tags += Tag(id, 0, n, each)
            }
        }
        val out = HashMap<Int, List<Int>>()
        for (t in tags) {
            val values = ArrayList<Int>()
            val stop = p + t.bytes
            while (p < r.size && (if (t.times > 0) values.size < t.times * t.each else p < stop)) {
                val (n, used) = number(r, p)
                p += used
                values += n
            }
            out[t.id] = values
        }
        return out
    }

    /** A number as long as it needs to be, and how many bytes that was. */
    private fun number(r: ByteArray, at: Int): Pair<Int, Int> {
        var v = 0
        var n = 0
        while (at + n < r.size) {
            val b = r[at + n++].toInt() and 0xFF
            v = (v shl 7) or (b and 0x7F)
            if (b and 0x80 != 0) break
        }
        return v to n
    }

    // The older kind: one long page

    private fun older(h: Head, raw: ByteArray, picture: (Int) -> String?): Pages {
        val text = String(raw, Charsets.ISO_8859_1)
        val listed = table(h.at + h.contents).takeIf { h.contents != NONE && h.contents > 0 }
        val entries =
            listed?.rows.orEmpty().mapNotNull { row ->
                val name = listed!!.names[row.get(3) ?: -1]?.let { String(it, h.letters) } ?: return@mapNotNull null
                (row.get(1) ?: return@mapNotNull null) to name.trim()
            }
        val targets = FILEPOS.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toMutableSet()
        targets += entries.map { it.first }
        val marked = StringBuilder(text.length + targets.size * 24)
        var from = 0
        for (t in targets.filter { it in 0..text.length }.sorted()) {
            // Not in the middle of a tag.
            var at = t
            val open = text.lastIndexOf('<', (at - 1).coerceAtLeast(0))
            if (open >= 0 && at > 0 && text.lastIndexOf('>', at - 1) < open) at = open
            at = at.coerceAtLeast(from)
            marked.append(text, from, at).append("<a id=\"at").append(t).append("\"></a>")
            from = at
        }
        marked.append(text, from, text.length)
        val whole = String(marked.toString().toByteArray(Charsets.ISO_8859_1), h.letters)
        val body =
            whole
                .replace(Regex("(?is)^.*?<body[^>]*>"), "")
                .replace(Regex("(?is)</?(html|body|head|guide|reference)\\b[^>]*>"), "")
        val parts =
            body.split(PAGE_BREAK).flatMap(::shorter).filter { it.replace(TAG, "").isNotBlank() || "<img" in it }
        val where = HashMap<String, Int>()
        for ((i, p) in parts.withIndex()) for (m in AT.findAll(p)) where.putIfAbsent(m.groupValues[1], i)
        val done = parts.map { p ->
            var x =
                p.replace(Regex("(?i)<a\\b[^>]*?filepos=[\"']?0*(\\d+)[^>]*>")) { m ->
                    val to = m.groupValues[1].ifEmpty { "0" }
                    "<a href=\"" + where["at$to"]?.let { Made.nameOf(it) }.orEmpty() + "#at" + to + "\">"
                }
            x =
                x.replace(Regex("(?i)<img\\b[^>]*?recindex=[\"']?0*(\\d+)[^>]*>")) { m ->
                    picture(m.groupValues[1].toIntOrNull() ?: 0)?.let { "<img src=\"$it\">" }.orEmpty()
                }
            // Space above, and how far in the first line begins, as this kind says them.
            x =
                x.replace(Regex("(?i)<(p|div|blockquote|h[1-6])\\b([^>]*)>")) { m ->
                    val has = m.groupValues[2]
                    val css =
                        listOfNotNull(
                            size(has, "height")?.let { "margin-top:$it" },
                            size(has, "width")?.let { "text-indent:$it" },
                        )
                    if (css.isEmpty()) m.value
                    else "<" + m.groupValues[1] + has.replace(SIZED, "") + " style=\"" + css.joinToString(";") + "\">"
                }
            page(x.replace(Regex("(?i)</?mbp:[^>]*>"), ""))
        }
        val contents = entries.mapNotNull { (at, name) -> where["at$at"]?.let { name to it } }
        return Pages(done, contents.ifEmpty { headed(done) })
    }

    private fun size(tag: String, name: String): String? =
        Regex("(?i)\\b$name=[\"']?(-?[\\d.]+(?:em|pt|px|%)?)")
            .find(tag)
            ?.groupValues
            ?.get(1)
            ?.takeIf { it != "0" && it != "0pt" }
            ?.let { if (it.last().isDigit()) it + "px" else it }

    /** A part too long to be laid out at once, cut between paragraphs. */
    private fun shorter(p: String): List<String> {
        if (p.length < LONG) return listOf(p)
        val out = ArrayList<String>()
        var from = 0
        while (p.length - from > LONG) {
            val cut = p.indexOf("<p", from + LONG * 2 / 3).takeIf { it > 0 } ?: break
            out += p.substring(from, cut)
            from = cut
        }
        return out + p.substring(from)
    }

    // The newer kind: skeletons, and what goes into them

    private class Fragment(val into: Int, val file: Int, val from: Int, val size: Int)

    private fun newer(h: Head, raw: ByteArray, used: MutableMap<String, ByteArray>, picture: (Int) -> String?): Pages {
        // The words come first, then styles and drawings.
        val flows = flows(h, raw)
        val text = flows.first()
        val skeletons = table(h.at + u32(h.r, 0xFC)).rows
        val fragments =
            table(h.at + u32(h.r, 0xF8)).rows.map {
                Fragment(it.name.trim().toIntOrNull() ?: 0, it.get(3) ?: 0, it.get(6) ?: 0, it.get(6, 1) ?: 0)
            }
        class Part(val from: Int, val to: Int, var bytes: ByteArray)
        val parts = ArrayList<Part>()
        var f = 0
        for (s in skeletons) {
            val from = s.get(6) ?: continue
            var base = from + (s.get(6, 1) ?: 0)
            var x = text.copyOfRange(from.coerceAtMost(text.size), base.coerceAtMost(text.size))
            repeat(s.get(1) ?: 0) {
                val g = fragments.getOrNull(f++) ?: return@repeat
                val at = (g.into - from).coerceIn(0, x.size)
                val slice = text.copyOfRange(base.coerceAtMost(text.size), (base + g.size).coerceAtMost(text.size))
                x = x.copyOf(at) + slice + x.copyOfRange(at, x.size)
                base += g.size
            }
            parts += Part(from, base, x)
        }
        if (parts.isEmpty()) parts += Part(0, text.size, text)

        // Every place that is led to is given a name, from the last of each part to its first so that none is moved.
        val places = HashMap<Int, Pair<Int, String>>()
        fun place(fid: Int, off: Int): Int? = fragments.getOrNull(fid)?.let { it.into + off }
        val listed = h.contents.takeIf { it != NONE && it > 0 }?.let { table(h.at + it) }
        val entries =
            listed?.rows.orEmpty().mapNotNull { row ->
                val name =
                    listed!!.names[row.get(3) ?: -1]?.let { String(it, h.letters).trim() } ?: return@mapNotNull null
                val at = row.get(6)?.let { place(it, row.get(6, 1) ?: 0) } ?: row.get(1) ?: return@mapNotNull null
                name to at
            }
        val links = parts.flatMap { p ->
            POS_FID.findAll(String(p.bytes, Charsets.ISO_8859_1)).mapNotNull {
                place(it.groupValues[1].toInt(32), it.groupValues[2].toInt(32))
            }
        }
        for (at in (links + entries.map { it.second }).distinct().sortedDescending()) {
            val i = parts.indexOfLast { it.from <= at }.takeIf { it >= 0 } ?: continue
            val p = parts[i]
            val x = String(p.bytes, Charsets.ISO_8859_1)
            var spot = (at - p.from).coerceIn(0, x.length)
            val open = x.lastIndexOf('<', (spot - 1).coerceAtLeast(0))
            if (open >= 0 && spot > 0 && x.lastIndexOf('>', spot - 1) < open) spot = open
            val body = x.indexOf('>', x.indexOf("<body").coerceAtLeast(0)) + 1
            val end = x.lastIndexOf("</body").takeIf { it > 0 } ?: x.length
            spot = spot.coerceIn(minOf(body, end), end)
            val name = "at$at"
            p.bytes =
                (x.substring(0, spot) + "<a id=\"$name\"></a>" + x.substring(spot)).toByteArray(Charsets.ISO_8859_1)
            places[at] = i to name
        }
        fun embedded(s: String) = s.replace(EMBED) { m -> picture(m.groupValues[1].toInt(32)).orEmpty() }
        for ((i, x) in flows.withIndex().drop(1)) {
            val s = String(x, h.letters)
            val name = "flow%04d.%s".format(i, if ("<svg" in s.take(2_000)) "svg" else "css")
            used[name] = embedded(s).toByteArray(h.letters)
        }
        val done = parts.map { p ->
            String(p.bytes, h.letters)
                .replace(Regex("[\"']kindle:pos:fid:([0-9A-Va-v]+):off:([0-9A-Va-v]+)[\"']")) { m ->
                    val to = place(m.groupValues[1].toInt(32), m.groupValues[2].toInt(32))?.let { places[it] }
                    if (to == null) "\"#\"" else "\"" + Made.nameOf(to.first) + "#" + to.second + "\""
                }
                // A drawing shown as a picture would be without the pictures inside it, so it is put into the page
                // itself.
                .replace(Regex("<img\\b[^>]*?kindle:flow:([0-9A-Va-v]+)[^>]*>")) { m ->
                    val x = flows.getOrNull(m.groupValues[1].toInt(32))?.let { String(it, h.letters) }.orEmpty()
                    if ("<svg" in x) x.substring(x.indexOf("<svg")) else m.value
                }
                .replace(FLOW) { m ->
                    val i = m.groupValues[1].toInt(32)
                    used.keys.firstOrNull { it.startsWith("flow%04d.".format(i)) }.orEmpty()
                }
                .let(::embedded)
                .replace(Regex("(?s)^\\s*<\\?xml.*?\\?>"), "")
                // A tag that is shut where it opens is only so in the stricter kind of page.
                .replace(
                    Regex(
                        "<(a|b|i|em|strong|span|div|p|td|th|tr|table|ul|ol|li|h[1-6]|title|section)\\b([^>]*?)\\s*/>"
                    ),
                    "<$1$2></$1>",
                )
        }
        val contents = entries.mapNotNull { (name, at) -> places[at]?.let { name to it.first } }
        return Pages(done, contents.ifEmpty { headed(done) })
    }

    private fun flows(h: Head, raw: ByteArray): List<ByteArray> {
        val r = u32(h.r, 0xC0).takeIf { it != NONE && it > 0 }?.let { record(h.at + it) } ?: return listOf(raw)
        if (r.size < 20 || ascii(r, 0, 4) != "FDST") return listOf(raw)
        return (0 until u32(r, 8))
            .mapNotNull { i ->
                val from = u32(r, 12 + 8 * i)
                val to = u32(r, 16 + 8 * i).coerceAtMost(raw.size)
                if (from in 0..to) raw.copyOfRange(from, to) else null
            }
            .ifEmpty { listOf(raw) }
    }

    companion object {
        private const val NONE = -1
        private const val HUFF = 17_480
        private const val AUTHOR = 100
        private const val NEWER = 121
        private const val COVER = 201
        private const val TITLE = 503
        private const val LONG = 240_000
        private val FILEPOS = Regex("(?i)filepos=[\"']?0*(\\d+)")
        private val PAGE_BREAK = Regex("(?i)<mbp:pagebreak\\b[^>]*>(?:\\s*</mbp:pagebreak>)?")
        private val AT = Regex("<a id=\"(at\\d+)\">")
        private val TAG = Regex("<[^>]*>")
        private val SIZED = Regex("(?i)\\s(?:height|width)=(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)")
        private val POS_FID = Regex("kindle:pos:fid:([0-9A-Va-v]+):off:([0-9A-Va-v]+)")
        private val EMBED = Regex("kindle:embed:([0-9A-Va-v]+)(?:\\?mime=[\\w/.+-]*)?")
        private val FLOW = Regex("kindle:flow:([0-9A-Va-v]+)(?:\\?mime=[\\w/.+-]*)?")

        private fun u16(r: ByteArray, at: Int): Int =
            if (at + 2 > r.size) 0 else (r[at].toInt() and 0xFF shl 8) or (r[at + 1].toInt() and 0xFF)

        private fun u32(r: ByteArray, at: Int): Int = (u16(r, at) shl 16) or u16(r, at + 2)

        private fun ascii(r: ByteArray, at: Int, n: Int): String =
            if (at < 0 || at + n > r.size) "" else String(r, at, n, Charsets.ISO_8859_1)

        /** A whole web page with [body] in it. */
        fun page(body: String): String =
            "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width\"></head><body>" +
                body +
                "</body></html>"

        /** Words with no pages or marks in them: a paragraph for each stretch between empty lines. */
        fun plain(words: String): String =
            page(
                words
                    .replace("\r", "")
                    .split(Regex("\n\\s*\n"))
                    .filter { it.isNotBlank() }
                    .joinToString("") {
                        "<p>" + escaped(it.trim()).replace("\n", "<br>") + "</p>"
                    }
            )

        fun escaped(s: String): String =
            s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        /** The contents of a book that has none: the first heading in each part. */
        fun headed(parts: List<String>): List<Pair<String, Int>> = parts.mapIndexedNotNull { i, p ->
            val h = Regex("(?is)<h[1-3]\\b[^>]*>(.*?)</h[1-3]>").find(p) ?: return@mapIndexedNotNull null
            val name = BookText.lines(h.groupValues[1]).joinToString(" ").trim()
            if (name.isEmpty()) null else name.take(120) to i
        }
    }
}
