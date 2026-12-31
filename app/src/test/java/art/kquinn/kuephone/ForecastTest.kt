// v2026.12.31
package art.kquinn.kuephone

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The weather, from Norway's answer to what the card and the week's sheet say. */
class ForecastTest {
    private val london = ZoneId.of("Europe/London")
    private val hour = Norway.HOUR

    private fun ms(text: String) = Instant.parse(text).toEpochMilli()

    /** One of Norway's steps, as it sends them. */
    private fun step(
        at: Long,
        temp: Double,
        symbol: String,
        wet: Double = 0.0,
        six: Boolean = false,
        high: Double = temp,
        low: Double = temp,
        cloud: Double = 0.0,
        last: Boolean = false,
    ): String {
        val told = "\"summary\":{\"symbol_code\":\"$symbol\"},\"details\":{\"precipitation_amount\":$wet"
        val reach = ",\"air_temperature_max\":$high,\"air_temperature_min\":$low"
        val part =
            if (last) ""
            else if (six) ",\"next_6_hours\":{$told$reach}}"
            // An hour also says what the six after it hold, which isn't that hour's.
            else ",\"next_1_hours\":{$told}},\"next_6_hours\":{\"summary\":{\"symbol_code\":\"heavyrain\"},\"details\":{\"precipitation_amount\":9$reach}}"
        return "{\"time\":\"" +
            Instant.ofEpochMilli(at) +
            "\",\"data\":{\"instant\":{\"details\":{\"air_temperature\":$temp,\"apparent_air_temperature\":${temp - 3}," +
            "\"wind_speed\":10.0,\"wind_from_direction\":210.0,\"cloud_area_fraction_low\":$cloud}}$part}}"
    }

    private fun answer(steps: List<String>) =
        "{\"type\":\"Feature\",\"properties\":{\"meta\":{},\"timeseries\":" + steps.joinToString(",", "[", "]") + "}}"

    private fun read(text: String, now: String, zone: ZoneId = london) =
        Forecast.read(text, "York", ms(now), zone, 53.96, -1.08)

    @Test
    fun theHoursAreReadFromThisHourOn() {
        val from = ms("2026-12-21T08:00:00Z")
        val list = (0 until 30).map { step(from + it * hour, 5.0 + it, if (it in 5..7) "lightrain" else "cloudy", if (it in 5..7) 0.4 else 0.0) }
        val w = read(answer(list), "2026-12-21T10:30:00Z")!!
        assertEquals("York", w.place)
        assertEquals("half way between ten and eleven", 7.5, w.temp, 0.001)
        assertEquals(4.5, w.feels, 0.001)
        assertEquals("10:00", w.hours.first().time)
        assertEquals("2026-12-21", w.hours.first().date)
        assertEquals("metres a second as miles an hour", 22.4, w.hours.first().wind, 0.1)
        assertEquals(Forecast.Turn("Rain", "13:00"), w.turn)
        assertEquals(24, w.hoursFor(null).size)
        assertEquals(61, w.hours[3].code)
        assertEquals(0.4, w.hours[3].wet, 0.001)
        assertTrue(w.day)
        assertFalse("ten at night", w.hours[12].day)
        // While it rains: when it stops.
        assertEquals(Forecast.Turn("Dry", "16:00"), read(answer(list), "2026-12-21T14:10:00Z")!!.turn)
        assertNull("too old to be of use", read(answer(list), "2026-12-29T10:30:00Z"))
        assertNull(read("not json", "2026-12-21T10:30:00Z"))
    }

    @Test
    fun aDayIsItsDaylightNotItsWorstHour() {
        val from = ms("2026-12-22T00:00:00Z")
        fun day(wet: IntRange, amount: Double) =
            answer((0 until 24).map { step(from + it * hour, 5.0, if (it in wet) "rain" else "fair_day", if (it in wet) amount else 0.0) })
        val w = read(day(0..5, 0.5), "2026-12-22T00:10:00Z")!!
        assertEquals("rain before dawn isn't a wet day", 1, w.days[0].code)
        assertEquals(0.0, w.days[0].wet, 0.001)
        assertEquals("rain through the morning is", 63, read(day(8..12, 0.5), "2026-12-22T00:10:00Z")!!.days[0].code)
        assertEquals(2.5, read(day(8..12, 0.5), "2026-12-22T00:10:00Z")!!.days[0].wet, 0.001)
        assertEquals(61, Forecast.daylight(listOf(61, 61, 63, 61, 3, 3, 2, 3), 2.0))
        // A shower's worth in one hour of eight stays dry.
        assertEquals(3, Forecast.daylight(listOf(80, 3, 3, 3, 3, 3, 2, 3), 0.4))
    }

