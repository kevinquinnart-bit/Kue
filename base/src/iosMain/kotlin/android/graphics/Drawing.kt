// v2026.12.31
package android.graphics

import androidx.compose.ui.geometry.Rect as Box
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path as Shape
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.nativeCanvas as skiaCanvas
import kotlin.math.ceil
import kotlin.math.floor
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix as SkiaColours
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.GradientStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader as SkiaShader
import org.jetbrains.skia.paragraph.Paragraph

private fun Rect.skia() = SkiaRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun RectF.skia() = SkiaRect(left, top, right, bottom)

/** What something is filled with when it isn't one colour. [made] makes it, moved as it is told. */
abstract class Shader internal constructor(private val made: (Matrix33?) -> SkiaShader) {
    internal var skia = made(null)
        private set

    fun setLocalMatrix(to: Matrix?) {
        skia = made(to?.skia())
    }

    enum class TileMode(internal val skia: FilterTileMode) {
        CLAMP(FilterTileMode.CLAMP),
        REPEAT(FilterTileMode.REPEAT),
        MIRROR(FilterTileMode.MIRROR),
    }
}

class LinearGradient(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    colours: IntArray,
    places: FloatArray?,
    tile: TileMode,
) : Shader({ SkiaShader.makeLinearGradient(x0, y0, x1, y1, colours, places, style(tile, it)) }) {
    constructor(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        from: Int,
        to: Int,
        tile: TileMode,
    ) : this(x0, y0, x1, y1, intArrayOf(from, to), null, tile)
}

class RadialGradient(
    x: Float,
    y: Float,
    r: Float,
    colours: IntArray,
    places: FloatArray?,
    tile: TileMode,
) : Shader({ SkiaShader.makeRadialGradient(x, y, r, colours, places, style(tile, it)) }) {
    constructor(
        x: Float,
        y: Float,
        r: Float,
        from: Int,
        to: Int,
        tile: TileMode,
    ) : this(x, y, r, intArrayOf(from, to), null, tile)
}

private fun style(tile: Shader.TileMode, moved: Matrix33?) = GradientStyle(tile.skia, true, moved)

/** A picture to fill something with. */
class BitmapShader(of: Bitmap, across: TileMode, down: TileMode) :
    Shader({ of.image.makeShader(across.skia, down.skia, SamplingMode.LINEAR, it) })

/** Two of them, [over] painted on [under]. */
class ComposeShader(under: Shader, over: Shader, how: PorterDuff.Mode) :
    Shader({ moved ->
        SkiaShader.makeBlend(how.skia, under.skia, over.skia).let { if (moved == null) it else it.makeWithLocalMatrix(moved) }
    })

class PorterDuff {
    /** How what is painted goes together with what is there. */
    enum class Mode(internal val skia: BlendMode) {
        CLEAR(BlendMode.CLEAR),
        SRC(BlendMode.SRC),
        DST(BlendMode.DST),
        SRC_OVER(BlendMode.SRC_OVER),
        DST_OVER(BlendMode.DST_OVER),
        SRC_IN(BlendMode.SRC_IN),
        DST_IN(BlendMode.DST_IN),
        SRC_OUT(BlendMode.SRC_OUT),
        DST_OUT(BlendMode.DST_OUT),
        SRC_ATOP(BlendMode.SRC_ATOP),
        DST_ATOP(BlendMode.DST_ATOP),
        MULTIPLY(BlendMode.MODULATE),
        SCREEN(BlendMode.SCREEN),
        ADD(BlendMode.PLUS),
    }
}

/** What something is painted with, and words are written with. */
open class Paint(flags: Int = 0) {
    constructor(of: Paint) : this() {
        set(of)
    }

    enum class Style {
        FILL,
        STROKE,
        FILL_AND_STROKE,
    }

    enum class Cap {
        BUTT,
        ROUND,
        SQUARE,
    }

