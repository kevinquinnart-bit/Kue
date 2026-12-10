package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastTest {
    private val answer = """
        {"latitude":51.62,"longitude":-0.17,"timezone":"Europe/London",
         "current":{"time":"2026-12-10T07:00","interval":900,"temperature_2m":6.4,"weather_code":61,"is_day":0},
         "hourly":{"time":["2026-12-10T06:00","2026-12-10T07:00","2026-12-10T08:00","2026-12-10T09:00","2026-12-10T10:00"],
                   "precipitation_probability":[90,20,55,10,80]},
         "daily":{"time":["2026-12-10","2026-12-11"],"weather_code":[61,0],"temperature_2m_max":[12.3,6.1],"temperature_2m_min":[4.2,0.4],
                  "sunrise":["2026-12-10T07:56","2026-12-11T07:57"],"sunset":["2026-12-10T15:51","2026-12-11T15:51"],
                  "precipitation_probability_max":[95,5]}}
    """.trimIndent()

    @Test
    fun theForecastIsRead() {
        val w = Forecast.read(answer, "Whetstone", "2026-12-10T07:00", 1L)!!
        assertEquals("Whetstone", w.place)
        assertEquals(6.4, w.temp, 0.001)
        assertEquals(61, w.code)
        assertEquals(false, w.day)
        // The next three hours from now: 20, 55, 10 (not the 90 from before now, nor the 80 after).
        assertEquals(55, w.rainSoon)
        assertEquals(2, w.days.size)
        assertEquals("07:56", w.days[0].sunrise)
        assertEquals(12.3, w.days[0].high, 0.001)
        assertEquals(5, w.days[1].rain)
    }

    @Test
    fun weatherCodesHaveWords() {
        assertEquals("Light rain", Forecast.describe(61).first)
        assertEquals("🌙", Forecast.describe(0, day = false).second)
        assertEquals("Thunder", Forecast.describe(95).first)
        assertNull(Forecast.read("not json", "x", "2026-12-10T07:00", 0L))
    }
}
