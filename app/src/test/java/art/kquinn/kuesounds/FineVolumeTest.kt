// v2026.12.24
package art.kquinn.kuesounds

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** Volume inside KueSounds: quieter than the phone's lowest step, never a click, never off. */
class FineVolumeTest {
    private fun sound(vararg v: Int): ByteBuffer =
        ByteBuffer.allocate(v.size * 2).order(ByteOrder.nativeOrder()).apply {
            v.forEach { putShort(it.toShort()) }
            flip()
        }

    private fun through(input: ByteBuffer, from: Float, to: Float): List<Int> {
        val out = ByteBuffer.allocate(input.remaining()).order(ByteOrder.nativeOrder())
        FineVolume.scale(input, out, from, to)
        out.flip()
        return List(out.remaining() / 2) { out.short.toInt() }
    }

    @Test
    fun eachStepTheSameAmountQuieter() {
        assertEquals(1f, FineVolume.gainFor(100), 0f)
        // Half way: 20 decibels down, a tenth.
        assertEquals(0.1f, FineVolume.gainFor(50), 0.001f)
        // The lowest: 38 decibels down, quiet but still there.
        assertEquals(0.0126f, FineVolume.gainFor(5), 0.0005f)
        assertEquals(FineVolume.gainFor(5), FineVolume.gainFor(0), 0f)
        assertEquals(1f, FineVolume.gainFor(250), 0f)
    }

    @Test
    fun turnedDownByTheAmountSet() {
        assertEquals(listOf(5000, -5000, 16383, -16384), through(sound(10000, -10000, 32767, -32768), 0.5f, 0.5f))
        assertEquals(listOf(10000, -10000, 32767, -32768), through(sound(10000, -10000, 32767, -32768), 1f, 1f))
    }

    @Test
    fun aChangeIsSpreadOutNotAStep() {
        val out = through(sound(*IntArray(100) { 20000 }), 1f, 0.5f)
        assertEquals(20000, out.first())
        // Each sample a little quieter than the last, so there is no jump to click.
        for (i in 1 until out.size) assert(out[i] <= out[i - 1] && out[i - 1] - out[i] < 200) {
            "jump at $i: ${out[i - 1]} to ${out[i]}"
        }
        assert(out.last() in 10000..10200) { "ended at ${out.last()}" }
    }

    @Test
    fun theAlarmIsNeverTurnedDown() {
        val kept = FineVolume.gain
        try {
            FineVolume.gain = FineVolume.gainFor(20)
            assertEquals(FineVolume.gainFor(20), FineVolume.current(), 0f)
            FineVolume.bypass = true
            assertEquals(1f, FineVolume.current(), 0f)
        } finally {
            FineVolume.bypass = false
            FineVolume.gain = kept
        }
    }
}