    enum class Join {
        MITER,
        ROUND,
        BEVEL,
    }

    enum class Align {
        LEFT,
        CENTER,
        RIGHT,
    }

    /** How high letters stand over their line, and hang under it. */
    class FontMetrics(
        val top: Float,
        val ascent: Float,
        val descent: Float,
        val bottom: Float,
        val leading: Float,
    )

    internal val skia = SkiaPaint()

    var isAntiAlias: Boolean = flags and ANTI_ALIAS_FLAG != 0
        set(to) {
            field = to
            skia.isAntiAlias = to
        }

    var isFilterBitmap: Boolean = flags and FILTER_BITMAP_FLAG != 0

    var color: Int = Color.BLACK
        set(to) {
            field = to
            skia.color = to
        }

    var alpha: Int
        get() = Color.alpha(color)
        set(to) {
            color = (color and 0x00FFFFFF) or (to shl 24)
        }

    var style: Style = Style.FILL
        set(to) {
            field = to
            skia.mode =
                when (to) {
                    Style.FILL -> PaintMode.FILL
                    Style.STROKE -> PaintMode.STROKE
                    Style.FILL_AND_STROKE -> PaintMode.STROKE_AND_FILL
                }
        }

    var strokeWidth: Float = 0f
        set(to) {
            field = to
            skia.strokeWidth = to
        }

    var strokeCap: Cap = Cap.BUTT
        set(to) {
            field = to
            skia.strokeCap =
                when (to) {
                    Cap.BUTT -> PaintStrokeCap.BUTT
                    Cap.ROUND -> PaintStrokeCap.ROUND
                    Cap.SQUARE -> PaintStrokeCap.SQUARE
                }
        }

    var strokeJoin: Join = Join.MITER
        set(to) {
            field = to
            skia.strokeJoin =
                when (to) {
                    Join.MITER -> PaintStrokeJoin.MITER
                    Join.ROUND -> PaintStrokeJoin.ROUND
                    Join.BEVEL -> PaintStrokeJoin.BEVEL
                }
        }

    var shader: Shader? = null
        set(to) {
            field = to
            skia.shader = to?.skia
        }

    var colorFilter: ColorMatrixColorFilter? = null
        set(to) {
            field = to
            skia.colorFilter = to?.skia
        }

    var textSize: Float = 12f

    var typeface: Typeface? = null

    var textAlign: Align = Align.LEFT

    /** The room between letters, as a part of their size. */
    var letterSpacing: Float = 0f

    var isFakeBoldText: Boolean = false

    fun set(of: Paint) {
        isAntiAlias = of.isAntiAlias
        isFilterBitmap = of.isFilterBitmap
        color = of.color
        style = of.style
        strokeWidth = of.strokeWidth
        strokeCap = of.strokeCap
        strokeJoin = of.strokeJoin
        shader = of.shader
        colorFilter = of.colorFilter
        textSize = of.textSize
        typeface = of.typeface
        textAlign = of.textAlign
        letterSpacing = of.letterSpacing
        isFakeBoldText = of.isFakeBoldText
    }

    fun measureText(text: String): Float = if (text.isEmpty()) 0f else Letters.line(text, this).maxIntrinsicWidth

    fun measureText(text: String, from: Int, to: Int): Float = measureText(text.substring(from, to))

    val fontMetrics: FontMetrics
        get() {
            val m = Letters.metrics(this)
            return FontMetrics(m.top, m.ascent, m.descent, m.bottom, m.leading)
        }

    fun ascent(): Float = fontMetrics.ascent

    fun descent(): Float = fontMetrics.descent

    /** The box round the letters of [text], from where its line starts. */
    fun getTextBounds(text: String, from: Int, to: Int, into: Rect) {
        val box = Letters.box(text.substring(from, to), this)
        into.left = floor(box.left).toInt()
        into.top = floor(box.top).toInt()
        into.right = ceil(box.right).toInt()
        into.bottom = ceil(box.bottom).toInt()
    }

