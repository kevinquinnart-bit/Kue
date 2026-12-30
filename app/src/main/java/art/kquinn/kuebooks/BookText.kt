// v2026.12.30.3
package art.kquinn.kuebooks

import android.content.Context
import android.text.Html
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The words of a chapter's file, line by line as reader.js has them, for searching and for how long a book is. */
object BookText {
    /** A place the words looked for are: the [nth] in chapter or page [part]. */
    data class Hit(val part: Int, val nth: Int, val before: String, val words: String, val after: String)

    private val BLOCKS =
        "p h1 h2 h3 h4 h5 h6 li blockquote pre dd dt figcaption caption td th div section article aside body"
            .split(' ')
            .toSet()
    private val UNREAD = setOf("script", "style", "title", "head", "rt", "rp")

    fun lines(file: File): List<String> = runCatching { lines(file.readText()) }.getOrDefault(emptyList())

    fun lines(html: String): List<String> {
        val out = ArrayList<String>()
        val line = StringBuilder()
        var gap = false
        fun end() {
            if (line.isNotEmpty()) out += line.toString()
            line.clear()
            gap = false
        }
        fun put(c: Char) {
            if (c.isWhitespace() || c == '\u00A0') {
                gap = true
                return
            }
            if (gap && line.isNotEmpty()) line.append(' ')
            gap = false
            line.append(c)
        }
        var i = 0
        while (i < html.length) {
            val c = html[i]
            if (c == '<') {
                if (html.startsWith("<!--", i)) {
                    i = html.indexOf("-->", i).let { if (it < 0) html.length else it + 3 }
                    continue
                }
                val close = html.indexOf('>', i)
                if (close < 0) break
                val tag = html.substring(i + 1, close)
                val name = tag.trimStart('/').takeWhile { it.isLetterOrDigit() }.lowercase()
                i = close + 1
                when {
                    name in UNREAD && !tag.startsWith("/") && !tag.endsWith("/") ->
                        i = html.indexOf("</$name", i, ignoreCase = true).let { if (it < 0) html.length else it }
                    name in BLOCKS -> end()
                    name == "br" -> gap = true
                }
                continue
            }
            if (c == '&') {
                val close = html.indexOf(';', i)
                if (close in i + 2..i + LONGEST_NAME) {
                    for (x in letter(html.substring(i + 1, close))) put(x)
                    i = close + 1
                    continue
                }
            }
            put(c)
            i++
        }
        end()
        return out
    }

    private const val LONGEST_NAME = 10

    private val named =
        ConcurrentHashMap(
            mapOf(
                "amp" to "&",
                "lt" to "<",
                "gt" to ">",
                "quot" to "\"",
                "apos" to "'",
                "nbsp" to "\u00A0",
                "mdash" to "\u2014",
                "ndash" to "\u2013",
                "lsquo" to "\u2018",
                "rsquo" to "\u2019",
                "ldquo" to "\u201C",
                "rdquo" to "\u201D",
                "hellip" to "\u2026",
            )
        )

    /** What the name of a letter in a web page stands for. */
    private fun letter(name: String): String {
        if (name.startsWith("#")) {
            val n = if (name.startsWith("#x", true)) name.drop(2).toIntOrNull(16) else name.drop(1).toIntOrNull()
            return if (n != null && Character.isValidCodePoint(n)) String(Character.toChars(n)) else ""
        }
        return named.getOrPut(name) {
            runCatching { Html.fromHtml("&$name;", Html.FROM_HTML_MODE_COMPACT).toString() }.getOrNull() ?: ""
        }
    }

    /** Where [what] is in the [lines] of chapter or page [part]. */
    fun find(lines: List<String>, what: String, part: Int): List<Hit> {
        val out = ArrayList<Hit>()
        if (what.isBlank()) return out
        for (l in lines) {
            var at = l.indexOf(what, ignoreCase = true)
            while (at >= 0) {
                val end = at + what.length
                out +=
                    Hit(
                        part,
                        out.size,
                        l.substring((at - AROUND).coerceAtLeast(0), at).let {
                            if (at > AROUND) "\u2026" + it.substringAfter(' ') else it
                        },
                        l.substring(at, end),
                        l.substring(end, (end + AROUND).coerceAtMost(l.length)).let {
                            if (end + AROUND < l.length && ' ' in it) it.substringBeforeLast(' ') + "\u2026" else it
                        },
                    )
                at = l.indexOf(what, end, ignoreCase = true)
            }
        }
        return out
    }

