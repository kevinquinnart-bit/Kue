// v2026.12.31
package art.kquinn.kuetv

import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import okhttp3.Request

/**
 * A film's facts, as Wikipedia's box beside the article has them: who directed, wrote, produced and starred, the music,
 * camera and editing, the companies, when it came out, how long it runs, the country and language, the budget and the
 * box office. From Wikidata, the free knowledge base Wikipedia's boxes are filled from: one question, no account.
 */
object FilmFacts {
    private val http by lazy { Provider.http.newBuilder().callTimeout(25, TimeUnit.SECONDS).build() }
    private const val ENDPOINT = "https://query.wikidata.org/sparql"
    private const val AGENT = "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)"

    /** One line of the facts: what it is ("Directed by") and the answer; for people, each with their photo, to open. */
    class Fact(val label: String, val value: String, val people: List<Credits.Person> = emptyList())

    /** The facts of the film or series found, and its IMDb number (for its IMDb rating), empty when not known. */
    class Found(val facts: List<Fact>, val imdb: String = "")

    /** The facts that are people: shown with their photos, each opening their films. */
    private val personKinds = setOf("dir", "wri", "pro", "cast", "mus", "cam", "edi", "cre")

    /** A series' facts, in the order Wikipedia's box for a series has them. */
    private val seriesOrder =
        listOf(
            Triple("rate", "Ratings", 4),
            Triple("cert", "Certificate", 2),
            Triple("cre", "Created by", 4),
            Triple("dir", "Directed by", 4),
            Triple("wri", "Written by", 6),
            Triple("cast", "Starring", 10),
            Triple("mus", "Music by", 3),
            Triple("net", "Network", 3),
            Triple("cou", "Country", 4),
            Triple("lan", "Language", 4),
            Triple("sea", "Seasons", 1),
            Triple("eps", "Episodes", 1),
            Triple("len", "Running time", 1),
            Triple("from", "First shown", 1),
            Triple("to", "Last shown", 1),
            Triple("com", "Production companies", 6),
        )

    /**
     * What Wikidata calls a film, and a series (a TV series, mini-series, animated series, TV programme, web series).
     */
    private val filmTypes = setOf("Q11424", "Q24869", "Q506240", "Q202866")
    private val seriesTypes = setOf("Q5398426", "Q1259759", "Q581714", "Q15416", "Q526877", "Q21191270", "Q63952888")

    /** In the order Wikipedia's box has them: each kind of fact, what it is called, and how many names at most. */
    private val order =
        listOf(
            Triple("rate", "Ratings", 4),
            Triple("cert", "Certificate", 2),
            Triple("dir", "Directed by", 4),
            Triple("wri", "Written by", 6),
            Triple("pro", "Produced by", 8),
            Triple("cast", "Starring", 10),
            Triple("mus", "Music by", 3),
            Triple("cam", "Cinematography", 3),
            Triple("edi", "Edited by", 3),
            Triple("com", "Production companies", 6),
            Triple("dis", "Distributed by", 4),
            Triple("rel", "Released", 1),
            Triple("len", "Running time", 1),
            Triple("cou", "Country", 4),
            Triple("lan", "Language", 4),
            Triple("bud", "Budget", 1),
            Triple("box", "Box office", 1),
        )

    private val kept = ConcurrentHashMap<String, Found>()

