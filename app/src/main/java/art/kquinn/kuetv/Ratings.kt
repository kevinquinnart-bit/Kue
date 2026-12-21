package art.kquinn.kuetv

// v1 (21 December 2026, Kevin: "I'd like a couple of other ratings shown rotten tomatoes, netflix etc").

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * A film's or series' scores from the sites that rate them: Rotten Tomatoes' Tomatometer, TMDB's and JustWatch's
 * scores and IMDb's, from JustWatch (asked already for where to watch; free, no account). Netflix and the other
 * streaming services publish no scores of their own, so there are none to show for them.
 */
object Ratings {
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** One site's score, as shown: "Rotten Tomatoes" to "85%". */
    class Score(val site: String, val score: String)

    private val kept = java.util.concurrent.ConcurrentHashMap<String, List<Score>>()

    /**
     * The scores of the film or series called [title] from [year] (0 when not known), with IMDb number [imdb] when
     * known, which picks the right one of several of that name. Empty when JustWatch doesn't know it. Blocks.
     */
    fun of(title: String, year: Int, series: Boolean, imdb: String?): List<Score> {
        val name = FilmFacts.cleanTitle(title)
        if (name.length < 2) return emptyList()
        val keep = (if (series) "s:" else "f:") + name.lowercase() + "|" + year + "|" + imdb.orEmpty()
        kept[keep]?.let { return it }
        val country = Weather.country?.uppercase()?.takeIf { it.length == 2 } ?: "GB"
        val body = JSONObject()
            .put("operationName", "GetTitleScores")
            .put("variables", JSONObject()
                .put("first", 6)
                .put("searchTitlesFilter", JSONObject().put("searchQuery", name).put("objectTypes", org.json.JSONArray().put(if (series) "SHOW" else "MOVIE")))
                .put("country", country)
                .put("language", "en"))
            .put("query", QUERY)
            .toString()
        val ask: (String) -> String = { q ->
            val r = Request.Builder().url("https://apis.justwatch.com/graphql")
                .post(JSONObject(body).put("query", q).toString().toRequestBody("application/json".toMediaType()))
                .header("User-Agent", Provider.USER_AGENT).build()
            http.newCall(r).execute().use { a -> if (!a.isSuccessful) throw IllegalStateException("JustWatch answered " + a.code) else a.body.string() }
        }
        var text = ask(QUERY)
        // Should JustWatch not know one of the newer score names, asked again with only IMDb's and TMDB's.
        if (JSONObject(text).optJSONObject("data")?.optJSONObject("popularTitles") == null) text = ask(QUERY.replace(" tomatoMeter certifiedFresh jwRating", ""))
        return pick(text, name, year, imdb).also { if (it.isNotEmpty()) kept[keep] = it }
    }

    /**
     * JustWatch's answer read: the title that fits (its IMDb number, else the same name from the year or the year either
     * side, else the same name), and its scores in a fixed order. Plain Kotlin, so it can be checked.
     */
    internal fun pick(text: String, name: String, year: Int, imdb: String?): List<Score> {
        val edges = JSONObject(text).optJSONObject("data")?.optJSONObject("popularTitles")?.optJSONArray("edges") ?: return emptyList()
        val nodes = (0 until edges.length()).mapNotNull { edges.optJSONObject(it)?.optJSONObject("node")?.optJSONObject("content") }
        val key = StreamingSearch.titleKey(name)
        val sameName = nodes.filter { StreamingSearch.titleKey(it.optString("title")) == key }
        val chosen = imdb?.takeIf { it.startsWith("tt") }?.let { n -> nodes.firstOrNull { it.optJSONObject("externalIds")?.optString("imdbId") == n } }
            ?: (if (year > 0) sameName.firstOrNull { kotlin.math.abs(it.optInt("originalReleaseYear", 0) - year) <= 1 } else null)
            ?: sameName.firstOrNull()
            ?: return emptyList()
        val s = chosen.optJSONObject("scoring") ?: return emptyList()
        val number: (String) -> Double? = { k -> if (s.isNull(k)) null else s.optDouble(k).takeIf { !it.isNaN() && it > 0 } }
        return listOfNotNull(
            number("tomatoMeter")?.let { Score("Rotten Tomatoes", Math.round(it).toString() + "%" + if (s.optBoolean("certifiedFresh")) " Certified Fresh" else "") },
            number("imdbScore")?.let { Score("IMDb", tenth(it) + "/10") },
            number("tmdbScore")?.let { Score("TMDB", tenth(it) + "/10") },
            number("jwRating")?.let { Score("JustWatch", Math.round(if (it <= 1.0) it * 100 else it).toString() + "%") },
        )
    }

    private fun tenth(n: Double): String = String.format(java.util.Locale.UK, "%.1f", n).removeSuffix(".0")

    // Field names as JustWatch's own website asks for them (as in simple-justwatch-python-api).
    private const val QUERY = "query GetTitleScores(\$searchTitlesFilter: TitleFilter!, \$country: Country!, \$language: Language!, \$first: Int!) " +
        "{ popularTitles(country: \$country, filter: \$searchTitlesFilter, first: \$first, sortBy: POPULAR, sortRandomSeed: 0) " +
        "{ edges { node { objectType content(country: \$country, language: \$language) { title originalReleaseYear " +
        "externalIds { imdbId } scoring { imdbScore tmdbScore tomatoMeter certifiedFresh jwRating } } } } } }"
}
