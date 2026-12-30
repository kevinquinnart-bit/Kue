// v2026.12.30
package android.graphics.pdf

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.lang.SecurityException
import kotlin.math.PI
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFURLRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawPDFPage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGPDFDocumentCreateWithURL
import platform.CoreGraphics.CGPDFDocumentGetNumberOfPages
import platform.CoreGraphics.CGPDFDocumentGetPage
import platform.CoreGraphics.CGPDFDocumentIsUnlocked
import platform.CoreGraphics.CGPDFDocumentRef
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.CoreGraphics.CGPDFPageGetBoxRect
import platform.CoreGraphics.CGPDFPageGetRotationAngle
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGPDFCropBox
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL

/** A PDF's pages as pictures, drawn by the iPhone itself. */
class PdfRenderer(from: ParcelFileDescriptor) : Closeable {
    private var doc: CGPDFDocumentRef?

    init {
        val url = CFBridgingRetain(NSURL.fileURLWithPath(from.file.absolutePath))
        @Suppress("UNCHECKED_CAST")
        doc = CGPDFDocumentCreateWithURL(url as CFURLRef?)
        CFRelease(url)
        if (doc == null) throw IOException("file not in PDF format or corrupted")
        if (!CGPDFDocumentIsUnlocked(doc)) {
            close()
            throw SecurityException("the PDF has a password")
        }
    }

    val pageCount: Int = CGPDFDocumentGetNumberOfPages(doc).toInt()

    private val file = from.file

    fun openPage(at: Int): Page = Page(doc, at, file)

    override fun close() {
        doc?.let { CGPDFDocumentRelease(it) }
        doc = null
    }

    /** One page of [file]. */
    class Page internal constructor(doc: CGPDFDocumentRef?, val index: Int, val file: File) : Closeable {
        private val page = CGPDFDocumentGetPage(doc, (index + 1).convert())
        private val turn = ((CGPDFPageGetRotationAngle(page) % 360) + 360) % 360
        private val box = CGPDFPageGetBoxRect(page, kCGPDFCropBox)
        private val wide = box.useContents { size.width }
        private val tall = box.useContents { size.height }

        val width: Int = (if (turn % 180 == 0) wide else tall).toInt().coerceAtLeast(1)
        val height: Int = (if (turn % 180 == 0) tall else wide).toInt().coerceAtLeast(1)

        fun render(into: Bitmap, clip: Rect?, how: Matrix?, mode: Int) {
            val w = into.width
            val h = into.height
            val room = ByteArray(w * h * 4)
            val colours = CGColorSpaceCreateDeviceRGB()
            room.usePinned {
                val c =
                    CGBitmapContextCreate(
                        it.addressOf(0),
                        w.convert(),
                        h.convert(),
                        8u,
                        (w * 4).convert(),
                        colours,
                        CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                    )
                CGContextSetRGBFillColor(c, 1.0, 1.0, 1.0, 1.0)
                CGContextFillRect(c, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()))
                CGContextScaleCTM(c, w.toDouble() / width, h.toDouble() / height)
                when (turn) {
                    90 -> {
                        CGContextTranslateCTM(c, 0.0, height.toDouble())
                        CGContextRotateCTM(c, -PI / 2)
                    }
                    180 -> {
                        CGContextTranslateCTM(c, width.toDouble(), height.toDouble())
                        CGContextRotateCTM(c, PI)
                    }
                    270 -> {
                        CGContextTranslateCTM(c, width.toDouble(), 0.0)
                        CGContextRotateCTM(c, PI / 2)
                    }
                }
                box.useContents { CGContextTranslateCTM(c, -origin.x, -origin.y) }
                CGContextDrawPDFPage(c, page)
                CGContextRelease(c)
            }
            CGColorSpaceRelease(colours)
            into.skia.installPixels(ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL), room, w * 4)
        }

        override fun close() {}

        companion object {
            const val RENDER_MODE_FOR_DISPLAY = 1
            const val RENDER_MODE_FOR_PRINT = 2
        }
    }
}
