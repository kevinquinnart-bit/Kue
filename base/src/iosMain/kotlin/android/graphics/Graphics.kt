// v2026.12.25
package android.graphics

import android.os.Parcelable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kue.base.readBytes
import kue.base.toNSData
import org.jetbrains.skia.Bitmap as Skia
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect as SkiaRect
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetType
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.UniformTypeIdentifiers.UTType

object Color {
    const val BLACK = -0x1000000
    const val WHITE = -0x1
    const val TRANSPARENT = 0
    const val GRAY = -0x777778
    const val LTGRAY = -0x333334
    const val DKGRAY = -0xbbbbbc
    const val RED = -0x10000
    const val GREEN = -0xff0100
    const val BLUE = -0xffff01
    const val YELLOW = -0x100

    fun rgb(r: Int, g: Int, b: Int): Int = argb(255, r, g, b)

    fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    fun alpha(c: Int): Int = c ushr 24

    fun red(c: Int): Int = (c shr 16) and 0xFF

    fun green(c: Int): Int = (c shr 8) and 0xFF

    fun blue(c: Int): Int = c and 0xFF

    fun parseColor(text: String): Int {
        val h = text.removePrefix("#")
        if (h == text) throw IllegalArgumentException("Unknown color")
        val n = h.toLongOrNull(16) ?: throw IllegalArgumentException("Unknown color")
        return if (h.length == 6) (n or 0xFF000000L).toInt() else n.toInt()
    }

    fun RGBToHSV(r: Int, g: Int, b: Int, into: FloatArray) {
        val most = maxOf(r, g, b)
        val least = minOf(r, g, b)
        val d = (most - least).toFloat()
        into[2] = most / 255f
        into[1] = if (most == 0) 0f else d / most
        into[0] =
            if (d == 0f) 0f
            else
                60f *
                    when (most) {
                        r -> ((g - b) / d + 6) % 6
                        g -> (b - r) / d + 2
                        else -> (r - g) / d + 4
                    }
    }

    fun colorToHSV(c: Int, into: FloatArray) = RGBToHSV(red(c), green(c), blue(c), into)

    fun HSVToColor(hsv: FloatArray): Int = HSVToColor(255, hsv)

    fun HSVToColor(a: Int, hsv: FloatArray): Int {
        val h = hsv[0] / 60f
        val v = hsv[2]
        val c = v * hsv[1]
        val x = c * (1 - abs(h % 2 - 1))
        val (r, g, b) =
            when (h.toInt() % 6) {
                0 -> Triple(c, x, 0f)
                1 -> Triple(x, c, 0f)
                2 -> Triple(0f, c, x)
                3 -> Triple(0f, x, c)
                4 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
        fun n(f: Float) = ((f + v - c) * 255 + 0.5f).toInt().coerceIn(0, 255)
        return argb(a, n(r), n(g), n(b))
    }
}

/** A picture held in memory. */
class Bitmap(val skia: Skia) : Parcelable {
    enum class Config {
        ARGB_8888,
        RGB_565,
        ALPHA_8,
        HARDWARE,
    }

    enum class CompressFormat {
        JPEG,
        PNG,
        WEBP,
        WEBP_LOSSY,
        WEBP_LOSSLESS,
    }

    val width: Int
        get() = skia.width

    val height: Int
        get() = skia.height

    val config: Config
        get() = Config.ARGB_8888

    val byteCount: Int
        get() = width * height * 4

    val allocationByteCount: Int
        get() = byteCount

    var isRecycled = false
        private set

    fun recycle() {
        isRecycled = true
    }

    fun hasAlpha(): Boolean = true

    fun getPixel(x: Int, y: Int): Int = skia.getColor(x, y)

    fun setPixel(x: Int, y: Int, c: Int) = skia.erase(c, IRect.makeXYWH(x, y, 1, 1))

    fun eraseColor(c: Int) = skia.erase(c)

    fun getPixels(into: IntArray, at: Int, row: Int, x: Int, y: Int, w: Int, h: Int) {
        val info = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val b = skia.readPixels(info, w * 4, x, y) ?: return
        for (j in 0 until h) for (i in 0 until w) {
            val o = (j * w + i) * 4
            into[at + j * row + i] =
                Color.argb(
                    b[o + 3].toInt() and 0xFF,
                    b[o + 2].toInt() and 0xFF,
                    b[o + 1].toInt() and 0xFF,
                    b[o].toInt() and 0xFF,
                )
        }
    }

    fun setPixels(from: IntArray, at: Int, row: Int, x: Int, y: Int, w: Int, h: Int) {
        for (j in 0 until h) for (i in 0 until w) setPixel(x + i, y + j, from[at + j * row + i])
    }

    fun copy(config: Config, changeable: Boolean): Bitmap = createBitmap(this, 0, 0, width, height)

