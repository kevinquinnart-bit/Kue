// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pictures for the sounds. Each is painted here, on the phone, from the main sound in the mix (bowls, a fire, rain and
 * so on), and kept as a file so it is painted once.
 */
object RelaxArt {
    private const val S = 600f

    /** Which scene a mix gets: the first of these it holds. */
    private val order =
        listOf(
            "bowls",
            "fire",
            "storm",
            "rain",
            "ocean",
            "stream",
            "birds",
            "forest",
            "crickets",
            "wind",
            "fan",
            "delta",
            "theta",
            "alpha",
            "beta",
            "brown",
            "pink",
            "white",
            "quiet",
        )

    fun sceneOf(key: String): String {
        val parts = key.split('+').toSet()
        return order.firstOrNull { it in parts } ?: "quiet"
    }

    /** The picture for a sound's [key] ("rain+brown"), painted the first time; null if it can't be. */
    fun fileFor(context: Context, key: String): File? = runCatching {
        val scene = sceneOf(key)
        val dir = File(context.cacheDir, "relax-art").apply { mkdirs() }
        val f = File(dir, "$scene-1.png")
        if (!f.exists() || f.length() == 0L) {
            val bmp = Bitmap.createBitmap(S.toInt(), S.toInt(), Bitmap.Config.ARGB_8888)
            paint(Canvas(bmp), scene)
            val tmp = File(dir, "$scene.part")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            tmp.renameTo(f)
        }
        f
    }
        .getOrNull()

