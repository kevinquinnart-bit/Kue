package art.kquinn.kuephone

import org.json.JSONObject

/**
 * The Kue card's weather, read from Open-Meteo's answer (v3, 10 December 2026: hour by hour, with rain and wind). Pure Kotlin, so it is tested without a
 * phone. Codes and names from Open-Meteo's own table of WMO weather codes.
 */
object Forecast {
    data class Day(val date: String, val code: Int, val high: Double, val low: Double, val rain: Int, val sunrise: String, val sunset: String)
    /** One hour: its clock time ("14:00"), weather code, temperature, chance of rain (per cent) and whether it is day. */
    data class Hour(val time: String, val code: Int, val temp: Double, val rain: Int, val day: Boolean, val wind: Double = -1.0, val windFrom: Float = 0f)
    data class Weather(
        val place: String, val temp: Double, val code: Int, val day: Boolean, val rainSoon: Int, val days: List<Day>, val at: Long,
        val hours: List<Hour> = emptyList(),
    )

    /** What a WMO weather code means, in words and as a picture (Open-Meteo's table). */
    fun describe(code: Int, day: Boolean = true): Pair<String, String> = when (code) {
        0 -> (if (day) "Clear" else "Clear") to (if (day) "☀️" else "🌙")
        1 -> "Mainly clear" to (if (day) "🌤️" else "🌙")
        2 -> "Partly cloudy" to (if (day) "⛅" else "☁️")
        3 -> "Overcast" to "☁️"
        45, 48 -> "Fog" to "🌫️"
        51, 53, 55 -> "Drizzle" to "🌦️"
        56, 57 -> "Freezing drizzle" to "🌧️"
        61 -> "Light rain" to "🌧️"
        63 -> "Rain" to "🌧️"
        65 -> "Heavy rain" to "🌧️"
        66, 67 -> "Freezing rain" to "🌧️"
        71, 73, 75, 77 -> "Snow" to "🌨️"
        80, 81 -> "Showers" to "🌦️"
        82 -> "Heavy showers" to "⛈️"
        85, 86 -> "Snow showers" to "🌨️"
        95, 96, 97, 99 -> "Thunder" to "⛈️"
        else -> "Weather" to "🌡️"
    }

    /** The forecast's answer read into [Weather] (pure, so it is tested). [nowHour] is "yyyy-MM-ddTHH:00" there. */
    fun read(json: String, place: String, nowHour: String, at: Long): Weather? = runCatching {
        val o = JSONObject(json)
        val cur = o.getJSONObject("current")
        val hourly = o.optJSONObject("hourly")
        var rainSoon = 0
        val hours = ArrayList<Hour>()
        if (hourly != null) {
            val times = hourly.getJSONArray("time")
            val probs = hourly.optJSONArray("precipitation_probability")
            val temps = hourly.optJSONArray("temperature_2m")
            val codes = hourly.optJSONArray("weather_code")
            val days = hourly.optJSONArray("is_day")
            val winds = hourly.optJSONArray("wind_speed_10m")
            val dirs = hourly.optJSONArray("wind_direction_10m")
            val start = (0 until times.length()).firstOrNull { times.getString(it) >= nowHour } ?: 0
            for (i in start until minOf(start + 3, times.length())) rainSoon = maxOf(rainSoon, probs?.optInt(i, 0) ?: 0)
            // The next 24 hours, from this hour on (an hour with no temperature is left out).
            if (temps != null) for (i in start until minOf(start + 24, times.length())) {
                val t = temps.optDouble(i, Double.NaN)
                if (t.isNaN()) continue
                val wind = winds?.optDouble(i, Double.NaN)?.takeIf { !it.isNaN() } ?: -1.0
                hours += Hour(
                    times.getString(i).substringAfter('T'), codes?.optInt(i, -1) ?: -1, t, probs?.optInt(i, 0) ?: 0, (days?.optInt(i, 1) ?: 1) == 1,
                    wind, (dirs?.optDouble(i, 0.0) ?: 0.0).toFloat(),
                )
            }
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val days = (0 until dt.length()).mapNotNull { i ->
            Day(
                dt.getString(i), d.getJSONArray("weather_code").optInt(i, -1),
                d.getJSONArray("temperature_2m_max").optDouble(i, Double.NaN), d.getJSONArray("temperature_2m_min").optDouble(i, Double.NaN),
                d.optJSONArray("precipitation_probability_max")?.optInt(i, 0) ?: 0,
                d.getJSONArray("sunrise").optString(i, "").substringAfter('T'), d.getJSONArray("sunset").optString(i, "").substringAfter('T'),
            ).takeIf { !it.high.isNaN() && !it.low.isNaN() }
        }
        val now = cur.getDouble("temperature_2m")
        if (now.isNaN()) return null
        Weather(place, now, cur.optInt("weather_code", -1), cur.optInt("is_day", 1) == 1, rainSoon, days, at, hours)
    }.getOrNull()

}
