// v2026.12.29
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.Canvas as Paper
import android.graphics.LinearGradient
import android.graphics.Paint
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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

    /** How wide the pages' part of the screen is. */
    internal var wide = 1f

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

    fun pull(by: Float) {
        if (step == 0) return
        pulled += by
        val t = turn ?: return
        if (make?.isActive != true) scope.launch { t.gone.snapTo(where()) }
    }

    /**
     * Where the page is for how far it has been pulled: its free edge, or the fold coming back, stays by the finger.
     */
    private fun where(step: Int = this.step): Float =
        if (step > 0) (-pulled / (2 * wide)).coerceIn(0f, 1f)
        else {
            val r = Curl.round(wide)
            ((2 * (wide - pulled.coerceAtLeast(0f) + r) - PI.toFloat() * r) / (2 * wide)).coerceIn(0f, 1f)
        }

    /** Let go at [speed], in dots a second: over it goes, or back. */
    fun letGo(speed: Float) {
        val s = step
        if (s == 0) return
        val along = -s * speed
        val go = along > FLICK || (-s * pulled > wide * ENOUGH && along > -FLICK)
        step = 0
        if (go && make?.isActive != true) moveOn(s, true) else if (go) owed = s
        finish = scope.launch { over(s, go, abs(speed) > FLICK) }
    }

    /** Turns a page with no finger on it. */
    fun turn(way: Int) {
        if (!book.steady || (way < 0 && !book.has(-1))) return
        begin(way, GRIP)
        step = 0
        val waiting = make?.isActive == true
        if (waiting) owed = way else moveOn(way, false)
        finish = scope.launch { over(way, true, false) }
    }

    private suspend fun over(s: Int, go: Boolean, quick: Boolean) {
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
            val time = Motion.TURN * (LEAST + (1 - LEAST) * left) * (if (quick) QUICK else 1f)
            t.gone.animateTo(to, tween(time.toInt(), easing = if (left > 0.9f) Motion.turning else KueMotion.glide))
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
        const val LEAST = 0.3f
        const val QUICK = 0.8f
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
                        if (!p.pressed) {
                            if (held) {
                                p.consume()
                                ended = true
                                turner.letGo(speed.calculateVelocity().x * side)
                            }
                            break
                        }
                        moved += by
                        if (!held) {
                            val slop = viewConfiguration.touchSlop
                            if (abs(moved.y) > slop && abs(moved.y) >= abs(moved.x)) break
                            // Held still first: words are being picked out.
                            if (
                                p.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis &&
                                    abs(moved.x) <= slop
                            )
                                break
                            if (abs(moved.x) <= slop) continue
                            held = true
                            turner.wide = size.width.toFloat()
                            turner.begin(
                                if (moved.x * side < 0) 1 else -1,
                                (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f),
                            )
                            p.consume()
                            // What it moved beyond the first touch counts too: a quick flick may be only that.
                            turner.pull((moved.x - if (moved.x < 0) -slop else slop) * side)
                            continue
                        }
                        p.consume()
                        turner.pull(by.x * side)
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
            curl.draw(it.nativeCanvas, t.over, t.under, t.gone.value, turner.grip, paper, behind, leftward, size.width)
        }
    }
}

/**
 * Draws a page that is being turned: flat up to a fold, round over the fold as if over a roller, and on back above
 * itself, its paper's other side up. The fold leans towards where the page is held and is upright again as it goes.
 */
internal object Curl {
    /** The roller, for a page this wide. */
    fun round(wide: Float) = wide * 0.1f

    private const val LEAN = 0.3f
    private const val STRIPS = 12
    private const val TONES = 16
    private const val FAR = 20_000f

    /** How much of the page shows through its own back. */
    private const val THROUGH = 0.1f

