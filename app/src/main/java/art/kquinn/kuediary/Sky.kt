// v2026.12.31
package art.kquinn.kuediary

import android.content.Context
import android.content.SharedPreferences
import android.location.Geocoder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the Sun stands over a place, for the light on the page, sunrise and sunset. Pure Kotlin, tested. */
object Daylight {
    /** How high the Sun is over [lat], [lon] at [ms], in degrees; below 0 it has set. */
    fun height(ms: Long, lat: Double, lon: Double): Double {
        val d = ms / 86_400_000.0 + 2_440_587.5 - 2_451_545.0
        val along = Math.toRadians(Stars.sun(ms))
        val tilt = Math.toRadians(23.439 - 0.0000004 * d)
        val right = Math.toDegrees(atan2(cos(tilt) * sin(along), cos(along)))
        val down = asin(sin(tilt) * sin(along))
        val turned = (18.697374558 + 24.06570982441908 * d) * 15.0 + lon
        val hour = Math.toRadians(turned - right)
        val at = Math.toRadians(lat)
        return Math.toDegrees(asin(sin(at) * sin(down) + cos(at) * cos(down) * cos(hour)))
    }

    /** How light it is, from 0 for night to 1 for day, with dawn and dusk between. */
    fun light(height: Double): Float {
        val x = ((height + 7.0) / 13.0).coerceIn(0.0, 1.0)
        return (x * x * (3 - 2 * x)).toFloat()
    }

    /** Sunrise and sunset on [day], or null where the Sun doesn't do one of them that day. */
    fun rises(day: LocalDate, lat: Double, lon: Double, zone: ZoneId): Pair<LocalTime, LocalTime>? {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        var up: Long? = null
        var down: Long? = null
        var before = height(from, lat, lon) + 0.833
        for (i in 1..144) {
            val t = from + i * 600_000L
            val now = height(t, lat, lon) + 0.833
            if (before < 0 && now >= 0 && up == null) up = t - (600_000L * now / (now - before)).toLong()
            if (before >= 0 && now < 0) down = t - (600_000L * now / (now - before)).toLong()
            before = now
        }
        fun at(ms: Long) = Instant.ofEpochMilli(ms + 30_000L).atZone(zone).toLocalTime().withSecond(0).withNano(0)
        return if (up != null && down != null) at(up) to at(down) else null
    }
}

/** The weather for one day: its sign, how warm and cold, and rain in millimetres. */
data class DaySky(val sign: String, val high: Int, val low: Int, val rain: Double)

/** The weather for one hour. */
data class HourSky(val sign: String, val warm: Int, val rain: Double)

/**
 * The weather where the person says they are, from Norway's forecast ([Norway]), and where the light on the page is worked
 * out for. Until a place is chosen the light goes by the city of the phone's time zone, and no
 * weather is asked for.
 */
object Sky {
    class Place(val name: String, val lat: Double, val lon: Double)

    /** The place chosen for the weather, or null. */
    var place by mutableStateOf<Place?>(null)
        private set

    var days by mutableStateOf<Map<LocalDate, DaySky>>(emptyMap())
        private set

    var hours by mutableStateOf<Map<LocalDateTime, HourSky>>(emptyMap())
        private set

    private var prefs: SharedPreferences? = null
    private var folder: File? = null
    private lateinit var app: Context

    /** The city of every time zone: its name and where it is. */
    val zones: List<Place> by lazy {
        runCatching {
            app.assets
                .open("zones.txt")
                .bufferedReader()
                .use { it.readLines() }
                .mapNotNull { l ->
                    val p = l.split(' ')
                    if (p.size == 3) Place(p[0], p[1].toDouble(), p[2].toDouble()) else null
                }
        }
            .getOrDefault(emptyList())
    }

