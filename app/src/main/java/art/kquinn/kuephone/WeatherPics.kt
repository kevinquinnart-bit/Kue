package art.kquinn.kuephone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * KuePhone's own weather pictures (v5, 14 December 2026: a solid trainer for steps, like Kevin's picture; v4, 12 December 2026: the footprint with toes back for steps; v3: a trainer for steps; v2: the footprint has toes, so it no longer reads as "!"; v1, 11 December 2026), drawn rather than stock emoji (Kevin, 26 November 2026: "never
 * use stock emojis in apps I build. They will always be bespoke"). Names come from [Forecast.describe]: sun, moon,
 * sun-cloud, moon-cloud, cloud, fog, drizzle, rain, snow, thunder. Also a rain drop and a footprint for the Kue card.
 */
object WeatherPics {
    private val SUN = Color(0xFFFFD23F)
    private val CLOUD = Color(0xFFDDE4F0)
    private val CLOUD_DARK = Color(0xFFB9C2D3)
    private val RAIN = Color(0xFF5CCEFF)

    @Composable
    fun Pic(kind: String, size: Dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension
            when (kind) {
                "sun" -> sun(Offset(u * 0.5f, u * 0.5f), u * 0.22f, u * 0.12f)
                "moon" -> moon(Offset(u * 0.5f, u * 0.5f), u * 0.34f)
                "sun-cloud" -> { sun(Offset(u * 0.36f, u * 0.36f), u * 0.16f, u * 0.08f); cloud(u, 0.12f, CLOUD) }
                "moon-cloud" -> { moon(Offset(u * 0.38f, u * 0.36f), u * 0.24f); cloud(u, 0.12f, CLOUD) }
                "fog" -> for (i in 0..2) {
                    val y = u * (0.32f + i * 0.18f)
                    drawLine(CLOUD, Offset(u * (0.14f + i * 0.04f), y), Offset(u * (0.86f - i * 0.04f), y), u * 0.08f, StrokeCap.Round)
                }
                "drizzle" -> { cloud(u, -0.08f, CLOUD); drops(u, 2) }
                "rain" -> { cloud(u, -0.08f, CLOUD_DARK); drops(u, 3) }
                "snow" -> {
                    cloud(u, -0.08f, CLOUD)
                    for (i in 0..2) drawCircle(Color.White, u * 0.05f, Offset(u * (0.32f + i * 0.18f), u * (0.8f + (i % 2) * 0.08f)))
                }
                "thunder" -> {
                    cloud(u, -0.1f, CLOUD_DARK)
                    val bolt = Path().apply {
                        moveTo(u * 0.54f, u * 0.56f); lineTo(u * 0.4f, u * 0.78f); lineTo(u * 0.52f, u * 0.78f)
                        lineTo(u * 0.44f, u * 0.98f); lineTo(u * 0.66f, u * 0.7f); lineTo(u * 0.54f, u * 0.7f); close()
                    }
                    drawPath(bolt, SUN)
                }
                else -> cloud(u, 0f, CLOUD)
            }
        }
    }

    /** A rain drop, for chance of rain. */
    @Composable
    fun Drop(size: Dp, colour: Color = RAIN) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension
            val p = Path().apply {
                moveTo(u * 0.5f, u * 0.06f)
                cubicTo(u * 0.5f, u * 0.06f, u * 0.16f, u * 0.5f, u * 0.16f, u * 0.64f)
                cubicTo(u * 0.16f, u * 0.84f, u * 0.32f, u * 0.96f, u * 0.5f, u * 0.96f)
                cubicTo(u * 0.68f, u * 0.96f, u * 0.84f, u * 0.84f, u * 0.84f, u * 0.64f)
                cubicTo(u * 0.84f, u * 0.5f, u * 0.5f, u * 0.06f, u * 0.5f, u * 0.06f)
                close()
            }
            drawPath(p, colour)
        }
    }

    /**
     * The trainer's shape (filled) and the lines cut through it: a thin sole, laces and the heel. Taking a step: the
     * front flat on the ground and the sole bending at the ball of the foot up to a lifted heel (Kevin, 14 December
     * 2026: "not flat foot, bend in sole, less chunky sole").
     */
    private const val TRAINER_BODY = "M2.6 13.2C2.0 11.5 2.2 8.4 3.0 6.6Q3.4 5.6 4.5 5.8L7.0 7.0Q8.2 7.4 8.7 6.3L9.5 4.6Q10.1 3.9 10.8 4.4L15.6 10.9Q21.0 13.2 22.0 16.0Q22.4 17.8 20.4 18.4L12.0 18.6Q8.5 18.5 5.6 16.4L3.4 14.4Q2.7 13.8 2.6 13.2Z"
    private const val TRAINER_CUTS = "M3.6 12.4L6.3 14.8Q9.0 17.0 12.2 17.2L20.2 17.1Q21.4 16.9 21.9 16.0M11.6 6.9L12.8 5.6M13.3 8.5L14.5 7.2M4.9 7.6L6.0 10.0"

    /**
     * A trainer for steps: a solid shape, heel up and toe down, with its sole, laces, heel and treads cut through in
     * [hole], the colour behind it (Kevin, 14 December 2026: the line drawing was "dreadful"; drawn like his picture).
     */
    @Composable
    fun Trainer(size: Dp, colour: Color, hole: Color) {
        val body = androidx.compose.runtime.remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(TRAINER_BODY).toPath() }
        val cuts = androidx.compose.runtime.remember { androidx.compose.ui.graphics.vector.PathParser().parsePathString(TRAINER_CUTS).toPath() }
        Canvas(Modifier.size(size)) {
            val s = this.size.minDimension / 24f
            withTransform({ scale(s, s, pivot = Offset.Zero) }) {
                drawPath(body, colour)
                drawPath(body, colour, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.6f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(cuts, hole, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.95f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
    }

    /** A footprint, for steps: four toes, the ball of the foot, the heel (back from 12 December 2026, 15:15: Kevin
     * preferred it to the trainer, "looked accurate, was slightly tilted"). */
    @Composable
    fun Foot(size: Dp, colour: Color) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension
            drawOval(colour, Offset(u * 0.26f, u * 0.3f), Size(u * 0.46f, u * 0.36f))
            drawOval(colour, Offset(u * 0.34f, u * 0.68f), Size(u * 0.32f, u * 0.28f))
            drawCircle(colour, u * 0.085f, Offset(u * 0.34f, u * 0.18f))
            drawCircle(colour, u * 0.075f, Offset(u * 0.5f, u * 0.13f))
            drawCircle(colour, u * 0.065f, Offset(u * 0.64f, u * 0.16f))
            drawCircle(colour, u * 0.055f, Offset(u * 0.75f, u * 0.25f))
        }
    }

    private fun DrawScope.sun(c: Offset, r: Float, ray: Float) {
        drawCircle(SUN, r, c)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val from = Offset(c.x + (r * 1.35f) * cos(a).toFloat(), c.y + (r * 1.35f) * sin(a).toFloat())
            val to = Offset(c.x + (r * 1.35f + ray) * cos(a).toFloat(), c.y + (r * 1.35f + ray) * sin(a).toFloat())
            drawLine(SUN, from, to, r * 0.28f, StrokeCap.Round)
        }
    }

    private fun DrawScope.moon(c: Offset, r: Float) {
        val whole = Path().apply { addOval(Rect(c, r)) }
        val bite = Path().apply { addOval(Rect(Offset(c.x + r * 0.55f, c.y - r * 0.35f), r * 0.85f)) }
        drawPath(Path.combine(PathOperation.Difference, whole, bite), SUN)
    }

    /** A cloud across the lower part; [lift] moves it up (minus) or down, as a share of the size. */
    private fun DrawScope.cloud(u: Float, lift: Float, colour: Color) {
        val y = u * lift
        val p = Path().apply {
            addOval(Rect(Offset(u * 0.36f, u * 0.6f + y), u * 0.17f))
            addOval(Rect(Offset(u * 0.56f, u * 0.52f + y), u * 0.22f))
            addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(u * 0.14f, u * 0.6f + y, u * 0.88f, u * 0.8f + y), u * 0.1f, u * 0.1f))
        }
        drawPath(p, colour)
    }

    private fun DrawScope.drops(u: Float, n: Int) {
        for (i in 0 until n) {
            val x = u * (0.34f + i * (0.32f / (n - 1).coerceAtLeast(1)))
            drawLine(RAIN, Offset(x, u * 0.78f), Offset(x - u * 0.06f, u * 0.94f), u * 0.07f, StrokeCap.Round)
        }
    }
}
