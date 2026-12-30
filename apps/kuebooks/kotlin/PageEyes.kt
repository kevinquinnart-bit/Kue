// v2026.12.30
package art.kquinn.kueapp

import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import java.io.ByteArrayOutputStream
import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kue.base.toNSData
import platform.CoreGraphics.CGRect
import platform.Foundation.NSMakeRange
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxCropBox
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.Vision.VNRequestTextRecognitionLevelAccurate

private val WORD = Regex("\\S+")

/** The PDF read last, kept open as its pages are asked for one after another. */
private var open: Pair<String, PDFDocument>? = null

/** The words a PDF has in it, read by the iPhone itself. */
internal fun pageWords(page: PdfRenderer.Page): PageWords? {
    val path = page.file.absolutePath
    val doc =
        open?.takeIf { it.first == path }?.second
            ?: PDFDocument(NSURL.fileURLWithPath(path)).also { open = path to it }
    val p = doc.pageAtIndex(page.index.toULong()) ?: return null
    val text = p.string.orEmpty()
    val turn = ((p.rotation.toInt() % 360) + 360) % 360
    val (left, foot, wide, high) =
        p.boundsForBox(kPDFDisplayBoxCropBox).useContents { listOf(origin.x, origin.y, size.width, size.height) }
    if (wide <= 0 || high <= 0) return null
    val words =
        WORD.findAll(text).mapNotNull { m ->
            val part = p.selectionForRange(NSMakeRange(m.range.first.toULong(), m.value.length.toULong()))
            part?.boundsForPage(p)?.useContents {
                if (size.width <= 0 || size.height <= 0) return@useContents null
                // A PDF is measured from the foot up, and as it lies before it is turned.
                val a = (origin.x - left) / wide
                val b = 1 - (origin.y + size.height - foot) / high
                val c = a + size.width / wide
                val d = b + size.height / high
                val at =
                    when (turn) {
                        90 -> listOf(1 - d, a, 1 - b, c)
                        180 -> listOf(1 - c, 1 - d, 1 - a, 1 - b)
                        270 -> listOf(b, 1 - c, d, 1 - a)
                        else -> listOf(a, b, c, d)
                    }
                val (x, y, right, end) = at.map { it.toFloat() }
                PageWords.Word(m.range.first, m.range.last + 1, RectF(x, y, right, end))
            }
        }
    return PageWords(text, words.toList())
}

/** The words seen in the [picture] of a page. */
internal suspend fun pictureWords(picture: Bitmap): PageWords = withContext(Dispatchers.IO) {
    val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    val ask = VNRecognizeTextRequest()
    ask.recognitionLevel = VNRequestTextRecognitionLevelAccurate
    ask.usesLanguageCorrection = true
    VNImageRequestHandler(bytes.toNSData(), emptyMap<Any?, Any>()).performRequests(listOf(ask), null)
    val text = StringBuilder()
    val words = ArrayList<PageWords.Word>()
    for (seen in ask.results.orEmpty()) {
        val line = (seen as? VNRecognizedTextObservation)?.topCandidates(1u)?.firstOrNull() as? VNRecognizedText
        line ?: continue
        val start = text.length
        text.append(line.string).append('\n')
        for (m in WORD.findAll(line.string)) {
            val range = NSMakeRange(m.range.first.toULong(), m.value.length.toULong())
            val box = line.boundingBoxForRange(range, null)?.boundingBox ?: continue
            words += PageWords.Word(start + m.range.first, start + m.range.last + 1, fromTop(box))
        }
    }
    PageWords(text.toString(), words)
}

private fun fromTop(box: CValue<CGRect>): RectF = box.useContents {
    val top = 1 - origin.y - size.height
    RectF(origin.x.toFloat(), top.toFloat(), (origin.x + size.width).toFloat(), (top + size.height).toFloat())
}
