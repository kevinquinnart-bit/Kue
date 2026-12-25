// v2026.12.25
package javax.mail.internet

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Base64
import java.util.Date
import javax.mail.Address
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session

class InternetAddress(val address: String, val personal: String? = null) : Address() {
    override fun toString(): String = if (personal.isNullOrBlank()) address else "$personal <$address>"

    companion object {
        /** Everyone in a line such as "Maeve <maeve@example.com>, sinead@example.com". */
        fun parse(line: String): Array<InternetAddress> {
            val out = ArrayList<InternetAddress>()
            val now = StringBuilder()
            var quoted = false
            var angle = false
            fun take() {
                val t = now.toString().trim()
                now.clear()
                if (t.isEmpty()) return
                val lt = t.lastIndexOf('<')
                if (lt < 0) out += InternetAddress(t.substringBefore(" (").trim())
                else {
                    val name = t.substring(0, lt).trim().trim('"').replace("\\\"", "\"")
                    val at = t.substring(lt + 1).substringBefore('>').trim()
                    out += InternetAddress(at, MimeUtility.decodeText(name).ifBlank { null })
                }
            }
            for (c in line) {
                if (c == '"') quoted = !quoted
                if (c == '<') angle = true
                if (c == '>') angle = false
                // A group's name ends in ":", and the group itself in ";".
                if (!quoted && !angle && c == ':') now.clear()
                else if (!quoted && !angle && (c == ',' || c == ';')) take() else now.append(c)
            }
            take()
            return out.toTypedArray()
        }
    }
}

object MimeUtility {
    private val packed = Regex("=\\?([^?*]+)(?:\\*[^?]*)?\\?([bBqQ])\\?([^?]*)\\?=")

    /** Words with letters beyond the plain ones, packed as "=?UTF-8?B?...?=", as themselves. */
    fun decodeText(text: String?): String {
        if (text == null || "=?" !in text) return text.orEmpty()
        // Two packed words side by side are one: the gap between them goes.
        val joined = text.replace(Regex("(\\?=)\\s+(?==\\?)"), "$1")
        val out = StringBuilder()
        var at = 0
        var kept = ByteArray(0)
        var letters = ""
        fun flush() {
            if (kept.isNotEmpty()) out.append(Kinds.text(kept, letters))
            kept = ByteArray(0)
        }
        for (m in packed.findAll(joined)) {
            if (m.range.first > at) {
                flush()
                out.append(joined, at, m.range.first)
            }
            val (set, way, inside) = m.destructured
            if (!set.equals(letters, true)) flush()
            letters = set
            kept +=
                if (way.equals("B", true)) Kinds.base64(inside.encodeToByteArray())
                else Kinds.quoted(inside.replace('_', ' ').encodeToByteArray(), true)
            at = m.range.last + 1
        }
        flush()
        out.append(joined, at, joined.length)
        return out.toString()
    }
}

/** How a piece of mail is packed, undone. */
internal object Kinds {
    fun text(bytes: ByteArray, letters: String): String = runCatching {
        Charset.forName(letters.trim('"', ' ', '\'')).decode(bytes)
    }
        .getOrElse { bytes.decodeToString() }

    fun base64(b: ByteArray): ByteArray = Base64.getMimeDecoder().decode(b)

    fun quoted(b: ByteArray, word: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream(b.size)
        fun hex(c: Byte) = c.toInt().toChar().digitToIntOrNull(16)
        var i = 0
        while (i < b.size) {
            val c = b[i]
            if (c != '='.code.toByte()) {
                out.write(c.toInt())
                i++
                continue
            }
            val x = b.getOrNull(i + 1)?.let(::hex)
            val y = b.getOrNull(i + 2)?.let(::hex)
            if (x != null && y != null) {
                out.write(x * 16 + y)
                i += 3
                continue
            }
            // "=" at the end of a line joins it to the next.
            var j = i + 1
            while (!word && j < b.size && (b[j] == ' '.code.toByte() || b[j] == '\t'.code.toByte())) j++
            if (j < b.size && b[j] == '\r'.code.toByte()) j++
            if (j < b.size && b[j] == '\n'.code.toByte()) i = j + 1
            else {
                out.write('='.code)
                i++
            }
        }
        return out.toByteArray()
    }
}

/** A head line's value and what goes with it: 'text/plain; charset="utf-8"'. */
private class Line(all: String) {
    val value: String
    private val extra = LinkedHashMap<String, String>()