    fun init(context: Context) {
        if (prefs != null) return
        app = context.applicationContext
        val p = app.getSharedPreferences("kue-sky", Context.MODE_PRIVATE)
        prefs = p
        folder = File(app.noBackupFilesDir, "norway")
        val name = p.getString("name", null)
        if (name != null) {
            place = Place(name, p.getString("lat", "0")!!.toDouble(), p.getString("lon", "0")!!.toDouble())
            runCatching { Norway.kept(folder!!, place!!.lat, place!!.lon)?.let { show(it, place!!) } }
        }
    }

    /** Where the light is worked out for. */
    fun here(): Place? = place ?: zones.firstOrNull { it.name == ZoneId.systemDefault().id }

    fun choose(to: Place?) {
        place = to
        days = emptyMap()
        hours = emptyMap()
        prefs?.edit()?.apply {
            if (to == null) clear()
            else {
                putString("name", to.name)
                putString("lat", to.lat.toString())
                putString("lon", to.lon.toString())
                putLong("at", 0L)
            }
        }?.apply()
    }

    /** Places called [name], by the phone's own maps. Call off the main thread. */
    fun find(name: String): List<Place> = runCatching {
        @Suppress("DEPRECATION")
        Geocoder(app, Locale.UK).getFromLocationName(name, 5).orEmpty().map { a ->
            val town = a.locality ?: a.subAdminArea ?: a.featureName ?: name
            Place(listOfNotNull(town, a.adminArea, a.countryName).distinct().joinToString(", "), a.latitude, a.longitude)
        }
    }
        .getOrDefault(emptyList())
        .distinctBy { it.name }

    /** The weather fetched again when what is here is over two hours old. */
    suspend fun refresh(now: Long = System.currentTimeMillis()) {
        val at = place ?: return
        val p = prefs ?: return
        if (now - p.getLong("at", 0L) < 2 * 3_600_000L && days.isNotEmpty()) return
        val dir = folder ?: return
        val text = withContext(Dispatchers.IO) { Norway.get(Net.http, dir, at.lat, at.lon, now) { Report.note(it) } } ?: return
        if (place !== at) return
        if (runCatching { show(text, at) }.isFailure || days.isEmpty()) return
        p.edit().putLong("at", now).apply()
    }

    private fun show(text: String, at: Place) {
        val (d, h) = read(text, at.lat, at.lon, ZoneId.systemDefault())
        days = d
        hours = h
    }

    /**
     * Norway's answer as days and hours by the diary's own clock. From the third day it comes six hours at a time: each
     * of those hours has the weather of the six and its share of their rain.
     */
    fun read(text: String, lat: Double, lon: Double, zone: ZoneId): Pair<Map<LocalDate, DaySky>, Map<LocalDateTime, HourSky>> {
        val steps = Norway.read(text)
        val each = steps.filter { it.hours > 0 }.flatMap { s -> (0 until s.hours).map { s.at + it * Norway.HOUR to s } }
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
        val hours =
            each.associate { (ms, s) ->
                local(ms) to
                    HourSky(
                        sign(Norway.code(s.symbol)),
                        Norway.between(steps, ms) { it.temp }.roundToInt(),
                        s.wet / s.hours,
                    )
            }
        val today = steps.firstOrNull()?.let { local(it.at).toLocalDate() }
        val days =
            each
                .groupBy { local(it.first).toLocalDate() }
                // The last day stops part of the way through: left out unless its evening is there.
                .filter { (d, list) -> d == today || local(list.last().first).hour >= 17 }
                .mapValues { (d, list) ->
                    val own = steps.filter { local(it.at).toLocalDate() == d }.ifEmpty { list.map { it.second } }
                    // A day's sign is its daylight's: drizzle before dawn doesn't make it a wet day.
                    val light = list.filter { Daylight.height(it.first + Norway.HOUR / 2, lat, lon) > -0.833 }.takeIf { it.size >= 4 } ?: list
                    DaySky(
                        sign(daylight(light.map { Norway.code(it.second.symbol) }, light.sumOf { it.second.wet / it.second.hours })),
                        own.maxOf { it.high }.roundToInt(),
                        own.minOf { it.low }.roundToInt(),
                        list.sumOf { it.second.wet / it.second.hours },
                    )
                }
        return days to hours
    }