    init {
        skia.isAntiAlias = isAntiAlias
        skia.color = color
    }

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
    }
}

/** How each colour is made of the red, green, blue and alpha there were: four rows of five numbers. */
class ColorMatrix(internal val rows: FloatArray)

class ColorMatrixColorFilter(of: ColorMatrix) {
    // Android adds a row's last number in steps of 255, Skia as a part of one.
    internal val skia =
        ColorFilter.makeMatrix(
            SkiaColours(*FloatArray(20) { if (it % 5 == 4) of.rows[it] / 255f else of.rows[it] })
        )
}

/** A line drawn point by point, open or closed. */
class Path {
    internal val shape = Shape()

    fun moveTo(x: Float, y: Float) = shape.moveTo(x, y)

    fun lineTo(x: Float, y: Float) = shape.lineTo(x, y)

    fun rLineTo(x: Float, y: Float) = shape.relativeLineTo(x, y)

    fun rMoveTo(x: Float, y: Float) = shape.relativeMoveTo(x, y)

    fun quadTo(x1: Float, y1: Float, x2: Float, y2: Float) = shape.quadraticTo(x1, y1, x2, y2)

    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        shape.cubicTo(x1, y1, x2, y2, x3, y3)

    fun arcTo(within: RectF, from: Float, sweep: Float) =
        shape.arcTo(Box(within.left, within.top, within.right, within.bottom), from, sweep, false)

    fun addOval(within: RectF, way: Direction = Direction.CW) =
        shape.addOval(Box(within.left, within.top, within.right, within.bottom))

    fun addCircle(x: Float, y: Float, r: Float, way: Direction = Direction.CW) =
        shape.addOval(Box(x - r, y - r, x + r, y + r))

    fun addRect(within: RectF, way: Direction = Direction.CW) =
        shape.addRect(Box(within.left, within.top, within.right, within.bottom))

    fun addRoundRect(within: RectF, rx: Float, ry: Float, way: Direction = Direction.CW) =
        shape.addRoundRect(RoundRect(within.left, within.top, within.right, within.bottom, rx, ry))

    fun close() = shape.close()

    fun reset() = shape.reset()

    fun rewind() = shape.rewind()

    enum class Direction {
        CW,
        CCW,
    }
}

/** Paints onto a picture, or straight onto the screen; a page of a PDF has one of its own. */
open class Canvas internal constructor(private val sheet: SkiaCanvas, private val onto: Bitmap?) {
    constructor(onto: Bitmap) : this(SkiaCanvas(onto.skia), onto)

    private val skia: SkiaCanvas
        get() {
            onto?.changed()
            return sheet
        }

    open val width: Int
        get() = onto?.width ?: 0

    open val height: Int
        get() = onto?.height ?: 0

    fun drawColor(c: Int) = drawPaint(Paint().apply { color = c })

    open fun drawPaint(p: Paint) {
        skia.drawPaint(p.skia)
    }