    init {
        val bits = ArrayList<String>()
        val now = StringBuilder()
        var quoted = false
        for (c in all) {
            if (c == '"') quoted = !quoted
            if (c == ';' && !quoted) {
                bits += now.toString()
                now.clear()
            } else now.append(c)
        }
        bits += now.toString()
        value = bits[0].trim()
        for (b in bits.drop(1)) {
            val k = b.substringBefore('=', "").trim().lowercase()
            if (k.isNotEmpty()) extra[k] = b.substringAfter('=').trim().trim('"').replace("\\\"", "\"")
        }
    }

    /** A long name can come in pieces ("name*0", "name*1") and with its lettering told ("name*=UTF-8''..."). */
    operator fun get(name: String): String? {
        extra[name]?.let {
            return MimeUtility.decodeText(it)
        }
        val pieces = ArrayList<Pair<String, Boolean>>()
        extra["$name*"]?.let { pieces += it to true }
        var n = 0
        while (pieces.isEmpty() || n > 0) {
            val plain = extra["$name*$n"]
            val packed = extra["$name*$n*"]
            pieces += (packed ?: plain ?: break) to (packed != null)
            n++
        }
        if (pieces.isEmpty()) return null
        var letters = "UTF-8"
        val out = ByteArrayOutputStream()
        pieces.forEachIndexed { i, (text, packed) ->
            var t = text
            if (packed && i == 0 && t.count { it == '\'' } >= 2) {
                letters = t.substringBefore('\'').ifEmpty { "UTF-8" }
                t = t.substringAfter('\'').substringAfter('\'')
            }
            out.write(
                if (packed) Kinds.quoted(t.replace('%', '=').encodeToByteArray(), true) else t.encodeToByteArray()
            )
        }
        return Kinds.text(out.toByteArray(), letters)
    }
}

/** A piece of an email: its head lines and what is under them. */
open class MimePart internal constructor(internal val all: ByteArray, private val from: Int, private val to: Int) {
    internal val heads = ArrayList<Pair<String, String>>()
    private val body: Int

    init {
        var i = from
        val lines = ArrayList<String>()
        while (i < to) {
            var j = i
            while (j < to && all[j] != '\n'.code.toByte()) j++
            var e = j
            if (e > i && all[e - 1] == '\r'.code.toByte()) e--
            val empty = e == i
            if (!empty) {
                val bytes = all.copyOfRange(i, e)
                val line = if (bytes.any { it < 0 }) Kinds.text(bytes, "UTF-8") else bytes.decodeToString()
                // A line that starts with a gap goes on from the one before.
                if (line[0].isWhitespace() && lines.isNotEmpty()) lines[lines.size - 1] += " " + line.trim()
                else lines += line
            }
            i = minOf(j + 1, to)
            if (empty) break
        }
        body = i
        for (l in lines) {
            val k = l.substringBefore(':', "")
            if (k.isNotEmpty()) heads += k.trim() to l.substring(k.length + 1).trim()
        }
    }

    internal fun head(name: String): String? = heads.firstOrNull { it.first.equals(name, true) }?.second

    private val kind by lazy { Line(head("Content-Type") ?: "text/plain") }
    private val place by lazy { head("Content-Disposition")?.let { Line(it) } }

    protected val typeLine: String
        get() = head("Content-Type") ?: "text/plain"

    protected val placeWord: String?
        get() = place?.value?.lowercase()

    protected val nameOf: String?
        get() = place?.get("filename") ?: kind["name"]

    protected fun isKind(want: String): Boolean {
        val a = kind.value.lowercase().split('/')
        val b = want.lowercase().split('/')
        return a[0] == b[0] && (b.getOrNull(1) == "*" || a.getOrNull(1) == b.getOrNull(1))
    }

    protected val open: ByteArray
        get() {
            val raw = all.copyOfRange(minOf(body, to), to)
            return when (head("Content-Transfer-Encoding")?.trim()?.lowercase()) {
                "base64" -> Kinds.base64(raw)
                "quoted-printable" -> Kinds.quoted(raw)
                else -> raw
            }
        }

    protected val inside: Any
        get() =
            when {
                isKind("multipart/*") -> Multipart(pieces())
                isKind("message/rfc822") -> MimeMessage(ByteArrayInputStream(open))
                isKind("text/*") -> Kinds.text(open, kind["charset"] ?: "UTF-8")
                else -> ByteArrayInputStream(open)
            }