    /**
     * The facts of the film with IMDb number [imdb] or, without one, of the film called [title] from [year] (0 when not
     * known). Empty when Wikidata doesn't know it. Blocks; call off the main thread.
     */
    fun of(imdb: String?, title: String, year: Int, series: Boolean = false): Found {
        val name = cleanTitle(title)
        val keep =
            (if (series) "s:" else "f:") + (imdb?.takeIf { it.startsWith("tt") } ?: (name.lowercase() + "|" + year))
        kept[keep]?.let {
            return it
        }
        val facts =
            if (imdb != null && imdb.startsWith("tt")) {
                pick(sparql(query("?film wdt:P345 \"" + imdb.filter { it.isLetterOrDigit() } + "\" .")), 0, series)
            } else {
                if (name.length < 2) return Found(emptyList())
                val search =
                    wiki(
                        "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=8&search=" +
                            URLEncoder.encode(name, "UTF-8")
                    )
                val ids =
                    JsonParser.parseString(search)
                        .asJsonObject
                        .getAsJsonArray("search")
                        ?.mapNotNull {
                            runCatching { it.asJsonObject.get("id").asString }
                                .getOrNull()
                                ?.takeIf { id -> Credits.itemNumber.matches(id) }
                        }
                        .orEmpty()
                if (ids.isEmpty()) return Found(emptyList())
                pick(sparql(query("VALUES ?film { " + ids.joinToString(" ") { "wd:$it" } + " }")), year, series)
            }
        if (facts.facts.isNotEmpty()) kept[keep] = facts
        return facts
    }

    private val quality = Regex("\\b(4K|UHD|FHD|HD|SD|HDR|HEVC|HDCAM|CAM|CAMRip)\\b")
    private val spaces = Regex("\\s+")

    /** A provider's name for a film made plain for looking up: "EN - Focker In-Law (2026) 4K" is "Focker In-Law". */
    internal fun cleanTitle(name: String): String =
        StreamingSearch.bareTitle(name.replace(quality, " ").replace(spaces, " ").trim())

    private fun query(which: String): String =
        """
        SELECT ?film ?k ?v ?ord ?unit ?x ?pic WHERE {
          $which
          {
            VALUES (?p ?k) { (wdt:P57 "dir") (wdt:P58 "wri") (wdt:P162 "pro") (wdt:P86 "mus") (wdt:P344 "cam") (wdt:P1040 "edi")
                             (wdt:P272 "com") (wdt:P750 "dis") (wdt:P495 "cou") (wdt:P364 "lan") (wdt:P2629 "cert") (wdt:P1657 "cert")
                             (wdt:P170 "cre") (wdt:P449 "net") }
            ?film ?p ?x . ${Credits.named("?x", "?v")}
            OPTIONAL { ?x wdt:P18 ?pic . FILTER(?k IN ("dir", "wri", "pro", "mus", "cam", "edi", "cre")) }
          } UNION {
            ?film p:P161 ?st . ?st ps:P161 ?x . ${Credits.named("?x", "?v")}
            OPTIONAL { ?st pq:P1545 ?ord } OPTIONAL { ?x wdt:P18 ?pic } BIND("cast" AS ?k)
          } UNION {
            ?film wdt:P2047 ?n . BIND(STR(?n) AS ?v) BIND("len" AS ?k)
          } UNION {
            ?film wdt:P577 ?d . BIND(STR(?d) AS ?v) BIND("rel" AS ?k)
          } UNION {
            VALUES (?pn ?k) { (wdt:P2437 "sea") (wdt:P1113 "eps") (wdt:P580 "from") (wdt:P582 "to") }
            ?film ?pn ?n . BIND(STR(?n) AS ?v)
          } UNION {
            ?film p:P2130/psv:P2130 ?q . ?q wikibase:quantityAmount ?a ; wikibase:quantityUnit ?unit . BIND(STR(?a) AS ?v) BIND("bud" AS ?k)
          } UNION {
            ?film p:P2142/psv:P2142 ?q . ?q wikibase:quantityAmount ?a ; wikibase:quantityUnit ?unit . BIND(STR(?a) AS ?v) BIND("box" AS ?k)
          } UNION {
            ?film p:P444 ?rs . ?rs ps:P444 ?score ; pq:P447 ?by . ${Credits.named("?by", "?byL")}
            BIND(CONCAT(?byL, "|||", STR(?score)) AS ?v) BIND("rate" AS ?k)
          } UNION {
            ?film wdt:P345 ?i . BIND(STR(?i) AS ?v) BIND("imdb" AS ?k)
          } UNION {
            ?film wdt:P31 ?t . BIND(STR(?t) AS ?v) BIND("type" AS ?k)
          }
        } LIMIT 3000
    """
            .trimIndent()

