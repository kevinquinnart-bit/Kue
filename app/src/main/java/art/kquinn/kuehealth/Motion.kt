// v2026.12.24
package art.kquinn.kuehealth

// Movement from the Motion & effects library v7, by its numbers and with its own timings: 1 sliding switch, 2
// travelling underline, 3 boxes swap over, 5 numbers count up and roll, 8 self-drawing line with scrub, 9 rising
// columns, 10 spring bars, 39 blocks rise, 45 sheet, 56 confetti burst.

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything stands still when the phone is set to Remove animations: things still change, without the movement. */
object Motion {
    @Composable
    fun still(): Boolean {
        val ctx = LocalContext.current
        return remember {
            runCatching {
                    Settings.Global.getFloat(
                        ctx.contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    ) == 0f
                }
                .getOrDefault(false)
        }
    }

    /** Fast start, gentle finish. */
    val easeOutCubic = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
    /** 9: the columns' rise, a touch over and back. */
    val rise = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
    /** 10: the bars' spring. */
    val spring = CubicBezierEasing(0.34f, 1.3f, 0.5f, 1f)
    /** 8: the line drawing itself. */
    val draw = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    /** 39 and 45: blocks and pages gliding into place. */
    val glide = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    /** 5: counts up from 0 the first time (0.6s), then rolls from the old number to the new (0.35s). */
    @Composable
    fun counted(target: Long): Long {
        val still = still()
        val a = remember { Animatable(if (still) 1f else 0f) }
        var from by remember { mutableLongStateOf(0L) }
        var to by remember { mutableLongStateOf(target) }
        var first by remember { mutableStateOf(true) }
        LaunchedEffect(target, still) {
            if (!first && target != to) {
                from = from + ((to - from) * a.value.toDouble()).roundToLong()
                to = target
                a.snapTo(0f)
            }
            if (still) a.snapTo(1f) else a.animateTo(1f, tween(if (first) 600 else 350, easing = easeOutCubic))
            first = false
        }
        return from + ((to - from) * a.value.toDouble()).roundToLong()
    }

