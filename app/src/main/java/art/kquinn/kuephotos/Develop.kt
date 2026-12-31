// v2026.12.31
package art.kquinn.kuephotos

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A box inside a picture, each side from 0 (left or top) to 1. */
data class Part(val l: Float, val t: Float, val r: Float, val b: Float) {
    val wide: Float
        get() = r - l

    val high: Float
        get() = b - t
}

/** A line drawn on a picture: its points as [Part] measures them, its colour, and how thick for a picture 1 wide. */
data class Stroke(val points: List<Pair<Float, Float>>, val colour: Int, val thick: Float)

/** Everything done to a picture. Nothing is done to the picture itself until it is saved, as a new one. */
data class Edit(
    val turn: Int = 0,
    val flip: Boolean = false,
    val tilt: Float = 0f,
    val crop: Part = WHOLE,
    val light: Float = 0f,
    val contrast: Float = 0f,
    val colour: Float = 0f,
    val warmth: Float = 0f,
    val fade: Float = 0f,
    val corners: Float = 0f,
    val look: Int = 0,
    val hides: List<Part> = emptyList(),
    val strokes: List<Stroke> = emptyList(),
) {
    companion object {
        val WHOLE = Part(0f, 0f, 1f, 1f)
    }
}

/** The darkroom: colours as a table of numbers, boxes, and the picture put together. The sums are plain Kotlin. */
object Develop {
    val looks = listOf("As it is", "Bright", "Film", "Cool", "Faded", "Dusk", "Mono", "Ink", "Old")

