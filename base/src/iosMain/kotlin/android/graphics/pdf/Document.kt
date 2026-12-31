// v2026.12.31
package android.graphics.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.asSkiaPath
import java.io.Closeable
import java.io.OutputStream
import kotlin.math.PI
import kotlinx.cinterop.useContents
import kue.base.toBytes
import kue.base.toNSData
import org.jetbrains.skia.Bitmap as Skia
import org.jetbrains.skia.Canvas as SkiaCanvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.PathVerb
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.paragraph.Paragraph
import platform.CoreGraphics.CGAffineTransformMake
import platform.CoreGraphics.CGContextAddCurveToPoint
import platform.CoreGraphics.CGContextAddEllipseInRect
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextAddPath
import platform.CoreGraphics.CGContextAddQuadCurveToPoint
import platform.CoreGraphics.CGContextAddRect
import platform.CoreGraphics.CGContextBeginPath
import platform.CoreGraphics.CGContextClip
import platform.CoreGraphics.CGContextClipToRect
import platform.CoreGraphics.CGContextClosePath
import platform.CoreGraphics.CGContextConcatCTM
import platform.CoreGraphics.CGContextDrawPath
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRestoreGState
import platform.CoreGraphics.CGContextRotateCTM
import platform.CoreGraphics.CGContextSaveGState
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetAlpha
import platform.CoreGraphics.CGContextSetLineCap
import platform.CoreGraphics.CGContextSetLineJoin
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextSetRGBStrokeColor
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGLineCap
import platform.CoreGraphics.CGLineJoin
import platform.CoreGraphics.CGPathCreateWithRoundedRect
import platform.CoreGraphics.CGPathDrawingMode
import platform.CoreGraphics.CGPathRelease
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSMutableData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIImage
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes

/** A PDF made page by page, by the iPhone itself: its words stay words, to be searched and picked out. */
class PdfDocument : Closeable {
    private val made = NSMutableData()
    private var open = false

    class PageInfo private constructor(val pageWidth: Int, val pageHeight: Int, val pageNumber: Int) {
        class Builder(private val wide: Int, private val tall: Int, private val number: Int) {
            fun create(): PageInfo = PageInfo(wide, tall, number)
        }
    }

    class Page internal constructor(val info: PageInfo, val canvas: Canvas)

    fun startPage(info: PageInfo): Page {
        val whole = CGRectMake(0.0, 0.0, info.pageWidth.toDouble(), info.pageHeight.toDouble())
        if (!open) UIGraphicsBeginPDFContextToData(made, whole, null)
        open = true
        UIGraphicsBeginPDFPageWithInfo(whole, null)
        return Page(info, PaperCanvas(UIGraphicsGetCurrentContext(), info.pageWidth, info.pageHeight))
    }

    /** The next page begins as this one ends. */
    fun finishPage(page: Page) {}

    fun writeTo(out: OutputStream) {
        close()
        out.write(made.toBytes())
    }

    override fun close() {
        if (open) UIGraphicsEndPDFContext()
        open = false
    }
}

