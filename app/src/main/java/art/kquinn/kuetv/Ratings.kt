// v2026.12.24
package art.kquinn.kuetv

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * A film's or series' scores from the sites that rate them: Rotten Tomatoes' Tomatometer, TMDB's and JustWatch's scores
 * and IMDb's, from JustWatch (asked already for where to watch; free, no account). Netflix and the other streaming
 * services publish no scores of their own, so there are none to show for them.
 */
object Ratings {
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** One site's score, as shown: "Rotten Tomatoes" to "85%". */
    class Score(val site: String, val score: String)

    private val kept = ConcurrentHashMap<String, List<Score>>()

    /**
     * The scores of the film or series called [title] from [year] (0 when not known), with IMDb number [imdb] when
     * known, which picks the right one of several of that name. Empty when JustWatch doesn't know it. Blocks.
     */
    fun of(title: String, year: Int, series: Boolean, imdb: String?): List<Score> {
        val name = FilmFacts.cleanTitle(title)
        if (name.length < 2) return emptyList()
        val keep = (if (series) "s:" else "f:") + name.lowercase() + "|" + year + "|" + imdb.orEmpty()
        kept[keep]?.let {
            return it
        }
        val country = Weather.country?.uppercase()?.takeIf { it.length == 2 } ?: "GB"
        val body =
            JSONObject()
                .put("operationName", "GetTitleScores")
                .put(
                    "variables",
                    JSONObject()
                        .put("first", 6)
                        .put(
                            "searchTitlesFilter",
                            JSONObject()
                                .put("searchQuery", name)
                                .put("objectTypes", JSONArray().put(if (series) "SHOW" else "MOVIE")),
                        )
                        .put("country", country)
                        .put("language", "en"),
                )
                .put("query", QUERY)
                .toString()
        val ask: (String) -> String = { q ->
            val r =
                Request.Builder()
                    .url("https://apis.justwatch.com/graphql")
                    .post(JSONObject(body).put("query", q).toString().toRequestBody("application/json".toMediaType()))
                    .header("User-Agent", Provider.USER_AGENT)
                    .build()
            http.newCall(r).execute().use { a ->
                if (!a.isSuccessful) throw IllegalStateException("JustWatch answered " + a.code) else a.body.string()
            }
        }
        var text = ask(QUERY)
        // Should JustWatch not know one of the newer score names, asked again with only IMDb's and TMDB's.
        if (JSONObject(text).optJSONObject("data")?.optJSONObject("popularTitles") == null)
            text = ask(QUERY.replace(" tomatoMeter certifiedFresh jwRating", ""))
        return pick(text, name, year, imdb).also { if (it.isNotEmpty()) kept[keep] = it }
    }

    /**
     * JustWatch's answer read: the title that fits (its IMDb number, else the same name from the year or the year
     * either side, else the same name), and its scores in a fixed order. Plain Kotlin, so it can be checked.
     */
    internal fun pick(text: String, name: String, year: Int, imdb: String?): List<Score> {
        val root = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull() ?: return emptyList()
        val obj: (JsonObject?, String) -> JsonObject? = { o, k ->
            o?.get(k)?.takeIf { it.isJsonObject }?.asJsonObject
        }
        val str: (JsonObject?, String) -> String = { o, k ->
            o?.get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        }
        val num: (JsonObject?, String) -> Double? = { o, k ->
            o?.get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble?.takeIf { it > 0 }
        }
        val edges =
            obj(obj(root, "data"), "popularTitles")?.get("edges")?.takeIf { it.isJsonArray }?.asJsonArray
                ?: return emptyList()
        val nodes = edges.mapNotNull { e -> obj(obj(e.takeIf { it.isJsonObject }?.asJsonObject, "node"), "content") }
        val key = StreamingSearch.titleKey(name)
        val sameName = nodes.filter { StreamingSearch.titleKey(str(it, "title")) == key }
        val chosen =
            imdb
                ?.takeIf { it.startsWith("tt") }
                ?.let { n -> nodes.firstOrNull { str(obj(it, "externalIds"), "imdbId") == n } }
                ?: (if (year > 0)
                    sameName.firstOrNull {
                        abs((num(it, "originalReleaseYear") ?: 0.0).toInt() - year) <= 1
                    }
                else null)
                ?: sameName.firstOrNull()
                ?: return emptyList()
        val s = obj(chosen, "scoring") ?: return emptyList()
        val fresh =
            s.get("certifiedFresh")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean == true
        return listOfNotNull(
            num(s, "tomatoMeter")?.let {
                Score("Rotten Tomatoes", Math.round(it).toString() + "%" + if (fresh) " Certified Fresh" else "")
            },
            num(s, "imdbScore")?.let { Score("IMDb", tenth(it) + "/10") },
            num(s, "tmdbScore")?.let { Score("TMDB", tenth(it) + "/10") },
            num(s, "jwRating")?.let {
                Score("JustWatch", Math.round(if (it <= 1.0) it * 100 else it).toString() + "%")
            },
        )
    }

    private fun tenth(n: Double): String = String.format(Locale.UK, "%.1f", n).removeSuffix(".0")

    // Field names as JustWatch's own website asks for them (as in simple-justwatch-python-api).
    private const val QUERY =
        "query GetTitleScores(\$searchTitlesFilter: TitleFilter!, \$country: Country!, \$language: Language!, \$first: Int!) " +
            "{ popularTitles(country: \$country, filter: \$searchTitlesFilter, first: \$first, sortBy: POPULAR, sortRandomSeed: 0) " +
            "{ edges { node { objectType content(country: \$country, language: \$language) { title originalReleaseYear " +
            "externalIds { imdbId } scoring { imdbScore tmdbScore tomatoMeter certifiedFresh jwRating } } } } } }"
}
