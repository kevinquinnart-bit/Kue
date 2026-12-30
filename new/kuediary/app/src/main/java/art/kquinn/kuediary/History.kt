// v2026.12.24
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.net.URLEncoder
import java.time.LocalDate
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request

/**
 * What happened on a day of the year, and who was born on it, from Wikipedia. Each day is fetched once and kept on the
 * phone for three months. Wikipedia is asked for the day, and how well known the people born on it are; nothing of the
 * diary or journal is sent.
 */
object History {
    /** One thing that happened, or one person born: the year, the words, and the title of its Wikipedia page. */
    data class Item(val year: Int, val text: String, val link: String)

    /**
     * A day of the year. [events] newest first, the gentler ones only where there are enough; [born] best known first.
     */
    data class Day(val events: List<Item>, val born: List<Item>)

    /** The days fetched so far, by "12-23". */
    var days by mutableStateOf<Map<String, Day>>(emptyMap())
        private set

    /** The days that couldn't be fetched just now. */
    var failed by mutableStateOf<Set<String>>(emptySet())
        private set

    private val one = Mutex()
    private const val KEEP = 90L * 86_400_000L

    /** Gets [day] ready: from the phone when it is kept there, else from Wikipedia. */
    suspend fun load(context: Context, day: LocalDate) {
        val key = Daily.key(day)
        if (key in days) return
        val app = context.applicationContext
        one.withLock {
            if (key in days) return
            failed = failed - key
            val got =
                withContext(Dispatchers.IO) {
                    val file = File(File(app.filesDir, "history").apply { mkdirs() }, "$key.json")
                    val kept = runCatching { fromJson(file.readText()) }.getOrNull()
                    if (kept != null && System.currentTimeMillis() - file.lastModified() < KEEP) return@withContext kept
                    runCatching { fetch(day) }
                        .onSuccess { d -> runCatching { file.writeText(toJson(d)) } }
                        .onFailure { Report.note("on this day $key: " + it.message) }
                        .getOrNull() ?: kept
                }
            if (got != null) days = days + (key to got) else failed = failed + key
        }
    }

    private const val SITE = "https://en.wikipedia.org"
    // Wikipedia asks every app to say what it is.
    private val AGENT = "KueDiary/" + BuildConfig.VERSION_NAME + " (https://github.com/kevinquinnart-bit/Kue)"

