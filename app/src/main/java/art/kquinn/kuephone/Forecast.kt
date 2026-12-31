// v2026.12.31
package art.kquinn.kuephone

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * The dashboard's weather, worked out from Norway's steps ([Norway]) in the place's own time. Pure Kotlin, so it is
 * tested without a phone. A day is its daylight: drizzle before dawn doesn't make a sunny day "Drizzle".
 */
object Forecast {
    /** An hour has rain when it has at least this much (mm); a day's daylight when it has at least [DAY_WET] in all. */
    private const val HOUR_WET = 0.1
    private const val DAY_WET = 0.3

    /**
     * Clouded over but bright: the sky covered, mostly by high, thin cloud. A covered sky has one code (3), and the low
     * cloud is given apart: under [LOW_DULL] per cent of that and the day is bright, over it the thick low cloud makes
     * it dull. KuePhone's own number.
     */
    const val CLOUDY = 4
    private const val LOW_DULL = 70.0

    private const val MPH = 2.23694

    /** [code] told apart by how much of the cloud is low ([low], per cent; NaN when not given). */
    internal fun shade(code: Int, low: Double): Int = if (code == 3 && low < LOW_DULL) CLOUDY else code

    data class Day(
        val date: String,
        val code: Int,
        val high: Double,
        val low: Double,
        /** Rain or snow in mm, from 7 in the morning to 11 at night. */
        val wet: Double,
        val sunrise: String,
        val sunset: String,
    )

    /**
     * One step: its clock time ("14:00"), weather code, temperature, rain or snow in mm, whether it is day, wind (mph)
     * and its day ("2026-12-21"). [span] is how many hours it stands for: one, or six from the third day on.
     */
    data class Hour(
        val time: String,
        val code: Int,
        val temp: Double,
        val wet: Double,
        val day: Boolean,
        val wind: Double = -1.0,
        val windFrom: Float = 0f,
        val date: String = "",
        val span: Int = 1,
    )

    /** What it turns to, and when: "Rain" at "14:00", or "Dry" while it rains now. */
    data class Turn(val to: String, val time: String)

    data class Weather(
        val place: String,
        val temp: Double,
        val feels: Double,
        val code: Int,
        val day: Boolean,
        /** Rain coming within 12 hours, or its end when it rains now; null for no change. */
        val turn: Turn?,
        val days: List<Day>,
        val at: Long,
        /** Every step from this hour's to the end of the forecast. */
        val hours: List<Hour> = emptyList(),
    ) {
        /** The hours to show for [date]: today's next 24 from now; any other day its own hours. */
        fun hoursFor(date: String?): List<Hour> {
            val first = days.firstOrNull()?.date
            return if (date == null || date == first || hours.none { it.date == date }) hours.take(24)
            else hours.filter { it.date == date }
        }
    }

    /**
     * What a WMO weather code means, in words and as the name of the drawn picture (the World Meteorological Organization's table). The pictures
     * are KuePhone's own ([WeatherPics]), never stock emoji.
     */
    fun describe(code: Int, day: Boolean = true): Pair<String, String> =
        when (code) {
            0 -> "Clear" to (if (day) "sun" else "moon")
            1 -> "Mainly clear" to (if (day) "sun-bit" else "moon-bit")
            2 -> "Partly cloudy" to (if (day) "sun-cloud" else "moon-cloud")
            3 -> "Overcast" to "cloud"
            CLOUDY -> "Cloudy" to "cloud-light"
            45,
            48 -> "Fog" to "fog"
            51,
            53,
            55 -> "Drizzle" to "drizzle"
            56,
            57 -> "Freezing drizzle" to "drizzle"
            61 -> "Light rain" to "rain"
            63 -> "Rain" to "rain"
            65 -> "Heavy rain" to "rain"
            66,
            67 -> "Freezing rain" to "rain"
            68,
            83 -> "Sleet" to "snow"
            71 -> "Light snow" to "snow"
            73,
            77 -> "Snow" to "snow"
            75 -> "Heavy snow" to "snow"
            80,
            81 -> "Showers" to "drizzle"
            82 -> "Heavy showers" to "rain"
            85,
            86 -> "Snow showers" to "snow"
            95,
            96,
            97,
            99 -> "Thunder" to "thunder"
            else -> "Weather" to "cloud"
        }

    /**
     * The weather for a day from its daylight hours ([codes], with [rain] the mm in them): wet when a quarter or more
     * of those hours are wet and there is at least [DAY_WET] mm, then the middle of the wet ones; else fog when most
     * hours are fog; else the middle cloud. So drizzle before dawn or cloud overnight doesn't make a sunny day
     * "Drizzle" or "Overcast".
     */
    internal fun daylight(codes: List<Int>, rain: Double): Int {
        if (codes.isEmpty()) return -1
        val wet = codes.filter { it >= 50 }.sorted()
        if (wet.size * 4 >= codes.size && rain >= DAY_WET) return wet[(wet.size - 1) / 2]
        if (codes.count { it == 45 || it == 48 } * 2 > codes.size) return 45
        val cloud = codes.map { if (it > 3) 3 else it }.sorted()
        return cloud[(cloud.size - 1) / 2]
    }

    private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

    private fun wet(s: Norway.Step) = Norway.code(s.symbol) >= 50 && s.wet >= HOUR_WET * s.hours

