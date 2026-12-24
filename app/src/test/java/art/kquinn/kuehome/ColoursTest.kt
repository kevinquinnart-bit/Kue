// v2026.12.24
package art.kquinn.kuehome

import org.junit.Assert.assertEquals
import org.junit.Test

class ColoursTest {
    @Test
    fun primaries() {
        assertEquals(Triple(255, 0, 0), Colours.hsvToRgb(0f, 1f, 1f))
        assertEquals(Triple(0, 255, 0), Colours.hsvToRgb(120f, 1f, 1f))
        assertEquals(Triple(0, 0, 255), Colours.hsvToRgb(240f, 1f, 1f))
        assertEquals(Triple(255, 255, 255), Colours.hsvToRgb(77f, 0f, 1f))
        assertEquals(Triple(255, 0, 0), Colours.hsvToRgb(360f, 1f, 1f))
    }

    @Test
    fun roundTrip() {
        for (h in listOf(10f, 45f, 100f, 200f, 300f, 350f)) {
            val (r, g, b) = Colours.hsvToRgb(h, 0.7f, 1f)
            val (h2, s2) = Colours.rgbToHs(r, g, b)
            assertEquals(h, h2, 1.5f)
            assertEquals(0.7f, s2, 0.02f)
        }
    }

    @Test
    fun packing() {
        val c = Colours.pack(12, 34, 56)
        assertEquals(12, Colours.r(c))
        assertEquals(34, Colours.g(c))
        assertEquals(56, Colours.b(c))
    }

    @Test
    fun whitesGoFromWarmToCool() {
        val warm = Colours.white(0)
        val cool = Colours.white(100)
        assert(warm.third < cool.third) { "warm white has less blue" }
        assertEquals(255, warm.first)
    }
}