    /** The pieces between the lines that mark them off. */
    private fun pieces(): List<Part> {
        val mark = ("--" + (kind["boundary"] ?: return emptyList())).encodeToByteArray()
        val out = ArrayList<Part>()
        var start = -1
        var i = body
        while (i < to) {
            var j = i
            while (j < to && all[j] != '\n'.code.toByte()) j++
            if (j - i >= mark.size && mark.indices.all { all[i + it] == mark[it] }) {
                if (start >= 0) {
                    // The line's end before the mark belongs to the mark.
                    var end = i
                    if (end > start && all[end - 1] == '\n'.code.toByte()) end--
                    if (end > start && all[end - 1] == '\r'.code.toByte()) end--
                    out += MimeBodyPart(all, start, end)
                }
                val last =
                    i + mark.size + 1 < to &&
                        all[i + mark.size] == '-'.code.toByte() &&
                        all[i + mark.size + 1] == '-'.code.toByte()
                if (last) return out
                start = minOf(j + 1, to)
            }
            i = j + 1
        }
        if (start in 0 until to) out += MimeBodyPart(all, start, to)
        return out
    }

    internal val length: Int
        get() = to - from
}

class MimeBodyPart internal constructor(all: ByteArray, from: Int, to: Int) : MimePart(all, from, to), Part {
    override val contentType: String
        get() = typeLine

    override val disposition: String?
        get() = placeWord

    override val fileName: String?
        get() = nameOf

    override val inputStream: InputStream
        get() = ByteArrayInputStream(open)

    override val size: Int
        get() = length

    override val content: Any
        get() = inside

    val contentID: String?
        get() = head("Content-ID")

    override fun isMimeType(kind: String): Boolean = isKind(kind)

    override fun getHeader(name: String): Array<String>? =
        heads.filter { it.first.equals(name, true) }.map { it.second }.toTypedArray().takeIf { it.isNotEmpty() }
}

/** A whole email out of a file. */
class MimeMessage private constructor(all: ByteArray) : Message() {
    constructor(from: InputStream) : this(from.readAllBytes())

    constructor(session: Session?, from: InputStream) : this(from.readAllBytes())

    private val self = MimeBodyPart(all, 0, all.size)

    override val contentType: String
        get() = self.contentType

    override val disposition: String?
        get() = self.disposition

    override val fileName: String?
        get() = self.fileName

    override val inputStream: InputStream
        get() = self.inputStream

    override val size: Int
        get() = self.length

    override val content: Any
        get() = self.content

    override fun isMimeType(kind: String): Boolean = self.isMimeType(kind)

    override fun getHeader(name: String): Array<String>? = self.getHeader(name)

    val allHeaders: List<Pair<String, String>>
        get() = self.heads

    val subject: String?
        get() = self.head("Subject")?.let { MimeUtility.decodeText(it) }

    val from: Array<out Address>?
        get() = self.head("From")?.let { InternetAddress.parse(it) }

    fun getRecipients(kind: RecipientType): Array<out Address>? =
        self.getHeader(kind.head)?.flatMap { InternetAddress.parse(it).toList() }?.toTypedArray()

    override val receivedDate: Date?
        get() = null

    override val sentDate: Date?
        get() = self.head("Date")?.let { date(it) }

    /** "Tue, 1 Jul 2003 10:52:37 +0200", with or without the day's name or the seconds. */
    private fun date(line: String): Date? = runCatching {
        val m =
            Regex(
                    "(\\d{1,2})\\s+([A-Za-z]{3})[a-z]*\\s+(\\d{2,4})\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([+-]\\d{4}|[A-Z]+)?"
                )
                .find(line) ?: return@runCatching null
        val (d, mon, y, h, min, s, zone) = m.destructured
        val month =
            listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
                .indexOf(mon.lowercase()) + 1
        val year = y.toInt().let { if (it < 50) it + 2000 else if (it < 100) it + 1900 else it }
        val off =
            when {
                zone.startsWith("+") || zone.startsWith("-") ->
                    zone.drop(1).toInt().let { it / 100 * 60 + it % 100 } * if (zone[0] == '-') -1 else 1
                else ->
                    else -> ZONES[zone] ?: 0
                        ?: 0
            }
        val at = LocalDateTime.of(year, month, d.toInt(), h.toInt(), min.toInt(), minOf(s.ifEmpty { "0" }.toInt(), 59))
        Date((at.toEpochSecond(ZoneOffset.UTC) - off * 60L) * 1000)
    }
        .getOrNull()

    override fun writeTo(out: OutputStream) = out.write(self.all)

    private companion object {
        /** Minutes from London's winter time, for the few names old mail still gives a zone by. */
        val ZONES = mapOf("EST" to -300, "EDT" to -240, "CST" to -360, "PST" to -480, "PDT" to -420, "BST" to 60)
    }
}
