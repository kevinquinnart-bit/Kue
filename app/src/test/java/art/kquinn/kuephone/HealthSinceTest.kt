// v2026.12.25
package art.kquinn.kuephone

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** An old heart rate says when it was taken. */
class HealthSinceTest {
    private val zone = ZoneId.systemDefault()

    private fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant()

    @Test
    fun oldReadingsSayWhen() {
        val now = at(23, 14, 14)
        assertNull(Health.since(null, now))
        assertNull(Health.since(at(23, 14, 10), now))
        assertNull(Health.since(at(23, 13, 45), now))
        assertEquals("13:44", Health.since(at(23, 13, 44), now))
        assertEquals("09:05", Health.since(at(23, 9, 5), now))
        assertEquals("Tue", Health.since(at(22, 22, 10), now))
        // A watch whose clock is a little ahead.
        assertNull(Health.since(at(23, 14, 20), now))
    }

    /**
     * The watch's face while it is recent, else the middle of the newest hour; never the day's lowest, nor one ahead.
     */
    @Test
    fun theHeartRateNow() {
        val now = Instant.parse("2026-12-24T21:45:00Z")
        fun ago(s: Long, bpm: Long) = Health.Beat(now.minusSeconds(s), bpm, "a")
        val hour = listOf(ago(1800, 81), ago(1500, 78), ago(1200, 79), ago(900, 80), ago(5, 39))
        val all = hour + ago(40_000, 39) + ago(6000, 66) + ago(-8000, 39)
        assertEquals(79L, Health.newest(all, now)!!.bpm)
        assertEquals(now.minusSeconds(5), Health.newest(all, now)!!.at)
        assertEquals(74L, Health.newest(all, now, ago(60, 74))!!.bpm)
        assertEquals(79L, Health.newest(all, now, ago(3000, 74))!!.bpm)
        assertNull(Health.newest(listOf(ago(-8000, 39)), now))
    }
}