    @Test
    fun fromTheThirdDayItIsSixHoursAtATime() {
        val from = ms("2026-12-21T06:00:00Z")
        val list =
            (0 until 42).map { step(from + it * hour, 4.0, "cloudy") } +
                (0 until 9).map { step(ms("2026-12-23T00:00:00Z") + it * 6 * hour, 3.0, if (it == 2) "rain" else "fair_day", if (it == 2) 6.0 else 0.0, six = true, high = 6.0 + it, low = 1.0) } +
                step(ms("2026-12-25T06:00:00Z"), 3.0, "", last = true)
        val w = read(answer(list), "2026-12-21T07:00:00Z")!!
        assertEquals("the 25th stops at breakfast, so it is left out", listOf("2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24"), w.days.map { it.date })
        val third = w.hoursFor("2026-12-23")
        assertEquals(listOf("00:00", "06:00", "12:00", "18:00"), third.map { it.time })
        assertTrue(third.all { it.span == 6 })
        assertEquals("their own high for each six hours", 9.0, w.days[2].high, 0.001)
        assertEquals(1.0, w.days[2].low, 0.001)
        assertEquals(63, w.days[2].code)
        assertEquals(6.0, w.days[2].wet, 0.001)
        assertEquals("the next six hours' rain isn't counted on every hour", 0.0, w.days[1].wet, 0.001)
    }

    @Test
    fun theClocksAreThePlaces() {
        val list = (0 until 48).map { step(ms("2026-07-01T00:00:00Z") + it * hour, it.toDouble(), "clearsky_day") }
        val w = Forecast.read(answer(list), "New York", ms("2026-07-01T06:00:00Z"), ZoneId.of("America/New_York"), 40.71, -74.01)!!
        assertEquals("02:00", w.hours.first().time)
        assertEquals("2026-07-01", w.days[0].date)
        assertEquals("from four in the morning in London to three the next", 27.0, w.days[0].high, 0.001)
        assertTrue(w.days[0].sunrise in "05:27".."05:29")
        assertTrue(w.days[0].sunset in "20:30".."20:32")
        assertFalse(w.day)
        val york = Sun.rises(LocalDate.of(2026, 12, 21), 53.96, -1.08, london)!!
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(london).toLocalTime().toString().take(5)
        assertTrue(at(york.first), at(york.first) in "08:20".."08:23")
        assertTrue(at(york.second), at(york.second) in "15:43".."15:46")
        assertNull("midnight sun", Sun.rises(LocalDate.of(2026, 6, 21), 78.2, 15.6, london))
    }

    @Test
    fun theNearestCityOfItsCountrysZones() {
        val cities = Zones.read("Europe/Madrid 40.4 -3.68\nEurope/Lisbon 38.72 -9.13\nAtlantic/Canary 28.1 -15.4\nPacific/Auckland -36.87 174.77\nPacific/Apia -13.83 -171.73")
        assertEquals("Vigo is nearer Lisbon", "Europe/Lisbon", Zones.near(42.24, -8.72, cities))
        assertEquals("but it is in Spain", "Europe/Madrid", Zones.near(42.24, -8.72, cities, listOf("Europe/Madrid", "Atlantic/Canary")))
        assertEquals("across the date line", "Pacific/Apia", Zones.near(-13.8, 178.0, cities))
        assertTrue(Zones.read(File("src/main/assets/zones.txt").readText()).size > 300)
    }

    @Test
    fun theirNamesForTheWeather() {
        val said = listOf("clearsky_day" to 0, "fair_night" to 1, "partlycloudy_polartwilight" to 2, "cloudy" to 3, "fog" to 45, "lightrain" to 61, "rain" to 63, "heavyrain" to 65, "lightrainshowers_day" to 80, "rainshowers_day" to 81, "heavyrainshowers_night" to 82, "sleet" to 68, "sleetshowers_day" to 83, "lightsnow" to 71, "snow" to 73, "heavysnow" to 75, "snowshowers_day" to 85, "heavysnowshowers_day" to 86, "heavyrainandthunder" to 95, "lightssleetshowersandthunder_day" to 95)
        for ((s, c) in said) {
            assertEquals(s, c, Norway.code(s))
            assertFalse(s, Forecast.describe(c).first == "Weather")
        }
        assertEquals("Sleet" to "snow", Forecast.describe(68))
        assertEquals("moon", Forecast.describe(0, day = false).second)
        assertEquals("Weather", Forecast.describe(Norway.code("")).first)
    }

