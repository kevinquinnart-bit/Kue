// v2027.01.01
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
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageCreateWithImageInRect
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGInterpolationHigh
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
        still = null
    }

    /** The same as it stands now, kept while nothing is painted on it: drawn on the screen again and again. */
    internal val image: Image
        get() = still ?: Image.makeFromBitmap(skia).also { still = it }

    private var still: Image? = null

    /** Something is being painted on it. */
    internal fun changed() {
        still = null
    }

    fun hasAlpha(): Boolean = true

    fun getPixel(x: Int, y: Int): Int = skia.getColor(x, y)

    fun setPixel(x: Int, y: Int, c: Int) {
        changed()
        skia.erase(c, IRect.makeXYWH(x, y, 1, 1))
    }

    fun eraseColor(c: Int) {
        changed()
        skia.erase(c)
    }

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

/** How a picture is turned, moved, sized and, seen aslant, drawn together. */
class Matrix() {
    /** Its nine numbers, row by row. */
    private var m = same()

    constructor(from: Matrix) : this() {
        m = from.m.copyOf()
    }

    private fun times(p: DoubleArray, q: DoubleArray) =
        DoubleArray(9) { i -> (0..2).sumOf { p[i / 3 * 3 + it] * q[it * 3 + i % 3] } }

    private fun then(next: DoubleArray): Boolean {
        m = times(next, m)
        return true
    }

    fun set(from: Matrix?) {
        m = from?.m?.copyOf() ?: same()
    }

    fun postConcat(next: Matrix): Boolean = then(next.m)

    fun preConcat(first: Matrix): Boolean {
        m = times(m, first.m)
        return true
    }

    fun postRotate(degrees: Float): Boolean {
        val r = degrees * PI / 180
        return then(doubleArrayOf(cos(r), -sin(r), 0.0, sin(r), cos(r), 0.0, 0.0, 0.0, 1.0))
    }

    fun postRotate(degrees: Float, x: Float, y: Float): Boolean {
        postTranslate(-x, -y)
        postRotate(degrees)
        return postTranslate(x, y)
    }

    fun postScale(x: Float, y: Float): Boolean = then(sized(x, y))

    fun postScale(x: Float, y: Float, px: Float, py: Float): Boolean {
        postTranslate(-px, -py)
        postScale(x, y)
        return postTranslate(px, py)
    }

    fun preScale(x: Float, y: Float): Boolean {
        m = times(m, sized(x, y))
        return true
    }

    fun postTranslate(x: Float, y: Float): Boolean =
        then(doubleArrayOf(1.0, 0.0, x.toDouble(), 0.0, 1.0, y.toDouble(), 0.0, 0.0, 1.0))

    fun setRotate(degrees: Float) {
        reset()
        postRotate(degrees)
    }

    fun setScale(x: Float, y: Float) {
        reset()
        postScale(x, y)
    }

    fun reset() {
        m = same()
    }

    val isIdentity: Boolean
        get() = m.contentEquals(same())

    /** Takes the four corners in [from] to the four in [to]. */
    fun setPolyToPoly(from: FloatArray, fromAt: Int, to: FloatArray, toAt: Int, count: Int): Boolean {
        require(count == 4) { "Four corners, not $count" }
        val a = square(from, fromAt)?.let(::undone) ?: return false
        val b = square(to, toAt) ?: return false
        val all = times(b, a)
        if (abs(all[8]) < 1e-12) return false
        m = DoubleArray(9) { all[it] / all[8] }
        return true
    }

    /** What takes the plainest four corners there are to the four of [p]. */
    private fun square(p: FloatArray, at: Int): DoubleArray? {
        val three = DoubleArray(9) { i -> if (i < 6) p[at + i % 3 * 2 + i / 3].toDouble() else 1.0 }
        val back = undone(three) ?: return null
        val x = p[at + 6].toDouble()
        val y = p[at + 7].toDouble()
        val by = DoubleArray(3) { back[it * 3] * x + back[it * 3 + 1] * y + back[it * 3 + 2] }
        return DoubleArray(9) { three[it] * by[it % 3] }
    }

    private fun undone(n: DoubleArray): DoubleArray? {
        fun part(a: Int, b: Int, c: Int, d: Int) = n[a] * n[d] - n[b] * n[c]
        val out =
            doubleArrayOf(
                part(4, 5, 7, 8),
                -part(1, 2, 7, 8),
                part(1, 2, 4, 5),
                -part(3, 5, 6, 8),
                part(0, 2, 6, 8),
                -part(0, 2, 3, 5),
                part(3, 4, 6, 7),
                -part(0, 1, 6, 7),
                part(0, 1, 3, 4),
            )
        val whole = n[0] * out[0] + n[1] * out[3] + n[2] * out[6]
        return if (abs(whole) < 1e-12) null else DoubleArray(9) { out[it] / whole }
    }

