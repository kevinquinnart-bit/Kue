// v2026.12.30
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as Paper
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A page as a picture, and where on the screen it lies. */
class Sheet(val picture: Bitmap, val at: RectF)

/** The pages of an open book, as they are turned one at a time. */
interface Leaves {
    /** Whether the pages are laid out, so that it is known which comes next. */
    val steady: Boolean

    /** Whether there is a page [step] on from the one that shows: 1 the next, -1 the one before. */
    fun has(step: Int): Boolean

    /** That page, when its picture is made already. */
    fun ready(step: Int): Sheet?

    /** The same, made now if it wasn't. */
    suspend fun sheet(step: Int): Sheet?

    /** From here on the page [step] on is the one that shows; [byHand] when a finger turned it. */
    fun turned(step: Int, byHand: Boolean)

    /** Waits until what is under the turned page shows that page itself. */
    suspend fun settled()

    /** The last page was turned over. */
    fun ended()
}

/** Turns the pages of [book]: under the finger, and on from where it is let go. */
class Turner(private val scope: CoroutineScope, private val book: Leaves) {
    /** A page on its way over, [over], and the one that comes to light under it; null past the last. */
    internal class Turn(val step: Int, val over: Sheet, val under: Sheet?, from: Float) {
        /** How far over it is: 0 flat on the right, 1 gone to the left. */
        val gone = Animatable(from)

        /** Where it ends when it is turned. */
        val end
            get() = if (step > 0) 1f else 0f
    }

    internal var turn by mutableStateOf<Turn?>(null)
        private set

    /** How far down the page it is held, 0 to 1. */
    internal var grip = GRIP
        private set

    /** How far up the finger has gone since, as a part of the page's height. */
    internal var risen by mutableFloatStateOf(0f)
        private set

    /** How wide the pages' part of the screen is, and how tall. */
    internal var wide = 1f
    internal var tall = 1f

    private var finish: Job? = null
    private var make: Job? = null
    private var step = 0
    private var pulled = 0f

    /** When the page that shows was come to. */
    private var came = 0L

    /** A page let go of before its picture was made, still to be turned. */
    private var owed = 0

    /** Whether a page is on its way over now. */
    val busy: Boolean
        get() = turn != null

    /** A finger takes hold of the next page ([way] 1) or the one before (-1), at [grip] of the way down. */
    fun begin(way: Int, grip: Float) {
        step = 0
        if (!book.steady) return
        if (owed != 0) moveOn(owed, true)
        owed = 0
        pulled = 0f
        if (way < 0 && !book.has(-1)) return
        // Pages flicked over quickly stop at the last: turning that one shuts the book.
        if (way > 0 && !book.has(1) && SystemClock.uptimeMillis() - came < LINGER) return
        step = way
        finish?.cancel()
        make?.cancel()
        this.grip = grip
        risen = 0f
        val last = turn
        val over = book.ready(if (step > 0) 0 else -1)
        val under = if (step > 0) book.ready(1) else book.ready(0)
        if (over != null && (under != null || (step > 0 && !book.has(1)))) {
            turn = Turn(step, over, under, where())
        } else {
            // The page turned last lies still meanwhile.
            if (last != null) scope.launch { last.gone.snapTo(last.end) }
            make = scope.launch {
                val s = step
                val o = book.sheet(if (s > 0) 0 else -1) ?: return@launch
                val u = if (s > 0) (if (book.has(1)) book.sheet(1) else null) else book.sheet(0)
                turn = Turn(s, o, u, where(s))
            }
        }
    }

    fun pull(by: Float, down: Float = 0f) {
        if (step == 0) return
        pulled += by
        risen -= down / tall
        val t = turn ?: return
        if (make?.isActive == true) return
        val to = where()
        // Not once it is let go of: then it moves by itself.
        scope.launch { if (step != 0) t.gone.snapTo(to) }
    }

    /**
     * Where the page is for how far it has been pulled: its free edge, or the bend coming back, stays by the finger.
     */
    private fun where(step: Int = this.step): Float =
        if (step > 0) (-pulled / (2 * wide)).coerceIn(0f, 1f)
        else {
            // How far the bend is out depends on how round it is there, which depends on where the page is.
            var gone = 1f
            repeat(6) {
                val bend = Curl.round(wide, gone) * (PI.toFloat() / 2 - 1)
                gone = (1 - (pulled.coerceAtLeast(0f) + bend) / wide).coerceIn(0f, 1f)
            }
            gone
        }

