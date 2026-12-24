// v2026.12.24
package art.kquinn.kuephone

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
}
