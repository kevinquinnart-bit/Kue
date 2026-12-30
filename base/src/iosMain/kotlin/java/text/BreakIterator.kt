// v2026.12.30
package java.text

import java.util.Locale
import kotlinx.cinterop.useContents
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.NSStringEnumerationBySentences
import platform.Foundation.NSStringEnumerationByWords
import platform.Foundation.NSStringEnumerationOptions
import platform.Foundation.create
import platform.Foundation.enumerateSubstringsInRange

/** Where the sentences or words of a text begin and end, as the iPhone has it. */
class BreakIterator private constructor(private val by: NSStringEnumerationOptions) {
    private var ends: List<Int> = listOf(0)
    private var at = 0

    fun setText(text: String) {
        val all = hashSetOf(0, text.length)
        if (text.isNotEmpty()) {
            @Suppress("CAST_NEVER_SUCCEEDS")
            (text as NSString).enumerateSubstringsInRange(NSMakeRange(0u, text.length.toULong()), by) { _, _, whole, _ ->
                // With the gap after it, as Java counts.
                whole.useContents { all += (location + length).toInt() }
            }
        }
        ends = all.sorted()
        at = 0
    }

    fun first(): Int {
        at = 0
        return ends[0]
    }

    fun next(): Int = if (at + 1 < ends.size) ends[++at] else DONE

    fun current(): Int = ends[at]

    companion object {
        const val DONE = -1

        fun getSentenceInstance(locale: Locale = Locale.getDefault()) = BreakIterator(NSStringEnumerationBySentences)

        fun getWordInstance(locale: Locale = Locale.getDefault()) = BreakIterator(NSStringEnumerationByWords)
    }
}