    /** Wet when a quarter of the hours are and there is rain worth the name; else fog, or the middle of its cloud. */
    internal fun daylight(codes: List<Int>, rain: Double): Int {
        val wet = codes.filter { it >= 50 }.sorted()
        if (wet.isNotEmpty() && wet.size * 4 >= codes.size && rain >= 0.3) return wet[(wet.size - 1) / 2]
        if (codes.count { it == 45 } * 2 > codes.size) return 45
        val cloud = codes.map { it.coerceIn(0, 3) }.sorted()
        return cloud[(cloud.size - 1) / 2]
    }

    /** The weather's number, the one every weather service uses, as one of the signs drawn here. */
    fun sign(code: Int): String =
        when (code) {
            0 -> "sun"
            1, 2 -> "fair"
            3 -> "cloud"
            45, 48 -> "fog"
            65, 67, 82 -> "pour"
            in 51..67, 80, 81 -> "rain"
            // Sleet has no sign of its own here: snow is the one to dress for.
            68, 83, in 71..77, 85, 86 -> "snow"
            in 95..99 -> "thunder"
            else -> "cloud"
        }

    private const val CLOUD = "M7 17.5a3.5 3.5 0 0 1-.3-7A5 5 0 0 1 16.3 9.5a4 4 0 0 1 .7 8z"

    val SIGNS: Map<String, String> =
        mapOf(
            "sun" to
                "M12 16.5a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4",
            "fair" to
                "M8 19a3.2 3.2 0 0 1-.3-6.4A4.6 4.6 0 0 1 16.5 11.7a3.7 3.7 0 0 1 .6 7.3zM6 10.5A3.7 3.7 0 0 1 12.5 7.6M9.3 2.5v1.7M3 8.8h1.7M4.7 4.2l1.2 1.2M13.9 4.2l-1.2 1.2",
            "cloud" to CLOUD,
            "rain" to "M7 14.5a3.5 3.5 0 0 1-.3-7A5 5 0 0 1 16.3 6.5a4 4 0 0 1 .7 8zM8.5 17.5l-1 2.5M12.5 17.5l-1 2.5M16.5 17.5l-1 2.5",
            "pour" to
                "M7 13a3.5 3.5 0 0 1-.3-7A5 5 0 0 1 16.3 5a4 4 0 0 1 .7 8zM7.5 15.5l-2 5.5M11 15.5l-2 5.5M14.5 15.5l-2 5.5M18 15.5l-2 5.5",
            "snow" to
                "M7 14.5a3.5 3.5 0 0 1-.3-7A5 5 0 0 1 16.3 6.5a4 4 0 0 1 .7 8zM8 18h.01M12 18h.01M16 18h.01M10 21h.01M14 21h.01",
            "thunder" to "M7 14.5a3.5 3.5 0 0 1-.3-7A5 5 0 0 1 16.3 6.5a4 4 0 0 1 .7 8zM12.5 13l-2.5 4h3l-2 4",
            "fog" to "M5 8h14M3.5 12h13M7.5 16h13M5 20h10",
        )

    /** Whether temperatures are said in Fahrenheit where the phone is from. */
    private val fahrenheit: Boolean
        get() = Locale.getDefault().country == "US"

    fun warm(c: Int): String = (if (fahrenheit) (c * 9 / 5.0 + 32).roundToInt() else c).toString() + "°"

    /** Rain at [at], worth saying before going out: "Rain likely" or null. */
    fun wet(at: LocalDateTime): String? {
        val h = hours[at.withMinute(0).withSecond(0).withNano(0)] ?: return null
        return when {
            h.sign == "snow" -> "Snow"
            h.sign == "thunder" -> "Thunder"
            h.rain >= 1.5 -> "Heavy rain"
            h.rain >= 0.2 -> "Rain"
            else -> null
        }
    }
}
