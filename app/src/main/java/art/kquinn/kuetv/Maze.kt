// v2026.12.31
package art.kquinn.kuetv

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * TVmaze: what is new on the streaming services and the UK's channels, who shows a series, its posters and its score.
 * Its data may be used in any app, sold ones too, with a credit (CC BY-SA 4.0; the credit is in Settings, About). No
 * account. It asks for at most 20 questions in ten seconds and a name with each.
 */
object Maze {
    const val CREDIT = "TVmaze (tvmaze.com), CC BY-SA 4.0"
    private const val HOME = "https://api.tvmaze.com"
    private const val AGENT = "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)"
    /** Between questions asked one after another in the background: well within what TVmaze allows. */
    private const val GAP_MS = 700L

    private val http by lazy { Provider.http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build() }

    /** The last search and its answer, so the two parts of Search that need it ask once. */
    @Volatile private var searched: Pair<String, String>? = null

    /** TVmaze's answer to one question, or null when it has nothing by that number. Blocks. */
    private fun ask(path: String): String? =
        http.newCall(Request.Builder().url(HOME + path).header("User-Agent", AGENT).build()).execute().use { r ->
            if (r.code == 404) null
            else if (!r.isSuccessful) throw IOException("TVmaze answered " + r.code)
            else r.body.string()
        }

    /** The same in the background, a while after the one before it. */
    private fun askQuietly(path: String): String {
        Thread.sleep(GAP_MS)
        return ask(path).orEmpty()
    }

    /** The series matching [asked], as TVmaze answers. Blocks; call off the screen's thread. */
    @Synchronized
    fun search(asked: String): String {
        val words = asked.trim()
        searched
            ?.takeIf { it.first == words }
            ?.let {
                return it.second
            }
        return ask("/search/shows?q=" + URLEncoder.encode(words, "UTF-8")).orEmpty().ifEmpty { "[]" }.also {
            searched = words to it
        }
    }

    /**
     * What was first shown on [day] ("2026-12-30"): on the streaming services everywhere, on the UK's own ones, and on
     * the UK's channels. Blocks.
     */
    fun shownOn(day: String): List<String> =
        listOf(
                "/schedule/web?date=$day&country=",
                "/schedule/web?date=$day&country=GB",
                "/schedule?date=$day&country=GB",
            )
            .map { askQuietly(it) }

    /** The address of a wide picture of series [id], or empty when there is none. Blocks. */
    fun widePicture(id: Int): String = widest(askQuietly("/shows/$id/images"))

    /** From TVmaze's list of a series' pictures: a wide one about as large as a TV, its main one first. */
    internal fun widest(text: String): String {
        if (text.isBlank()) return ""
        class Picture(val url: String, val main: Boolean, val off: Int)
        return array(text)
            .mapNotNull { e ->
                val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                if (o.words("type") != "background") return@mapNotNull null
                val p = o.part("resolutions")?.part("original") ?: return@mapNotNull null
                val w = p.words("width").toIntOrNull() ?: return@mapNotNull null
                val h = p.words("height").toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
                if (w < 1200 || w * 10 / h !in 14..24) return@mapNotNull null
                Picture(p.words("url"), o.words("main") == "true", kotlin.math.abs(w - 1920))
            }
            .minWithOrNull(compareBy({ !it.main }, { it.off }))
            ?.url
            .orEmpty()
    }

    /**
     * TVmaze's own score for a series ("8.4"), found by its IMDb number, else by this very name from [year] or a year
     * either side (0 when not known). Empty when there is none. Blocks.
     */
    fun score(name: String, year: Int, imdb: String?): String {
        val byNumber =
            imdb?.takeIf { it.startsWith("tt") }?.let { ask("/lookup/shows?imdb=$it") }?.let { JsonParser.parseString(it) }
        val show =
            byNumber?.takeIf { it.isJsonObject }?.asJsonObject
                ?: array(search(name))
                    .mapNotNull { e -> e.takeIf { it.isJsonObject }?.asJsonObject?.part("show") }
                    .firstOrNull { s ->
                        val from = s.words("premiered").take(4).toIntOrNull() ?: 0
                        StreamingSearch.titleKey(s.words("name")) == StreamingSearch.titleKey(name) &&
                            (year == 0 || from == 0 || kotlin.math.abs(from - year) <= 1)
                    }
        return show?.part("rating")?.words("average").orEmpty()
    }

    internal fun array(text: String): JsonArray =
        runCatching { JsonParser.parseString(text).asJsonArray }.getOrDefault(JsonArray())

    /** The words or number under [key], or nothing. */
    internal fun JsonObject.words(key: String): String = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    internal fun JsonObject.part(key: String): JsonObject? = get(key)?.takeIf { it.isJsonObject }?.asJsonObject
}
