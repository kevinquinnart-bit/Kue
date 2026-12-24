// v2026.12.24
package art.kquinn.kuetv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import art.kquinn.kuetv.KueSettings.Icons

/**
 * The signs KueTV writes among its words ("● Recording", "▲ ▼ to move it"). On screen each is one of KueTV's own
 * drawings, in the words' own colour and size, never a picture from the device's font.
 */
internal object Signs {
    /** One sign: its lines, whether it is filled in, and how much of a letter's height it takes. */
    class Sign(val lines: String, val filled: Boolean, val size: Float = 0.9f)

    private val drawn =
        mapOf(
            '★' to Sign(Icons.STAR, true),
            '✓' to Sign(Icons.TICK, false),
            '✗' to Sign(Icons.CROSS, false),
            '☑' to Sign(Icons.BOX_TICK, false),
            '☐' to Sign(Icons.BOX, false),
            '●' to Sign(Icons.LIVE_DOT, true),
            '◆' to Sign(Icons.NOTICES, false),
            '▶' to Sign(Icons.PLAY, true),
            '◀' to Sign(Icons.PLAY_BACK, true),
            '▲' to Sign(Icons.UP, true),
            '▼' to Sign(Icons.DOWN, true),
            '↕' to Sign(Icons.MOVE, false),
            '↺' to Sign(Icons.AGAIN, false),
            '≡' to Sign(Icons.VIEW_LIST, false),
            '⬇' to Sign(Icons.FETCH, false),
            '▾' to Sign(Icons.DOWN, true, 0.55f),
            '▸' to Sign(Icons.PLAY, true, 0.55f),
        )
    private val all = drawn.keys.toCharArray()

    /** "!" in front of something not quite right. Anywhere else it is only the end of a sentence. */
    private val doubt = Sign("M12 5v9M12 18v.5", false)

    fun any(text: String): Boolean = text.indexOfAny(all) >= 0

    /** A sign at the start of a row, to stand before its words: the sign, or null, and the words left. */
    fun lead(text: String): Pair<Sign?, String> {
        val sign = text.firstOrNull()?.let { if (it == '!') doubt else drawn[it] }
        return if (sign != null && text.getOrNull(1) == ' ') sign to text.drop(1).trimStart() else null to text
    }

    /** [text] with its signs left out, for the device's own messages, which can only show words. */
    fun plain(text: String): String =
        if (!any(text)) text else text.filterNot { it in drawn }.replace(Regex(" {2,}"), " ").trim()

    private val held = Regex("([Hh])old OK (?:on )?")
    private val timed = Regex("\\bOK (?=\\d)")
    private val pressed = Regex("(, )?(?<!press )(?<!then )\\bOK (?:on )?(?=(?:an?|one|the|to|for|again|each|any)\\b)")

    /** What the remote does, as a phone says it: "OK to try again" is "Tap to try again" there. */
    fun touched(text: String): String =
        if ("OK " !in text) text
        else
            text
                .replace("OK on one opens it", "Tap one to open it")
                .replace("OK on a channel hides or shows it", "Tap a channel to hide it or show it")
                .replace("OK opens ", "Tap to open ")
                .replace(timed, "OK for ")
                .replace(held) { m -> (if (m.groupValues[1] == "H") "Press" else "press") + " and hold " }
                .replace(pressed) { m -> if (m.groupValues[1].isEmpty()) "Tap " else ", tap " }

    /** [text] with a place kept for each sign. The signs stay in the words themselves, for whatever reads them out. */
    fun words(text: String): AnnotatedString = buildAnnotatedString {
        for (c in text) if (c in drawn) appendInlineContent(c.toString(), c.toString()) else append(c)
    }

    /** What goes in those places, in [colour], for words of [size]. */
    fun inline(text: String, colour: Color, size: TextUnit, density: Density): Map<String, InlineTextContent> =
        text
            .filter { it in drawn }
            .toSet()
            .associate { c ->
                val sign = drawn.getValue(c)
                c.toString() to
                    InlineTextContent(Placeholder(sign.size.em, sign.size.em, PlaceholderVerticalAlign.TextCenter)) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            KueSettings.Icon(
                                sign.lines,
                                with(density) { size.toDp() } * sign.size,
                                colour,
                                2.2f,
                                filled = sign.filled,
                            )
                        }
                    }
            }
}
