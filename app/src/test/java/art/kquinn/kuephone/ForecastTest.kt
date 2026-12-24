// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastTest {
    private val answer =
        """
        {"latitude":53.96,"longitude":-1.08,"timezone":"Europe/London",
         "current":{"time":"2026-12-10T07:00","interval":900,"temperature_2m":6.4,"weather_code":61,"is_day":0},
         "hourly":{"time":["2026-12-10T06:00","2026-12-10T07:00","2026-12-10T08:00","2026-12-10T09:00","2026-12-10T10:00"],
                   "precipitation_probability":[90,20,55,10,80]},
         "daily":{"time":["2026-12-10","2026-12-11"],"weather_code":[61,0],"temperature_2m_max":[12.3,6.1],"temperature_2m_min":[4.2,0.4],
                  "sunrise":["2026-12-10T07:56","2026-12-11T07:57"],"sunset":["2026-12-10T15:51","2026-12-11T15:51"],
                  "precipitation_probability_max":[95,5]}}
        """
            .trimIndent()

    @Test
    fun theForecastIsRead() {
        val w = Forecast.read(answer, "York", "2026-12-10T07:00", 1L)!!
        assertEquals("York", w.place)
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
        val json =
            """
            {"current":{"temperature_2m":11.0,"weather_code":3,"is_day":1},
             "hourly":{"time":["2026-12-10T08:00","2026-12-10T09:00","2026-12-10T10:00","2026-12-10T11:00"],
                       "temperature_2m":[10.0,11.2,null,12.6],"weather_code":[3,3,61,80],"precipitation_probability":[5,10,60,40],"is_day":[0,1,1,1],
                       "wind_speed_10m":[14.0,15.2,16.0,null],"wind_direction_10m":[200,210,220,230]},
             "daily":{"time":["2026-12-10","2026-12-11"],"weather_code":[3,0],"temperature_2m_max":[12.0,null],"temperature_2m_min":[3.0,null],
                      "sunrise":["2026-12-10T07:56","2026-12-11T07:57"],"sunset":["2026-12-10T15:51","2026-12-11T15:51"],"precipitation_probability_max":[60,5]}}
            """
                .trimIndent()
        val w = Forecast.read(json, "York", "2026-12-10T09:00", 1L)!!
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

    @Test
    fun fiveModelsAreCombined() {
        // Three models (the others missing): the middle temperature, what most say, and the share with rain.
        val json =
            """
            {"current":{"temperature_2m_ukmo_seamless":6.0,"temperature_2m_ecmwf_ifs025":7.0,"temperature_2m_icon_seamless":9.0,
                        "weather_code_ukmo_seamless":3,"weather_code_ecmwf_ifs025":2,"weather_code_icon_seamless":61,"is_day_ukmo_seamless":0},
             "hourly":{"time":["2026-12-21T23:00","2026-12-22T00:00","2026-12-22T01:00"],
                       "temperature_2m_ukmo_seamless":[6.0,5.0,4.0],"temperature_2m_ecmwf_ifs025":[7.0,6.0,null],"temperature_2m_icon_seamless":[9.0,8.0,6.0],
                       "weather_code_ukmo_seamless":[3,61,3],"weather_code_ecmwf_ifs025":[2,63,null],"weather_code_icon_seamless":[61,3,1],
                       "precipitation_ukmo_seamless":[0.0,0.4,0.0],"precipitation_ecmwf_ifs025":[0.0,1.2,null],"precipitation_icon_seamless":[0.3,0.0,0.0],
                       "is_day_ukmo_seamless":[0,0,0]},
             "daily":{"time":["2026-12-21","2026-12-22"],
                      "weather_code_ukmo_seamless":[3,61],"weather_code_ecmwf_ifs025":[1,63],"weather_code_icon_seamless":[2,3],
                      "temperature_2m_max_ukmo_seamless":[8.0,7.0],"temperature_2m_max_ecmwf_ifs025":[9.0,8.0],"temperature_2m_max_icon_seamless":[10.0,9.0],
                      "temperature_2m_min_ukmo_seamless":[3.0,2.0],"temperature_2m_min_ecmwf_ifs025":[4.0,3.0],"temperature_2m_min_icon_seamless":[5.0,4.0],
                      "precipitation_sum_ukmo_seamless":[0.0,2.0],"precipitation_sum_ecmwf_ifs025":[0.1,3.5],"precipitation_sum_icon_seamless":[0.5,0.0],
                      "sunrise_ukmo_seamless":["2026-12-21T08:04","2026-12-22T08:04"],"sunset_ukmo_seamless":["2026-12-21T15:52","2026-12-22T15:53"]}}
            """
                .trimIndent()
        val w = Forecast.read(json, "York", "2026-12-21T23:00", 1L)!!
        assertEquals(7.0, w.temp, 0.001)
        assertEquals(2, w.code)
        assertEquals(false, w.day)
        assertEquals(3, w.hours.size)
        // 00:00: two of three wet, so rain (the middle of 61 and 63 is the lower); 67% chance.
        assertEquals(61, w.hours[1].code)
        assertEquals(67, w.hours[1].rain)
        assertEquals("2026-12-22", w.hours[1].date)
        assertEquals(6.0, w.hours[1].temp, 0.001)
        // 01:00: one model gave nothing; the middle of 4 and 6; dry, the middle cloud of 3 and 1.
        assertEquals(5.0, w.hours[2].temp, 0.001)
        assertEquals(1, w.hours[2].code)
        assertEquals(0, w.hours[2].rain)
        // Days: middle high and low, a share of models with rain, sunrise from whichever model gives it.
        assertEquals(9.0, w.days[0].high, 0.001)
        assertEquals(4.0, w.days[0].low, 0.001)
        assertEquals(2, w.days[0].code)
        assertEquals(33, w.days[0].rain)
        assertEquals(61, w.days[1].code)
        assertEquals(67, w.days[1].rain)
        assertEquals("08:04", w.days[1].sunrise)
        assertEquals(67, w.rainSoon)
    }

    @Test
    fun aDayPickedShowsItsOwnHours() {
        val hours =
            (0 until 48)
                .map { i ->
                    val date = if (i < 24) "2026-12-21" else "2026-12-22"
                    Forecast.Hour("%02d:00".format(i % 24), 3, 5.0, 0, true, date = date)
                }
                .drop(10)
        val days =
            listOf(
                Forecast.Day("2026-12-21", 3, 8.0, 3.0, 0, "", ""),
                Forecast.Day("2026-12-22", 3, 7.0, 3.0, 0, "", ""),
            )
        val w = Forecast.Weather("York", 5.0, 3, true, 0, days, 1L, hours)
        // Today: the next 24 hours from now, into tomorrow.
        assertEquals(24, w.hoursFor(null).size)
        assertEquals("10:00", w.hoursFor("2026-12-21").first().time)
        // Tomorrow picked: its own 24 hours, midnight on.
        assertEquals(24, w.hoursFor("2026-12-22").size)
        assertEquals("00:00", w.hoursFor("2026-12-22").first().time)
        // A day with no hours falls back to the next 24.
        assertEquals("10:00", w.hoursFor("2026-12-30").first().time)
    }

    @Test
    fun theModelsAgree() {
        assertEquals(-1, Forecast.agree(emptyList()))
        assertEquals(3, Forecast.agree(listOf(3, 3, 2, 61)))
        assertEquals(61, Forecast.agree(listOf(61, 63, 3, 2)))
        assertEquals(45, Forecast.agree(listOf(45, 48, 3)))
        assertEquals(5.5, Forecast.middle(listOf(5.0, 6.0)), 0.001)
    }

    @Test
    fun aDayIsItsDaylightNotItsWorstHour() {
        // Three models: drizzle and cloud through the night, sunny from 08:00 to 15:00; each model's own day code says
        // drizzle (its worst hour). The day reads sunny, with no chance of rain, as BBC and Google show it.
        val hrs = (0 until 24).map { "\"2026-12-22T%02d:00\"".format(it) }
        fun code(h: Int, sun: Int) = if (h < 6) 51 else if (h < 8 || h >= 16) 3 else sun
        fun rain(h: Int) = if (h < 6) 0.2 else 0.0
        fun arr(f: (Int) -> Any) = (0 until 24).joinToString(",", "[", "]") { f(it).toString() }
        val models = listOf("ukmo_seamless" to 0, "ecmwf_ifs025" to 1, "icon_seamless" to 1)
        val hourly = StringBuilder("\"time\":" + hrs.joinToString(",", "[", "]"))
        for ((m, sun) in models) {
            hourly.append(",\"temperature_2m_$m\":" + arr { 5.0 })
            hourly.append(",\"weather_code_$m\":" + arr { code(it, sun) })
            hourly.append(",\"precipitation_$m\":" + arr { rain(it) })
            hourly.append(",\"is_day_$m\":" + arr { if (it in 8..15) 1 else 0 })
        }
        val json =
            """
            {"current":{"temperature_2m_ukmo_seamless":5.0,"weather_code_ukmo_seamless":1,"is_day_ukmo_seamless":1},
             "hourly":{$hourly},
             "daily":{"time":["2026-12-22"],
                      "weather_code_ukmo_seamless":[51],"weather_code_ecmwf_ifs025":[51],"weather_code_icon_seamless":[51],
                      "temperature_2m_max_ukmo_seamless":[8.0],"temperature_2m_min_ukmo_seamless":[4.0],
                      "precipitation_sum_ukmo_seamless":[1.2],"precipitation_sum_ecmwf_ifs025":[1.2],"precipitation_sum_icon_seamless":[1.2]}}
        """
                .trimIndent()
        val w = Forecast.read(json, "York", "2026-12-22T00:00", 1L)!!
        assertEquals(1, w.days[0].code)
        assertEquals(0, w.days[0].rain)
        // A truly wet daylight: half the hours wet, with real rain.
        assertEquals(61, Forecast.daylight(listOf(61, 61, 63, 61, 3, 3, 2, 3), 2.0))
        // A shower's worth in one hour of eight stays dry.
        assertEquals(3, Forecast.daylight(listOf(80, 3, 3, 3, 3, 3, 2, 3), 0.4))
    }

    /**
     * A covered sky is bright when little of the cloud is low, dull when most is; with no word on it, overcast as
     * before.
     */
    @Test
    fun cloudyIsNotOvercast() {
        fun arr(f: (Int) -> Any) = (0 until 48).joinToString(",", "[", "]") { f(it).toString() }
        val times =
            (0 until 48).joinToString(",", "[", "]") { "\"2026-12-%02dT%02d:00\"".format(22 + it / 24, it % 24) }
        val json =
            """
            {"current":{"temperature_2m":5.0,"weather_code":3,"is_day":1},
             "hourly":{"time":$times,"temperature_2m":${arr { 5.0 }},"weather_code":${arr { 3 }},"is_day":${arr { if (it % 24 in 8..15) 1 else 0 }},"cloud_cover_low":${arr { if (it < 24) 20 else 95 }}},
             "daily":{"time":["2026-12-22","2026-12-23"],"weather_code":[3,3],"temperature_2m_max":[8.0,8.0],"temperature_2m_min":[4.0,4.0]}}
        """
                .trimIndent()
        val w = Forecast.read(json, "x", "2026-12-22T09:00", 1L)!!
        assertEquals(listOf(Forecast.CLOUDY, 3), w.days.map { it.code })
        assertEquals(Forecast.CLOUDY, w.code)
        assertEquals(Forecast.CLOUDY, w.hours.first().code)
        assertEquals(3, w.hours.last().code)
        assertEquals("Cloudy" to "cloud-light", Forecast.describe(Forecast.CLOUDY))
        assertEquals(3, Forecast.shade(3, Double.NaN))
        assertEquals(1, Forecast.shade(1, 0.0))
    }
}