    fun compress(how: CompressFormat, quality: Int, out: OutputStream): Boolean {
        val kind =
            when (how) {
                CompressFormat.JPEG -> EncodedImageFormat.JPEG
                CompressFormat.PNG -> EncodedImageFormat.PNG
                else -> EncodedImageFormat.WEBP
            }
        val data = Image.makeFromBitmap(skia).encodeToData(kind, quality) ?: return false
        out.write(data.bytes)
        return true
    }

    companion object {
        private fun blank(w: Int, h: Int) =
            Skia().also {
                it.allocPixels(ImageInfo(w, h, ColorType.N32, ColorAlphaType.PREMUL))
                it.erase(0)
            }

        fun createBitmap(w: Int, h: Int, config: Config): Bitmap {
            if (w <= 0 || h <= 0) throw IllegalArgumentException("width and height must be > 0")
            return Bitmap(blank(w, h))
        }

        fun createBitmap(from: Bitmap): Bitmap = createBitmap(from, 0, 0, from.width, from.height)

        fun createBitmap(from: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap = part(from, x, y, w, h, w, h)

        fun createBitmap(from: Bitmap, x: Int, y: Int, w: Int, h: Int, how: Matrix?, smooth: Boolean): Bitmap {
            val piece = part(from, x, y, w, h, w, h)
            return how?.let { turned(piece, it) } ?: piece
        }

        fun createBitmap(colours: IntArray, w: Int, h: Int, config: Config): Bitmap =
            createBitmap(w, h, config).also { it.setPixels(colours, 0, w, 0, 0, w, h) }

        fun createScaledBitmap(from: Bitmap, w: Int, h: Int, smooth: Boolean): Bitmap =
            part(from, 0, 0, from.width, from.height, w.coerceAtLeast(1), h.coerceAtLeast(1))

        private fun part(from: Bitmap, x: Int, y: Int, w: Int, h: Int, toW: Int, toH: Int): Bitmap {
            val out = blank(toW, toH)
            SkiaCanvas(out)
                .drawImageRect(
                    Image.makeFromBitmap(from.skia),
                    SkiaRect.makeXYWH(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()),
                    SkiaRect.makeWH(toW.toFloat(), toH.toFloat()),
                    FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                    Paint(),
                    true,
                )
            return Bitmap(out)
        }

        private fun turned(from: Bitmap, how: Matrix): Bitmap {
            val corners =
                listOf(
                        0f to 0f,
                        from.width.toFloat() to 0f,
                        0f to from.height.toFloat(),
                        from.width.toFloat() to from.height.toFloat(),
                    )
                    .map { how.map(it.first, it.second) }
            val left = corners.minOf { it.first }
            val top = corners.minOf { it.second }
            val w = round(corners.maxOf { it.first } - left).toInt().coerceAtLeast(1)
            val h = round(corners.maxOf { it.second } - top).toInt().coerceAtLeast(1)
            val out = blank(w, h)
            val c = SkiaCanvas(out)
            c.translate(-left, -top)
            c.concat(how.skia())
            c.drawImageRect(
                Image.makeFromBitmap(from.skia),
                SkiaRect.makeWH(from.width.toFloat(), from.height.toFloat()),
                SkiaRect.makeWH(from.width.toFloat(), from.height.toFloat()),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                Paint(),
                true,
            )
            return Bitmap(out)
        }
    }
}

/** How a picture is turned, moved and sized. */
class Matrix {
    private var a = 1f
    private var b = 0f
    private var c = 0f
    private var d = 1f
    private var e = 0f
    private var f = 0f

    private fun then(a2: Float, b2: Float, c2: Float, d2: Float, e2: Float, f2: Float): Boolean {
        val na = a2 * a + c2 * b
        val nb = b2 * a + d2 * b
        val nc = a2 * c + c2 * d
        val nd = b2 * c + d2 * d
        val ne = a2 * e + c2 * f + e2
        val nf = b2 * e + d2 * f + f2
        a = na
        b = nb
        c = nc
        d = nd
        e = ne
        f = nf
        return true
    }

    fun postRotate(degrees: Float): Boolean {
        val r = degrees * PI / 180
        val s = sin(r).toFloat()
        val k = cos(r).toFloat()
        return then(k, s, -s, k, 0f, 0f)
    }

    fun postRotate(degrees: Float, x: Float, y: Float): Boolean {
        postTranslate(-x, -y)
        postRotate(degrees)
        return postTranslate(x, y)
    }

    fun postScale(x: Float, y: Float): Boolean = then(x, 0f, 0f, y, 0f, 0f)

    fun postScale(x: Float, y: Float, px: Float, py: Float): Boolean {
        postTranslate(-px, -py)
        postScale(x, y)
        return postTranslate(px, py)
    }

    fun preScale(x: Float, y: Float): Boolean {
        a *= x
        b *= x
        c *= y
        d *= y
        return true
    }

    fun postTranslate(x: Float, y: Float): Boolean = then(1f, 0f, 0f, 1f, x, y)

    fun setRotate(degrees: Float) {
        reset()
        postRotate(degrees)
    }