    private fun pen(c: Int, style: Paint.Style = Paint.Style.FILL, width: Float = 0f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c
            this.style = style
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    private fun sky(cv: Canvas, top: Int, bottom: Int) {
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 0f, S, top, bottom, Shader.TileMode.CLAMP) }
        cv.drawRect(0f, 0f, S, S, p)
    }

    private fun glow(cv: Canvas, x: Float, y: Float, r: Float, c: Int) {
        val p =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(x, y, r, c, c and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        cv.drawCircle(x, y, r, p)
    }

    private fun stars(cv: Canvas, n: Int, below: Float, seed: Int) {
        val r = Random(seed)
        repeat(n) {
            cv.drawCircle(
                r.nextFloat() * S,
                r.nextFloat() * below,
                1.2f + r.nextFloat() * 2.2f,
                pen(Color.argb(120 + r.nextInt(130), 255, 255, 240)),
            )
        }
    }

    private fun moon(cv: Canvas, x: Float, y: Float, r: Float) {
        glow(cv, x, y, r * 3f, Color.argb(70, 255, 240, 200))
        cv.drawCircle(x, y, r, pen(Color.rgb(250, 240, 210)))
    }

    /** A band of water or hills: a wave from [y] down to the bottom. */
    private fun band(cv: Canvas, y: Float, height: Float, waves: Float, shift: Float, c: Int) {
        val path =
            Path().apply {
                moveTo(0f, S)
                var x = 0f
                while (x <= S) {
                    lineTo(x, y + sin((x / S) * waves * 2 * PI + shift).toFloat() * height)
                    x += 6f
                }
                lineTo(S, S)
                close()
            }
        cv.drawPath(path, pen(c))
    }

    private fun tree(cv: Canvas, x: Float, base: Float, h: Float, c: Int) {
        val w = h * 0.42f
        val p = Path()
        for (i in 0 until 3) {
            val top = base - h + i * h * 0.22f
            val wide = w * (0.55f + i * 0.25f)
            p.moveTo(x, top)
            p.lineTo(x - wide / 2, top + h * 0.42f)
            p.lineTo(x + wide / 2, top + h * 0.42f)
            p.close()
        }
        cv.drawPath(p, pen(c))
        cv.drawRect(x - h * 0.03f, base - h * 0.2f, x + h * 0.03f, base, pen(c))
    }

    private fun paint(cv: Canvas, scene: String) {
        when (scene) {
            "bowls" -> {
                sky(cv, Color.rgb(58, 34, 22), Color.rgb(150, 86, 36))
                glow(cv, S / 2, S * 0.62f, S * 0.5f, Color.argb(110, 255, 190, 90))
                // Rings of sound rising from the bowl.
                for (i in 1..4) cv.drawArc(
                    RectF(S / 2 - 70f * i - 40f, S * 0.48f - 46f * i, S / 2 + 70f * i + 40f, S * 0.48f + 46f * i),
                    200f,
                    140f,
                    false,
                    pen(Color.argb(200 - i * 38, 255, 214, 140), Paint.Style.STROKE, 5f),
                )
                val bowl =
                    Path().apply {
                        moveTo(S * 0.22f, S * 0.58f)
                        cubicTo(S * 0.24f, S * 0.86f, S * 0.76f, S * 0.86f, S * 0.78f, S * 0.58f)
                        close()
                    }
                cv.drawPath(
                    bowl,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader =
                            LinearGradient(
                                S * 0.22f,
                                0f,
                                S * 0.78f,
                                0f,
                                intArrayOf(Color.rgb(150, 98, 30), Color.rgb(250, 205, 110), Color.rgb(170, 110, 35)),
                                null,
                                Shader.TileMode.CLAMP,
                            )
                    },
                )
                cv.drawOval(RectF(S * 0.22f, S * 0.55f, S * 0.78f, S * 0.61f), pen(Color.rgb(110, 68, 22)))
                cv.drawOval(
                    RectF(S * 0.22f, S * 0.55f, S * 0.78f, S * 0.61f),
                    pen(Color.rgb(255, 222, 140), Paint.Style.STROKE, 4f),
                )
                cv.drawOval(RectF(S * 0.3f, S * 0.8f, S * 0.7f, S * 0.84f), pen(Color.argb(90, 0, 0, 0)))
            }
            "fire" -> {
                sky(cv, Color.rgb(12, 14, 34), Color.rgb(40, 22, 30))
                stars(cv, 40, S * 0.5f, 3)
                glow(cv, S / 2, S * 0.68f, S * 0.45f, Color.argb(150, 255, 120, 30))
                val flame = { w: Float, h: Float, c: Int ->
                    val p =
                        Path().apply {
                            moveTo(S / 2, S * 0.74f - h)
                            cubicTo(
                                S / 2 + w * 0.2f,
                                S * 0.74f - h * 0.6f,
                                S / 2 + w,
                                S * 0.74f - h * 0.35f,
                                S / 2 + w * 0.55f,
                                S * 0.75f,
                            )
                            lineTo(S / 2 - w * 0.55f, S * 0.75f)
                            cubicTo(
                                S / 2 - w,
                                S * 0.74f - h * 0.35f,
                                S / 2 - w * 0.2f,
                                S * 0.74f - h * 0.6f,
                                S / 2,
                                S * 0.74f - h,
                            )
                            close()
                        }
                    cv.drawPath(p, pen(c))
                }
                flame(130f, 270f, Color.rgb(230, 70, 30))
                flame(95f, 200f, Color.rgb(255, 150, 40))
                flame(55f, 120f, Color.rgb(255, 225, 120))
                val log = pen(Color.rgb(92, 52, 30), Paint.Style.STROKE, 34f)
                cv.drawLine(S * 0.25f, S * 0.82f, S * 0.75f, S * 0.74f, log)
                cv.drawLine(S * 0.25f, S * 0.74f, S * 0.75f, S * 0.82f, log)
                val r = Random(5)
                repeat(14) {
                    cv.drawCircle(
                        S / 2 + (r.nextFloat() - 0.5f) * 260f,
                        S * 0.2f + r.nextFloat() * 220f,
                        2f + r.nextFloat() * 3f,
                        pen(Color.rgb(255, 190, 90)),
                    )
                }
            }
            "storm",
            "rain" -> {
                val storm = scene == "storm"
                sky(
                    cv,
                    if (storm) Color.rgb(24, 22, 44) else Color.rgb(40, 56, 80),
                    if (storm) Color.rgb(50, 58, 86) else Color.rgb(84, 104, 128),
                )
                // Clouds.
                val cloud = pen(if (storm) Color.rgb(46, 46, 70) else Color.rgb(104, 120, 142))
                for ((x, y, r) in
                    listOf(
                        Triple(0.2f, 0.18f, 0.16f),
                        Triple(0.42f, 0.12f, 0.2f),
                        Triple(0.68f, 0.17f, 0.17f),
                        Triple(0.88f, 0.14f, 0.14f),
                        Triple(0.5f, 0.24f, 0.18f),
                    )) cv.drawCircle(S * x, S * y, S * r, cloud)
                if (storm) {
                    glow(cv, S * 0.6f, S * 0.45f, S * 0.3f, Color.argb(80, 200, 200, 255))
                    val bolt =
                        Path().apply {
                            moveTo(S * 0.62f, S * 0.28f)
                            lineTo(S * 0.52f, S * 0.5f)
                            lineTo(S * 0.6f, S * 0.5f)
                            lineTo(S * 0.5f, S * 0.74f)
                            lineTo(S * 0.68f, S * 0.44f)
                            lineTo(S * 0.6f, S * 0.44f)
                            lineTo(S * 0.7f, S * 0.28f)
                            close()
                        }
                    cv.drawPath(bolt, pen(Color.rgb(255, 246, 190)))
                }
                val r = Random(if (storm) 9 else 7)
                val drop = pen(Color.argb(150, 200, 220, 255), Paint.Style.STROKE, 3f)
                repeat(if (storm) 120 else 90) {
                    val x = r.nextFloat() * (S + 80f) - 40f
                    val y = S * 0.25f + r.nextFloat() * S * 0.75f
                    cv.drawLine(x, y, x - 10f, y + 34f, drop)
                }
                // Ripples on the ground.
                repeat(6) {
                    cv.drawOval(
                        RectF(r.nextFloat() * S - 30f, S * 0.9f + r.nextFloat() * 30f, 0f, 0f).apply {
                            right = left + 60f
                            bottom = top + 10f
                        },
                        pen(Color.argb(90, 220, 230, 255), Paint.Style.STROKE, 2f),
                    )
                }
            }
            "ocean" -> {
                sky(cv, Color.rgb(16, 24, 58), Color.rgb(60, 70, 120))
                stars(cv, 50, S * 0.45f, 11)
                moon(cv, S * 0.7f, S * 0.24f, 42f)
                cv.drawRect(S * 0.66f, S * 0.5f, S * 0.74f, S * 0.9f, pen(Color.argb(60, 255, 240, 200)))
                band(cv, S * 0.52f, 6f, 3f, 0f, Color.rgb(28, 58, 104))
                band(cv, S * 0.62f, 12f, 2.5f, 1f, Color.rgb(24, 76, 128))
                band(cv, S * 0.74f, 16f, 2f, 2f, Color.rgb(30, 98, 150))
                band(cv, S * 0.86f, 18f, 1.6f, 0.5f, Color.rgb(40, 124, 170))
                band(cv, S * 0.95f, 8f, 1.2f, 3f, Color.rgb(222, 200, 150))
            }
            "stream" -> {
                sky(cv, Color.rgb(170, 214, 236), Color.rgb(214, 236, 220))
                band(cv, S * 0.38f, 18f, 1.5f, 0f, Color.rgb(110, 160, 100))
                for (i in 0..6) tree(cv, 40f + i * 90f, S * 0.42f, 120f + (i % 3) * 30f, Color.rgb(46, 96, 64))
                cv.drawRect(0f, S * 0.42f, S, S, pen(Color.rgb(96, 150, 84)))
                val river =
                    Path().apply {
                        moveTo(S * 0.44f, S * 0.42f)
                        cubicTo(S * 0.2f, S * 0.6f, S * 0.8f, S * 0.75f, S * 0.3f, S)
                        lineTo(S * 0.85f, S)
                        cubicTo(S * 1.1f, S * 0.75f, S * 0.4f, S * 0.6f, S * 0.56f, S * 0.42f)
                        close()
                    }
                cv.drawPath(
                    river,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader =
                            LinearGradient(
                                0f,
                                S * 0.42f,
                                0f,
                                S,
                                Color.rgb(120, 190, 220),
                                Color.rgb(50, 130, 190),
                                Shader.TileMode.CLAMP,
                            )
                    },
                )
                val light = pen(Color.argb(140, 255, 255, 255), Paint.Style.STROKE, 3f)
                for (i in 0..5) cv.drawLine(
                    S * (0.42f + i * 0.04f),
                    S * (0.55f + i * 0.07f),
                    S * (0.5f + i * 0.04f),
                    S * (0.55f + i * 0.07f),
                    light,
                )
                val stone = pen(Color.rgb(140, 140, 130))
                cv.drawOval(RectF(S * 0.16f, S * 0.8f, S * 0.3f, S * 0.86f), stone)
                cv.drawOval(RectF(S * 0.78f, S * 0.66f, S * 0.88f, S * 0.71f), stone)
            }
            "birds",
            "forest" -> {
                sky(cv, Color.rgb(250, 200, 150), Color.rgb(170, 210, 230))
                glow(cv, S * 0.3f, S * 0.35f, S * 0.35f, Color.argb(150, 255, 236, 180))
                cv.drawCircle(S * 0.3f, S * 0.35f, 46f, pen(Color.rgb(255, 240, 200)))
                for (i in 0..8) tree(cv, i * 75f, S * 0.78f, 220f + (i % 3) * 40f, Color.rgb(78, 122, 98))
                band(cv, S * 0.8f, 10f, 1.2f, 0f, Color.rgb(60, 100, 70))
                for (i in 0..6) tree(cv, 30f + i * 100f, S, 300f + (i % 2) * 70f, Color.rgb(30, 66, 48))
                val wing = pen(Color.rgb(50, 50, 60), Paint.Style.STROKE, 5f)
                for ((x, y) in listOf(0.58f to 0.2f, 0.68f to 0.26f, 0.76f to 0.18f)) {
                    val p =
                        Path().apply {
                            moveTo(S * x - 18f, S * y - 6f)
                            quadTo(S * x - 8f, S * y - 12f, S * x, S * y)
                            quadTo(S * x + 8f, S * y - 12f, S * x + 18f, S * y - 6f)
                        }
                    cv.drawPath(p, wing)
                }
            }
            "crickets" -> {
                sky(cv, Color.rgb(8, 12, 36), Color.rgb(36, 44, 86))
                stars(cv, 90, S * 0.7f, 13)
                moon(cv, S * 0.72f, S * 0.22f, 36f)
                cv.drawCircle(S * 0.74f + 14f, S * 0.22f - 8f, 34f, pen(Color.rgb(12, 16, 42)))
                band(cv, S * 0.78f, 12f, 1.3f, 0f, Color.rgb(14, 28, 30))
                val blade = pen(Color.rgb(10, 22, 22), Paint.Style.STROKE, 4f)
                val r = Random(17)
                repeat(70) {
                    val x = r.nextFloat() * S
                    cv.drawLine(x, S, x + (r.nextFloat() - 0.5f) * 40f, S * 0.74f + r.nextFloat() * 60f, blade)
                }
                repeat(10) {
                    cv.drawCircle(
                        r.nextFloat() * S,
                        S * 0.6f + r.nextFloat() * S * 0.3f,
                        3f,
                        pen(Color.rgb(220, 250, 140)),
                    )
                }
            }
            "wind" -> {
                sky(cv, Color.rgb(140, 190, 230), Color.rgb(220, 236, 246))
                val swoosh = pen(Color.argb(220, 255, 255, 255), Paint.Style.STROKE, 10f)
                for ((y, w) in listOf(0.3f to 0.7f, 0.46f to 0.8f, 0.62f to 0.6f)) {
                    val p =
                        Path().apply {
                            moveTo(S * 0.1f, S * y)
                            cubicTo(S * 0.4f, S * (y - 0.06f), S * w, S * (y + 0.06f), S * (w + 0.1f), S * y)
                            val cx = S * (w + 0.1f)
                            val cy = S * (y - 0.05f)
                            quadTo(cx + 40f, cy, cx, cy - 20f)
                        }
                    cv.drawPath(p, swoosh)
                }
                band(cv, S * 0.88f, 14f, 1.2f, 0.8f, Color.rgb(120, 170, 110))
                val r = Random(19)
                repeat(6) {
                    val x = r.nextFloat() * S
                    val y = S * 0.2f + r.nextFloat() * S * 0.55f
                    cv.drawOval(RectF(x, y, x + 22f, y + 10f), pen(Color.rgb(200, 150, 60)))
                }
            }
            "fan" -> {
                sky(cv, Color.rgb(40, 52, 72), Color.rgb(90, 110, 136))
                val cx = S / 2
                val cy = S * 0.46f
                cv.drawCircle(cx, cy, 200f, pen(Color.rgb(60, 74, 98)))
                cv.drawCircle(cx, cy, 200f, pen(Color.rgb(170, 186, 210), Paint.Style.STROKE, 8f))
                for (i in 0 until 3) {
                    val a = i * 2 * PI / 3 - PI / 2
                    val p =
                        Path().apply {
                            moveTo(cx, cy)
                            quadTo(
                                cx + (cos(a - 0.6) * 200).toFloat(),
                                cy + (sin(a - 0.6) * 200).toFloat(),
                                cx + (cos(a) * 180).toFloat(),
                                cy + (sin(a) * 180).toFloat(),
                            )
                            quadTo(cx + (cos(a + 0.3) * 120).toFloat(), cy + (sin(a + 0.3) * 120).toFloat(), cx, cy)
                        }
                    cv.drawPath(p, pen(Color.rgb(196, 210, 230)))
                }
                cv.drawCircle(cx, cy, 26f, pen(Color.rgb(230, 236, 246)))
                cv.drawRect(cx - 14f, cy + 200f, cx + 14f, S * 0.92f, pen(Color.rgb(150, 164, 190)))
                cv.drawRoundRect(
                    RectF(cx - 90f, S * 0.9f, cx + 90f, S * 0.95f),
                    12f,
                    12f,
                    pen(Color.rgb(150, 164, 190)),
                )
            }
            "delta",
            "theta",
            "alpha",
            "beta" -> {
                val (a, b) =
                    when (scene) {
                        "delta" -> Color.rgb(14, 14, 48) to Color.rgb(50, 30, 90)
                        "theta" -> Color.rgb(22, 30, 70) to Color.rgb(40, 100, 130)
                        "alpha" -> Color.rgb(20, 50, 70) to Color.rgb(40, 140, 130)
                        else -> Color.rgb(60, 30, 60) to Color.rgb(170, 90, 60)
                    }
                sky(cv, a, b)
                if (scene == "delta") stars(cv, 60, S, 23)
                val waves =
                    when (scene) {
                        "delta" -> 1.5f
                        "theta" -> 2.5f
                        "alpha" -> 4f
                        else -> 6f
                    }
                for (i in 0 until 5) {
                    val y = S * (0.3f + i * 0.1f)
                    val p =
                        Path().apply {
                            moveTo(0f, y)
                            var x = 0f
                            while (x <= S) {
                                lineTo(x, y + sin((x / S) * waves * 2 * PI + i).toFloat() * (30f - i * 3f))
                                x += 4f
                            }
                        }
                    cv.drawPath(p, pen(Color.argb(220 - i * 35, 200, 220, 255), Paint.Style.STROKE, 5f))
                }
            }
            "brown",
            "pink",
            "white" -> {
                val (a, b, dot) =
                    when (scene) {
                        "brown" -> Triple(Color.rgb(46, 30, 20), Color.rgb(120, 80, 50), Color.rgb(200, 160, 120))
                        "pink" -> Triple(Color.rgb(120, 60, 90), Color.rgb(230, 160, 180), Color.rgb(255, 230, 240))
                        else -> Triple(Color.rgb(120, 130, 150), Color.rgb(220, 226, 236), Color.WHITE)
                    }
                sky(cv, a, b)
                val r = Random(scene.hashCode())
                repeat(1400) {
                    cv.drawCircle(
                        r.nextFloat() * S,
                        r.nextFloat() * S,
                        1f + r.nextFloat() * 2f,
                        pen(Color.argb(40 + r.nextInt(120), Color.red(dot), Color.green(dot), Color.blue(dot))),
                    )
                }
                glow(cv, S / 2, S / 2, S * 0.4f, Color.argb(90, Color.red(dot), Color.green(dot), Color.blue(dot)))
            }
            else -> {
                // Silence: a bell in a quiet dusk.
                sky(cv, Color.rgb(40, 40, 80), Color.rgb(200, 140, 150))
                glow(cv, S / 2, S * 0.45f, S * 0.4f, Color.argb(90, 255, 230, 200))
                val bell =
                    Path().apply {
                        moveTo(S * 0.3f, S * 0.66f)
                        cubicTo(S * 0.34f, S * 0.6f, S * 0.33f, S * 0.3f, S / 2, S * 0.28f)
                        cubicTo(S * 0.67f, S * 0.3f, S * 0.66f, S * 0.6f, S * 0.7f, S * 0.66f)
                        close()
                    }
                cv.drawPath(
                    bell,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader =
                            LinearGradient(
                                S * 0.3f,
                                0f,
                                S * 0.7f,
                                0f,
                                intArrayOf(Color.rgb(170, 120, 40), Color.rgb(255, 220, 130), Color.rgb(180, 130, 45)),
                                null,
                                Shader.TileMode.CLAMP,
                            )
                    },
                )
                cv.drawCircle(S / 2, S * 0.7f, 18f, pen(Color.rgb(200, 150, 60)))
                cv.drawCircle(S / 2, S * 0.26f, 12f, pen(Color.rgb(200, 150, 60), Paint.Style.STROKE, 6f))
            }
        }
    }
}
