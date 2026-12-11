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
        assertEquals("moon", Forecast.describe(0, day = false).second)
        assertEquals("Thunder", Forecast.describe(95).first)
        assertNull(Forecast.read("not json", "x", "2026-12-10T07:00", 0L))
    }

    @Test
    fun theHoursAreReadFromThisHourOn() {
        val json = """
            {"current":{"temperature_2m":11.0,"weather_code":3,"is_day":1},
             "hourly":{"time":["2026-12-10T08:00","2026-12-10T09:00","2026-12-10T10:00","2026-12-10T11:00"],
                       "temperature_2m":[10.0,11.2,null,12.6],"weather_code":[3,3,61,80],"precipitation_probability":[5,10,60,40],"is_day":[0,1,1,1],
                       "wind_speed_10m":[14.0,15.2,16.0,null],"wind_direction_10m":[200,210,220,230]},
             "daily":{"time":["2026-12-10","2026-12-11"],"weather_code":[3,0],"temperature_2m_max":[12.0,null],"temperature_2m_min":[3.0,null],
                      "sunrise":["2026-12-10T07:56","2026-12-11T07:57"],"sunset":["2026-12-10T15:51","2026-12-11T15:51"],"precipitation_probability_max":[60,5]}}
        """.trimIndent()
        val w = Forecast.read(json, "Whetstone", "2026-12-10T09:00", 1L)!!
        // 09:00 on; the 10:00 hour has no temperature, so it is left out.
        assertEquals(listOf("09:00", "11:00"), w.hours.map { it.time })
        assertEquals(12.6, w.hours[1].temp, 0.001)
        assertEquals(40, w.hours[1].rain)
        // Wind in mph and where it comes from; an hour with no wind reads -1 (not shown).
        assertEquals(15.2, w.hours[0].wind, 0.001)
        assertEquals(210f, w.hours[0].windFrom, 0.001f)
        assertEquals(-1.0, w.hours[1].wind, 0.001)
        // A day with no high and low (the end of the Met Office's range) is left out.
        assertEquals(1, w.days.size)
        assertEquals(60, w.rainSoon)
    }
}