    /** 0 to 1 over [ms], once, after [wait]; again whenever [key] changes. */
    @Composable
    fun grown(key: Any?, ms: Int, wait: Int, ease: Easing): () -> Float {
        val still = still()
        val a = remember(key) { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(key) {
            if (!still) {
                delay(wait.toLong())
                a.animateTo(1f, tween(ms, easing = ease))
            }
        }
        return { a.value }
    }

    /** 39: a block that fades in and rises 16 dp into place (0.5s), each a moment after the one above. */
    fun Modifier.arriving(index: Int): Modifier = composed {
        val at = grown(Unit, 500, 70 * index, glide)
        val lift = with(LocalDensity.current) { 16.dp.toPx() }
        graphicsLayer {
            alpha = at().coerceIn(0f, 1f)
            translationY = (1f - at()) * lift
        }
    }

    /** 3: the old boxes fade and lift (0.18s), then the new ones fade in and drop into place. */
    @Composable
    fun <T> swapping(key: T): Pair<T, Modifier> {
        val still = still()
        var shown by remember { mutableStateOf(key) }
        val a = remember { Animatable(1f) }
        val dy = remember { Animatable(0f) }
        LaunchedEffect(key) {
            if (key == shown) {
                a.snapTo(1f)
                dy.snapTo(0f)
                return@LaunchedEffect
            }
            if (still) {
                shown = key
                return@LaunchedEffect
            }
            launch { dy.animateTo(-6f, tween(KueMotion.SWAP)) }
            a.animateTo(0f, tween(KueMotion.SWAP))
            shown = key
            dy.snapTo(6f)
            launch { dy.animateTo(0f, tween(KueMotion.SWAP, easing = easeOutCubic)) }
            a.animateTo(1f, tween(KueMotion.SWAP, easing = easeOutCubic))
        }
        val px = with(LocalDensity.current) { 1.dp.toPx() }
        return shown to
            Modifier.graphicsLayer {
                alpha = a.value
                translationY = dy.value * px
            }
    }

    /** 1: the lit pill slides behind the one picked. */
    @Composable
    fun SlidingPill(options: List<String>, picked: Int, onPick: (Int) -> Unit) {
        val still = still()
        BoxWithConstraints(Modifier.fillMaxWidth().height(36.dp)) {
            val w = maxWidth / options.size
            val x by
                animateDpAsState(
                    w * picked,
                    if (still) snap() else spring(dampingRatio = 0.75f, stiffness = 400f),
                    label = "pill",
                )
            Box(Modifier.offset(x = x).width(w).height(36.dp).clip(RoundedCornerShape(50)).background(K.KueBlue))
            Row {
                options.forEachIndexed { i, o ->
                    val ink by
                        animateColorAsState(
                            if (i == picked) K.Page else K.Soft,
                            if (still) snap() else tween(KueMotion.SWAP),
                            label = "ink",
                        )
                    Box(
                        Modifier.width(w).height(36.dp).clip(RoundedCornerShape(50)).clickable(
                            role = Role.Tab,
                            onClickLabel = o,
                        ) {
                            onPick(i)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Words(o, 13, ink, bold = i == picked, centre = true)
                    }
                }
            }
        }
    }

    /** 2: equal tabs with a line that travels to the one tapped. */
    @Composable
    fun UnderlineTabs(options: List<String>, picked: Int, onPick: (Int) -> Unit) {
        val still = still()
        BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)) {
            val w = maxWidth / options.size
            val x by
                animateDpAsState(
                    w * picked + w * 0.2f,
                    if (still) snap() else spring(dampingRatio = 0.8f, stiffness = 400f),
                    label = "line",
                )
            Row {
                options.forEachIndexed { i, o ->
                    Box(
                        Modifier.width(w).height(44.dp).clip(RoundedCornerShape(8.dp)).clickable(
                            role = Role.Tab,
                            onClickLabel = o,
                        ) {
                            onPick(i)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Words(o, 15, if (i == picked) K.Ink else K.Soft, bold = i == picked, centre = true)
                    }
                }
            }
            Box(
                Modifier.align(Alignment.BottomStart)
                    .offset(x = x)
                    .width(w * 0.6f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(K.Accent)
            )
        }
    }

    private class Bit(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var turn: Float,
        val spin: Float,
        val size: Float,
        val colour: Color,
        var life: Float,
    )

    /** 56: one short burst, for the day's goal. [onDone] once the last piece has gone. */
    @Composable
    fun Confetti(onDone: () -> Unit) {
        if (still()) {
            LaunchedEffect(Unit) { onDone() }
            return
        }
        val bits = remember { ArrayList<Bit>() }
        var frame by remember { mutableLongStateOf(0L) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val d = LocalDensity.current.density
            val w = constraints.maxWidth.toFloat()
            LaunchedEffect(Unit) {
                val colours =
                    listOf(0xFFFFC53D, 0xFF2FCF86, 0xFF5AB0FF, 0xFFFF6369, 0xFFD9541F, 0xFFB48CFF).map { Color(it) }
                repeat(70) {
                    val a = -PI / 2 + (Random.nextDouble() - 0.5) * 1.9
                    val v = (4 + Random.nextDouble() * 7) * d
                    bits +=
                        Bit(
                            w / 2,
                            220 * d,
                            (cos(a) * v).toFloat(),
                            (sin(a) * v).toFloat(),
                            Random.nextFloat() * 360,
                            (Random.nextFloat() - 0.5f) * 20,
                            (5 + Random.nextFloat() * 5) * d,
                            colours.random(),
                            1f,
                        )
                }
                var last = withFrameNanos { it }
                while (bits.isNotEmpty()) {
                    val now = withFrameNanos { it }
                    val f = ((now - last) / 16_700_000f).coerceIn(0f, 3f)
                    last = now
                    for (b in bits) {
                        b.vy += 0.3f * d * f
                        b.vx *= 1 - 0.02f * f
                        b.x += b.vx * f
                        b.y += b.vy * f
                        b.turn += b.spin * f
                        b.life -= 0.012f * f
                    }
                    bits.removeAll { it.life <= 0 }
                    frame = now
                }
                onDone()
            }
            Canvas(Modifier.fillMaxSize()) {
                if (frame >= 0)
                    for (b in bits) rotate(b.turn, Offset(b.x, b.y)) {
                        drawRect(
                            b.colour,
                            Offset(b.x - b.size / 2, b.y - b.size / 3),
                            Size(b.size, b.size * 0.66f),
                            alpha = (b.life * 2).coerceIn(0f, 1f),
                        )
                    }
            }
        }
    }
}