    fun setScale(x: Float, y: Float) {
        reset()
        postScale(x, y)
    }

    fun reset() {
        a = 1f
        b = 0f
        c = 0f
        d = 1f
        e = 0f
        f = 0f
    }

    val isIdentity: Boolean
        get() = a == 1f && b == 0f && c == 0f && d == 1f && e == 0f && f == 0f

    internal fun map(x: Float, y: Float) = a * x + c * y + e to b * x + d * y + f

    internal fun skia() = Matrix33(a, c, e, b, d, f, 0f, 0f, 1f)
}

/** Pictures out of files, whatever kind the iPhone can read, its own HEIC included. */
object BitmapFactory {
    class Options {
        var inJustDecodeBounds = false
        var inSampleSize = 1
        var inPreferredConfig = Bitmap.Config.ARGB_8888
        var inMutable = false
        var outWidth = -1
        var outHeight = -1
        var outMimeType: String? = null
    }

    fun decodeFile(path: String): Bitmap? = decodeFile(path, null)

    fun decodeFile(path: String, how: Options?): Bitmap? =
        File(path).takeIf { it.isFile }?.let { decodeByteArray(it.readBytes(), how) }

    fun decodeStream(from: InputStream?): Bitmap? = decodeStream(from, null, null)

    fun decodeStream(from: InputStream?, edge: Any?, how: Options?): Bitmap? = from?.let {
        decodeByteArray(it.readAllBytes(), how)
    }

    fun decodeByteArray(bytes: ByteArray, at: Int, count: Int): Bitmap? = decodeByteArray(bytes, at, count, null)

    fun decodeByteArray(bytes: ByteArray, at: Int, count: Int, how: Options?): Bitmap? =
        decodeByteArray(if (at == 0 && count == bytes.size) bytes else bytes.copyOfRange(at, at + count), how)

    private fun decodeByteArray(bytes: ByteArray, how: Options?): Bitmap? {
        if (bytes.isEmpty()) return null
        val held = CFBridgingRetain(bytes.toNSData())
        @Suppress("UNCHECKED_CAST")
        val source = CGImageSourceCreateWithData(held as platform.CoreFoundation.CFDataRef?, null)
        try {
            if (source == null) return null
            val (w, h) = size(source) ?: return null
            how?.outWidth = w
            how?.outHeight = h
            how?.outMimeType =
                CGImageSourceGetType(source)?.let { t ->
                    @Suppress("UNCHECKED_CAST")
                    UTType.typeWithIdentifier(CFBridgingRelease(platform.CoreFoundation.CFRetain(t)) as String)
                        ?.preferredMIMEType
                }
            if (how?.inJustDecodeBounds == true) return null
            val less = how?.inSampleSize ?: 1
            val image =
                if (less <= 1) CGImageSourceCreateImageAtIndex(source, 0u, null)
                else smaller(source, maxOf(w, h) / less)
            return image?.let { i -> drawn(i).also { CGImageRelease(i) } }
        } finally {
            if (source != null) CFRelease(source)
            CFRelease(held)
        }
    }

    private fun size(of: CGImageSourceRef): Pair<Int, Int>? {
        val all = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(of, 0u, null)) as? Map<*, *> ?: return null
        val w = (all["PixelWidth"] as? NSNumber)?.intValue ?: return null
        val h = (all["PixelHeight"] as? NSNumber)?.intValue ?: return null
        return w to h
    }

    private fun smaller(of: CGImageSourceRef, side: Int): CGImageRef? {
        val d =
            CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val n = CFBridgingRetain(NSNumber(int = side.coerceAtLeast(1)))
        CFDictionaryAddValue(d, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
        CFDictionaryAddValue(d, kCGImageSourceThumbnailMaxPixelSize, n)
        return CGImageSourceCreateThumbnailAtIndex(of, 0u, d).also {
            CFRelease(d)
            CFRelease(n)
        }
    }

    /** One of the iPhone's own pictures as this kind. */
    fun drawn(image: CGImageRef): Bitmap {
        val w = CGImageGetWidth(image).toInt()
        val h = CGImageGetHeight(image).toInt()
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
            CGContextDrawImage(c, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), image)
            CGContextRelease(c)
        }
        CGColorSpaceRelease(colours)
        val out = Skia()
        val info = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
        out.allocPixels(info)
        out.installPixels(info, room, w * 4)
        return Bitmap(out)
    }
}

class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun width(): Int = right - left

    fun height(): Int = bottom - top

    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom

    override fun equals(other: Any?): Boolean =
        other is Rect && other.left == left && other.top == top && other.right == right && other.bottom == bottom

    override fun hashCode(): Int = ((left * 31 + top) * 31 + right) * 31 + bottom

    override fun toString(): String = "Rect($left, $top - $right, $bottom)"
}

class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    fun width(): Float = right - left

    fun height(): Float = bottom - top
}

class Point(var x: Int = 0, var y: Int = 0)

class PointF(var x: Float = 0f, var y: Float = 0f)