    /** Let go at [speed], in dots a second: over it goes, or back. */
    fun letGo(speed: Float) {
        val s = step
        if (s == 0) return
        val along = -s * speed
        val go = along > FLICK || (-s * pulled > wide * ENOUGH && along > -FLICK)
        step = 0
        if (go && make?.isActive != true) moveOn(s, true) else if (go) owed = s
        finish = scope.launch { over(s, go) }
    }

    /** Turns a page with no swipe. [byHand]: a finger asked for it all the same, by a touch. */
    fun turn(way: Int, byHand: Boolean = false) {
        if (!book.steady || (way < 0 && !book.has(-1))) return
        begin(way, GRIP)
        step = 0
        val waiting = make?.isActive == true
        if (waiting) owed = way else moveOn(way, byHand)
        finish = scope.launch { over(way, true) }
    }

    private suspend fun over(s: Int, go: Boolean) {
        withTimeoutOrNull(WAIT) { make?.join() }
        if (owed != 0) {
            val o = owed
            owed = 0
            moveOn(o, true)
        }
        val t = turn
        if (t != null && t.step == s) {
            val to = if (go) t.end else 1 - t.end
            val left = abs(to - t.gone.value)
            val time = Motion.TURN * (LEAST + (1 - LEAST) * left)
            // From rest it lifts first; from under a finger it goes on at about the finger's pace.
            t.gone.animateTo(to, tween(time.toInt(), easing = if (left > 0.96f) Motion.turning else Motion.letGo))
        }
        if (go && s > 0 && t != null && t.under == null) {
            book.ended()
            return
        }
        rest()
    }

    private fun moveOn(step: Int, byHand: Boolean) {
        came = SystemClock.uptimeMillis()
        book.turned(step, byHand)
    }

    private fun rest() {
        if (turn == null) return
        finish = scope.launch {
            book.settled()
            turn = null
        }
    }

    /** Puts away a page on its way over: another part of the book is being gone to. */
    fun drop() {
        finish?.cancel()
        make?.cancel()
        owed = 0
        step = 0
        turn = null
    }

    private companion object {
        /** Held a little below the middle, when no finger holds it. */
        const val GRIP = 0.72f
        const val FLICK = 700f
        /** This much of the page's width is far enough. */
        const val ENOUGH = 0.2f
        const val WAIT = 1_500L
        const val LINGER = 700L
        const val LEAST = 0.35f
    }
}

/** A swipe either way turns a page of [turner]'s book; up, down and a long press stay with what is under it. */
@Composable
fun Modifier.turnedBy(turner: Turner, leftward: Boolean): Modifier {
    val edge = with(LocalDensity.current) { 32.dp.toPx() }
    return pointerInput(turner, leftward) {
            val side = if (leftward) -1 else 1
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val speed = VelocityTracker()
                speed.addPointerInputChange(down)
                var moved = Offset.Zero
                var held = false
                var ended = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val p = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!held && event.changes.size > 1) break
                        speed.addPointerInputChange(p)
                        val by = p.positionChange()
                        moved += by
                        if (held) {
                            p.consume()
                            turner.pull(by.x * side, by.y)
                        } else {
                            val slop = viewConfiguration.touchSlop
                            val along = abs(moved.x) > slop
                            if (abs(moved.y) > slop && abs(moved.y) >= abs(moved.x)) break
                            // Held still first: words are being picked out.
                            if (!along && p.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis)
                                break
                            if (along) {
                                held = true
                                p.consume()
                                turner.wide = size.width.toFloat()
                                turner.tall = size.height.coerceAtLeast(1).toFloat()
                                turner.begin(
                                    if (moved.x * side < 0) 1 else -1,
                                    (down.position.y / turner.tall).coerceIn(0f, 1f),
                                )
                                // What it moved beyond the first touch counts too: a quick flick may be only that.
                                turner.pull((moved.x - if (moved.x < 0) -slop else slop) * side)
                            }
                        }
                        if (!p.pressed) {
                            ended = true
                            if (held) turner.letGo(speed.calculateVelocity().x * side)
                            break
                        }
                    }
                } finally {
                    if (held && !ended) turner.letGo(0f)
                }
            }
        }
        // A page is taken hold of near its edges, where Android would take the same swipe for its Back: it leaves this
        // much of them to an app. Above and below, they still go back.
        .systemGestureExclusion { Rect(Offset(0f, it.size.height * 0.4f), Size(edge, it.size.height * 0.45f)) }
        .systemGestureExclusion {
            Rect(Offset(it.size.width - edge, it.size.height * 0.4f), Size(edge, it.size.height * 0.45f))
        }
        .semantics {
            customActions =
                listOf(
                    CustomAccessibilityAction("Next page") {
                        turner.turn(1)
                        true
                    },
                    CustomAccessibilityAction("Previous page") {
                        turner.turn(-1)
                        true
                    },
                )
        }
}

