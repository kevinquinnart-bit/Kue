// v2026.12.25
package kue.parts.imap

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.util.Base64

/** The server said no, in its own words. */
internal class ImapNo(message: String) : IOException(message)

/** One answer from a mail server: words, numbers, lists in brackets, and long pieces of text. */
internal sealed class Said {
    class Word(val text: String) : Said()

    class Text(val bytes: ByteArray) : Said()

    class Row(val all: List<Said>) : Said()

    object Nil : Said()

    fun words(): String =
        when (this) {
            is Word -> text
            is Text -> bytes.decodeToString()
            else -> ""
        }
}

/** A conversation with a mail server in IMAP, the way every mail program reads mail. */
internal class Imap(host: String, port: Int, safe: Boolean, wait: Long, quiet: Long) : Closeable {
    private val wire = Wire(host, port, safe, wait, quiet)
    private var number = 0
    var can: Set<String> = emptySet()
        private set

    init {
        wire.line()
    }

    /** Reads one answer, however many long pieces it has. The long pieces of [into] go straight there. */
    private fun answer(into: OutputStream?): Pair<String, List<Said>> {
        val parts = ArrayList<Said>()
        val open = ArrayList<ArrayList<Said>>()
        var b = wire.line()
        val head = b.decodeToString()
        // What isn't an answer to be taken apart is told as it stands.
        if (
            !head.startsWith("* ") ||
                Regex("^\\* (OK|NO|BAD|BYE|PREAUTH) ", RegexOption.IGNORE_CASE).containsMatchIn(head)
        )
            return head to emptyList()
        var i = 2
        fun add(s: Said) {
            (open.lastOrNull() ?: parts) += s
        }
        while (true) {
            if (i >= b.size) return head to parts
            val c = b[i].toInt().toChar()
            when {
                c == ' ' -> i++
                c == '(' -> {
                    open += ArrayList<Said>()
                    i++
                }
                c == ')' -> {
                    val row = Said.Row(open.removeAt(open.size - 1))
                    add(row)
                    i++
                }
                c == '"' -> {
                    val out = ByteArrayOutputStream()
                    i++
                    while (i < b.size && b[i] != '"'.code.toByte()) {
                        if (b[i] == '\\'.code.toByte()) i++
                        out.write(b[i++].toInt())
                    }
                    i++
                    add(Said.Text(out.toByteArray()))
                }
                c == '{' -> {
                    val count = b.decodeToString(i + 1, b.size).substringBefore('}').trimEnd('+').toLong()
                    if (into != null && count > 0) {
                        wire.pass(count, into)
                        add(Said.Nil)
                    } else {
                        val out = ByteArrayOutputStream()
                        wire.pass(count, out)
                        add(Said.Text(out.toByteArray()))
                    }
                    // The answer goes on after the long piece.
                    b = wire.line()
                    i = 0
                }
                else -> {
                    var j = i
                    var square = 0
                    while (j < b.size) {
                        val d = b[j].toInt().toChar()
                        if (d == '[') square++
                        if (d == ']') square--
                        if (square == 0 && (d == ' ' || d == '(' || d == ')')) break
                        j++
                    }
                    val word = b.decodeToString(i, j)
                    add(if (word.equals("NIL", true)) Said.Nil else Said.Word(word))
                    i = maxOf(j, i + 1)
                }
            }
        }
    }

    /**
     * Asks for something and gives back every answer to it. [long]: a piece sent when the server says it is ready for
     * it; [into]: where long pieces go as they come.
     */
    fun ask(what: String, long: ByteArray? = null, into: OutputStream? = null): List<List<Said>> {
        val tag = "k" + ++number
        wire.write("$tag $what\r\n".encodeToByteArray())
        val out = ArrayList<List<Said>>()
        while (true) {
            val (head, parts) = answer(into)
            if (head.startsWith("+")) {
                wire.write((long ?: ByteArray(0)) + "\r\n".encodeToByteArray())
                continue
            }
            if (!head.startsWith("$tag ")) {
                if (parts.isNotEmpty()) out += parts
                continue
            }
            val said = head.substring(tag.length + 1)
            if (said.startsWith("OK", true)) return out
            throw ImapNo(said)
        }
    }

    fun signIn(user: String, password: String) {
        ask("LOGIN " + quoted(user) + " " + quoted(password))
        can =
            ask("CAPABILITY")
                .firstOrNull { it.firstOrNull()?.words().equals("CAPABILITY", true) }
                .orEmpty()
                .map { it.words().uppercase() }
                .toSet()
    }

    override fun close() {
        runCatching { ask("LOGOUT") }
        wire.close()
    }

    companion object {
        fun quoted(text: String): String = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

        /** A folder's name as mail servers write it: letters beyond the plain ones are packed between & and -. */
        fun plain(name: String): String =
            Regex("&([^-]*)-").replace(name) { m ->
                val inside = m.groupValues[1]
                if (inside.isEmpty()) return@replace "&"
                val b =
                    Base64.getDecoder()
                        .decode(inside.replace(',', '/').let { it + "=".repeat((4 - it.length % 4) % 4) })
                CharArray(b.size / 2) {
                        (((b[it * 2].toInt() and 0xFF) shl 8) or (b[it * 2 + 1].toInt() and 0xFF)).toChar()
                    }
                    .concatToString()
            }

        fun packed(name: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < name.length) {
                val c = name[i]
                if (c == '&') out.append("&-")
                else if (c.code in 32..126) out.append(c)
                else {
                    var j = i
                    while (j < name.length && name[j].code !in 32..126) j++
                    val wide =
                        ByteArray((j - i) * 2) { (name[i + it / 2].code shr (if (it % 2 == 0) 8 else 0)).toByte() }
                    out.append('&')
                        .append(Base64.getEncoder().encodeToString(wide).trimEnd('=').replace('/', ','))
                        .append('-')
                    i = j - 1
                }
                i++
            }
            return out.toString()
        }
    }
}
