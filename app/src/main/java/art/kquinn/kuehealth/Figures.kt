// v2026.12.27.4
package art.kquinn.kuehealth

// The figures drawn as what they are, each moving by its own number. Their timings are the motion library's.

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Every one stands still, finished, when the phone is set to Remove animations. They say nothing the words don't. */
object Figures {
    // A closed heart and drop for filling (the line icons have a pulse or a shine drawn in them).
    private const val HEART =
        "M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z"
    private const val DROP = "M12 3c3.6 4.2 5.8 7 5.8 10.4a5.8 5.8 0 0 1-11.6 0C6.2 10 8.4 7.2 12 3z"

    @Composable private fun shape(path: String) = remember(path) { PathParser().parsePathString(path).toPath() }

    /** The icons' 24 by 24 square, drawn to fill this one. */
    private fun DrawScope.icon(block: DrawScope.() -> Unit) {
        val s = size.minDimension / 24f
        withTransform({ scale(s, s, pivot = Offset.Zero) }) { block() }
    }

    /**
     * The day's goal as a ring that sweeps round to where it has got to, with a spark at its tip. Past the goal, it is
     * whole.
     */
    @Composable
    fun Ring(share: Float, colour: Color, icon: String, size: Dp = 84.dp) {
        val at = Motion.grown(Unit, 1100, 150, Motion.glide)
        val now by animateFloatAsState(share.coerceIn(0f, 1f), tween(600, easing = Motion.easeOutCubic), label = "ring")
        val track = K.Raised
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 8.dp.toPx()
                val box = Size(this.size.width - w, this.size.height - w)
                drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                val turn = 360f * now * at()
                if (turn > 0.5f) {
                    drawArc(
                        colour,
                        -90f,
                        turn,
                        false,
                        Offset(w / 2, w / 2),
                        box,
                        style = Stroke(w, cap = StrokeCap.Round),
                    )
                    val a = (turn - 90) / 180 * PI
                    val r = box.width / 2
                    drawCircle(
                        Color.White.copy(alpha = 0.85f),
                        w * 0.22f,
                        Offset(center.x + (cos(a) * r).toFloat(), center.y + (sin(a) * r).toFloat()),
                    )
                }
            }
            if (icon == HealthIcons.STEPS) Feet(size * 0.5f, colour) else KueSettings.Icon(icon, size * 0.36f, colour)
        }
    }

    /**
     * The shoe prints, taking six steps as the page opens, left then right, each pressed down as it lands; then
     * standing.
     */
    @Composable
    fun Feet(size: Dp, colour: Color) {
        val left = shape(HealthIcons.LEFT)
        val right = shape(HealthIcons.RIGHT)
        val at = Motion.grown(Unit, 2700, 250, LinearEasing)
        Canvas(Modifier.size(size)) {
            val t = at() * 6
            icon {
                for ((foot, print) in listOf(left, right).withIndex()) {
                    // Since this foot last came down, in steps; it fades to a half as the other one lands.
                    val since = t - foot
                    val lit =
                        when {
                            t >= 6f -> 1f
                            since < 0f -> 0f
                            else ->
                                (since % 2f).let {
                                    if (it < 0.25f) it / 0.25f else if (it < 1f) 1f else 1f - 0.65f * (it - 1f)
                                }
                        }
                    val press =
                        if (t >= 6f || since < 0f) 1f else 1f + 0.14f * (1f - (since % 2f) / 0.45f).coerceIn(0f, 1f)
                    val middle = if (foot == 0) Offset(6.5f, 10f) else Offset(17.5f, 14f)
                    withTransform({ scale(press, press, pivot = middle) }) { drawPath(print, colour, alpha = lit) }
                }
            }
        }
    }

    /** A heart that beats as fast as the reading, lub-dub, with a soft ring going out from each beat. */
    @Composable
    fun Heart(bpm: Int, size: Dp = 84.dp, colour: Color = Shades.Heart) {
        val drawn = shape(HEART)
        val still = Motion.still()
        val ms = 60_000 / bpm.coerceIn(30, 220)
        key(ms) {
            val t = rememberInfiniteTransition(label = "heart")
            val beat by
                t.animateFloat(
                    1f,
                    1f,
                    infiniteRepeatable(
                        keyframes {
                            durationMillis = ms
                            1f at 0
                            1.16f at ms * 12 / 100
                            1f at ms * 26 / 100
                            1.09f at ms * 36 / 100
                            1f at ms * 52 / 100
                        }
                    ),
                    label = "beat",
                )
            val out by
                t.animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = Motion.easeOutCubic)), label = "out")
            Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                if (!still)
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(
                            colour.copy(alpha = 0.35f * (1 - out)),
                            this.size.minDimension / 2 * (0.5f + 0.5f * out),
                            style = Stroke(2.dp.toPx()),
                        )
                    }
                Canvas(
                    Modifier.size(size * 0.62f).graphicsLayer {
                        val s = if (still) 1f else beat
                        scaleX = s
                        scaleY = s
                    }
                ) {
                    icon { drawPath(drawn, colour) }
                }
            }
        }
    }

    /** The day's lowest to highest beats as a bar that opens out, with a dot on the newest. */
    @Composable
    fun Range(low: Long, high: Long, latest: Long?, colour: Color = Shades.Heart) {
        val at = Motion.grown(Unit, 900, 250, Motion.spring)
        val track = K.Raised
        val dot = K.Ink
        // From 40 to 180, or wider when the day went outside that.
        val a = minOf(40L, low).toFloat()
        val b = maxOf(180L, high).toFloat()
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val h = 6.dp.toPx()
            val y = (size.height - h) / 2
            fun x(v: Long) = (v - a) / (b - a) * size.width
            drawRoundRect(track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            val mid = (x(low) + x(high)) / 2
            val half = ((x(high) - x(low)) / 2).coerceAtLeast(h / 2) * at()
            drawRoundRect(
                Brush.horizontalGradient(listOf(colour.copy(alpha = 0.55f), colour), mid - half, mid + half + 1),
                Offset(mid - half, y),
                Size(half * 2, h),
                CornerRadius(h / 2),
            )
            if (latest != null)
                drawCircle(
                    dot,
                    5.dp.toPx() * at().coerceIn(0f, 1f),
                    Offset(x(latest.coerceIn(a.toLong(), b.toLong())).coerceIn(h, size.width - h), size.height / 2),
                )
        }
    }

    /**
     * The night's sky: the moon climbs over as far as the sleep got towards the goal, and the stars come out behind it.
     */
    @Composable
    fun Moon(share: Float, colour: Color = Shades.Rem, size: Dp = 84.dp) {
        val at = Motion.grown(Unit, 1300, 200, Motion.glide)
        val now by animateFloatAsState(share.coerceIn(0f, 1f), label = "moon")
        val track = K.Raised
        val page = K.Page
        val star = K.Ink
        val moon = if (KueSettings.light) Color(0xFFF0B400) else Color(0xFFFFE9A8)
        val still = Motion.still()
        val glow by
            rememberInfiniteTransition(label = "stars")
                .animateFloat(0.45f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "glow")
        Canvas(Modifier.size(size, size * 0.66f)) {
            val w = 5.dp.toPx()
            val m = 9.dp.toPx()
            val r = this.size.width / 2 - m
            val c = Offset(this.size.width / 2, this.size.height - w)
            val box = Size(r * 2, r * 2)
            drawArc(track, 180f, 180f, false, Offset(c.x - r, c.y - r), box, style = Stroke(w, cap = StrokeCap.Round))
            val turn = 180f * now * at()
            if (turn > 0.5f)
                drawArc(
                    colour,
                    180f,
                    turn,
                    false,
                    Offset(c.x - r, c.y - r),
                    box,
                    style = Stroke(w, cap = StrokeCap.Round),
                )
            for ((i, s) in listOf(Offset(-0.38f, 0.3f), Offset(0.05f, 0.52f), Offset(0.42f, 0.24f)).withIndex()) {
                val lit =
                    ((at() * 3 - i).coerceIn(0f, 1f)) * (if (still) 0.9f else if (i % 2 == 0) glow else 1.45f - glow)
                drawCircle(
                    star.copy(alpha = lit.coerceIn(0f, 1f)),
                    (1.3f + 0.4f * i).dp.toPx(),
                    Offset(c.x + s.x * r, c.y - s.y * r),
                )
            }
            // A crescent: a full moon with a page-coloured one over its shoulder.
            val a = (180 + turn) / 180 * PI
            val p = Offset(c.x + (cos(a) * r).toFloat(), c.y + (sin(a) * r).toFloat())
            drawCircle(page, m, p)
            drawCircle(moon, m * 0.8f, p)
            drawCircle(page, m * 0.66f, Offset(p.x + m * 0.36f, p.y - m * 0.22f))
        }
    }

    /** A drop that fills to the reading, its surface lapping. */
    @Composable
    fun Drop(percent: Int, colour: Color = K.KueBlue, size: Dp = 84.dp) {
        val drawn = shape(DROP)
        val at = Motion.grown(percent, 1200, 200, Motion.glide)
        val still = Motion.still()
        val lap by
            rememberInfiniteTransition(label = "drop")
                .animateFloat(
                    0f,
                    (2 * PI).toFloat(),
                    infiniteRepeatable(tween(2600, easing = LinearEasing)),
                    label = "lap",
                )
        val track = K.Raised
        Canvas(Modifier.size(size * 0.8f)) {
            icon {
                drawPath(drawn, track)
                val top = 19.4f - 16.2f * (percent.coerceIn(0, 100) / 100f) * at()
                val wave =
                    Path().apply {
                        moveTo(4f, 21f)
                        lineTo(4f, top)
                        for (i in 0..16) lineTo(4f + i, top + if (still) 0f else sin(i * 0.8f + lap) * 0.35f)
                        lineTo(20f, 21f)
                        close()
                    }
                clipPath(drawn) { drawPath(wave, colour) }
                drawPath(drawn, colour, style = Stroke(1.1f, join = StrokeJoin.Round))
            }
        }
    }

    /** A watch being called: rings go out from it one after another. */
    @Composable
    fun Calling(size: Dp = 140.dp, colour: Color = K.KueBlue) {
        val still = Motion.still()
        val out by
            rememberInfiniteTransition(label = "calling")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "out")
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0..2) {
                    val t = if (still) (i + 1) / 3.5f else (out + i / 3f) % 1f
                    drawCircle(
                        colour.copy(alpha = 0.6f * (1 - t)),
                        this.size.minDimension / 2 * (0.32f + 0.66f * t),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            KueSettings.Icon(HealthIcons.WATCH, size * 0.36f, colour)
        }
    }
}