/** The page on its way over and the one under it, on [behind], over all of this part of the screen. */
@Composable
fun TurningPage(turner: Turner, paper: Color, leftward: Boolean, behind: Color = paper) {
    val t = turner.turn ?: return
    val curl = Curl
    Canvas(Modifier.fillMaxSize()) {
        turner.wide = size.width
        drawRect(behind)
        drawIntoCanvas {
            val held = Curl.Hold(t.gone.value, turner.grip, turner.risen)
            curl.draw(it.nativeCanvas, t.over, t.under, held, paper, behind, leftward, size.width, size.height)
        }
    }
}

/**
 * Draws a page that is being turned: flat up to where it leaves the book, bent over in the air, and on back above
 * itself with its other side up. It is seen from in front, so what is higher looks larger, and the page stands out over
 * the ones under it. It leans towards where it is held, the corner by the finger going first, and is upright again as
 * it is laid down.
 *
 * The page is cut into bands along the bend, narrow ones where it is round, and each is painted where it has got to:
 * only as much is painted as is seen.
 */
internal object Curl {
    /** How a page is held: how far over it is, how far down it was taken hold of, and how far up it was drawn since. */
    class Hold(val gone: Float, val grip: Float, val risen: Float = 0f)

    /**
     * How wide the bend is, for a page this [wide]: tight as it is picked up and laid down, wide in the air between.
     */
    fun round(wide: Float, gone: Float) = wide * (0.09f + 0.1f * sin(HALF_TURN * gone.coerceIn(0f, 1f)))

    private val HALF_TURN = PI.toFloat()

    /** The least a page leans, held near the middle, and the most, held by a corner. */
    private const val LEAN_LEAST = 0.13f
    private const val LEAN_MOST = 0.36f
    private const val LEAN_LIMIT = 0.5f

    /** Held above this much of the page, it is the top corner that goes first. */
    private const val UPPER = 0.35f

    /** How far off the page is seen from, in its own widths. */
    private const val SEEN_FROM = 3.4f
    private const val STRIPS = 12
    private const val TONES = 16

    /** How far each band reaches under the one beside it, so that no line shows between them. */
    private const val LAP = 0.8f

    /** How a shadow fades: from its darkest, through half of the way, to nothing. */
    private val PARTS = floatArrayOf(0f, 0.42f, 1f)

    /** How much of the page shows through its own back. */
    private const val THROUGH = 0.1f

    private val picture = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val page = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(
        c: Paper,
        over: Sheet,
        under: Sheet?,
        hold: Hold,
        paper: Color,
        behind: Color,
        leftward: Boolean,
        wide: Float,
        tall: Float,
    ) {
        c.save()
        // A book that turns the other way is drawn as one that turns this way, seen in a mirror.
        if (leftward) c.scale(-1f, 1f, wide / 2, 0f)
        val at = placed(over, leftward, wide)
        val below = under?.let { placed(it, leftward, wide) }
        if (under != null && below != null) show(c, under, below, leftward)
        else {
            fill.color = lerp(paper, Color.Black, 0.06f).toArgb()
            c.drawRect(at, fill)
        }
        if (hold.gone < 1f)
            Bent(c, RectF(0f, 0f, wide, tall), at, below ?: at, hold, paper, behind).draw(over, leftward)
        c.restore()
    }

    private fun placed(s: Sheet, leftward: Boolean, wide: Float) =
        if (leftward) RectF(wide - s.at.right, s.at.top, wide - s.at.left, s.at.bottom) else s.at

