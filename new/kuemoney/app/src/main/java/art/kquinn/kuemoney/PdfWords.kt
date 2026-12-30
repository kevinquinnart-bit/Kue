// v2026.12.30
package art.kquinn.kuemoney

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import java.io.File

/** The words of a PDF and where each stands on its page, read by Android itself, so nothing leaves the phone for it. */
object PdfWords {
    /** The PDF is locked with a password, and the one given (if any) doesn't open it. */
    class Locked : Exception()

    /** Android reads words in a PDF from Android 15 on, and from 12 on a phone kept up to date by Google Play. */
    fun can(): Boolean = Build.VERSION.SDK_INT >= 35 || (Build.VERSION.SDK_INT >= 31 && updated())

    @RequiresApi(31) private fun updated() = SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13

    /** The words of each page. */
    fun read(context: Context, pdf: ByteArray, password: String = ""): List<List<Word>> {
        // Android wants a file; it is gone again as soon as it is read.
        val file = File.createTempFile("statement", ".pdf", context.cacheDir)
        try {
            file.writeBytes(pdf)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { open ->
                when {
                    Build.VERSION.SDK_INT >= 35 -> pages(open, password)
                    Build.VERSION.SDK_INT >= 31 && updated() -> pagesBefore15(open, password)
                    else -> emptyList()
                }
            }
        } catch (e: SecurityException) {
            throw Locked()
        } finally {
            file.delete()
        }
    }

    // Android 15 has from the start what the updates brought to the ones before it.
    @SuppressLint("NewApi")
    @RequiresApi(35)
    private fun pages(file: ParcelFileDescriptor, password: String): List<List<Word>> {
        val pdf = if (password.isEmpty()) PdfRenderer(file) else PdfRenderer(file, key(password))
        return pdf.use {
            (0 until it.pageCount).map { n ->
                it.openPage(n).use { page -> words(page.textContents) { a, b -> page.selectContent(a, b) } }
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun pagesBefore15(file: ParcelFileDescriptor, password: String): List<List<Word>> {
        val pdf = if (password.isEmpty()) PdfRendererPreV(file) else PdfRendererPreV(file, key(password))
        return pdf.use {
            (0 until it.pageCount).map { n ->
                it.openPage(n).use { page -> words(page.textContents) { a, b -> page.selectContent(a, b) } }
            }
        }
    }

    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun key(password: String) = LoadParams.Builder().setPassword(password).build()

    /**
     * Finds each word of a page's text, then asks where on the page those letters are. Android's count of the letters
     * and the text it gives part ways at some characters (a hyphen at the end of a line, one the font has no name for),
     * so the word it says is there is compared, and looked for a few letters to either side when it is another.
     */
    @RequiresExtension(extension = Build.VERSION_CODES.S, version = 13)
    private fun words(
        text: List<PdfPageTextContent>,
        select: (SelectionBoundary, SelectionBoundary) -> PageSelection?,
    ): List<Word> {
        val all = text.joinToString("") { it.text }
        val out = ArrayList<Word>()
        var shift = 0
        for (m in inked.findAll(all)) {
            val from = all.codePointCount(0, m.range.first)
            val to = from + m.value.codePointCount(0, m.value.length)
            fun at(by: Int): List<PdfPageTextContent>? =
                if (from + by < 0) null
                else select(SelectionBoundary(from + by), SelectionBoundary(to + by))?.selectedTextContents
            fun List<PdfPageTextContent>?.says() = this.orEmpty().joinToString("") { it.text }.trim() == m.value
            var found = at(shift)
            if (!found.says()) {
                val by = near.firstOrNull { at(shift + it).says() }
                if (by != null) {
                    shift += by
                    found = at(shift)
                }
            }
            val boxes = found.orEmpty().flatMap { it.bounds }
            if (boxes.isEmpty()) continue
            out +=
                Word(
                    m.value,
                    boxes.minOf { it.left },
                    boxes.minOf { it.top },
                    boxes.maxOf { it.right },
                    boxes.maxOf { it.bottom },
                )
        }
        return out
    }

    private val inked = Regex("[^\\s\\x{00A0}\\x{202F}\\x{2009}\\x{0000}]+")
    private val near = (1..8).flatMap { listOf(it, -it) }
}