    private fun ask(request: Request.Builder): JsonObject =
        Net.http.newCall(request.header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) error("Wikipedia said " + r.code)
            JsonParser.parseString(r.body.string()).asJsonObject
        }

    private fun feed(kind: String, day: LocalDate): JsonArray =
        ask(Request.Builder().url("$SITE/api/rest_v1/feed/onthisday/$kind/" + Daily.key(day).replace('-', '/')))
            .getAsJsonArray(kind) ?: JsonArray()

    private fun fetch(day: LocalDate): Day {
        var events = gentle(items(feed("selected", day)))
        if (events.size < 4) events = gentle((events + items(feed("events", day))).distinctBy { it.text })
        val people = people(feed("births", day), day.year)
        return Day(events.sortedByDescending { it.year }.take(8), best(people))
    }

    /** The best-known 8 of [all]: by how many languages have a page on them, then how many people read it lately. */
    private fun best(all: List<Item>): List<Item> {
        val languages = HashMap<String, Int>()
        for (some in all.chunked(50)) languages += numbers(some, "langlinkscount", 1)
        val short = all.sortedByDescending { languages[it.link] ?: 0 }.take(40)
        val reads = runCatching { numbers(short, "pageviews", 4) }.getOrDefault(emptyMap())
        return short
            .sortedByDescending { ln(1.0 + (languages[it.link] ?: 0)) + ln(1.0 + (reads[it.link] ?: 0)) }
            .take(8)
    }

    /**
     * A number for each of [some] (at most 50) from Wikipedia, by the page's title. [goes]: how many parts it may come
     * in.
     */
    private fun numbers(some: List<Item>, what: String, goes: Int): Map<String, Int> {
        val out = HashMap<String, Int>()
        val renamed = HashMap<String, String>()
        var more: Map<String, String> = emptyMap()
        for (go in 0 until goes) {
            val form =
                FormBody.Builder()
                    .add("action", "query")
                    .add("format", "json")
                    .add("formatversion", "2")
                    .add("redirects", "1")
                    .add("prop", what)
                    .add("titles", some.joinToString("|") { it.link })
            if (what == "pageviews") form.add("pvipdays", "7")
            for ((k, v) in more) form.add(k, v)
            val said = ask(Request.Builder().url("$SITE/w/api.php").post(form.build()))
            read(said, what, out, renamed)
            val next = said.getAsJsonObject("continue") ?: break
            more = next.entrySet().associate { it.key to it.value.asString }
        }
        // A page that has moved is counted under the name it was asked for by.
        for ((from, to) in renamed) out[to]?.let { out[from] = it }
        return out
    }

    // Reading what Wikipedia says, tested on a computer

    internal fun read(
        said: JsonObject,
        what: String,
        out: MutableMap<String, Int>,
        renamed: MutableMap<String, String>,
    ) {
        val query = said.getAsJsonObject("query") ?: return
        query.getAsJsonArray("redirects")?.forEach { r ->
            renamed[r.asJsonObject["from"].asString] = r.asJsonObject["to"].asString
        }
        query.getAsJsonArray("pages")?.forEach { p ->
            val page = p.asJsonObject
            val n = page[what] ?: return@forEach
            val sum =
                if (n.isJsonObject) n.asJsonObject.entrySet().sumOf { if (it.value.isJsonNull) 0 else it.value.asInt }
                else n.asInt
            out[page["title"].asString] = maxOf(out[page["title"].asString] ?: 0, sum)
        }
    }

    /** The things in one of Wikipedia's lists, each with its first page's title as its link. */
    internal fun items(list: JsonArray): List<Item> = list.mapNotNull { e ->
        val o = e.asJsonObject
        val year = o["year"]?.takeIf { !it.isJsonNull }?.asInt ?: return@mapNotNull null
        val page = o.getAsJsonArray("pages")?.firstOrNull()?.asJsonObject
        val title =
            page?.getAsJsonObject("titles")?.get("normalized")?.asString
                ?: page?.get("title")?.asString?.replace('_', ' ')
                ?: return@mapNotNull null
        Item(year, o["text"].asString.replace(Regex("\\s*\\([^()]*pictured[^()]*\\)"), "").trim(), title)
    }

    /** The people in the births list worth a mention: grown up by [year], and not known for harm. */
    internal fun people(list: JsonArray, year: Int): List<Item> =
        items(list)
            .filter {
                year - it.year >= 18 && !HARM.containsMatchIn(it.text) && NOT.none { n -> it.link.contains(n, true) }
            }
            .map { it.copy(text = it.text.replace(Regex("\\s*\\((?:d\\.|died)[^()]*\\)"), "").trim()) }

    /** [all] without the grim ones, where that still leaves four. */
    internal fun gentle(all: List<Item>): List<Item> =
        all.filter { !GRIM.containsMatchIn(it.text) }.takeIf { it.size >= 4 } ?: all

    private val HARM =
        Regex(
            "killer|murder|criminal|gangster|mobster|terroris|dictator|\\bNazi|sex offender|war crim|porn",
            RegexOption.IGNORE_CASE,
        )
    private val NOT =
        listOf(
            "Adolf Hitler",
            "Joseph Stalin",
            "Benito Mussolini",
            "Heinrich Himmler",
            "Pol Pot",
            "Osama bin Laden",
            "Saddam Hussein",
            "Jimmy Savile",
            "Jeffrey Epstein",
            "Charles Manson",
            "Rolf Harris",
        )
    private val GRIM =
        Regex(
            "\\bkill|murder|massacre|genocide|bomb|terroris|shootings?\\b|shot dead|assassinat|executed|execution\\b|suicide|hijack|crash|\\bdead\\b|deaths?\\b|\\bdie[sd]\\b|casualt|\\braped?\\b|tortur|slaughter|behead|hanged|holocaust|concentration camp|hostage|explodes?\\b|explosion|earthquake|famine",
            RegexOption.IGNORE_CASE,
        )

    // Kept on the phone

    internal fun toJson(d: Day): String =
        JsonObject()
            .apply {
                for ((name, list) in listOf("events" to d.events, "born" to d.born)) add(
                    name,
                    JsonArray().apply {
                        for (i in list) add(
                            JsonObject().apply {
                                addProperty("year", i.year)
                                addProperty("text", i.text)
                                addProperty("link", i.link)
                            }
                        )
                    },
                )
            }
            .toString()

    internal fun fromJson(text: String): Day {
        val o = JsonParser.parseString(text).asJsonObject
        fun list(name: String) =
            o.getAsJsonArray(name).map { e ->
                e.asJsonObject.let { Item(it["year"].asInt, it["text"].asString, it["link"].asString) }
            }
        return Day(list("events"), list("born"))
    }

    /** The Wikipedia page [i] is about. */
    fun page(i: Item): String = SITE + "/wiki/" + URLEncoder.encode(i.link.replace(' ', '_'), "UTF-8")
}
