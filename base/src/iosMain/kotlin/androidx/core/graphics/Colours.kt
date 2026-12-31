// v2026.12.31
package androidx.core.graphics

import android.graphics.Color
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Sums on colours: by hue, how strong and how light, and how two mix. */
object ColorUtils {
    fun RGBToHSL(r: Int, g: Int, b: Int, into: FloatArray) {
        val most = maxOf(r, g, b) / 255f
        val least = minOf(r, g, b) / 255f
        val d = most - least
        val light = (most + least) / 2
        val turn =
            when {
                d == 0f -> 0f
                most == r / 255f -> (g - b) / 255f / d % 6
                most == g / 255f -> (b - r) / 255f / d + 2
                else -> (r - g) / 255f / d + 4
            }
        into[0] = ((turn * 60) % 360 + 360) % 360
        into[1] = if (d == 0f) 0f else (d / (1 - abs(2 * light - 1))).coerceIn(0f, 1f)
        into[2] = light.coerceIn(0f, 1f)
    }

    fun colorToHSL(c: Int, into: FloatArray) = RGBToHSL(Color.red(c), Color.green(c), Color.blue(c), into)

    fun HSLToColor(hsl: FloatArray): Int {
        val h = ((hsl[0] % 360) + 360) % 360 / 60
        val c = (1 - abs(2 * hsl[2] - 1)) * hsl[1]
        val m = hsl[2] - c / 2
        val x = c * (1 - abs(h % 2 - 1))
        val (r, g, b) =
            when (h.toInt()) {
                0 -> Triple(c, x, 0f)
                1 -> Triple(x, c, 0f)
                2 -> Triple(0f, c, x)
                3 -> Triple(0f, x, c)
                4 -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
        fun n(f: Float) = ((f + m) * 255).roundToInt().coerceIn(0, 255)
        return Color.rgb(n(r), n(g), n(b))
    }

    /** [a] with [much] of [b] in it. */
    fun blendARGB(a: Int, b: Int, much: Float): Int {
        fun mix(x: Int, y: Int) = (x * (1 - much) + y * much).toInt()
        return Color.argb(
            mix(Color.alpha(a), Color.alpha(b)),
            mix(Color.red(a), Color.red(b)),
            mix(Color.green(a), Color.green(b)),
            mix(Color.blue(a), Color.blue(b)),
        )
    }

    fun setAlphaComponent(c: Int, alpha: Int): Int {
        require(alpha in 0..255) { "alpha must be between 0 and 255." }
        return (c and 0x00FFFFFF) or (alpha shl 24)
    }

    /** How bright the eye finds it, from 0 to 1. */
    fun calculateLuminance(c: Int): Double {
        fun part(n: Int) = (n / 255.0).let { if (it < 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return part(Color.red(c)) * 0.2126 + part(Color.green(c)) * 0.7152 + part(Color.blue(c)) * 0.0722
    }
}
