// v2026.12.31
package art.kquinn.kuetools

import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kue.base.Notices
import kue.base.thread
import kue.base.writeBytes
import platform.Foundation.NSHomeDirectory

/** What a timer rings with: three quick notes a second for half a minute, the longest an iPhone's notice may last. */
object Ring {
    private const val FILE = "timer.wav"
    private const val RATE = 22_050
    private const val SECONDS = 29

    /** Puts it where the iPhone looks for a notice's sound, once. */
    fun ready() {
        Notices.sounds["timers"] = FILE
        val to = File(NSHomeDirectory() + "/Library/Sounds", FILE)
        if (to.length() == 44L + RATE * SECONDS * 2) return
        thread {
            to.parentFile?.mkdirs()
            to.writeBytes(made())
        }
    }

    private fun made(): ByteArray {
        val size = RATE * SECONDS * 2
        val all = ByteArray(44 + size)
        fun words(at: Int, w: String) = w.forEachIndexed { i, c -> all[at + i] = c.code.toByte() }
        fun put(at: Int, n: Int, bytes: Int) {
            for (i in 0 until bytes) all[at + i] = (n shr (8 * i)).toByte()
        }
        words(0, "RIFF")
        put(4, 36 + size, 4)
        words(8, "WAVEfmt ")
        put(16, 16, 4)
        put(20, 1, 2)
        put(22, 1, 2)
        put(24, RATE, 4)
        put(28, RATE * 2, 4)
        put(32, 2, 2)
        put(34, 16, 2)
        words(36, "data")
        put(40, size, 4)
        val one = FloatArray(RATE)
        for (n in 0..2) for (i in 0 until RATE * 3 / 10) {
            val t = i / RATE.toDouble()
            val v = (sin(2 * PI * 1_319 * t) + 0.4 * sin(2 * PI * 2_637 * t)) * exp(-t * 14) * minOf(1.0, i / 60.0)
            val at = n * RATE * 17 / 100 + i
            if (at < RATE) one[at] += v.toFloat()
        }
        for (s in 0 until SECONDS) {
            // Soft to begin with, and as loud as it goes from the sixth second.
            val loud = minOf(1f, 0.4f + s * 0.12f) * 21_000
            for (i in 0 until RATE) put(44 + (s * RATE + i) * 2, (one[i] * loud).toInt().coerceIn(-32_768, 32_767), 2)
        }
        return all
    }
}