    open fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: Paint) {
        skia.drawRect(SkiaRect(left, top, right, bottom), p.skia)
    }

    fun drawRect(r: RectF, p: Paint) = drawRect(r.left, r.top, r.right, r.bottom, p)

    fun drawRect(r: Rect, p: Paint) =
        drawRect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), p)

    open fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) {
        skia.drawRRect(RRect.makeLTRB(r.left, r.top, r.right, r.bottom, rx, ry), p.skia)
    }

    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, p: Paint) =
        drawRoundRect(RectF(left, top, right, bottom), rx, ry, p)

    open fun drawCircle(x: Float, y: Float, r: Float, p: Paint) {
        skia.drawCircle(x, y, r, p.skia)
    }

    open fun drawOval(r: RectF, p: Paint) {
        skia.drawOval(r.skia(), p.skia)
    }

    open fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {
        skia.drawLine(x0, y0, x1, y1, p.skia)
    }

    open fun drawArc(r: RectF, from: Float, sweep: Float, middle: Boolean, p: Paint) {
        skia.drawArc(r.left, r.top, r.right, r.bottom, from, sweep, middle, p.skia)
    }

    open fun drawPath(path: Path, p: Paint) {
        skia.drawPath(path.shape.asSkiaPath(), p.skia)
    }

    /** One line of words, standing on [y]. */
    open fun drawText(text: String, x: Float, y: Float, p: Paint) {
        if (text.isEmpty()) return
        val l = Letters.line(text, p)
        l.paint(skia, x - aside(l.maxIntrinsicWidth, p), y - l.alphabeticBaseline)
    }

    fun drawText(text: CharSequence, from: Int, to: Int, x: Float, y: Float, p: Paint) =
        drawText(text.substring(from, to), x, y, p)

    /** How far to the left of where they are asked for words [wide] begin. */
    internal fun aside(wide: Float, p: Paint): Float =
        when (p.textAlign) {
            Paint.Align.LEFT -> 0f
            Paint.Align.CENTER -> wide / 2
            Paint.Align.RIGHT -> wide
        }

    /** Words that have been laid out in lines, [text] being what they say. */
    internal open fun drawLaid(text: String, made: Paragraph, p: Paint) {
        made.paint(skia, 0f, 0f)
    }

    fun drawBitmap(b: Bitmap, x: Float, y: Float, p: Paint?) =
        put(b, SkiaRect.makeWH(b.width.toFloat(), b.height.toFloat()), RectF(x, y, x + b.width, y + b.height), p)

    fun drawBitmap(b: Bitmap, from: Rect?, to: RectF, p: Paint?) =
        put(b, from?.skia() ?: SkiaRect.makeWH(b.width.toFloat(), b.height.toFloat()), to, p)

    fun drawBitmap(b: Bitmap, from: Rect?, to: Rect, p: Paint?) =
        drawBitmap(
            b,
            from,
            RectF(to.left.toFloat(), to.top.toFloat(), to.right.toFloat(), to.bottom.toFloat()),
            p,
        )

    internal open fun put(b: Bitmap, from: SkiaRect, to: RectF, p: Paint?) {
        // On the screen the same picture comes again and again, mostly as large as it is.
        val small = onto != null || to.width() < from.width * 0.75f
        skia.drawImageRect(
            if (onto == null) b.image else Image.makeFromBitmap(b.skia),
            from,
            to.skia(),
            FilterMipmap(FilterMode.LINEAR, if (small) MipmapMode.LINEAR else MipmapMode.NONE),
            p?.skia ?: SkiaPaint(),
            true,
        )
    }

    open fun clipPath(path: Path): Boolean {
        skia.clipPath(path.shape.asSkiaPath(), true)
        return true
    }

    open fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        skia.clipRect(SkiaRect(left, top, right, bottom), true)
        return true
    }

    fun clipRect(r: RectF): Boolean = clipRect(r.left, r.top, r.right, r.bottom)

    open fun save(): Int = skia.save()

    open fun restore() {
        skia.restore()
    }

    open fun translate(x: Float, y: Float) {
        skia.translate(x, y)
    }

    open fun scale(x: Float, y: Float) {
        skia.scale(x, y)
    }

    fun scale(x: Float, y: Float, px: Float, py: Float) {
        translate(px, py)
        scale(x, y)
        translate(-px, -py)
    }

    open fun concat(how: Matrix?) {
        how?.let { skia.concat(it.skia()) }
    }

    open fun rotate(degrees: Float) {
        skia.rotate(degrees)
    }

    fun rotate(degrees: Float, x: Float, y: Float) {
        translate(x, y)
        rotate(degrees)
        translate(-x, -y)
    }
}

/** The screen's own sheet, to be painted on as Android's is. */
val androidx.compose.ui.graphics.Canvas.nativeCanvas: Canvas
    get() = Canvas(this.skiaCanvas, null)
