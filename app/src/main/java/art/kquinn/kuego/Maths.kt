// v2026.12.24
package art.kquinn.kuego

// Plain sums and plain words, checked by MathsTest.

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Maths {
    /** Metres between two points, along the earth's surface. */
    fun metres(a: Pt, b: Pt): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h =
            sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(h))
    }

    /** "250 m", "1.4 km", "17 km". */
    fun distance(m: Double): String =
        when {
            m < 950 -> ((m / 10).roundToInt() * 10).toString() + " m"
            m < 10_000 -> "%.1f km".format(Locale.UK, m / 1000)
            else -> (m / 1000).roundToInt().toString() + " km"
        }

    /** "4 min", "1 hr 10 min", "2 hr". */
    fun minutes(min: Int): String =
        when {
            min < 60 -> "$min min"
            min % 60 == 0 -> (min / 60).toString() + " hr"
            else -> (min / 60).toString() + " hr " + (min % 60) + " min"
        }

    /** Seconds to the nearest minute, at least 1, as [minutes] says them. */
    fun seconds(s: Double): String = minutes(maxOf(1, (s / 60.0).roundToInt()))

    /** A live arrival: "Due" under a minute, else "4 min". */
    fun due(seconds: Int): String = if (seconds < 60) "Due" else (seconds / 60).toString() + " min"

    /** Pence as money: 185 is "£1.85". */
    fun pounds(pence: Int): String = "£" + (pence / 100) + "." + (pence % 100).toString().padStart(2, '0')

    /** A price typed by a person ("12", "£12.50", "12.5") as pence, or null. */
    fun pence(typed: String): Int? {
        val t = typed.trim().removePrefix("£").replace(",", "").trim()
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        if (v <= 0 || v > 10_000) return null
        return (v * 100).roundToInt()
    }

    private val clock = DateTimeFormatter.ofPattern("HH:mm")

    /** A TfL time ("2026-12-13T23:33:00", London time) as "23:33". Empty when it can't be read. */
    fun clock(tfl: String?): String = runCatching {
        LocalDateTime.parse(tfl.orEmpty().take(19)).format(clock)
    }
        .getOrDefault("")

    /** A TfL time as a LocalDateTime, or null. */
    fun time(tfl: String?): LocalDateTime? = runCatching { LocalDateTime.parse(tfl.orEmpty().take(19)) }.getOrNull()

    /**
     * When a journey asked for "at" [hour]:[minute] happens, seen from [now]: today, or tomorrow when that time has
     * already gone today. TfL wants it as date "yyyyMMdd" and time "HHmm".
     */
    fun nextAt(now: LocalDateTime, hour: Int, minute: Int): Pair<String, String> {
        var at = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (at.isBefore(now.minusMinutes(1))) at = at.plusDays(1)
        return at.format(DateTimeFormatter.ofPattern("yyyyMMdd")) to at.format(DateTimeFormatter.ofPattern("HHmm"))
    }

    /** "Leave at 10:30" / "Arrive by 10:30", with "tomorrow" when it is. */
    fun whenWords(arrive: Boolean, now: LocalDateTime, hour: Int, minute: Int): String {
        val (date, _) = nextAt(now, hour, minute)
        val tomorrow = date != now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        return (if (arrive) "Arrive by " else "Leave at ") +
            "%02d:%02d".format(hour, minute) +
            if (tomorrow) " tomorrow" else ""
    }
}