/** A page of a PDF to paint on, measured from its top. */
private class PaperCanvas(private val c: CGContextRef?, override val width: Int, override val height: Int) :
    Canvas(SkiaCanvas(Skia().also { it.allocPixels(ImageInfo(1, 1, ColorType.N32, ColorAlphaType.PREMUL)) }), null) {
    private var kept = 1

    /** The line or shape just made, in the colour of [p]. */
    private fun paint(p: Paint) {
        fun part(n: Int) = n / 255.0
        val a = part(Color.alpha(p.color))
        val (r, g, b) = Triple(part(Color.red(p.color)), part(Color.green(p.color)), part(Color.blue(p.color)))
        CGContextSetRGBFillColor(c, r, g, b, a)
        CGContextSetRGBStrokeColor(c, r, g, b, a)
        CGContextSetLineWidth(c, maxOf(p.strokeWidth.toDouble(), 0.25))
        CGContextSetLineCap(
            c,
            when (p.strokeCap) {
                Paint.Cap.BUTT -> CGLineCap.kCGLineCapButt
                Paint.Cap.ROUND -> CGLineCap.kCGLineCapRound
                Paint.Cap.SQUARE -> CGLineCap.kCGLineCapSquare
            },
        )
        CGContextSetLineJoin(
            c,
            when (p.strokeJoin) {
                Paint.Join.MITER -> CGLineJoin.kCGLineJoinMiter
                Paint.Join.ROUND -> CGLineJoin.kCGLineJoinRound
                Paint.Join.BEVEL -> CGLineJoin.kCGLineJoinBevel
            },
        )
        CGContextDrawPath(
            c,
            when (p.style) {
                Paint.Style.FILL -> CGPathDrawingMode.kCGPathFill
                Paint.Style.STROKE -> CGPathDrawingMode.kCGPathStroke
                Paint.Style.FILL_AND_STROKE -> CGPathDrawingMode.kCGPathFillStroke
            },
        )
    }

    private fun box(r: RectF) =
        CGRectMake(r.left.toDouble(), r.top.toDouble(), r.width().toDouble(), r.height().toDouble())

    override fun drawPaint(p: Paint) = drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)

    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, p: Paint) {
        CGContextBeginPath(c)
        CGContextAddRect(c, box(RectF(left, top, right, bottom)))
        paint(p)
    }

    override fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) {
        val x = rx.coerceIn(0f, r.width() / 2).toDouble()
        val y = ry.coerceIn(0f, r.height() / 2).toDouble()
        val path = CGPathCreateWithRoundedRect(box(r), x, y, null)
        CGContextBeginPath(c)
        CGContextAddPath(c, path)
        CGPathRelease(path)
        paint(p)
    }

    override fun drawCircle(x: Float, y: Float, r: Float, p: Paint) = drawOval(RectF(x - r, y - r, x + r, y + r), p)

    override fun drawOval(r: RectF, p: Paint) {
        CGContextBeginPath(c)
        CGContextAddEllipseInRect(c, box(r))
        paint(p)
    }

    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {
        CGContextBeginPath(c)
        CGContextMoveToPoint(c, x0.toDouble(), y0.toDouble())
        CGContextAddLineToPoint(c, x1.toDouble(), y1.toDouble())
        paint(Paint(p).apply { style = Paint.Style.STROKE })
    }

    override fun drawArc(r: RectF, from: Float, sweep: Float, middle: Boolean, p: Paint) {
        val path = Path()
        if (middle) path.moveTo(r.centerX(), r.centerY())
        path.arcTo(r, from, sweep)
        if (middle) path.close()
        drawPath(path, p)
    }

    override fun drawPath(path: Path, p: Paint) {
        trace(path)
        paint(p)
    }

    private fun trace(path: Path) {
        CGContextBeginPath(c)
        for (s in path.shape.asSkiaPath()) {
            if (s == null) continue
            val (a, b, d) = Triple(s.p1, s.p2, s.p3)
            when (s.verb) {
                PathVerb.MOVE -> s.p0?.let { CGContextMoveToPoint(c, it.x.toDouble(), it.y.toDouble()) }
                PathVerb.LINE -> a?.let { CGContextAddLineToPoint(c, it.x.toDouble(), it.y.toDouble()) }
                PathVerb.QUAD ->
                    if (a != null && b != null)
                        CGContextAddQuadCurveToPoint(c, a.x.toDouble(), a.y.toDouble(), b.x.toDouble(), b.y.toDouble())
                PathVerb.CONIC -> {
                    // A quarter of a circle or the like, as the curve that lies closest to it.
                    val from = s.p0
                    if (from != null && a != null && b != null) {
                        val k = 4.0 / 3 * s.conicWeight / (1 + s.conicWeight)
                        CGContextAddCurveToPoint(
                            c,
                            from.x + (a.x - from.x) * k,
                            from.y + (a.y - from.y) * k,
                            b.x + (a.x - b.x) * k,
                            b.y + (a.y - b.y) * k,
                            b.x.toDouble(),
                            b.y.toDouble(),
                        )
                    }
                }
                PathVerb.CUBIC ->
                    if (a != null && b != null && d != null)
                        CGContextAddCurveToPoint(
                            c,
                            a.x.toDouble(),
                            a.y.toDouble(),
                            b.x.toDouble(),
                            b.y.toDouble(),
                            d.x.toDouble(),
                            d.y.toDouble(),
                        )
                PathVerb.CLOSE -> CGContextClosePath(c)
                PathVerb.DONE -> {}
            }
        }
    }

    override fun drawText(text: String, x: Float, y: Float, p: Paint) {
        if (text.isEmpty()) return
        val face = p.typeface ?: Typeface.DEFAULT
        val font = (if (p.isFakeBoldText) Typeface.create(face, face.style or Typeface.BOLD) else face).ui(p.textSize)
        fun part(n: Int) = n / 255.0
        val ink =
            UIColor(
                red = part(Color.red(p.color)),
                green = part(Color.green(p.color)),
                blue = part(Color.blue(p.color)),
                alpha = part(Color.alpha(p.color)),
            )
        val how = mapOf<Any?, Any?>(NSFontAttributeName to font, NSForegroundColorAttributeName to ink)
        val words = NSString.create(string = text.replace('\n', ' '))
        val wide = words.sizeWithAttributes(how).useContents { width }.toFloat()
        words.drawAtPoint(CGPointMake((x - aside(wide, p)).toDouble(), y - font.ascender), how)
    }

    override fun drawLaid(text: String, made: Paragraph, p: Paint) {
        val from = Paint(p).apply { textAlign = Paint.Align.LEFT }
        for (l in made.lineMetrics) {
            val row = text.substring(l.startIndex.coerceIn(0, text.length), l.endExcludingWhitespaces.coerceIn(0, text.length))
            drawText(row, l.left.toFloat(), l.baseline.toFloat(), from)
        }
    }

    override fun put(b: Bitmap, from: SkiaRect, to: RectF, p: Paint?) {
        val whole = from.left == 0f && from.top == 0f && from.width == b.width.toFloat() && from.height == b.height.toFloat()
        val part =
            if (whole) b
            else Bitmap.createBitmap(b, from.left.toInt(), from.top.toInt(), from.width.toInt(), from.height.toInt())
        val out = java.io.ByteArrayOutputStream()
        part.compress(Bitmap.CompressFormat.PNG, 100, out)
        val picture = UIImage.imageWithData(out.toByteArray().toNSData()) ?: return
        CGContextSaveGState(c)
        if (p != null) CGContextSetAlpha(c, p.alpha / 255.0)
        picture.drawInRect(box(to))
        CGContextRestoreGState(c)
    }

    override fun clipPath(path: Path): Boolean {
        trace(path)
        CGContextClip(c)
        return true
    }

    override fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        CGContextClipToRect(c, box(RectF(left, top, right, bottom)))
        return true
    }

    override fun save(): Int {
        CGContextSaveGState(c)
        return kept++
    }

    override fun restore() {
        if (kept <= 1) return
        kept--
        CGContextRestoreGState(c)
    }

    override fun translate(x: Float, y: Float) = CGContextTranslateCTM(c, x.toDouble(), y.toDouble())

    override fun scale(x: Float, y: Float) = CGContextScaleCTM(c, x.toDouble(), y.toDouble())

    override fun rotate(degrees: Float) = CGContextRotateCTM(c, degrees * PI / 180)

    override fun concat(how: Matrix?) {
        val m = how?.skia()?.mat ?: return
        fun n(i: Int) = m[i].toDouble()
        CGContextConcatCTM(c, CGAffineTransformMake(n(0), n(3), n(1), n(4), n(2), n(5)))
    }
}
