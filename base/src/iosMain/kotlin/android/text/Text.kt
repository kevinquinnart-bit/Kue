// v2026.12.31
package android.text

import java.lang.Character

object TextUtils {
    /** Which end of words that don't fit goes. */
    enum class TruncateAt {
        START,
        MIDDLE,
        END,
        MARQUEE,
    }

    fun isEmpty(text: CharSequence?): Boolean = text.isNullOrEmpty()

    fun join(between: CharSequence, parts: Iterable<Any?>): String = parts.joinToString(between)

    fun equals(a: CharSequence?, b: CharSequence?): Boolean = a?.toString() == b?.toString()

    fun htmlEncode(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("'", "&#39;")
            .replace("\"", "&quot;")
}

/** Words out of a little HTML. */
object Html {
    const val FROM_HTML_MODE_LEGACY = 0
    const val FROM_HTML_MODE_COMPACT = 63
    private val named =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to "\u00A0",
            "pound" to "£",
            "euro" to "€",
            "ndash" to "–",
            "mdash" to "—",
            "lsquo" to "‘",
            "rsquo" to "’",
            "ldquo" to "“",
            "rdquo" to "”",
            "hellip" to "…",
            "eacute" to "é",
            "aacute" to "á",
            "iacute" to "í",
            "oacute" to "ó",
            "uacute" to "ú",
            "middot" to "·",
            "copy" to "©",
            "reg" to "®",
            "trade" to "™",
            "bull" to "•",
            "deg" to "°",
            "times" to "×",
        )

    fun fromHtml(html: String, how: Int = 0): String =
        html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), "")
            .replace(Regex("[ \\t\\r\\n]+"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|h[1-6]|ul|ol|tr)>"), "\n\n")
            .replace(Regex("(?i)<li[^>]*>"), "• ")
            .replace(Regex("(?i)</li>"), "\n")
            .replace(Regex("<[^>]*>"), "")
            .let { signs(it) }

    /** Signs written by name or number (&amp;, &#8217;) as themselves. */
    internal fun signs(text: String): String =
        text.replace(Regex("&(#[xX]?[0-9a-fA-F]+|\\w+);")) { m ->
            val n = m.groupValues[1]
            if (!n.startsWith("#")) return@replace named[n] ?: m.value
            val code = if (n[1] == 'x' || n[1] == 'X') n.drop(2).toIntOrNull(16) else n.drop(1).toIntOrNull()
            if (code == null) m.value else Character.toChars(code).concatToString()
        }

    fun escapeHtml(text: CharSequence): String = TextUtils.htmlEncode(text.toString())
}

class SpannableString(private val text: CharSequence) : CharSequence by text {
    override fun toString(): String = text.toString()
}