    private val picture = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(
        c: Paper,
        over: Sheet,
        under: Sheet?,
        gone: Float,
        grip: Float,
        paper: Color,
        behind: Color,
        leftward: Boolean,
        wide: Float,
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
        if (gone < 1f) fold(c, over, at, below ?: at, gone.coerceAtLeast(0f), grip, paper, behind, leftward)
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

    private fun fold(
        c: Paper,
        s: Sheet,
        at: RectF,
        below: RectF,
        gone: Float,
        grip: Float,
        paper: Color,
        behind: Color,
        leftward: Boolean,
    ) {
        val pi = PI.toFloat()
        val w = at.width()
        // How far the page's free edge has come, from its right side to as far again past the left of the screen.
        val come = gone * 2 * at.right
        val r = minOf(round(w), come / pi)
        // A page of another size under it doesn't stick out from behind it before it is turned.
        fun clear(room: RectF) {
            if (at == below) return
            fill.color = behind.toArgb()
            c.drawRect(room, fill)
        }
        if (r < 0.5f) {
            clear(RectF(-FAR, -FAR, FAR, FAR))
            show(c, s, at, leftward)
            return
        }
        val x = at.right - come / 2 - pi * r / 2
        val y = at.top + at.height() * grip
        val lean = LEAN * (grip * 2 - 1).coerceIn(-1f, 1f) * sin(pi * gone)
        val turned = Math.toDegrees(lean.toDouble()).toFloat()
        // How far past the fold the page reaches, at the corner that reaches furthest.
        val nx = cos(lean)
        val ny = sin(lean)
        val reach = (at.right - x) * nx + maxOf((at.top - y) * ny, (at.bottom - y) * ny)
        val dark = paper.luminance() < 0.2f

        fun inFold(from: Float, to: Float, draw: () -> Unit) {
            c.save()
            c.rotate(turned, x, y)
            c.clipRect(x + from, y - FAR, x + to, y + FAR)
            draw()
            c.restore()
        }

        // The page with its points [from] past the fold moved to [there], and drawn out [by] from that point on.
        fun page(from: Float, there: Float, by: Float, draw: () -> Unit) {
            c.translate(x + there, 0f)
            c.scale(by, 1f)
            c.translate(-(x + from), 0f)
            c.rotate(-turned, x, y)
            draw()
        }

        // The light on the roller, on the page's own face: from above and to the left, so it catches the paper as it
        // starts to rise, leaves it over the top, and finds it again as it comes down.
        val half = pi * r
        val dimmed =
            turned(x, y, nx * half, ny * half) { a ->
                Color.Black.copy(
                    alpha =
                        if (a < pi / 2) (if (dark) 0.32f else 0.3f) * (1 - cos(a)) * (1 - cos(a))
                        else (if (dark) 0.32f else 0.3f) * sin(a) * sin(a)
                )
            }
        val lit =
            if (dark)
                turned(x, y, nx * half, ny * half) {
                    Color.White.copy(alpha = if (it < pi / 2) 0.13f * sin(it) else 0f)
                }
            else null
        fun shade() {
            for (light in listOfNotNull(lit, dimmed)) {
                shadow.shader = light
                c.drawRect(at, shadow)
            }
        }

        // What the lifted page keeps the light from, on the one under it.
        val quarter = pi * r / 2
        val crest = r * sin(minOf(reach, quarter) / r)
        val soft = r * 1.3f + w * 0.04f
        c.save()
        c.clipRect(below)
        inFold(crest * 0.5f, crest + soft) {
            shadow.shader =
                LinearGradient(
                    x + crest * 0.5f,
                    0f,
                    x + crest + soft,
                    0f,
                    intArrayOf(argb(if (dark) 0.75f else 0.38f), argb(if (dark) 0.35f else 0.14f), 0),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            c.drawRect(x + crest * 0.5f, y - FAR, x + crest + soft, y + FAR, shadow)
        }
        c.restore()

        // Flat, up to the fold.
        inFold(-FAR, 0.7f) {
            clear(RectF(x - FAR, y - FAR, x + FAR, y + FAR))
            c.rotate(-turned, x, y)
            show(c, s, at, leftward)
        }

        // Up the near side of the roller.
        fun strips(first: Float, draw: () -> Unit) {
            for (i in 0 until STRIPS) {
                val a0 = first + i * (pi / 2) / STRIPS
                val a1 = first + (i + 1) * (pi / 2) / STRIPS
                if (a0 * r >= reach) break
                val g0 = r * sin(a0)
                val g1 = r * sin(a1)
                inFold(minOf(g0, g1) - 0.7f, maxOf(g0, g1) + 0.7f) {
                    page(a0 * r, g0, (g1 - g0) / ((a1 - a0) * r)) {
                        draw()
                        shade()
                    }
                }
            }
        }
        strips(0f) { show(c, s, at, leftward) }

        // The other side of the paper, over the top and back.
        val back =
            lerp(paper, if (dark) Color.White else Color.Black, if (dark) 0.16f else 0.03f).copy(alpha = 1 - THROUGH)
        fun other() {
            show(c, s, at, leftward)
            fill.color = back.toArgb()
            c.drawRect(at, fill)
        }
        if (reach > half) {
            // Its free edge, over the page it came from.
            val far = w * 0.07f
            inFold(-FAR, 0f) {
                page(half, 0f, -1f) {
                    shadow.shader =
                        LinearGradient(
                            at.right,
                            0f,
                            at.right + far,
                            0f,
                            intArrayOf(argb(if (dark) 0.6f else 0.26f), argb(if (dark) 0.2f else 0.07f), 0),
                            floatArrayOf(0f, 0.4f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    c.drawRect(at.right, at.top, at.right + far, at.bottom, shadow)
                }
            }
        }
        strips(pi / 2) { other() }
        if (reach > half)
            inFold(half - reach - 1f, 0.7f) {
                page(half, 0f, -1f) {
                    other()
                    // The paper's own edge.
                    fill.color =
                        (if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.16f)).toArgb()
                    c.drawRect(at.right - w * 0.0025f, at.top, at.right, at.bottom, fill)
                }
            }
    }

    /** What [tone] says for each angle round the roller, 0 to a half turn, laid from ([x], [y]) on by ([dx], [dy]). */
    private inline fun turned(x: Float, y: Float, dx: Float, dy: Float, tone: (Float) -> Color): Shader =
        LinearGradient(
            x,
            y,
            x + dx,
            y + dy,
            IntArray(TONES + 1) { tone(PI.toFloat() * it / TONES).toArgb() },
            null,
            Shader.TileMode.CLAMP,
        )

    private fun argb(alpha: Float) = Color.Black.copy(alpha = alpha).toArgb()
}