    /**
     * Wikidata's answer read into facts, for the film in it that fits: a film (not a book or a song of that name), from
     * [year] or the year either side when it is known, else the first film. Plain Kotlin, so it can be checked.
     */
    internal fun pick(answer: String, year: Int, series: Boolean = false): Found {
        val rows = JsonParser.parseString(answer).asJsonObject.getAsJsonObject("results").getAsJsonArray("bindings")
        // Each film's values, kind by kind, in the order they came, with any cast order and money unit.
        class Value(val v: String, val ord: Int?, val unit: String, val id: String, val pic: String)
        val films = LinkedHashMap<String, LinkedHashMap<String, MutableList<Value>>>()
        for (row in rows) {
            val o = row.asJsonObject
            val value: (String) -> String? = { k -> o.getAsJsonObject(k)?.get("value")?.asString }
            val film = value("film")?.substringAfterLast('/') ?: continue
            val k = value("k") ?: continue
            val v = value("v") ?: continue
            val pic =
                value("pic")
                    ?.substringAfterLast('/')
                    ?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull() }
                    .orEmpty()
            films.getOrPut(film) { LinkedHashMap() }.getOrPut(k) { ArrayList() } +=
                Value(
                    v,
                    value("ord")?.toIntOrNull(),
                    value("unit")?.substringAfterLast('/').orEmpty(),
                    value("x")?.substringAfterLast('/').orEmpty(),
                    pic,
                )
        }
        val types = if (series) seriesTypes else filmTypes
        val isFilm: (Map<String, List<Value>>) -> Boolean = { m ->
            m["type"].orEmpty().any { it.v.substringAfterLast('/') in types }
        }
        val yearOf: (Map<String, List<Value>>) -> Int? = { m ->
            (m["rel"].orEmpty() + m["from"].orEmpty()).mapNotNull { it.v.take(4).toIntOrNull() }.minOrNull()
        }
        val candidates = films.values.filter(isFilm)
        val chosen =
            (if (year > 0) candidates.firstOrNull { m -> yearOf(m)?.let { abs(it - year) <= 1 } == true } else null)
                ?: candidates.firstOrNull()
                ?: return Found(emptyList())
        val facts =
            (if (series) seriesOrder else order).mapNotNull { (k, label, most) ->
                val values = chosen[k].orEmpty()
                if (values.isEmpty()) return@mapNotNull null
                val text =
                    when (k) {
                        "rel",
                        "from" -> values.mapNotNull { day(it.v) }.minByOrNull { it.first }?.second
                        "to" -> values.mapNotNull { day(it.v) }.maxByOrNull { it.first }?.second
                        "sea",
                        "eps" ->
                            values.mapNotNull { it.v.toDoubleOrNull() }.maxOrNull()?.let { Math.round(it).toString() }
                        "len" -> values.mapNotNull { it.v.toDoubleOrNull() }.maxOrNull()?.let { minutes(it) }
                        "bud",
                        "box" ->
                            values
                                .mapNotNull { v -> v.v.toDoubleOrNull()?.let { it to v.unit } }
                                .maxByOrNull { it.first }
                                ?.let { (a, unit) -> money(a, unit) }
                        // One score from each site, as Wikipedia gives them: "Rotten Tomatoes 85%", "Metacritic
                        // 70/100".
                        "rate" ->
                            values
                                .map { it.v.split("|||") }
                                .filter { it.size == 2 && it[1].isNotBlank() }
                                // Rotten Tomatoes is known by its percentage: its average out of ten only without one.
                                .sortedBy { it[0] == "Rotten Tomatoes" && !it[1].endsWith("%") }
                                .distinctBy { it[0] }
                                .sortedBy { it[0] != "Rotten Tomatoes" }
                                .take(most)
                                .joinToString(" · ") { it[0] + " " + it[1] }
                        "cast" ->
                            values
                                .withIndex()
                                .sortedWith(
                                    compareBy<IndexedValue<Value>> { it.value.ord ?: Int.MAX_VALUE }.thenBy { it.index }
                                )
                                .map { it.value.v }
                                .distinct()
                                .take(most)
                                .joinToString(", ")
                        else -> values.map { it.v }.distinct().take(most).joinToString(", ")
                    }
                // People: each once, in the order shown, with their photo when Wikidata has one.
                val people =
                    if (k !in personKinds) emptyList()
                    else {
                        val inOrder =
                            if (k == "cast")
                                values
                                    .withIndex()
                                    .sortedWith(
                                        compareBy<IndexedValue<Value>> { it.value.ord ?: Int.MAX_VALUE }
                                            .thenBy { it.index }
                                    )
                                    .map { it.value }
                            else values
                        inOrder
                            .filter { Credits.itemNumber.matches(it.id) }
                            .groupBy { it.id }
                            .values
                            .take(most)
                            .map { same ->
                                val photo = same.firstOrNull { it.pic.isNotBlank() }?.pic.orEmpty()
                                Credits.Person(
                                    same[0].id,
                                    same[0].v,
                                    "",
                                    if (photo.isBlank()) "" else Credits.photoUrl(photo),
                                )
                            }
                    }
                text?.takeIf { it.isNotBlank() }?.let { Fact(label, it, people) }
            }
        return Found(facts, chosen["imdb"].orEmpty().firstOrNull { it.v.startsWith("tt") }?.v.orEmpty())
    }

    /**
     * A date as Wikidata writes it ("2026-11-11T00:00:00Z"), as its sort key and in words; one known only to the year
     * is just the year.
     */
    internal fun day(text: String): Pair<String, String>? {
        val m = Regex("^\\+?(\\d{4})-(\\d{2})-(\\d{2})").find(text) ?: return null
        val (y, mo, d) = m.destructured
        val months =
            listOf(
                "January",
                "February",
                "March",
                "April",
                "May",
                "June",
                "July",
                "August",
                "September",
                "October",
                "November",
                "December",
            )
        val month = mo.toInt()
        val shown =
            when {
                month == 0 -> y
                d == "00" -> months[month - 1] + " " + y
                else -> d.toInt().toString() + " " + months[month - 1] + " " + y
            }
        return "$y$mo$d" to shown
    }

    /** 105 minutes as "1 h 45 min". */
    internal fun minutes(n: Double): String {
        val m = Math.round(n).toInt()
        return if (m >= 60) (m / 60).toString() + " h " + (m % 60) + " min" else "$m min"
    }

    /** An amount in its currency, as Wikipedia writes it: "$90 million", "£1.2 billion", "€850,000". */
    internal fun money(amount: Double, unit: String): String {
        val sign =
            when (unit) {
                "Q4917" -> "$"
                "Q25224" -> "£"
                "Q4916" -> "€"
                "Q1104069" -> "CA$"
                "Q259502" -> "A$"
                "Q8146" -> "¥"
                else -> ""
            }
        val words =
            when {
                amount >= 1e9 -> trim(amount / 1e9) + " billion"
                amount >= 1e6 -> trim(amount / 1e6) + " million"
                else -> String.format(Locale.UK, "%,.0f", amount)
            }
        return if (sign.isEmpty()) words else sign + words
    }

    private fun trim(n: Double): String = String.format(Locale.UK, "%.1f", n).removeSuffix(".0")

    private fun sparql(query: String): String =
        http
            .newCall(
                Request.Builder()
                    .url(ENDPOINT + "?format=json&query=" + URLEncoder.encode(query, "UTF-8"))
                    .header("User-Agent", AGENT)
                    .header("Accept", "application/sparql-results+json")
                    .build()
            )
            .execute()
            .use { r ->
                if (!r.isSuccessful) throw IOException("Wikidata answered " + r.code) else r.body.string()
            }

    private fun wiki(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Wikidata answered " + r.code) else r.body.string()
        }
}
