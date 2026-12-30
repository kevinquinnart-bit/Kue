// v2026.12.30
package android.graphics

import androidx.compose.ui.geometry.Rect as Box
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path as Shape
import androidx.compose.ui.graphics.asSkiaPath
import androidx.compose.ui.graphics.nativeCanvas as skiaCanvas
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

/** What something is painted with. */
class Paint(flags: Int = 0) {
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

/** Paints onto a picture, or straight onto the screen. */
class Canvas internal constructor(private val sheet: SkiaCanvas, private val onto: Bitmap?) {
    constructor(onto: Bitmap) : this(SkiaCanvas(onto.skia), onto)

    private val skia: SkiaCanvas
        get() {
            onto?.changed()
            return sheet
        }

    val width: Int
        get() = onto?.width ?: 0

    val height: Int
        get() = onto?.height ?: 0

    fun drawColor(c: Int) = drawPaint(Paint().apply { color = c })

    fun drawPaint(p: Paint) {
        skia.drawPaint(p.skia)
    }

    fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: Paint) {
        skia.drawRect(SkiaRect(left, top, right, bottom), p.skia)
    }

    fun drawRect(r: RectF, p: Paint) {
        skia.drawRect(r.skia(), p.skia)
    }

    fun drawRect(r: Rect, p: Paint) {
        skia.drawRect(r.skia(), p.skia)
    }

    fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) {
        skia.drawRRect(RRect.makeLTRB(r.left, r.top, r.right, r.bottom, rx, ry), p.skia)
    }

    fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, p: Paint) =
        drawRoundRect(RectF(left, top, right, bottom), rx, ry, p)

    fun drawCircle(x: Float, y: Float, r: Float, p: Paint) {
        skia.drawCircle(x, y, r, p.skia)
    }

    fun drawOval(r: RectF, p: Paint) {
        skia.drawOval(r.skia(), p.skia)
    }

    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {
        skia.drawLine(x0, y0, x1, y1, p.skia)
    }

    fun drawArc(r: RectF, from: Float, sweep: Float, middle: Boolean, p: Paint) {
        skia.drawArc(r.left, r.top, r.right, r.bottom, from, sweep, middle, p.skia)
    }

    fun drawPath(path: Path, p: Paint) {
        skia.drawPath(path.shape.asSkiaPath(), p.skia)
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

    private fun put(b: Bitmap, from: SkiaRect, to: RectF, p: Paint?) {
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

    fun clipPath(path: Path): Boolean {
        skia.clipPath(path.shape.asSkiaPath(), true)
        return true
    }

    fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        skia.clipRect(SkiaRect(left, top, right, bottom), true)
        return true
    }

    fun clipRect(r: RectF): Boolean = clipRect(r.left, r.top, r.right, r.bottom)

    fun save(): Int = skia.save()

    fun restore() {
        skia.restore()
    }

    fun translate(x: Float, y: Float) {
        skia.translate(x, y)
    }

    fun scale(x: Float, y: Float) {
        skia.scale(x, y)
    }

    fun scale(x: Float, y: Float, px: Float, py: Float) {
        skia.translate(px, py)
        skia.scale(x, y)
        skia.translate(-px, -py)
    }

    fun concat(how: Matrix?) {
        how?.let { skia.concat(it.skia()) }
    }

    fun rotate(degrees: Float) {
        skia.rotate(degrees)
    }

    fun rotate(degrees: Float, x: Float, y: Float) {
        skia.rotate(degrees, x, y)
    }
}

/** The screen's own sheet, to be painted on as Android's is. */
val androidx.compose.ui.graphics.Canvas.nativeCanvas: Canvas
    get() = Canvas(this.skiaCanvas, null)
