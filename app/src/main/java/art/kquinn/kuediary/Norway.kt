// v2026.12.31
package art.kquinn.kuediary

import java.io.File
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * The forecast of the Norwegian Meteorological Institute (MET Norway), for anywhere in the world: hour by hour for two
 * and a half days, then six hours at a time to the ninth day. Free for apps that are sold too, by their terms
 * (api.met.no/doc/TermsOfService), which this keeps to: it says which app is asking, it never asks again before their
 * answer is due to change, it asks only whether there is a newer one, it stops asking when told to, and it sends a
 * place to about a kilometre and nothing else.
 */
object Norway {
    /** One step of the forecast, [hours] long from [at] (0 for the last, which has nothing after it). */
    class Step(
        val at: Long,
        val hours: Int,
        val temp: Double,
        val feels: Double,
        val symbol: String,
        /** Rain or snow over the whole step, in mm. */
        val wet: Double,
        val high: Double,
        val low: Double,
        /** In metres a second, and where it comes from. */
        val wind: Double,
        val windFrom: Double,
        /** Per cent of the sky covered by low, thick cloud. */
        val lowCloud: Double,
    ) {
        val end: Long
            get() = at + hours * HOUR
    }

    const val HOUR = 3_600_000L

    /** Which app is asking, and where to write to about it: they stop answering an app whose maker they can't reach. */
    internal val WHO = "KueDiary/" + BuildConfig.VERSION_NAME + " github.com/kevinquinnart-bit/Kue bendlebury@gmail.com"

    /** What their licence asks to be said. */
    const val CREDIT = "Based on data from MET Norway (api.met.no), CC BY 4.0"

    fun url(lat: Double, lon: Double): String =
        "https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=%.2f&lon=%.2f".format(Locale.UK, lat, lon)

    private fun fileOf(dir: File, lat: Double, lon: Double) =
        File(dir, "%.2f_%.2f.json".format(Locale.UK, lat, lon))

    /** The answer kept in [dir] for a place, however old, to show until there is a newer one. */
    fun kept(dir: File, lat: Double, lon: Double): String? =
        runCatching { JSONObject(fileOf(dir, lat, lon).readText()).optString("body").ifEmpty { null } }.getOrNull()

    /**
     * Their answer for a place, from [dir] while it still stands, else fetched. [say] hears what went wrong. Call off
     * the main thread.
     */
    fun get(
        http: OkHttpClient,
        dir: File,
        lat: Double,
        lon: Double,
        now: Long = System.currentTimeMillis(),
        base: String = url(lat, lon),
        say: (String) -> Unit,
    ): String? {
        dir.mkdirs()
        val file = fileOf(dir, lat, lon)
        val kept = runCatching { JSONObject(file.readText()) }.getOrNull()
        val body = kept?.optString("body")?.ifEmpty { null }
        val quiet = File(dir, "quiet")
        val until = runCatching { quiet.readText().toLong() }.getOrDefault(0L)
        // Never longer than they are ever asked to be left alone, in case the phone's clock was wrong.
        if (now < until && until - now <= 6 * HOUR) return body
        val expires = kept?.optLong("expires") ?: 0L
        if (body != null && now < expires && expires - now < 6 * HOUR) return body
        val ask =
            Request.Builder()
                .url(base)
                .header("User-Agent", WHO)
        kept?.optString("modified")?.ifEmpty { null }?.let { if (body != null) ask.header("If-Modified-Since", it) }
        return runCatching {
            http.newCall(ask.build()).execute().use { r ->
                val next = maxOf(time(r.header("Expires")) ?: 0L, now + 10 * 60_000L)
                when (r.code) {
                    304 -> {
                        file.writeText(kept!!.put("expires", next).toString())
                        body
                    }
                    200,
                    203 -> {
                        if (r.code == 203) say("weather: Norway says this way of asking is going soon")
                        val new = join(body, r.body.string(), now)
                        // Answers for places not asked about for some days go.
                        dir.listFiles()?.forEach { if (now - it.lastModified() > 3 * 24 * HOUR) it.delete() }
                        file.writeText(
                            JSONObject()
                                .put("expires", next)
                                .put("modified", r.header("Last-Modified").orEmpty())
                                .put("body", new)
                                .toString()
                        )
                        new
                    }
                    else -> {
                        // Asked too often (429), or not welcome (403): left alone for a good while.
                        if (r.code == 429 || r.code == 403)
                            quiet.writeText((now + (if (r.code == 429) 1 else 6) * HOUR).toString())
                        say("weather: Norway answered " + r.code)
                        body
                    }
                }
            }
        }
            .getOrElse {
                say("weather: " + it.message)
                body
            }
    }

