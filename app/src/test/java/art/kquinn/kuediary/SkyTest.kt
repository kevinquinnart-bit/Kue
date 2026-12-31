// v2026.12.31
package art.kquinn.kuediary

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The diary's weather, from Norway's forecast. */
class SkyTest {
    private val london = ZoneId.of("Europe/London")

    private fun step(at: Long, temp: Double, symbol: String, wet: Double = 0.0, six: Boolean = false, high: Double = temp, low: Double = temp): String {
        val part = if (six) "next_6_hours" else "next_1_hours"
        return "{\"time\":\"" + Instant.ofEpochMilli(at) + "\",\"data\":{\"instant\":{\"details\":{\"air_temperature\":$temp}}," +
            "\"$part\":{\"summary\":{\"symbol_code\":\"$symbol\"},\"details\":{\"precipitation_amount\":$wet,\"air_temperature_max\":$high,\"air_temperature_min\":$low}}}}"
    }

    private fun answer(steps: List<String>) = "{\"properties\":{\"timeseries\":" + steps.joinToString(",", "[", "]") + "}}"

    private fun ms(text: String) = Instant.parse(text).toEpochMilli()

    @Test
    fun daysAndHoursByTheDiarysClock() {
        val from = ms("2026-07-01T05:00:00Z")
        val list =
            (0 until 42).map { step(from + it * Norway.HOUR, 15.0, if (it in 4..9) "rain" else "fair_day", if (it in 4..9) 1.0 else 0.0) } +
                (0 until 5).map { step(ms("2026-07-02T23:00:00Z") + it * 6 * Norway.HOUR, 14.0, if (it == 1) "heavyrain" else "cloudy", if (it == 1) 12.0 else 0.0, six = true, high = 21.0, low = 11.0) }
        val (days, hours) = Sky.read(answer(list), 51.51, -0.13, london)
        assertEquals("the 4th stops in the morning", listOf(1, 2, 3), days.keys.map { it.dayOfMonth })
        assertEquals("rain", days[LocalDate.of(2026, 7, 1)]!!.sign)
        assertEquals(6.0, days[LocalDate.of(2026, 7, 1)]!!.rain, 0.001)
        assertEquals("fair", days[LocalDate.of(2026, 7, 2)]!!.sign)
        val third = days[LocalDate.of(2026, 7, 3)]!!
        assertEquals("pour", third.sign)
        assertEquals(21 to 11, third.high to third.low)
        // 05:00 in Greenwich is six in the morning in London.
        assertNull(hours[LocalDateTime.of(2026, 7, 1, 5, 0)])
        assertEquals("rain", hours[LocalDateTime.of(2026, 7, 1, 10, 0)]!!.sign)
        // Six hours at a time: each has its share.
        assertEquals(2.0, hours[LocalDateTime.of(2026, 7, 3, 8, 0)]!!.rain, 0.001)
        assertTrue(Sky.read("not json", 51.51, -0.13, london).first.isEmpty())
    }

    @Test
    fun aDayIsItsDaylight() {
        assertEquals(1, Sky.daylight(listOf(1, 1, 1, 1, 1, 61, 1, 1), 0.2))
        assertEquals(63, Sky.daylight(listOf(61, 63, 63, 1, 1, 1, 1, 1), 3.0))
        assertEquals(45, Sky.daylight(listOf(45, 45, 45, 1), 0.0))
        assertEquals("snow", Sky.sign(Norway.code("lightsleet")))
        assertEquals("thunder", Sky.sign(Norway.code("heavyrainandthunder")))
    }

    @Test
    fun norwayIsToldWhoIsAskingAndWhereToWrite() {
        assertTrue(Norway.WHO, Regex("KueDiary/\\S+ github\\.com/\\S+ \\S+@\\S+\\.com").matches(Norway.WHO))
    }

    @Test
    fun aPlaceIsSentToAboutAKilometre() {
        assertTrue(Norway.url(54.597285, -5.93012).endsWith("complete?lat=54.60&lon=-5.93"))
    }
}