    private fun show(c: Paper, s: Sheet, at: RectF, leftward: Boolean) {
        if (!leftward) {
            c.drawBitmap(s.picture, null, at, picture)
            return
        }
        c.save()
        c.scale(-1f, 1f, at.centerX(), 0f)
        c.drawBitmap(s.picture, null, at, picture)
        c.restore()
    }

    /** The page's picture as something to paint with, lying at [at], and the [light] on it. */
    private class Ink(s: Sheet, at: RectF, leftward: Boolean, private val light: Shader? = null) {
        private val print = BitmapShader(s.picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        private val lying =
            Matrix().apply {
                setScale(at.width() / s.picture.width, at.height() / s.picture.height)
                if (leftward) postScale(-1f, 1f, at.width() / 2, 0f)
                postTranslate(at.left, at.top)
            }

        /** The same where [map] takes it: each of the two is moved by itself, and only then are they put together. */
        fun moved(map: Matrix): Shader {
            print.setLocalMatrix(Matrix(lying).apply { postConcat(map) })
            if (light == null) return print
            light.setLocalMatrix(map)
            return ComposeShader(print, light, PorterDuff.Mode.SRC_OVER)
        }
    }

    /** One picture of the page at [at] on its way over, with the one at [below] under it, in [room]. */
    private class Bent(
        private val c: Paper,
        /** The pages' part of the screen. */
        private val room: RectF,
        private val at: RectF,
        private val below: RectF,
        hold: Hold,
        paper: Color,
        private val behind: Color,
    ) {
        private val w = at.width()

        /** Further than any corner is from the bend, whichever way it leans. */
        private val beyond = 2 * (at.right + at.bottom)

        /** How far the page's free edge has come, from its right side to as far again past the left of the screen. */
        private val come = hold.gone.coerceAtLeast(0f) * 2 * at.right
        private val r = minOf(round(w, hold.gone), come / HALF_TURN)

        // Where the page leaves the book, at the height it is held, and which way that line looks.
        private val x = at.right - come / 2 - HALF_TURN * r / 2
        private val y = at.top + at.height() * hold.grip
        private val lean = leaning(hold)
        private val nx = cos(lean)
        private val ny = sin(lean)
        private val turned = Math.toDegrees(lean.toDouble()).toFloat()

        /** How far past that line the page reaches, at the corner that reaches furthest. */
        private val reach = (at.right - x) * nx + maxOf((at.top - y) * ny, (at.bottom - y) * ny)
        private val half = HALF_TURN * r
        private val dark = paper.luminance() < 0.2f
        private val back =
            lerp(paper, if (dark) Color.White else Color.Black, if (dark) 0.16f else 0.03f).copy(alpha = 1 - THROUGH)
        private val eye = SEEN_FROM * w
        private val strength = ((1 - hold.gone) / 0.22f).coerceIn(0f, 1f)
        private val shape = Path()
        private val map = Matrix()

        private fun leaning(hold: Hold): Float {
            val lower = hold.grip >= UPPER
            val part = if (lower) (hold.grip - UPPER) / (1 - UPPER) else (UPPER - hold.grip) / UPPER
            val most = LEAN_LEAST + (LEAN_MOST - LEAN_LEAST) * part.coerceIn(0f, 1f)
            val drawn = (if (lower) most else -most) + hold.risen * 0.7f
            // The corner goes first: it leans most a third of the way over.
            return drawn.coerceIn(-LEAN_LIMIT, LEAN_LIMIT) * sin(HALF_TURN * hold.gone.coerceIn(0f, 1f).pow(0.65f))
        }

        fun draw(s: Sheet, leftward: Boolean) {
            if (r < 0.5f) {
                clear(leaning = false)
                show(c, s, at, leftward)
                return
            }
            underIt()
            // Flat, up to where it leaves the book.
            clear(leaning = true)
            band(-beyond, 0f, -beyond, 0f, 0f, 0f, Ink(s, at, leftward))

            // The light comes from above and to the left: it catches the paper as it starts to rise, leaves it over
            // the top, and finds it again as it comes down. Each side of the paper is painted in one go with the light
            // on it, or a line would show wherever two bands meet.
            strips(0f, Ink(s, at, leftward, lit { tone(it) }))
            onIt()
            val other = Ink(s, at, leftward, lit { tone(it).compositeOver(back) })
            strips(HALF_TURN / 2, other)
            if (reach > half) {
                val far = half - reach
                band(half, reach, 0f, far, 2 * r, 2 * r, other)
                // The paper's own edge.
                cut(RectF(at.right - w * 0.0025f, at.top, at.right, at.bottom), half, reach)?.let {
                    fill.color =
                        (if (dark) Color.White else Color.Black).copy(alpha = if (dark) 0.24f else 0.16f).toArgb()
                    outline(it)
                    c.drawPath(shape, fill)
                }
            }
            page.shader = null
        }

        /**
         * A page of another size under it doesn't stick out from behind it before it is turned: what is there is
         * covered, up to the bend or, not [leaning], all of it.
         */
        private fun clear(leaning: Boolean) {
            if (at == below) return
            fill.color = behind.toArgb()
            if (!leaning) {
                c.drawRect(room, fill)
                return
            }
            c.save()
            c.clipRect(room)
            upright { c.drawRect(x - beyond, y - beyond, x, y + beyond, fill) }
            c.restore()
        }

        /** Draws with the bend upright at [x]. */
        private fun upright(draw: () -> Unit) {
            c.save()
            c.rotate(turned, x, y)
            draw()
            c.restore()
        }

        /** How much larger what is [high] over the book looks. */
        private fun near(high: Float) = eye / (eye - high)

        /** The point [along] past the bend and [across] it, [high] over the book, as it is seen. */
        private fun seen(along: Float, across: Float, high: Float, into: FloatArray, i: Int) {
            val by = near(high)
            into[i] = at.centerX() + (x + along * nx - across * ny - at.centerX()) * by
            into[i + 1] = at.centerY() + (y + along * ny + across * nx - at.centerY()) * by
        }

        private val from4 = FloatArray(8)
        private val to4 = FloatArray(8)

        /**
         * Paints the band of the page from [from] to [to] past the bend where it has got to: [there] and [then] past
         * it, [high] and [higher] over the book.
         */
        private fun band(from: Float, to: Float, there: Float, then: Float, high: Float, higher: Float, ink: Ink) {
            val by = abs(then - there) / (to - from)
            val lap = LAP / maxOf(by, 0.15f)
            val corners = cut(at, from - lap, to + lap) ?: return
            val tall = at.height()
            for ((i, p) in listOf(from to -tall, to to -tall, to to tall, from to tall).withIndex()) {
                seen(p.first, p.second, 0f, from4, 2 * i)
                seen(if (p.first == from) there else then, p.second, if (p.first == from) high else higher, to4, 2 * i)
            }
            map.setPolyToPoly(from4, 0, to4, 0, 4)
            outline(corners)
            // The picture is bent rather than the canvas, so that the edges stay smooth.
            page.shader = ink.moved(map)
            c.drawPath(shape, page)
        }

        /** Makes [shape] of [corners], where the band painted last has put them. */
        private fun outline(corners: FloatArray) {
            map.mapPoints(corners)
            shape.rewind()
            shape.moveTo(corners[0], corners[1])
            for (i in 1 until corners.size / 2) shape.lineTo(corners[2 * i], corners[2 * i + 1])
            shape.close()
        }

        /** The bend, a quarter round at a time, from the angle [first]. */
        private fun strips(first: Float, ink: Ink) {
            for (i in 0 until STRIPS) {
                val a0 = first + i * (HALF_TURN / 2) / STRIPS
                val a1 = first + (i + 1) * (HALF_TURN / 2) / STRIPS
                if (a0 * r >= reach) break
                band(a0 * r, a1 * r, r * sin(a0), r * sin(a1), r * (1 - cos(a0)), r * (1 - cos(a1)), ink)
            }
        }

        /** The light on the paper: [tone] for each angle round the bend, 0 to a half turn. */
        private fun lit(tone: (Float) -> Color): Shader =
            LinearGradient(
                x,
                y,
                x + nx * half,
                y + ny * half,
                IntArray(TONES + 1) { tone(HALF_TURN * it / TONES).toArgb() },
                null,
                Shader.TileMode.CLAMP,
            )

        /** The shade at an angle round the bend, 0 to a half turn, as one thin colour. */
        private fun tone(a: Float): Color {
            val most = if (dark) 0.34f else 0.3f
            val dim = if (a < HALF_TURN / 2) most * (1 - cos(a)) * (1 - cos(a)) else most * sin(a) * sin(a)
            val lit = if (dark && a < HALF_TURN / 2) 0.13f * sin(a) else 0f
            val alpha = 1 - (1 - dim) * (1 - lit)
            val grey = if (alpha > 0f) lit * (1 - dim) / alpha else 0f
            return Color(grey, grey, grey, alpha)
        }

        /** What the lifted page keeps the light from, on the one under it: wider and softer the higher it is. */
        private fun underIt() {
            val a = minOf(reach / r, HALF_TURN / 2)
            val crest = r * sin(a)
            // The bend is seen a little further out than it is.
            val out = maxOf(0f, (x + crest - at.centerX()) * (near(r * (1 - cos(a))) - 1))
            val from = x + crest * 0.5f
            val to = x + crest + out + r * 1.25f + w * 0.05f
            c.save()
            c.clipRect(below)
            upright {
                shadow.shader = fading(from, to, if (dark) 0.75f else 0.36f, if (dark) 0.36f else 0.14f)
                c.drawRect(x, y - beyond, to, y + beyond, shadow)
            }
            c.restore()
        }

        /** The shadow of the part that is over, all round it, on the page it came from. */
        private fun onIt() {
            if (reach <= half) return
            val far = w * 0.05f + r * 0.7f
            val near = if (dark) 0.6f else 0.24f
            val then = if (dark) 0.22f else 0.08f
            c.save()
            c.clipRect(at)
            upright {
                // On the paper that starts to rise too.
                c.clipRect(x - beyond, y - beyond, x + r, y + beyond)
                c.scale(-1f, 1f, x, 0f)
                c.translate(-half, 0f)
                c.rotate(-turned, x, y)
                // Dark all the way under it, as from in front some of that is seen past its edge.
                fill.color = inks(near, then)[0]
                c.drawRect(at, fill)
                shadow.shader = fading(at.right, at.right + far, near, then)
                c.drawRect(at.right, at.top, at.right + far, at.bottom, shadow)
                for ((edge, side) in listOf(at.top to -1f, at.bottom to 1f)) {
                    c.save()
                    c.translate(0f, edge)
                    c.scale(1f, side)
                    shadow.shader = fading(0f, far, near, then, down = true)
                    c.drawRect(at.left, 0f, at.right, far, shadow)
                    shadow.shader = RadialGradient(at.right, 0f, far, inks(near, then), PARTS, Shader.TileMode.CLAMP)
                    c.drawRect(at.right, 0f, at.right + far, far, shadow)
                    c.restore()
                }
            }
            c.restore()
        }

        /** The corners of what of [p] lies [from] to [to] past the bend; null when none does. */
        private fun cut(p: RectF, from: Float, to: Float): FloatArray? {
            var corners = floatArrayOf(p.left, p.top, p.right, p.top, p.right, p.bottom, p.left, p.bottom)
            for ((limit, side) in listOf(from to 1f, to to -1f)) {
                val kept = ArrayList<Float>(12)
                val n = corners.size / 2
                for (i in 0 until n) {
                    val ax = corners[2 * i]
                    val ay = corners[2 * i + 1]
                    val bx = corners[2 * ((i + 1) % n)]
                    val by = corners[2 * ((i + 1) % n) + 1]
                    val a = side * ((ax - x) * nx + (ay - y) * ny - limit)
                    val b = side * ((bx - x) * nx + (by - y) * ny - limit)
                    if (a >= 0) {
                        kept += ax
                        kept += ay
                    }
                    if ((a >= 0) != (b >= 0)) {
                        val t = a / (a - b)
                        kept += ax + (bx - ax) * t
                        kept += ay + (by - ay) * t
                    }
                }
                if (kept.size < 6) return null
                corners = kept.toFloatArray()
            }
            return corners
        }

        /** Black that fades from [near] at [from], through [then], to nothing at [to]. */
        private fun fading(from: Float, to: Float, near: Float, then: Float, down: Boolean = false): Shader =
            if (down) LinearGradient(0f, from, 0f, to, inks(near, then), PARTS, Shader.TileMode.CLAMP)
            else LinearGradient(from, 0f, to, 0f, inks(near, then), PARTS, Shader.TileMode.CLAMP)

        /** Fainter as the page is laid down: by then it is hardly over the book. */
        private fun inks(near: Float, then: Float) =
            intArrayOf(
                Color.Black.copy(alpha = near * strength).toArgb(),
                Color.Black.copy(alpha = then * strength).toArgb(),
                0,
            )
    }
}
