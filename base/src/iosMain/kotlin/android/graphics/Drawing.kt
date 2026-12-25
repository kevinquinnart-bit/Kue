// v2026.12.25
package android.graphics

import androidx.compose.ui.geometry.Rect as Box
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path as Shape
import androidx.compose.ui.graphics.asSkiaPath
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.GradientStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.Shader as SkiaShader

private fun Rect.skia() = SkiaRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun RectF.skia() = SkiaRect(left, top, right, bottom)

/** Colours that run from one to another over what is painted. */
abstract class Shader internal constructor(internal val skia: SkiaShader) {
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
) : Shader(SkiaShader.makeLinearGradient(x0, y0, x1, y1, colours, places, style(tile))) {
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
) : Shader(SkiaShader.makeRadialGradient(x, y, r, colours, places, style(tile))) {
    constructor(
        x: Float,
        y: Float,
        r: Float,
        from: Int,
        to: Int,
        tile: TileMode,
    ) : this(x, y, r, intArrayOf(from, to), null, tile)
}

private fun style(tile: Shader.TileMode) = GradientStyle(tile.skia, true, null)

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

    init {
        skia.isAntiAlias = isAntiAlias
        skia.color = color
    }

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
    }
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

    enum class Direction {
        CW,
        CCW,
    }
}

/** Paints onto a picture. */
class Canvas(private val onto: Bitmap) {
    private val skia = SkiaCanvas(onto.skia)

    val width: Int
        get() = onto.width

    val height: Int
        get() = onto.height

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
        skia.drawImageRect(
            Image.makeFromBitmap(b.skia),
            from,
            to.skia(),
            FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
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

    fun rotate(degrees: Float) {
        skia.rotate(degrees)
    }

    fun rotate(degrees: Float, x: Float, y: Float) {
        skia.rotate(degrees, x, y)
    }
}