    /** How many letters are shown on each side of what was found. */
    private const val AROUND = 48

    /** The words of the note called [id] in [file], for showing without leaving the page; null when there is none. */
    fun note(file: File, id: String): String? = runCatching { note(file.readText(), id) }.getOrNull()

    fun note(html: String, id: String): String? {
        val mark = Regex("<(\\w+)[^>]*\\b(?:id|name)\\s*=\\s*[\"']" + Regex.escape(id) + "[\"'][^>]*>").find(html)
        if (mark == null) return null
        // A note may be marked by the element it is in, or by a link at its start.
        var start = mark.range.first
        var tag = mark.groupValues[1]
        if (tag.lowercase() !in HOLDS) {
            val before = HOLDER.findAll(html.substring(0, start)).lastOrNull() ?: return null
            start = before.range.first
            tag = before.groupValues[1]
        }
        // Up to where that element closes, those of its own kind inside it counted.
        var deep = 0
        var end = html.length
        for (m in Regex("<(/?)" + tag + "\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html, start)) {
            if (m.value.endsWith("/>")) continue
            deep += if (m.groupValues[1].isEmpty()) 1 else -1
            if (deep <= 0) {
                end = m.range.last + 1
                break
            }
        }
        val words = lines(html.substring(start, end)).joinToString("\n").trim()
        return words.takeIf { it.isNotEmpty() && it.length < LONGEST_NOTE }
    }

    private const val LONGEST_NOTE = 4_000
    private val HOLDS = setOf("p", "li", "aside", "div", "dd", "section", "td")
    private val HOLDER = Regex("<(p|li|aside|div|dd|section|td)\\b[^>]*>", RegexOption.IGNORE_CASE)
}

/** How fast this reader reads, learnt from the pages turned, and how long was read on each day. */
object Pace {
    private const val USUAL = 1_150f
    private val sensible = 300f..4_500f

    private fun prefs(c: Context) = c.getSharedPreferences("pace", Context.MODE_PRIVATE)

    /** Letters a minute. */
    fun of(c: Context): Float = prefs(c).getFloat("letters", USUAL)

    /** A page of [letters] was read in [ms]. One flicked past, or left open, tells nothing of the pace. */
    fun read(c: Context, letters: Float, ms: Long) {
        val now = letters / (ms / 60_000f)
        if (letters > 200 && now in sensible) {
            val before = of(c)
            prefs(c).edit().putFloat("letters", before + (now - before) * 0.12f).apply()
        }
    }

    /** "8 min", "2 h 10 min" for [letters] at the pace of [each] a minute. */
    fun words(letters: Float, each: Float): String = time((letters / each).toInt())

    fun time(minutes: Int): String =
        when {
            minutes < 1 -> "Under a minute"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0 -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }

    /** Minutes to be read each day; 0 for none set. */
    fun goal(c: Context): Int = prefs(c).getInt("goal", 0)

    fun aim(c: Context, minutes: Int) = prefs(c).edit().putInt("goal", minutes).apply()

    /** Adds [ms] to what was read on [day], counted in days. */
    fun spent(c: Context, ms: Long, day: Long) {
        val p = prefs(c)
        p.edit().putLong("day:$day", p.getLong("day:$day", 0) + ms).apply()
    }

    /** Minutes read on each of the last [days] days, today last. */
    fun lately(c: Context, days: Int, today: Long): List<Int> =
        (today - days + 1..today).map { (prefs(c).getLong("day:$it", 0) / 60_000).toInt() }

    /** How many days in a row, up to today or yesterday, something was read. */
    fun run(c: Context, today: Long): Int {
        fun read(d: Long) = prefs(c).getLong("day:$d", 0) >= 60_000
        var d = if (read(today)) today else today - 1
        var n = 0
        while (read(d)) {
            n++
            d--
        }
        return n
    }
}
