// v2026.12.24
package art.kquinn.kuephone

import org.json.JSONArray
import org.json.JSONObject

/**
 * The dashboard's weather, read from Open-Meteo's answer. Pure Kotlin, so it is tested without a phone. Codes and names
 * from Open-Meteo's own table of WMO weather codes.
 *
 * Combined: each hour's and day's temperature is the middle of the models' answers; the weather is what most of them
 * say; the chance of rain is the share of models that have rain then. One answer from one model (or Open-Meteo's own
 * chance of rain, when it gives one) is read the same way.
 */
object Forecast {
    /**
     * The models combined (each answer's values come back named with the model at the end, such as
     * temperature_2m_ukmo_seamless).
     */
    val MODELS = listOf("ukmo_seamless", "ecmwf_ifs025", "icon_seamless", "gfs_seamless", "meteofrance_seamless")

    /** An hour has rain in a model when it has at least this much (mm); a day when it has at least [DAY_WET] in all. */
    private const val HOUR_WET = 0.1
    private const val DAY_WET = 0.3

    /**
     * Clouded over but bright: the sky covered, mostly by high, thin cloud. Open-Meteo has one code for a covered sky
     * (3) and gives its low cloud apart: under [LOW_DULL] per cent of that and the day is bright, over it the thick low
     * cloud makes it dull. KuePhone's own number.
     */
    const val CLOUDY = 4
    private const val LOW_DULL = 70.0

    /** [code] told apart by how much of the cloud is low ([low], per cent; NaN when not given). */
    internal fun shade(code: Int, low: Double): Int = if (code == 3 && low < LOW_DULL) CLOUDY else code

    data class Day(
        val date: String,
        val code: Int,
        val high: Double,
        val low: Double,
        val rain: Int,
        val sunrise: String,
        val sunset: String,
    )

    /**
     * One hour: its clock time ("14:00"), weather code, temperature, chance of rain (per cent), whether it is day, wind
     * and its day ("2026-12-21").
     */
    data class Hour(
        val time: String,
        val code: Int,
        val temp: Double,
        val rain: Int,
        val day: Boolean,
        val wind: Double = -1.0,
        val windFrom: Float = 0f,
        val date: String = "",
    )

