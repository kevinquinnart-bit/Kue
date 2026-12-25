// v2026.12.25
package kue.parts.sounds

import android.media.audiofx.SoundEffects
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Deep bass and surround, which Android phones have in their own sound and an iPhone's apps do for themselves. */
internal class Depth(private val asked: () -> SoundEffects.Asked) : BaseAudioProcessor() {
    private var bass = 0f
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var room = 1.0
    private val memory = DoubleArray(4)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.channelCount == 2) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() = memory.fill(0.0)

    /** The standard low shelf: all below about [HZ] brought up together, up to [MOST] decibels. */
    private fun shelf(to: Float) {
        bass = to
        val gain = MOST * to
        val a = 10.0.pow(gain / 40)
        val w = 2 * PI * HZ / inputAudioFormat.sampleRate
        val alpha = sin(w) / 2 * sqrt(2.0)
        val r = 2 * sqrt(a) * alpha
        val c = cos(w)
        val a0 = (a + 1) + (a - 1) * c + r
        b0 = a * ((a + 1) - (a - 1) * c + r) / a0
        b1 = 2 * a * ((a - 1) - (a + 1) * c) / a0
        b2 = a * ((a + 1) - (a - 1) * c - r) / a0
        a1 = -2 * ((a - 1) + (a + 1) * c) / a0
        a2 = ((a + 1) + (a - 1) * c - r) / a0
        // Turned down a little as the low notes go up, or loud songs would break up.
        room = 10.0.pow(-gain / 2 / 20)
    }

    private fun low(x: Double, m: Int): Double {
        val y = b0 * x + memory[m]
        memory[m] = b1 * x - a1 * y + memory[m + 1]
        memory[m + 1] = b2 * x - a2 * y
        return y * room
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining())
        val want = asked()
        val wide = want.surround
        if (want.bass != bass) shelf(want.bass)
        if (bass == 0f && wide == 0f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        while (inputBuffer.remaining() >= 4) {
            var left = inputBuffer.getShort().toDouble()
            var right = inputBuffer.getShort().toDouble()
            if (bass > 0) {
                left = low(left, 0)
                right = low(right, 2)
            }
            if (wide > 0) {
                val middle = (left + right) / 2 * (1 - 0.15 * wide)
                val side = (left - right) / 2 * (1 + 1.1 * wide)
                left = middle + side
                right = middle - side
            }
            out.putShort(left.coerceIn(-32768.0, 32767.0).toInt().toShort())
            out.putShort(right.coerceIn(-32768.0, 32767.0).toInt().toShort())
        }
        out.flip()
    }

    private companion object {
        const val HZ = 95.0
        const val MOST = 12.0
    }
}