    private val same = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)

    /** First [b] and then [a], as one table. */
    fun then(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(20)
        for (r in 0..3) for (c in 0..4) {
            var v = if (c == 4) a[r * 5 + 4] else 0f
            for (k in 0..3) v += a[r * 5 + k] * b[k * 5 + c]
            o[r * 5 + c] = v
        }
        return o
    }

    private fun scale(r: Float, g: Float, b: Float, up: Float = 0f) = floatArrayOf(r, 0f, 0f, 0f, up, 0f, g, 0f, 0f, up, 0f, 0f, b, 0f, up, 0f, 0f, 0f, 1f, 0f)

    private fun strong(s: Float): FloatArray = scale(s, s, s, 128f * (1 - s))

    /** Colour: 0 is grey, 1 is as it is. */
    private fun rich(s: Float): FloatArray {
        val r = 0.2126f * (1 - s)
        val g = 0.7152f * (1 - s)
        val b = 0.0722f * (1 - s)
        return floatArrayOf(r + s, g, b, 0f, 0f, r, g + s, b, 0f, 0f, r, g, b + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
    }

    private fun faded(f: Float): FloatArray = scale(1 - 0.28f * f, 1 - 0.28f * f, 1 - 0.28f * f, 44f * f)

    fun look(i: Int): FloatArray =
        when (i) {
            1 -> then(strong(1.12f), then(rich(1.35f), scale(1f, 1f, 1f, 8f)))
            2 -> then(faded(0.35f), then(scale(1.08f, 1.0f, 0.88f), strong(1.08f)))
            3 -> then(scale(0.92f, 1.0f, 1.12f), rich(0.9f))
            4 -> then(faded(0.9f), rich(0.75f))
            5 -> then(scale(1.08f, 0.94f, 1.04f), then(faded(0.3f), strong(1.1f)))
            6 -> rich(0f)
            7 -> then(strong(1.5f), rich(0f))
            8 -> then(scale(1.12f, 0.98f, 0.76f), then(faded(0.4f), rich(0.15f)))
            else -> same
        }

    /** Every change of colour in [e], as one table. */
    fun table(e: Edit): FloatArray {
        var m = look(e.look)
        m = then(rich(1 + e.colour), m)
        m = then(scale(1 + e.warmth * 0.16f, 1f, 1 - e.warmth * 0.16f), m)
        m = then(strong(1 + e.contrast * 0.6f), m)
        m = then(scale(1f, 1f, 1f, e.light * 70f), m)
        if (e.fade > 0f) m = then(faded(e.fade), m)
        return m
    }

    /** One colour through a table, kept between 0 and 255. */
    fun through(m: FloatArray, r: Int, g: Int, b: Int): Triple<Int, Int, Int> {
        fun one(row: Int) = (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 3] * 255 + m[row * 5 + 4]).roundToInt().coerceIn(0, 255)
        return Triple(one(0), one(1), one(2))
    }

    /** Better by itself: light and contrast that spread [counts] (how many dots at each brightness) over the range. */
    fun better(counts: IntArray): Pair<Float, Float> {
        val all = counts.sum()
        if (all == 0) return 0f to 0f
        fun at(part: Float): Int {
            var sum = 0
            for (i in counts.indices) {
                sum += counts[i]
                if (sum >= all * part) return i
            }
            return 255
        }
        val low = at(0.01f)
        val high = at(0.99f)
        val mid = at(0.5f)
        val stretch = 235f / max(60, high - low)
        val contrast = ((stretch - 1) / 0.6f).coerceIn(0f, 0.4f)
        val then = (mid - 128) * (1 + contrast * 0.6f) + 128
        return ((118 - then) * 0.45f / 70f).coerceIn(-0.45f, 0.45f) to contrast
    }

    /** How much bigger a picture has to be to leave no corner bare when it is tilted. */
    fun fill(w: Float, h: Float, degrees: Float): Float {
        val a = Math.toRadians(abs(degrees).toDouble())
        return max((w * cos(a) + h * sin(a)) / w, (w * sin(a) + h * cos(a)) / h).toFloat()
    }

    /** The biggest box of one shape ([wide] over [high]) in the middle of a picture [w] by [h]. */
    fun shaped(w: Int, h: Int, wide: Float, high: Float): Part {
        val want = wide / high
        val is_ = w.toFloat() / h
        return if (is_ > want) {
            val part = want / is_
            Part((1 - part) / 2, 0f, (1 + part) / 2, 1f)
        } else {
            val part = is_ / want
            Part(0f, (1 - part) / 2, 1f, (1 + part) / 2)
        }
    }

    /** A box moved by one corner or its middle, kept inside the picture and never smaller than a tenth. */
    fun moved(p: Part, corner: Int, dx: Float, dy: Float): Part =
        when (corner) {
            0 -> p.copy(l = (p.l + dx).coerceIn(0f, p.r - 0.1f), t = (p.t + dy).coerceIn(0f, p.b - 0.1f))
            1 -> p.copy(r = (p.r + dx).coerceIn(p.l + 0.1f, 1f), t = (p.t + dy).coerceIn(0f, p.b - 0.1f))
            2 -> p.copy(l = (p.l + dx).coerceIn(0f, p.r - 0.1f), b = (p.b + dy).coerceIn(p.t + 0.1f, 1f))
            3 -> p.copy(r = (p.r + dx).coerceIn(p.l + 0.1f, 1f), b = (p.b + dy).coerceIn(p.t + 0.1f, 1f))
            else -> {
                val x = dx.coerceIn(-p.l, 1 - p.r)
                val y = dy.coerceIn(-p.t, 1 - p.b)
                Part(p.l + x, p.t + y, p.r + x, p.b + y)
            }
        }

    /** The picture with everything done to it. [cut]: false leaves the whole of it, to choose the crop on. */
    fun make(from: Bitmap, e: Edit, cut: Boolean = true): Bitmap {
        val m = Matrix()
        if (e.flip) m.postScale(-1f, 1f)
        m.postRotate(90f * e.turn)
        val up = if (e.turn == 0 && !e.flip) from else Bitmap.createBitmap(from, 0, 0, from.width, from.height, m, true)
        val w = up.width
        val h = up.height
        val c = if (cut) e.crop else Edit.WHOLE
        val out = Bitmap.createBitmap((w * c.wide).roundToInt().coerceAtLeast(1), (h * c.high).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.translate(-w * c.l, -h * c.t)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(table(e)))
        canvas.save()
        if (e.tilt != 0f) {
            val s = fill(w.toFloat(), h.toFloat(), e.tilt)
            canvas.rotate(e.tilt, w / 2f, h / 2f)
            canvas.scale(s, s, w / 2f, h / 2f)
        }
        canvas.drawBitmap(up, 0f, 0f, paint)
        canvas.restore()
        for (p in e.hides) hide(out, canvas, p, w, h, c)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        for (s in e.strokes) {
            if (s.points.isEmpty()) continue
            pen.color = s.colour
            pen.strokeWidth = s.thick * w
            val path = Path()
            s.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
            if (s.points.size == 1) path.lineTo(s.points[0].first * w + 0.1f, s.points[0].second * h)
            canvas.drawPath(path, pen)
        }
        if (e.corners > 0f) {
            val cx = w * (c.l + c.r) / 2
            val cy = h * (c.t + c.b) / 2
            val far = sqrt(out.width.toFloat() * out.width + out.height.toFloat() * out.height) / 2
            val dark = Paint()
            dark.shader = RadialGradient(cx, cy, far, intArrayOf(0, 0, ((e.corners * 200).toInt() shl 24)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(w * c.l, h * c.t, w * c.r, h * c.b, dark)
        }
        if (up !== from) up.recycle()
        return out
    }

    /**
     * Squares over a face or a number plate, each one colour. Only about seven across, so that there is nothing left of
     * it to bring back, however large it is.
     */
    private fun hide(out: Bitmap, canvas: Canvas, p: Part, w: Int, h: Int, c: Part) {
        val x0 = ((p.l - c.l) * w).roundToInt().coerceIn(0, out.width)
        val y0 = ((p.t - c.t) * h).roundToInt().coerceIn(0, out.height)
        val x1 = ((p.r - c.l) * w).roundToInt().coerceIn(0, out.width)
        val y1 = ((p.b - c.t) * h).roundToInt().coerceIn(0, out.height)
        if (x1 - x0 < 2 || y1 - y0 < 2) return
        val piece = Bitmap.createBitmap(out, x0, y0, x1 - x0, y1 - y0)
        val across = if (piece.width >= piece.height) 7 else max(2, 7 * piece.width / piece.height)
        val small = Bitmap.createScaledBitmap(piece, across, max(2, across * piece.height / piece.width).coerceAtMost(14), true)
        canvas.save()
        canvas.translate(w * c.l, h * c.t)
        canvas.drawBitmap(small, Rect(0, 0, small.width, small.height), RectF(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat()), Paint())
        canvas.restore()
        piece.recycle()
    }

    fun counts(b: Bitmap): IntArray {
        val out = IntArray(256)
        val step = max(1, max(b.width, b.height) / 200)
        for (y in 0 until b.height step step) for (x in 0 until b.width step step) {
            val p = b.getPixel(x, y)
            out[((p shr 16 and 255) * 54 + (p shr 8 and 255) * 183 + (p and 255) * 19) shr 8]++
        }
        return out
    }

    // Collages

    val patterns = listOf("Even", "One large", "Strip")

    /** Where each of [n] pictures goes on a collage: rows as even as they can be, or one large with the rest beside it. */
    fun places(n: Int, pattern: Int): List<Part> {
        if (n <= 0) return emptyList()
        if (pattern == 2) return List(n) { Part(0f, it / n.toFloat(), 1f, (it + 1) / n.toFloat()) }
        if (pattern == 1 && n > 1) {
            val big = 0.66f
            return listOf(Part(0f, 0f, big, 1f)) + List(n - 1) { Part(big, it / (n - 1f), 1f, (it + 1) / (n - 1f)) }
        }
        val rows = sqrt(n.toDouble()).roundToInt().coerceAtLeast(1)
        val out = ArrayList<Part>()
        var left = n
        for (r in 0 until rows) {
            val here = (left + rows - r - 1) / (rows - r)
            for (i in 0 until here) out += Part(i / here.toFloat(), r / rows.toFloat(), (i + 1) / here.toFloat(), (r + 1) / rows.toFloat())
            left -= here
        }
        return out
    }

    /** The pictures on one sheet, each filling its place from its middle. */
    fun collage(all: List<Bitmap>, pattern: Int, wide: Int, high: Int, gap: Float, paper: Int): Bitmap {
        val out = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(paper)
        val g = gap * wide
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for ((b, p) in all.zip(places(all.size, pattern))) {
            val to = RectF(g / 2 + p.l * (wide - g) + g / 2, g / 2 + p.t * (high - g) + g / 2, g / 2 + p.r * (wide - g) - g / 2, g / 2 + p.b * (high - g) - g / 2)
            val s = shaped(b.width, b.height, to.width(), to.height())
            canvas.drawBitmap(b, Rect((s.l * b.width).toInt(), (s.t * b.height).toInt(), (s.r * b.width).toInt(), (s.b * b.height).toInt()), to, paint)
        }
        return out
    }
}
