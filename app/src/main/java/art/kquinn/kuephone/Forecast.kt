package art.kquinn.kuephone

import org.json.JSONObject

/**
 * The Kue card's weather, read from Open-Meteo's answer (v1, 10 December 2026). Pure Kotlin, so it is tested without a
 * phone. Codes and names from Open-Meteo's own table of WMO weather codes.
 */
object Forecast {
    data class Day(val date: String, val code: Int, val high: Double, val low: Double, val rain: Int, val sunrise: String, val sunset: String)
    data class Weather(val place: String, val temp: Double, val code: Int, val day: Boolean, val rainSoon: Int, val days: List<Day>, val at: Long)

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
        if (hourly != null) {
            val times = hourly.getJSONArray("time")
            val probs = hourly.getJSONArray("precipitation_probability")
            var start = (0 until times.length()).firstOrNull { times.getString(it) >= nowHour } ?: 0
            if (start < 0) start = 0
            for (i in start until minOf(start + 3, times.length())) rainSoon = maxOf(rainSoon, probs.optInt(i, 0))
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val days = (0 until dt.length()).map { i ->
            Day(
                dt.getString(i), d.getJSONArray("weather_code").optInt(i, -1),
                d.getJSONArray("temperature_2m_max").optDouble(i, Double.NaN), d.getJSONArray("temperature_2m_min").optDouble(i, Double.NaN),
                d.optJSONArray("precipitation_probability_max")?.optInt(i, 0) ?: 0,
                d.getJSONArray("sunrise").optString(i, "").substringAfter('T'), d.getJSONArray("sunset").optString(i, "").substringAfter('T'),
            )
        }
        Weather(place, cur.getDouble("temperature_2m"), cur.optInt("weather_code", -1), cur.optInt("is_day", 1) == 1, rainSoon, days, at)
    }.getOrNull()

}