    /**
     * A covered sky is bright when little of the cloud is low, dull when most is; with no word on it, overcast as
     * before.
     */
    @Test
    fun cloudyIsNotOvercast() {
        val from = ms("2026-12-22T00:00:00Z")
        val w = read(answer((0 until 48).map { step(from + it * hour, 5.0, "cloudy", cloud = if (it < 24) 20.0 else 95.0) }), "2026-12-22T09:00:00Z")!!
        assertEquals(listOf(Forecast.CLOUDY, 3), w.days.map { it.code })
        assertEquals(Forecast.CLOUDY, w.code)
        assertEquals("Cloudy" to "cloud-light", Forecast.describe(Forecast.CLOUDY))
        assertEquals(3, Forecast.shade(3, Double.NaN))
        assertEquals(1, Forecast.shade(1, 0.0))
    }

    @Test
    fun rainIsSaidInMillimetres() {
        assertEquals(listOf("Dry", "0.1 mm", "2.4 mm", "10 mm", "31 mm"), listOf(0.0, 0.1, 2.4, 9.97, 31.2).map { KueCard.mm(it) })
    }

    /** Their terms: who is asking, no more than four decimals, not again before it is due, and only if it is newer. */
    @Test
    fun norwaysRulesAreKept() {
        assertTrue(Norway.url(51.507351, -0.127758).endsWith("complete?lat=51.51&lon=-0.13"))
        val dir = Files.createTempDirectory("norway").toFile()
        val asked = ArrayList<Map<String, String?>>()
        var code = 200
        val now = ms("2026-12-21T19:05:00Z")
        val warm = answer((0 until 48).map { step(ms("2026-12-21T12:00:00Z") + it * hour, if (it < 3) 11.0 else 4.0, "fair_day") })
        val evening = answer((0 until 48).map { step(ms("2026-12-21T19:00:00Z") + it * hour, 4.0, "fair_day") })
        var body = warm
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            asked += mapOf("who" to x.requestHeaders.getFirst("User-Agent"), "since" to x.requestHeaders.getFirst("If-Modified-Since"))
            x.responseHeaders.add("Expires", "Mon, 21 Dec 2026 19:35:00 GMT")
            x.responseHeaders.add("Last-Modified", "Mon, 21 Dec 2026 18:58:00 GMT")
            if (code == 200) {
                x.sendResponseHeaders(200, body.toByteArray().size.toLong())
                x.responseBody.write(body.toByteArray())
            } else x.sendResponseHeaders(code, -1)
            x.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:" + server.address.port + "/"
            val said = ArrayList<String>()
            fun get(at: Long) = Norway.get(OkHttpClient(), dir, 53.96, -1.08, at, base) { said += it }
            assertNotNull(get(now))
            assertTrue(asked[0]["who"]!!, Regex("KuePhone/\\S+ github\\.com/\\S+ \\S+@\\S+\\.com").matches(asked[0]["who"]!!))
            assertNull(asked[0]["since"])
            get(now + 20 * 60_000L)
            assertEquals("not asked again before it is due", 1, asked.size)
            code = 304
            assertNotNull(get(now + hour))
            assertEquals("Mon, 21 Dec 2026 18:58:00 GMT", asked[1]["since"])
            // A new one begins this evening: the afternoon's warmth is still today's high.
            code = 200
            body = evening
            val w = Forecast.read(get(now + 2 * hour)!!, "York", now + 2 * hour, london, 53.96, -1.08)!!
            assertEquals(11.0, w.days[0].high, 0.001)
            assertEquals("21:00", w.hours.first().time)
            // Told it is too much: left alone for an hour, with what there is still shown.
            code = 429
            assertNotNull(get(now + 4 * hour))
            assertNotNull(get(now + 4 * hour + 30 * 60_000L))
            assertEquals(4, asked.size)
            assertEquals(listOf("weather: Norway answered 429"), said)
            code = 304
            get(now + 5 * hour + 60_000L)
            assertEquals(5, asked.size)
            assertNotNull(Norway.kept(dir, 53.96, -1.08))
        } finally {
            server.stop(0)
        }
    }
}
