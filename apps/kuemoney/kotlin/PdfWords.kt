// v2026.12.30
package art.kquinn.kueapp

import android.content.Context
import kotlinx.cinterop.useContents
import kue.base.toNSData
import platform.Foundation.NSMakeRange
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxCropBox

/** The words of a PDF and where each stands on its page, read by the iPhone itself, so nothing leaves it for that. */
object PdfWords {
    /** The PDF is locked with a password, and the one given (if any) doesn't open it. */
    class Locked : Exception()

    fun can(): Boolean = true

    /** The words of each page. */
    fun read(context: Context, pdf: ByteArray, password: String = ""): List<List<Word>> {
        val doc = PDFDocument(pdf.toNSData())
        if (doc.isLocked() && !doc.unlockWithPassword(password)) throw Locked()
        return (0uL until doc.pageCount).map { n ->
            val page = doc.pageAtIndex(n) ?: return@map emptyList()
            val (left, foot, high) =
                page.boundsForBox(kPDFDisplayBoxCropBox).useContents { Triple(origin.x, origin.y, size.height) }
            inked
                .findAll(page.string.orEmpty())
                .mapNotNull { m ->
                    val at = NSMakeRange(m.range.first.toULong(), m.value.length.toULong())
                    val part = page.selectionForRange(at) ?: return@mapNotNull null
                    part.boundsForPage(page).useContents {
                        // A PDF is measured from the foot of the page up.
                        val top = foot + high - origin.y - size.height
                        Word(
                            m.value,
                            (origin.x - left).toFloat(),
                            top.toFloat(),
                            (origin.x - left + size.width).toFloat(),
                            (top + size.height).toFloat(),
                        )
                    }
                }
                .toList()
        }
    }

    private val inked = Regex("[^\\s\\u00A0\\u202F\\u2009\\u0000]+")
}