    data class Weather(
        val place: String,
        val temp: Double,
        val code: Int,
        val day: Boolean,
        val rainSoon: Int,
        val days: List<Day>,
        val at: Long,
        /** Every hour from this one to the end of the forecast. */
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
     * What a WMO weather code means, in words and as the name of the drawn picture (Open-Meteo's table). The pictures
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
            71,
            73,
            75,
            77 -> "Snow" to "snow"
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

    /** Every answer for [name] in [o]: the plain one (one model) and each model's own. */
    private fun series(o: JSONObject?, name: String): List<JSONArray> {
        if (o == null) return emptyList()
        val out = ArrayList<JSONArray>()
        o.optJSONArray(name)?.let { out += it }
        for (m in MODELS) o.optJSONArray(name + "_" + m)?.let { out += it }
        return out
    }

    /** The numbers the answers give at [i] (an empty or missing one is left out). */
    private fun at(list: List<JSONArray>, i: Int): List<Double> = list.mapNotNull { a ->
        if (i >= a.length() || a.isNull(i)) null else a.optDouble(i, Double.NaN).takeIf { !it.isNaN() }
    }

    /** The numbers given for [name] in an object of single values (the "current" part). */
    private fun now(o: JSONObject, name: String): List<Double> =
        (listOf(name) + MODELS.map { name + "_" + it }).mapNotNull { k ->
            if (!o.has(k) || o.isNull(k)) null else o.optDouble(k, Double.NaN).takeIf { !it.isNaN() }
        }

    /** The middle value (the mean of the two middle ones when there is an even number); NaN for none. */
    internal fun middle(v: List<Double>): Double {
        if (v.isEmpty()) return Double.NaN
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /**
     * The weather most of the models say: wet (drizzle and worse) when at least half of them say so, then the middle of
     * the wet ones; else fog when most of the dry ones say fog, else the middle of their cloud (clear to overcast). -1
     * for none.
     */
    internal fun agree(codes: List<Int>): Int {
        if (codes.isEmpty()) return -1
        val wet = codes.filter { it >= 50 }.sorted()
        if (wet.size * 2 >= codes.size) return wet[(wet.size - 1) / 2]
        val dry = codes.filter { it < 50 }
        if (dry.count { it == 45 || it == 48 } * 2 > dry.size) return 45
        val cloud = dry.map { if (it > 3) 3 else it }.sorted()
        return cloud[(cloud.size - 1) / 2]
    }

    /** [name]'s answer for each model in [o], by the model's name ("" for a one-model answer). */
    private fun byModel(o: JSONObject, name: String): Map<String, JSONArray> {
        val out = LinkedHashMap<String, JSONArray>()
        o.optJSONArray(name)?.let { out[""] = it }
        for (m in MODELS) o.optJSONArray(name + "_" + m)?.let { out[m] = it }
        return out
    }

    private fun num(a: JSONArray?, i: Int): Double? =
        if (a == null || i >= a.length() || a.isNull(i)) null else a.optDouble(i, Double.NaN).takeIf { !it.isNaN() }

    /**
     * One model's weather for a day from its daylight hours ([codes], with [rain] the mm it has in them, null when it
     * gives none): wet when a quarter or more of those hours are wet (and, when known, there is at least [DAY_WET] mm),
     * then the middle of the wet ones; else fog when most hours are fog; else the middle cloud. So drizzle before dawn
     * or cloud overnight doesn't make a sunny day "Drizzle" or "Overcast".
     */
    internal fun daylight(codes: List<Int>, rain: Double?): Int {
        if (codes.isEmpty()) return -1
        val wet = codes.filter { it >= 50 }.sorted()
        if (wet.size * 4 >= codes.size && (rain == null || rain >= DAY_WET)) return wet[(wet.size - 1) / 2]
        if (codes.count { it == 45 || it == 48 } * 2 > codes.size) return 45
        val cloud = codes.map { if (it > 3) 3 else it }.sorted()
        return cloud[(cloud.size - 1) / 2]
    }

    /** Per cent of [amounts] at or over [wet]; null when there are none. */
    private fun share(amounts: List<Double>, wet: Double): Int? =
        if (amounts.isEmpty()) null else Math.round(100.0 * amounts.count { it >= wet } / amounts.size).toInt()

    /** The forecast's answer read into [Weather] (pure, so it is tested). [nowHour] is "yyyy-MM-ddTHH:00" there. */
    fun read(json: String, place: String, nowHour: String, at: Long): Weather? = runCatching {
        val o = JSONObject(json)
        val cur = o.getJSONObject("current")
        val hourly = o.optJSONObject("hourly")
        var rainSoon = 0
        val hours = ArrayList<Hour>()
        if (hourly != null) {
            val times = hourly.getJSONArray("time")
            val probs = series(hourly, "precipitation_probability")
            val amounts = series(hourly, "precipitation")
            val temps = series(hourly, "temperature_2m")
            val codes = series(hourly, "weather_code")
            val days = series(hourly, "is_day")
            val winds = series(hourly, "wind_speed_10m")
            val dirs = series(hourly, "wind_direction_10m")
            val lows = series(hourly, "cloud_cover_low")
            // Open-Meteo's own chance when it gives one; else the share of models with rain that hour.
            fun chance(i: Int): Int =
                at(probs, i).takeIf { it.isNotEmpty() }?.let { Math.round(middle(it)).toInt() }
                    ?: share(at(amounts, i), HOUR_WET)
                    ?: 0
            val start = (0 until times.length()).firstOrNull { times.getString(it) >= nowHour } ?: 0
            for (i in start until minOf(start + 3, times.length())) rainSoon = maxOf(rainSoon, chance(i))
            // Every hour from this one on (an hour with no temperature is left out).
            for (i in start until times.length()) {
                val t = middle(at(temps, i))
                if (t.isNaN()) continue
                val wind = middle(at(winds, i)).takeIf { !it.isNaN() } ?: -1.0
                val stamp = times.getString(i)
                hours +=
                    Hour(
                        stamp.substringAfter('T'),
                        shade(agree(at(codes, i).map { it.toInt() }), middle(at(lows, i))),
                        t,
                        chance(i),
                        (at(days, i).firstOrNull() ?: 1.0) >= 0.5,
                        wind,
                        (middle(at(dirs, i)).takeIf { !it.isNaN() } ?: 0.0).toFloat(),
                        stamp.substringBefore('T'),
                    )
            }
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val dCodes = series(d, "weather_code")
        val highs = series(d, "temperature_2m_max")
        val lows = series(d, "temperature_2m_min")
        val dProbs = series(d, "precipitation_probability_max")
        val sums = series(d, "precipitation_sum")
        val rises = series(d, "sunrise")
        val sets = series(d, "sunset")
        fun text(list: List<JSONArray>, i: Int) =
            list.firstNotNullOfOrNull { a ->
                a.optString(i, "").takeIf { i < a.length() && !a.isNull(i) && it.isNotEmpty() }
            } ?: ""
        // Each day's daylight hours (by is_day, or 08:00 to 17:00 when it isn't given), for its weather and rain.
        val hTimes = hourly?.optJSONArray("time")
        val hDay = hourly?.let { byModel(it, "is_day") }.orEmpty()
        val hCodes = hourly?.let { byModel(it, "weather_code") }.orEmpty()
        val hRain = hourly?.let { byModel(it, "precipitation") }.orEmpty()
        val hLow = series(hourly, "cloud_cover_low")
        val hProb = hourly?.let { byModel(it, "precipitation_probability") }.orEmpty()
        fun daylightOf(date: String): List<Int> {
            if (hTimes == null) return emptyList()
            return (0 until hTimes.length()).filter { i ->
                val t = hTimes.optString(i)
                t.startsWith(date) &&
                    (hDay.values.firstNotNullOfOrNull { num(it, i) }?.let { it >= 0.5 }
                        ?: (t.substringAfter('T') in "08:00".."17:00"))
            }
        }
        val days =
            (0 until dt.length()).mapNotNull { i ->
                val light = daylightOf(dt.getString(i))
                // Each model's own day, from its daylight hours; then what most of them say.
                val modelDays = hCodes.mapNotNull { (m, a) ->
                    val codes = light.mapNotNull { num(a, it)?.toInt() }
                    if (codes.size < 4) null
                    else
                        daylight(
                            codes,
                            hRain[m]?.let { r -> light.mapNotNull { num(r, it) }.takeIf { it.isNotEmpty() }?.sum() },
                        )
                }
                // How much low cloud there is in daylight, the middle of the models' each hour, then over the hours.
                val low =
                    light
                        .map { middle(at(hLow, it)) }
                        .filter { !it.isNaN() }
                        .let { if (it.isEmpty()) Double.NaN else it.average() }
                val code =
                    shade(
                        if (modelDays.isNotEmpty()) agree(modelDays) else agree(at(dCodes, i).map { it.toInt() }),
                        low,
                    )
                // Chance of rain in daylight: the share of models with rain then, or Open-Meteo's own highest chance
                // then.
                val wetModels =
                    hRain.values.mapNotNull { r -> light.mapNotNull { num(r, it) }.takeIf { it.size >= 4 }?.sum() }
                val prob = hProb.values.flatMap { p -> light.mapNotNull { num(p, it) } }.maxOrNull()
                val rain =
                    when {
                        wetModels.isNotEmpty() && prob == null -> share(wetModels, DAY_WET) ?: 0
                        prob != null -> Math.round(prob).toInt()
                        else ->
                            at(dProbs, i).takeIf { it.isNotEmpty() }?.let { Math.round(middle(it)).toInt() }
                                ?: share(at(sums, i), DAY_WET)
                                ?: 0
                    }
                Day(
                        dt.getString(i),
                        code,
                        middle(at(highs, i)),
                        middle(at(lows, i)),
                        rain,
                        text(rises, i).substringAfter('T'),
                        text(sets, i).substringAfter('T'),
                    )
                    .takeIf { !it.high.isNaN() && !it.low.isNaN() }
            }
        val temp = middle(now(cur, "temperature_2m"))
        if (temp.isNaN()) return null
        val hour =
            hourly?.optJSONArray("time")?.let { t -> (0 until t.length()).firstOrNull { t.optString(it) >= nowHour } }
        Weather(
            place,
            temp,
            shade(
                agree(now(cur, "weather_code").map { it.toInt() }),
                if (hour == null) Double.NaN else middle(at(hLow, hour)),
            ),
            (now(cur, "is_day").firstOrNull() ?: 1.0) >= 0.5,
            rainSoon,
            days,
            at,
            hours,
        )
    }
        .getOrNull()
}
