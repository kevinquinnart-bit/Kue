// v2026.12.24
package art.kquinn.kuetv

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * Where an episode's opening titles and "previously on" are, so the player can offer Skip intro and Skip recap. The
 * times come from IntroDB (https://introdb.app), a free shared list kept by viewers: no sign-in, read by the episode's
 * IMDb number, season and episode, as Nuvio does.
 */
object SkipTimes {
    /** One part to skip: "intro" or "recap", from and to, in milliseconds. */
    class Part(val kind: String, val startMs: Long, val endMs: Long) {
        val label: String
            get() = if (kind == "recap") "Skip recap" else "Skip intro"
    }

    private const val API = "https://api.introdb.app/segments"
    private val episodeMark = Regex("^(.*) · S(\\d+) E(\\d+)$")
    private val known = HashMap<String, List<Part>>()
    private val http by lazy { Provider.http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build() }

    /**
     * The parts in IntroDB's answer worth a button: an intro and a recap, each at least 5 seconds long. Public for the
     * tests.
     */
    fun parse(body: String): List<Part> {
        val o = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: return emptyList()
        return listOf("recap", "intro")
            .mapNotNull { kind ->
                val part = o.get(kind)?.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val start = ms(part, "start")
                val end = ms(part, "end")
                if (start == null || end == null || end - start < 5_000) null else Part(kind, start, end)
            }
            .sortedBy { it.startMs }
    }

    private fun ms(o: JsonObject, side: String): Long? {
        o.get(side + "_ms")
            ?.takeIf { it.isJsonPrimitive }
            ?.let { e -> runCatching { e.asLong }.getOrNull() }
            ?.let {
                return it
            }
        return o.get(side + "_sec")
            ?.takeIf { it.isJsonPrimitive }
            ?.let { e -> runCatching { (e.asDouble * 1000).toLong() }.getOrNull() }
    }

    /**
     * The parts to skip in an episode named the KueTV way ("The Young Pope · S1 E1"); none for anything else. Off the
     * main thread.
     */
    fun forName(name: String): List<Part> {
        synchronized(known) { known[name] }
            ?.let {
                return it
            }
        val m = episodeMark.find(name) ?: return emptyList()
        val season = m.groupValues[2].toIntOrNull() ?: return emptyList()
        val episode = m.groupValues[3].toIntOrNull() ?: return emptyList()
        val imdb =
            runCatching { AddOns.idFor("series", m.groupValues[1]) }.getOrNull()?.takeIf { it.startsWith("tt") }
                ?: return emptyList()
        val found = runCatching {
            http
                .newCall(
                    Request.Builder()
                        .url("$API?imdb_id=$imdb&season=$season&episode=$episode")
                        .header("User-Agent", Provider.USER_AGENT)
                        .build()
                )
                .execute()
                .use { r -> if (r.isSuccessful) parse(r.body.string()) else emptyList() }
        }
            .getOrElse { emptyList() }
        Report.note(
            "Skip",
            name +
                ": " +
                if (found.isEmpty()) "no intro or recap times known"
                else found.joinToString(", ") { it.kind + " " + it.startMs / 1000 + "–" + it.endMs / 1000 + " s" },
        )
        synchronized(known) { known[name] = found }
        return found
    }
}