    private fun time(header: String?): Long? =
        header?.let {
            runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
                .getOrNull()
        }

    private fun series(text: String): JSONArray =
        JSONObject(text).getJSONObject("properties").getJSONArray("timeseries")

    /**
     * [new] with the hours of the last day that only [old] has before it: a forecast begins at the hour it is made, and
     * without them the evening's would have forgotten how warm the day was.
     */
    internal fun join(old: String?, new: String, now: Long): String {
        val o = JSONObject(new)
        val list = o.getJSONObject("properties").getJSONArray("timeseries")
        if (old == null || list.length() == 0) return new
        val from = Instant.parse(list.getJSONObject(0).getString("time")).toEpochMilli()
        val out = JSONArray()
        runCatching {
            val was = series(old)
            for (i in 0 until was.length()) {
                val s = was.getJSONObject(i)
                val at = Instant.parse(s.getString("time")).toEpochMilli()
                if (at < from && at > now - 26 * HOUR && s.getJSONObject("data").has("next_1_hours")) out.put(s)
            }
        }
        for (i in 0 until list.length()) out.put(list.get(i))
        o.getJSONObject("properties").put("timeseries", out)
        return o.toString()
    }

    /** Their answer as steps, in order; empty when it isn't one of theirs. */
    fun read(text: String): List<Step> = runCatching {
        val list = series(text)
        (0 until list.length()).mapNotNull { i ->
            val s = list.getJSONObject(i)
            val data = s.getJSONObject("data")
            val d = data.getJSONObject("instant").getJSONObject("details")
            val temp = d.optDouble("air_temperature")
            if (temp.isNaN()) return@mapNotNull null
            val one = data.optJSONObject("next_1_hours")
            val six = data.optJSONObject("next_6_hours")
            val part = one ?: six
            val told = part?.optJSONObject("details")
            // An hour's own high and low are its temperature: the next six hours' would reach into another day.
            val reach = if (one == null) told else null
            Step(
                Instant.parse(s.getString("time")).toEpochMilli(),
                if (one != null) 1 else if (six != null) 6 else 0,
                temp,
                d.optDouble("apparent_air_temperature"),
                part?.optJSONObject("summary")?.optString("symbol_code").orEmpty(),
                told?.optDouble("precipitation_amount", 0.0) ?: 0.0,
                maxOf(temp, reach?.optDouble("air_temperature_max", temp) ?: temp),
                minOf(temp, reach?.optDouble("air_temperature_min", temp) ?: temp),
                d.optDouble("wind_speed"),
                d.optDouble("wind_from_direction"),
                d.optDouble("cloud_area_fraction_low"),
            )
        }
    }
        .getOrDefault(emptyList())

    /** [ask] at [at], between the steps on each side of it; the nearest one's before the first and after the last. */
    fun between(steps: List<Step>, at: Long, ask: (Step) -> Double): Double {
        val after = steps.firstOrNull { it.at >= at } ?: return steps.lastOrNull()?.let(ask) ?: Double.NaN
        val before = steps.lastOrNull { it.at < at } ?: return ask(after)
        val share = (at - before.at).toDouble() / (after.at - before.at)
        return ask(before) + (ask(after) - ask(before)) * share
    }

    /**
     * Their name for the weather ("lightrainshowers_day") as the number most weather services use for it, which the
     * words and pictures here go by.
     */
    fun code(symbol: String): Int {
        val s = symbol.substringBefore('_')
        val light = s.startsWith("light")
        val heavy = s.startsWith("heavy")
        val showers = "showers" in s
        return when {
            s.isEmpty() -> -1
            "thunder" in s -> 95
            s == "clearsky" -> 0
            s == "fair" -> 1
            s == "partlycloudy" -> 2
            s == "cloudy" -> 3
            s == "fog" -> 45
            "sleet" in s -> if (showers) 83 else 68
            "snow" in s -> if (showers) (if (heavy) 86 else 85) else if (light) 71 else if (heavy) 75 else 73
            "rain" in s ->
                if (showers) (if (light) 80 else if (heavy) 82 else 81)
                else if (light) 61 else if (heavy) 65 else 63
            else -> 3
        }
    }
}
