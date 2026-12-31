// v2026.12.31
package art.kquinn.kuephone

import android.content.Context
import android.location.Geocoder
import java.time.ZoneId
import java.util.Locale
import kotlin.math.cos

/** What the clocks say at a weather place, for its hours and its days: the nearest city of its country's time zones. */
object Zones {
    class City(val zone: String, val lat: Double, val lon: Double)

    /** The nearest of [cities] to [lat], [lon], only among [within] when that names any of them. */
    fun near(lat: Double, lon: Double, cities: List<City>, within: Collection<String> = emptyList()): String? {
        val some = cities.filter { it.zone in within }.ifEmpty { cities }
        return some
            .minByOrNull { c ->
                // Degrees along are shorter away from the Equator, and the far side of the date line is near.
                val across = Math.abs(c.lon - lon).let { if (it > 180) 360 - it else it } * cos(Math.toRadians(lat))
                val up = c.lat - lat
                across * across + up * up
            }
            ?.zone
    }

    fun read(text: String): List<City> =
        text.lines().mapNotNull { l ->
            val p = l.split(' ')
            if (p.size == 3) City(p[0], p[1].toDouble(), p[2].toDouble()) else null
        }

    /** The place's clocks, kept once found. Call off the main thread. */
    fun of(context: Context, lat: Double, lon: Double): ZoneId {
        val prefs = context.getSharedPreferences("zones", Context.MODE_PRIVATE)
        val key = "%.1f,%.1f".format(Locale.UK, lat, lon)
        prefs.getString(key, null)?.let { k -> runCatching { ZoneId.of(k) }.getOrNull()?.let { return it } }
        val country =
            runCatching {
                @Suppress("DEPRECATION")
                Geocoder(context, Locale.UK).getFromLocation(lat, lon, 1)?.firstOrNull()?.countryCode
            }
                .getOrNull()
        val within =
            country?.let { runCatching { android.icu.util.TimeZone.getAvailableIDs(it).toList() }.getOrNull() }.orEmpty()
        val found =
            runCatching {
                val cities = read(context.assets.open("zones.txt").bufferedReader().use { it.readText() })
                ZoneId.of(near(lat, lon, cities, within))
            }
                .getOrDefault(ZoneId.systemDefault())
        // Found without the country, it may be the one next door: looked for again next time.
        if (country != null) prefs.edit().putString(key, found.id).apply()
        return found
    }
}
