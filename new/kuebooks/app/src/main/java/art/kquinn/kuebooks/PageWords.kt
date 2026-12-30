// v2026.12.30.2
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import androidx.annotation.RequiresApi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * The words on a page of a PDF or a comic, in [text], and where each is: [words], its place on the page in parts of the
 * page's width and height.
 */
class PageWords(val text: String, val words: List<Word>) {
    /** Letters [from] to [to] of the text, at [at]. */
    class Word(val from: Int, val to: Int, val at: RectF)

    /** The words from letter [from] to letter [to]. */
    private fun within(from: Int, to: Int) = words.filter { it.to > from && it.from < to }

    /** Where they are: one box for each row of words. */
    fun boxes(from: Int, to: Int): List<RectF> = rows(within(from, to).map { it.at })

    /** The word at a spot on the page, or the one nearest to it when that is close; null when none is. */
    fun at(x: Float, y: Float, near: Float = NEAR): Word? {
        words
            .firstOrNull { it.at.contains(x, y) }
            ?.let {
                return it
            }
        fun far(w: Word): Float {
            val dx = maxOf(w.at.left - x, 0f, x - w.at.right)
            val dy = maxOf(w.at.top - y, 0f, y - w.at.bottom)
            return dx * dx + dy * dy
        }
        return words.minByOrNull(::far)?.takeIf { far(it) < near * near }
    }

    /** The text as it is said: words broken at the end of a row made whole again. */
    val said: String

    /** For each letter of [said], which letter of [text] it is. */
    private val back: IntArray

    init {
        val out = StringBuilder(text.length)
        val from = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '-' || c == '\u00AD' || c == '\u2010') {
                var j = i + 1
                while (j < text.length && text[j].isWhitespace()) j++
                val broken = j > i + 1 && text.substring(i + 1, j).any { it == '\n' || it == '\r' }
                if (broken && i > 0 && text[i - 1].isLetter() && j < text.length && text[j].isLowerCase()) {
                    i = j
                    continue
                }
                // Nothing but a mark of where a word may be broken.
                if (c == '\u00AD') {
                    i++
                    continue
                }
            }
            if (c.isWhitespace()) {
                if (out.isNotEmpty() && out.last() != ' ') {
                    out.append(' ')
                    from += i
                }
            } else {
                out.append(c)
                from += i
            }
            i++
        }
        said = out.toString()
        back = from.toIntArray()
    }

    /** The letter of the text that letter [i] of what is said is. */
    fun back(i: Int): Int = if (back.isEmpty()) 0 else if (i >= back.size) text.length else back[i.coerceAtLeast(0)]

    /** The other way about. */
    fun forth(i: Int): Int = back.indexOfFirst { it >= i }.let { if (it < 0) said.length else it }

    companion object {
        /** How near a word a finger must be, in parts of the page. */
        private const val NEAR = 0.05f

        /** Boxes side by side in one row made one. */
        fun rows(all: List<RectF>): List<RectF> {
            val out = ArrayList<RectF>()
            for (b in all) {
                val last = out.lastOrNull()
                val same =
                    last != null &&
                        minOf(last.bottom, b.bottom) - maxOf(last.top, b.top) > minOf(last.height(), b.height()) / 2 &&
                        b.left >= last.left &&
                        b.left - last.right < 0.08f
                if (same) last.union(b) else out += RectF(b)
            }
            return out
        }

        /** The words a PDF has in it; null when this Android can't say. */
        fun of(page: PdfRenderer.Page): PageWords? = if (Build.VERSION.SDK_INT >= 35) told(page) else null

        @RequiresApi(35)
        private fun told(page: PdfRenderer.Page): PageWords {
            // A word broken at the end of a row has a mark of its own there and no hyphen.
            val text = page.textContents.joinToString("") { it.text }.replace(BROKEN, "\u00AD")
            val w = page.width.toFloat()
            val h = page.height.toFloat()
            fun pick(m: MatchResult, by: Int) = runCatching {
                page.selectContent(
                    SelectionBoundary(m.range.first + by),
                    SelectionBoundary(m.range.last + 1 + by),
                )
            }
                .getOrNull()
            // The PDF counts some letters its text leaves out, so the two run apart as the page goes on: each word is
            // looked at, and the count put right by where it is found.
            var shift = 0
            val words =
                WORD.findAll(text).mapNotNull { m ->
                    val own = letters(m.value)
                    fun its(p: PageSelection?) =
                        p != null && letters(p.selectedTextContents.joinToString("") { it.text }) == own
                    var picked = pick(m, shift)
                    if (own.isNotEmpty() && !its(picked))
                        for (by in NEARBY) {
                            val other = pick(m, shift + by)
                            if (its(other)) {
                                shift += by
                                picked = other
                                break
                            }
                        }
                    val box = RectF()
                    for (b in picked?.selectedTextContents.orEmpty().flatMap { it.bounds }) box.union(b)
                    if (box.isEmpty) null
                    else
                        Word(
                            m.range.first,
                            m.range.last + 1,
                            RectF(box.left / w, box.top / h, box.right / w, box.bottom / h),
                        )
                }
            return PageWords(text, words.toList())
        }

        private val WORD = Regex("\\S+")
        private val BROKEN = Regex("[\u0002\uFFFE\u00AD]")

        /** How far off a word is looked for, the likeliest first. */
        private val NEARBY = listOf(1, 2, -1, 3, 4, -2, 5, 6, -3, 8, -4)

        private fun letters(s: String) = s.filter { it.isLetterOrDigit() }

        private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

        /** The words seen in the [picture] of a page. */
        suspend fun seen(picture: Bitmap): PageWords {
            val found = reader.process(InputImage.fromBitmap(picture, 0)).await()
            val text = StringBuilder()
            val words = ArrayList<Word>()
            val w = picture.width.toFloat()
            val h = picture.height.toFloat()
            for (block in found.textBlocks) {
                for (line in block.lines) {
                    for (e in line.elements) {
                        val at = e.boundingBox ?: continue
                        val from = text.length
                        text.append(e.text)
                        words += Word(from, text.length, RectF(at.left / w, at.top / h, at.right / w, at.bottom / h))
                        text.append(' ')
                    }
                    text.append('\n')
                }
                text.append('\n')
            }
            return PageWords(text.toString(), words)
        }
    }
}
