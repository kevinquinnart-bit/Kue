// v2026.12.24
package art.kquinn.kuesounds

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HearingTest {
    private val rate = 22050

    /** Runs [seconds] of sound through a meter and gives what it heard. */
    private fun hear(seconds: Int = Hearing.SKIP + Hearing.LISTEN + 1, sound: (Double) -> Double): Hearing.Heard {
        val m = Hearing.Meter("x", rate)
        for (i in 0 until seconds * rate) if (m.add(sound(i.toDouble() / rate).toFloat().coerceIn(-1f, 1f)))
            return m.heard()
        error("never finished")
    }

    @Test
    fun aSteadyKickWithMuchBassIsDance() {
        val h = hear { t ->
            val since = t % 0.5 // 120 a minute
            sin(2 * PI * 55 * since) * exp(-since * 25) + 0.1 * sin(2 * PI * 440 * t)
        }
        assertTrue("beat " + h.beat, h.beat >= 0.25f)
        assertEquals("Dance", Hearing.choose(h))
    }

    @Test
    fun slowSwellsWithNoBeatAreClassical() {
        val h = hear { t ->
            val swell = 0.05 + 0.95 * Math.pow(0.5 + 0.5 * sin(2 * PI * t / 12), 3.0)
            (sin(2 * PI * 262 * t) + 0.6 * sin(2 * PI * 392 * t + 1) + 0.4 * sin(2 * PI * 523 * t + 2)) * 0.4 * swell
        }
        assertEquals("Classical", Hearing.choose(h))
    }

    @Test
    fun theRulesInOrder() {
        assertEquals("Dance", Hearing.choose(Hearing.Heard(0.6f, 0.02f, 0.5f, 1f)))
        assertEquals("Rock", Hearing.choose(Hearing.Heard(0.3f, 0.1f, 0.5f, 1f)))
        assertEquals("Classical", Hearing.choose(Hearing.Heard(0.3f, 0.02f, 0.1f, 8f)))
        assertEquals("Acoustic", Hearing.choose(Hearing.Heard(0.2f, 0.02f, 0.1f, 1f)))
        assertEquals("Vocal", Hearing.choose(Hearing.Heard(0.35f, 0.05f, 0.1f, 1f)))
        assertEquals("Pop", Hearing.choose(Hearing.Heard(0.4f, 0.1f, 0.1f, 1f)))
    }
}