    fun mapPoints(p: FloatArray) {
        for (i in 0 until p.size / 2) {
            val (x, y) = map(p[2 * i], p[2 * i + 1])
            p[2 * i] = x
            p[2 * i + 1] = y
        }
    }

    internal fun map(x: Float, y: Float): Pair<Float, Float> {
        val w = m[6] * x + m[7] * y + m[8]
        return ((m[0] * x + m[1] * y + m[2]) / w).toFloat() to ((m[3] * x + m[4] * y + m[5]) / w).toFloat()
    }

    internal fun skia() = Matrix33(*FloatArray(9) { m[it].toFloat() })

    private companion object {
        fun same() = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)

        fun sized(x: Float, y: Float) = doubleArrayOf(x.toDouble(), 0.0, 0.0, 0.0, y.toDouble(), 0.0, 0.0, 0.0, 1.0)
    }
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

    /** A picture ready to be looked at, or cut up, without all of it being opened first. */
    internal fun whole(bytes: ByteArray): CGImageRef? {
        val held = CFBridgingRetain(bytes.toNSData())
        @Suppress("UNCHECKED_CAST")
        val source = CGImageSourceCreateWithData(held as platform.CoreFoundation.CFDataRef?, null)
        return source
            ?.let { s -> CGImageSourceCreateImageAtIndex(s, 0u, null).also { CFRelease(s) } }
            .also { CFRelease(held) }
    }

    /** One of the iPhone's own pictures as this kind, made [w] by [h]: its own size unless told otherwise. */
    fun drawn(
        image: CGImageRef,
        w: Int = CGImageGetWidth(image).toInt(),
        h: Int = CGImageGetHeight(image).toInt(),
    ): Bitmap {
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
            CGContextSetInterpolationQuality(c, kCGInterpolationHigh)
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

/** One part of a large picture at a time, so that the whole of it never has to be held. */
class BitmapRegionDecoder private constructor(private var from: CGImageRef?) {
    val width: Int
        get() = CGImageGetWidth(from).toInt()

    val height: Int
        get() = CGImageGetHeight(from).toInt()

    val isRecycled: Boolean
        get() = from == null

    /** What of [part] is inside the picture, smaller by how's inSampleSize; null when none of it is. */
    fun decodeRegion(part: Rect, how: BitmapFactory.Options?): Bitmap? {
        val at =
            CGRectMake(part.left.toDouble(), part.top.toDouble(), part.width().toDouble(), part.height().toDouble())
        val piece = CGImageCreateWithImageInRect(from, at) ?: return null
        val less = (how?.inSampleSize ?: 1).coerceAtLeast(1)
        val w = (CGImageGetWidth(piece).toInt() / less).coerceAtLeast(1)
        val h = (CGImageGetHeight(piece).toInt() / less).coerceAtLeast(1)
        return BitmapFactory.drawn(piece, w, h).also { CGImageRelease(piece) }
    }

    fun recycle() {
        from?.let { CGImageRelease(it) }
        from = null
    }

    companion object {
        fun newInstance(path: String): BitmapRegionDecoder = newInstance(path, false)

        fun newInstance(path: String, shared: Boolean): BitmapRegionDecoder =
            BitmapRegionDecoder(
                BitmapFactory.whole(File(path).readBytes()) ?: throw java.io.IOException("Image format not supported")
            )
    }
}

data class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun width(): Int = right - left

    fun height(): Int = bottom - top

    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom

    override fun equals(other: Any?): Boolean =
        other is Rect && other.left == left && other.top == top && other.right == right && other.bottom == bottom

    override fun hashCode(): Int = ((left * 31 + top) * 31 + right) * 31 + bottom

    override fun toString(): String = "Rect($left, $top - $right, $bottom)"
}

data class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    constructor(of: RectF) : this(of.left, of.top, of.right, of.bottom)

    val isEmpty: Boolean
        get() = left >= right || top >= bottom

    fun contains(x: Float, y: Float): Boolean = !isEmpty && x >= left && x < right && y >= top && y < bottom

    /** Made large enough to hold [other] too. */
    fun union(other: RectF) {
        if (other.isEmpty) return
        val none = isEmpty
        left = if (none) other.left else minOf(left, other.left)
        top = if (none) other.top else minOf(top, other.top)
        right = if (none) other.right else maxOf(right, other.right)
        bottom = if (none) other.bottom else maxOf(bottom, other.bottom)
    }

    fun centerX(): Float = (left + right) / 2

    fun centerY(): Float = (top + bottom) / 2

    fun width(): Float = right - left

    fun height(): Float = bottom - top
}

class Point(var x: Int = 0, var y: Int = 0)

class PointF(var x: Float = 0f, var y: Float = 0f)
