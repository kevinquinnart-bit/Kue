// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * KuePhone's own weather pictures, drawn rather than stock emoji. Names come from [Forecast.describe]: sun, moon,
 * cloud-light (cloudy but bright), sun-bit, moon-bit (mainly clear), sun-cloud, moon-cloud, cloud, fog, drizzle, rain,
 * snow, thunder. Also a rain drop and a footprint for the Kue card.
 */
object WeatherPics {
    private val SUN = Color(0xFFFFD23F)
    private val CLOUD = Color(0xFFDDE4F0)
    // Told apart by colour: a white cloud with the sun, light grey for cloudy but bright, slate for overcast, blue for
    // rain, the darkest for thunder.
    private val PALE = Color(0xFFC6CEDC)
    private val PALE_BACK = Color(0xFF98A4B8)
    private val SLATE = Color(0xFF8794AB)
    private val SLATE_BACK = Color(0xFF5D6A82)
    private val STORM = Color(0xFF66738C)
    private val WET = Color(0xFF8DBBF0)
    private val WETTER = Color(0xFF4A8FE0)
    private val RAIN = Color(0xFF5CCEFF)

    @Composable
    fun Pic(kind: String, size: Dp) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension
            when (kind) {
                "sun" -> sun(Offset(u * 0.5f, u * 0.5f), u * 0.22f, u * 0.12f)
                "moon" -> moon(Offset(u * 0.5f, u * 0.5f), u * 0.34f)
                "sun-bit" -> {
                    sun(Offset(u * 0.46f, u * 0.44f), u * 0.21f, u * 0.1f)
                    small(u, 0.6f, 0.36f, 0.4f, CLOUD)
                }
                "moon-bit" -> {
                    moon(Offset(u * 0.46f, u * 0.44f), u * 0.31f)
                    small(u, 0.6f, 0.36f, 0.4f, CLOUD)
                }
                "sun-cloud" -> {
                    sun(Offset(u * 0.36f, u * 0.36f), u * 0.16f, u * 0.08f)
                    cloud(u, 0.12f, CLOUD)
                }
                "moon-cloud" -> {
                    moon(Offset(u * 0.38f, u * 0.36f), u * 0.24f)
                    cloud(u, 0.12f, CLOUD)
                }
                "cloud-light" -> {
                    small(u, 0.7f, 0.24f, 0.04f, PALE_BACK)
                    cloud(u, 0.08f, PALE)
                }
                "fog" ->
                    for (i in 0..2) {
                        val y = u * (0.32f + i * 0.18f)
                        drawLine(
                            CLOUD,
                            Offset(u * (0.14f + i * 0.04f), y),
                            Offset(u * (0.86f - i * 0.04f), y),
                            u * 0.08f,
                            StrokeCap.Round,
                        )
                    }
                "drizzle" -> {
                    cloud(u, -0.08f, WET)
                    drops(u, 2)
                }
                "rain" -> {
                    cloud(u, -0.08f, WETTER)
                    drops(u, 3)
                }
                "snow" -> {
                    cloud(u, -0.08f, CLOUD)
                    for (i in 0..2) drawCircle(
                        Color.White,
                        u * 0.05f,
                        Offset(u * (0.32f + i * 0.18f), u * (0.8f + (i % 2) * 0.08f)),
                    )
                }
                "thunder" -> {
                    cloud(u, -0.1f, STORM)
                    val bolt =
                        Path().apply {
                            moveTo(u * 0.54f, u * 0.56f)
                            lineTo(u * 0.4f, u * 0.78f)
                            lineTo(u * 0.52f, u * 0.78f)
                            lineTo(u * 0.44f, u * 0.98f)
                            lineTo(u * 0.66f, u * 0.7f)
                            lineTo(u * 0.54f, u * 0.7f)
                            close()
                        }
                    drawPath(bolt, SUN)
                }
                // Overcast: one cloud behind another.
                else -> {
                    small(u, 0.7f, 0.24f, 0.04f, SLATE_BACK)
                    cloud(u, 0.08f, SLATE)
                }
            }
        }
    }

    /** A rain drop, for chance of rain. */
    @Composable
    fun Drop(size: Dp, colour: Color = RAIN) {
        Canvas(Modifier.size(size)) {
            val u = this.size.minDimension
            val p =
                Path().apply {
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
     * The left shoe's print, drawn about its own middle: the sole, then the heel, with the break in height between them
     * left clear.
     */
    private const val PRINT =
        "M-.3-8C2.4-8 3.8-5.8 3.8-3.3C3.8-1.6 3.2-.4 3.1 .9C3 1.8 2.6 2.2 1.9 2.35L-1.2 3C-2 3.15-2.5 2.8-2.7 2.1C-3.1 .4-3.9-1.2-3.9-3.6C-3.9-6.2-2.6-8-.3-8ZM-1.9 4.65L2 3.85C2.7 3.7 3.1 4 3.1 4.7C3.1 6.7 2.1 8 .5 8C-1.1 8-2.1 7.1-2.5 5.6C-2.6 5.1-2.4 4.75-1.9 4.65Z"

    /** A pair of shoe prints for steps, right ahead of left. */
    @Composable
    fun Footprints(size: Dp, colour: Color) {
        val print = remember {
            PathParser().parsePathString(PRINT).toPath()
        }
        Canvas(Modifier.size(size)) {
            val s = this.size.minDimension / 24f
            for (side in listOf(1f, -1f)) withTransform({
                scale(s, s, pivot = Offset.Zero)
                translate(if (side > 0) 6.7f else 17.3f, if (side > 0) 14f else 10f)
                rotate(-8f * side, pivot = Offset.Zero)
                scale(side, 1f, pivot = Offset.Zero)
            }) {
                drawPath(print, colour)
            }
        }
    }

    /** A footprint, for steps: four toes, the ball of the foot, the heel. */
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
        val p =
            Path().apply {
                addOval(Rect(Offset(u * 0.36f, u * 0.6f + y), u * 0.17f))
                addOval(Rect(Offset(u * 0.56f, u * 0.52f + y), u * 0.22f))
                addRoundRect(
                    RoundRect(
                        Rect(u * 0.14f, u * 0.6f + y, u * 0.88f, u * 0.8f + y),
                        u * 0.1f,
                        u * 0.1f,
                    )
                )
            }
        drawPath(p, colour)
    }

    /** A cloud [scale] the size, its box's left and top at [x] and [y] as shares of the size. */
    private fun DrawScope.small(u: Float, scale: Float, x: Float, y: Float, colour: Color) =
        withTransform({
            translate(u * x, u * y)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            cloud(u, -0.1f, colour)
        }

    private fun DrawScope.drops(u: Float, n: Int) {
        for (i in 0 until n) {
            val x = u * (0.34f + i * (0.32f / (n - 1).coerceAtLeast(1)))
            drawLine(RAIN, Offset(x, u * 0.78f), Offset(x - u * 0.06f, u * 0.94f), u * 0.07f, StrokeCap.Round)
        }
    }
}
