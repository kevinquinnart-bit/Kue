// v2026.12.31
package art.kquinn.kuetv

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The weather in the bar, from Norway's forecast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeatherTest {
    private fun step(at: Long, temp: Double, symbol: String, wet: Double = 0.0, six: Boolean = false, high: Double = temp, low: Double = temp): String {
        val part = if (six) "next_6_hours" else "next_1_hours"
        return "{\"time\":\"" + Instant.ofEpochMilli(at) + "\",\"data\":{\"instant\":{\"details\":{\"air_temperature\":$temp}}," +
            "\"$part\":{\"summary\":{\"symbol_code\":\"$symbol\"},\"details\":{\"precipitation_amount\":$wet,\"air_temperature_max\":$high,\"air_temperature_min\":$low}}}}"
    }

    private fun answer(steps: List<String>) = "{\"properties\":{\"timeseries\":" + steps.joinToString(",", "[", "]") + "}}"

    @Test
    fun theBarSaysTheWeatherNow() {
        val from = Instant.parse("2026-12-31T05:00:00Z").toEpochMilli()
        val text = answer(listOf(step(from, 3.0, "partlycloudy_night"), step(from + Norway.HOUR, 5.0, "lightrain", 0.4), step(from + 2 * Norway.HOUR, -0.3, "lightsleet", 0.4)))
        assertEquals(Glyph.PART_CLOUD to "4°", Weather.words(text, from + Norway.HOUR / 2))
        assertEquals(Glyph.RAIN to "5°", Weather.words(text, from + Norway.HOUR))
        assertEquals(Glyph.SNOW to "0°", Weather.words(text, from + 2 * Norway.HOUR))
        assertNull(Weather.words(text, from + 9 * Norway.HOUR))
        assertNull(Weather.words("not json", from))
    }

    @Test
    fun norwayIsToldWhoIsAskingAndWhereToWrite() {
        assertTrue(Norway.WHO, Regex("KueTV/\\S+ github\\.com/\\S+ \\S+@\\S+\\.com").matches(Norway.WHO))
    }

    @Test
    fun aPlaceIsSentToAboutAKilometre() {
        assertTrue(Norway.url(54.597285, -5.93012).endsWith("complete?lat=54.60&lon=-5.93"))
    }
}