    /** When it next turns wet, or dry when it is wet now, within 12 hours. */
    internal fun turn(steps: List<Norway.Step>, now: Long, zone: ZoneId): Turn? {
        val near = steps.filter { it.hours == 1 && it.end > now && it.at < now + 12 * Norway.HOUR }
        val first = near.firstOrNull() ?: return null
        val next = near.firstOrNull { wet(it) != wet(first) } ?: return null
        val code = Norway.code(next.symbol)
        val to =
            when {
                wet(first) -> "Dry"
                code == 95 -> "Thunder"
                code == 68 || code == 83 -> "Sleet"
                code in 71..77 || code in 85..86 -> "Snow"
                else -> "Rain"
            }
        return Turn(to, Instant.ofEpochMilli(next.at).atZone(zone).format(clock))
    }

    /** Norway's answer [text] for a place at [lat], [lon] whose clocks are [zone]'s, as it stands at [now]. */
    fun read(
        text: String,
        place: String,
        now: Long,
        zone: ZoneId,
        lat: Double,
        lon: Double,
        at: Long = now,
        most: Int = 9,
    ): Weather? {
        val steps = Norway.read(text)
        val on = steps.firstOrNull { it.hours > 0 && now < it.end && now >= it.at - Norway.HOUR } ?: return null
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
        val hours =
            steps
                .filter { it.at >= on.at && it.hours > 0 }
                .map { s ->
                    val t = local(s.at)
                    Hour(
                        t.format(clock),
                        shade(Norway.code(s.symbol), s.lowCloud),
                        s.temp,
                        s.wet,
                        Sun.up(s.at + s.hours * Norway.HOUR / 2, lat, lon),
                        if (s.wind.isNaN()) -1.0 else s.wind * MPH,
                        if (s.windFrom.isNaN()) 0f else s.windFrom.toFloat(),
                        t.toLocalDate().toString(),
                        s.hours,
                    )
                }
        val today = local(now).toLocalDate()
        val days = generateSequence(today) { it.plusDays(1) }.take(most).mapNotNull { day(steps, it, it == today, zone, lat, lon) }.toList()
        return Weather(
            place,
            Norway.between(steps, now) { it.temp },
            Norway.between(steps, now) { it.feels },
            shade(Norway.code(on.symbol), on.lowCloud),
            Sun.up(now, lat, lon),
            turn(steps, now, zone),
            days,
            at,
            hours,
        )
    }

    /** One day of [steps]; null when the forecast stops before its evening. */
    private fun day(steps: List<Norway.Step>, day: LocalDate, today: Boolean, zone: ZoneId, lat: Double, lon: Double): Day? {
        fun at(hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val own = steps.filter { it.at in from until to }
        if (own.isEmpty() || !today && own.last().end < at(18)) return null
        // Each hour of the day with the step that covers it, so six hours at a time weigh as six.
        val each =
            generateSequence(from) { it + Norway.HOUR }
                .takeWhile { it < to }
                .mapNotNull { h -> steps.firstOrNull { it.hours > 0 && h >= it.at && h < it.end }?.let { h to it } }
                .toList()
        val light = each.filter { (h, _) -> Sun.up(h + Norway.HOUR / 2, lat, lon) }.takeIf { it.size >= 4 } ?: each
        val low = light.map { it.second.lowCloud }.filter { !it.isNaN() }
        val code =
            shade(
                daylight(light.map { Norway.code(it.second.symbol) }, light.sumOf { it.second.wet / it.second.hours }),
                if (low.isEmpty()) Double.NaN else low.average(),
            )
        val sun = Sun.rises(day, lat, lon, zone)
        return Day(
            day.toString(),
            code,
            own.maxOf { it.high },
            own.minOf { it.low },
            each.filter { it.first in at(7) until at(23) }.sumOf { it.second.wet / it.second.hours },
            sun?.first?.let { local(it, zone) }.orEmpty(),
            sun?.second?.let { local(it, zone) }.orEmpty(),
        )
    }

    private fun local(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms + 30_000L).atZone(zone).format(clock)
}

/** Where the Sun stands over a place, for sunrise, sunset and whether it is day. Right to a minute or two. */
object Sun {
    /** Its top edge shows this far below level, as the air bends its light. */
    private const val EDGE = -0.833

    /** How high its middle is over [lat], [lon] at [ms], in degrees. */
    fun height(ms: Long, lat: Double, lon: Double): Double {
        val d = ms / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val g = Math.toRadians(357.529 + 0.98560028 * d)
        val along = Math.toRadians(280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val tilt = Math.toRadians(23.439 - 0.00000036 * d)
        val right = Math.toDegrees(atan2(cos(tilt) * sin(along), cos(along)))
        val down = asin(sin(tilt) * sin(along))
        val turned = (18.697374558 + 24.06570982441908 * d) * 15.0 + lon
        val hour = Math.toRadians(turned - right)
        val at = Math.toRadians(lat)
        return Math.toDegrees(asin(sin(at) * sin(down) + cos(at) * cos(down) * cos(hour)))
    }

    fun up(ms: Long, lat: Double, lon: Double) = height(ms, lat, lon) > EDGE

    /** Sunrise and sunset on [day], or null where it doesn't do both that day. */
    fun rises(day: LocalDate, lat: Double, lon: Double, zone: ZoneId): Pair<Long, Long>? {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val part = 10 * 60_000L
        var up: Long? = null
        var down: Long? = null
        var before = height(from, lat, lon) - EDGE
        for (i in 1..144) {
            val now = height(from + i * part, lat, lon) - EDGE
            val at = from + i * part - (part * now / (now - before)).toLong()
            if (before < 0 && now >= 0 && up == null) up = at
            if (before >= 0 && now < 0) down = at
            before = now
        }
        return if (up != null && down != null) up to down else null
    }
}
