// v2026.12.30.3
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A PDF, through Android's own page drawer, or a comic: its pictures straight from its zip, or taken out of what else
 * it is packed in, into [cache].
 */
class PictureBook(kind: String, file: File, cache: File) {
    private val lock = Mutex()
    private val pdf =
        if (kind != "pdf") null
        else
            runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }
                .getOrNull()
    private val zip = if (kind != "cbz" && kind != "cbr") null else runCatching { ZipFile(file) }.getOrNull()
    private val taken =
        // Many a comic named as a RAR is a zip.
        if (kind == "pdf" || zip != null) emptyList()
        else
            runCatching { Packed.pictures(file, cache) }
                .onFailure { Report.note("a comic couldn't be unpacked: $it") }
                .getOrDefault(emptyList())
    private val pictures =
        zip?.entries()
            ?.toList()
            ?.filter { !it.isDirectory && Rules.isPicture(it.name) }
            ?.sortedBy { Rules.natural(it.name) }
            .orEmpty()

    val count: Int
        get() = pdf?.pageCount ?: if (zip != null) pictures.size else taken.size

    /** Page [i], [wide] dots across, or as much less as keeps it to [tall]. */
    suspend fun page(i: Int, wide: Int, tall: Int = Int.MAX_VALUE): Bitmap? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching { if (pdf != null) drawn(pdf, i, wide, tall) else picture(i, wide) }.getOrNull()
            }
        }

    private val words = HashMap<Int, PageWords>()

    /**
     * The words on page [i]: those a PDF has in it or, on a scan or a comic, those that can be seen on it. Null when
     * they can't be read now, as before the phone has what reads scans.
     */
    suspend fun words(i: Int): PageWords? {
        words[i]?.let {
            return it
        }
        if (i !in 0 until count) return null
        val own =
            withContext(Dispatchers.IO) {
                lock.withLock {
                    runCatching { pdf?.openPage(i)?.use { PageWords.of(it) } }
                        .onFailure { Report.note("a PDF didn't give its words: $it") }
                        .getOrNull()
                }
            }
        val found =
            if (own != null && own.text.count { it.isLetter() } > FEW) own
            else {
                val picture = page(i, SEEN_WIDE) ?: return null
                runCatching { PageWords.seen(picture) }
                    .onFailure { Report.note("a page's words couldn't be read: $it") }
                    .getOrNull() ?: return null
            }
        words[i] = found
        return found
    }

    private companion object {
        /** A scan may have a stamp or a page number in it as words, and all the rest as a picture. */
        const val FEW = 24

        /** How wide a page is made for its words to be seen. */
        const val SEEN_WIDE = 1_700
    }

    private fun drawn(pdf: PdfRenderer, i: Int, wide: Int, tall: Int): Bitmap =
        pdf.openPage(i).use { p ->
            val by = minOf(wide.toFloat() / p.width, tall.toFloat() / p.height)
            val w = (by * p.width).toInt().coerceAtLeast(1)
            val h = (by * p.height).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }

    private fun picture(i: Int, wide: Int): Bitmap? {
        fun read() = zip?.getInputStream(pictures[i]) ?: taken[i].inputStream()
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read().use { BitmapFactory.decodeStream(it, null, size) }
        var sample = 1
        while (size.outWidth / (sample * 2) >= wide) sample *= 2
        return read().use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    suspend fun close() =
        withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching { pdf?.close() }
                runCatching { zip?.close() }
            }
        }
}

/** The pages of a PDF or a comic, each as large as fits on the screen, turned one at a time. */
class PicturePages(
    private val scope: CoroutineScope,
    private val book: PictureBook,
    start: Int,
    /** Finishes the picture of a page: its colour, and the highlights on it. */
    private val finish: (Int, Bitmap) -> Bitmap,
    private val onEnd: () -> Unit,
) : Leaves {
    /** The page that shows. */
    var page by mutableIntStateOf(start)
        private set

    /** The part of the screen there is for them. */
    var room by mutableStateOf(IntSize.Zero)
        private set

    val turner = Turner(scope, this)
    private val made = mutableStateMapOf<Int, Sheet>()
    private var ahead: Job? = null

    fun fit(size: IntSize) {
        if (size == room || size.width <= 0 || size.height <= 0) return
        room = size
        turner.drop()
        made.clear()
        lookAhead()
    }

    fun goTo(i: Int) {
        if (i == page) return
        page = i.coerceIn(0, book.count - 1)
        turner.drop()
        lookAhead()
    }

    /** Makes the pictures again: how they are to look has changed. */
    fun again() {
        turner.drop()
        made.clear()
        lookAhead()
    }

    /** Told when a finger turned the page. */
    var onRest: (byHand: Boolean) -> Unit = {}

    override val steady: Boolean
        get() = room != IntSize.Zero

    override fun has(step: Int) = page + step in 0 until book.count

    override fun ready(step: Int) = made[page + step]

    override suspend fun sheet(step: Int): Sheet? = make(page + step)

    private suspend fun make(i: Int): Sheet? {
        made[i]?.let {
            return it
        }
        val size = room
        if (i !in 0 until book.count || size == IntSize.Zero) return null
        val p = withContext(Dispatchers.Default) { book.page(i, size.width, size.height)?.let { finish(i, it) } }
        if (p == null) return null
        if (size != room) return null
        val by = minOf(size.width.toFloat() / p.width, size.height.toFloat() / p.height)
        val w = p.width * by
        val h = p.height * by
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        val sheet = Sheet(p, RectF(left, top, left + w, top + h))
        made[i] = sheet
        while (made.size > KEPT) made.remove(made.keys.maxBy { abs(it - page) })
        return sheet
    }

    override fun turned(step: Int, byHand: Boolean) {
        page = (page + step).coerceIn(0, book.count - 1)
        lookAhead()
        onRest(byHand)
    }

    override suspend fun settled() {
        snapshotFlow { made[page] != null }.first { it }
    }

    override fun ended() = onEnd()

    private fun lookAhead() {
        ahead?.cancel()
        ahead = scope.launch { for (by in listOf(0, 1, -1, 2)) sheet(by) }
    }

    private companion object {
        const val KEPT = 5
    }
}
