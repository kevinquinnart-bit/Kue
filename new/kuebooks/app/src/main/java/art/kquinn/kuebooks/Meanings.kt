// v2026.12.30
package art.kquinn.kuebooks

import android.net.Uri
import android.text.Html
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** What a word means, looked up in Wiktionary, the free dictionary. */
object Meanings {
    /** The meanings by kind of word ("Noun"); or, when there are none, why, in [said]. */
    class Found(val kinds: List<Pair<String, List<String>>>, val said: String = "")

    private const val MOST = 4

    suspend fun of(words: String): Found =
        withContext(Dispatchers.IO) {
            val word = words.trim().trim { !it.isLetterOrDigit() }
            if (word.isEmpty() || word.count { it == ' ' } > 3)
                return@withContext Found(emptyList(), "Pick out one word, or a short phrase, for its meaning.")
            runCatching {
                // A word at the start of a sentence is listed without its capital.
                for (w in listOf(word, word.lowercase()).distinct()) {
                    val found = ask(w)
                    if (found.isNotEmpty()) return@runCatching Found(found)
                }
                Found(emptyList(), "No meaning found for that.")
            }
                .getOrElse { Found(emptyList(), "The dictionary needs the internet.") }
        }

    private fun ask(word: String): List<Pair<String, List<String>>> {
        val page = "https://en.wiktionary.org/api/rest_v1/page/definition/" + Uri.encode(word.replace(' ', '_'))
        val request = Request.Builder().url(page).header("User-Agent", "KueBooks (Android reading app)").build()
        return Net.http.newCall(request).execute().use { r ->
            if (r.code == 404) emptyList() else read(r.body.string())
        }
    }

    fun read(json: String): List<Pair<String, List<String>>> =
        JsonParser.parseString(json)
            .asJsonObject
            .getAsJsonArray("en")
            ?.map { it.asJsonObject }
            .orEmpty()
            .map { kind ->
                kind.get("partOfSpeech")?.asString.orEmpty() to
                    kind
                        .getAsJsonArray("definitions")
                        ?.map { plain(it.asJsonObject.get("definition")?.asString.orEmpty()) }
                        .orEmpty()
                        .filter { it.isNotEmpty() }
                        .take(MOST)
            }
            .filter { it.second.isNotEmpty() }
            .take(MOST)

    private fun plain(html: String): String =
        Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().replace(Regex("\\s+"), " ").trim()
}
