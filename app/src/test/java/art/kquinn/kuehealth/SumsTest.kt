// v2026.12.24
package art.kquinn.kuehealth

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SumsTest {
    private val zone = ZoneId.of("Europe/London")

    private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant()

    @Test
    fun aRestingRateHasToBeOne() {
        assertEquals(52L, Sums.resting(52, 64))
        assertEquals(58L, Sums.resting(58, null))
        assertNull(Sums.resting(128, 64))
        assertNull(Sums.resting(70, 64))
        assertNull(Sums.resting(128, null))
        assertNull(Sums.resting(null, 64))
    }

    @Test
    fun aNightWithStages() {
        val s =
            Session(
                at(12, 23, 20),
                at(13, 6, 58),
                listOf(
                    Stage(Sums.LIGHT, at(12, 23, 20), at(13, 1, 0)),
                    Stage(Sums.DEEP, at(13, 1, 0), at(13, 2, 10)),
                    Stage(Sums.AWAKE, at(13, 2, 10), at(13, 2, 40)),
                    Stage(Sums.REM, at(13, 2, 40), at(13, 4, 10)),
                    Stage(Sums.LIGHT, at(13, 4, 10), at(13, 6, 58)),
                ),
                "com.veryfit",
            )
        val n = Sums.nights(listOf(s), zone).single()
        assertEquals(LocalDate.of(2026, 12, 13), n.date)
        assertEquals(458L - 30L, n.asleep)
        assertEquals(70L, n.deep)
        assertEquals(100L + 168L, n.light)
        assertEquals(90L, n.rem)
        assertEquals(30L, n.awake)
    }

    @Test
    fun nightsByTheMorningTheyEnd() {
        val late = Session(at(11, 23, 0), at(12, 7, 0), emptyList(), "a")
        val nap = Session(at(12, 14, 0), at(12, 14, 40), emptyList(), "a")
        val bedBeforeSix = Session(at(12, 17, 0), at(12, 19, 0), emptyList(), "a")
        val nights = Sums.nights(listOf(late, nap, bedBeforeSix), zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 12)), nights.map { it.date })
        assertEquals(480L + 40L, nights[1].asleep)
        assertEquals(120L, nights[0].asleep)
    }

    @Test
    fun words() {
        assertEquals("7 h 12 m", Sums.hours(432))
        assertEquals("8 h", Sums.hours(480))
        assertEquals("45 m", Sums.hours(45))
        assertEquals("6,214", Sums.count(6214))
        assertEquals("4.2 km", Sums.distance(4180.0))
        assertEquals("850 m", Sums.distance(850.4))
        assertEquals("11:20 pm", Sums.time(at(12, 23, 20), zone))
        assertEquals("Sun", Sums.dayName(LocalDate.of(2026, 12, 13)))
    }

    @Test
    fun averagesLeaveOutEmptyDays() {
        val d = LocalDate.of(2026, 12, 13)
        val days = listOf(Day(d, 0, 0.0), Day(d, 6000, 0.0), Day(d, 8000, 0.0))
        assertEquals(7000L, Sums.averageSteps(days))
        assertNull(Sums.averageSteps(listOf(Day(d, 0, 0.0))))
    }

    /**
     * The watch's face while it is recent, else the middle of the newest hour; never the day's lowest, nor one ahead.
     */
    @Test
    fun theHeartRateNow() {
        val now = Instant.parse("2026-12-24T21:45:00Z")
        fun ago(s: Long, bpm: Long) = Beat(now.minusSeconds(s), bpm, "a")
        val hour = listOf(ago(1800, 81), ago(1500, 78), ago(1200, 79), ago(900, 80), ago(5, 39))
        val all = hour + ago(40_000, 39) + ago(6000, 66) + ago(-8000, 39)
        assertEquals(79L, Sums.newest(all, now)!!.bpm)
        assertEquals(now.minusSeconds(5), Sums.newest(all, now)!!.at)
        assertEquals(74L, Sums.newest(all, now, ago(60, 74))!!.bpm)
        // Read too long ago to be now.
        assertEquals(79L, Sums.newest(all, now, ago(3000, 74))!!.bpm)
        assertNull(Sums.newest(listOf(ago(-8000, 39)), now))
    }
}
