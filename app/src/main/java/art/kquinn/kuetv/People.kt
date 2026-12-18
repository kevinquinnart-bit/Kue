package art.kquinn.kuetv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonParser
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Films an actor was in, or a director made, from Wikidata: the free, open knowledge base behind Wikipedia.
 * No account or key is needed. Each film comes with the number add-ons know it by (its IMDb number), so one
 * that isn't in the provider's list can still be played from the add-ons.
 */
object Credits {
    /** One person in a series' cast, as TVmaze has them: their name, who they play, and TVmaze's number for them. */
    class Role(val person: String, val character: String, val personId: Int, val photo: String = "")

    /** A series someone was in: its name, first year and IMDb number (empty when TVmaze doesn't have one). */
    class Series(val name: String, val year: Int?, val imdb: String, val poster: String)

    private const val TVMAZE = "https://api.tvmaze.com"

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("TVmaze answered " + r.code) else r.body.string()
        }

    /**
     * The cast of a series, from TVmaze (free, no account): found by its IMDb number when that is known, otherwise by
     * its name. Empty when TVmaze doesn't have it. Blocks; call off the main thread.
     */
    fun seriesCast(name: String, imdb: String?): List<Role> {
        val showId = (if (!imdb.isNullOrBlank()) runCatching { JsonParser.parseString(get("$TVMAZE/lookup/shows?imdb=$imdb")).asJsonObject.get("id").asInt }.getOrNull() else null)
            ?: runCatching { JsonParser.parseString(get("$TVMAZE/singlesearch/shows?q=" + URLEncoder.encode(name, "UTF-8"))).asJsonObject.get("id").asInt }.getOrNull()
            ?: return emptyList()
        return JsonParser.parseString(get("$TVMAZE/shows/$showId/cast")).asJsonArray.mapNotNull { e ->
            runCatching {
                val o = e.asJsonObject
                val person = o.getAsJsonObject("person")
                Role(
                    person.get("name").asString,
                    o.getAsJsonObject("character")?.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                    person.get("id").asInt,
                    // TVmaze's own photo of them, in the same answer (Kevin, 18 December 2026: the cast was names only).
                    person.getAsJsonObject("image")?.get("medium")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().replace("http://", "https://"),
                )
            }.getOrNull()
        }.distinctBy { it.personId }.take(10)
    }

    /** The series a person (by TVmaze's number) has been in, newest first. Blocks; call off the main thread. */
    fun seriesOf(personId: Int): List<Series> =
        JsonParser.parseString(get("$TVMAZE/people/$personId/castcredits?embed=show")).asJsonArray.mapNotNull { e ->
            runCatching {
                val show = e.asJsonObject.getAsJsonObject("_embedded").getAsJsonObject("show")
                Series(
                    show.get("name").asString,
                    show.get("premiered")?.takeIf { it.isJsonPrimitive }?.asString?.take(4)?.toIntOrNull(),
                    show.getAsJsonObject("externals")?.get("imdb")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                    show.getAsJsonObject("image")?.get("medium")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                )
            }.getOrNull()
        }.distinctBy { it.name }.sortedByDescending { it.year ?: 0 }

    class Film(val title: String, val imdb: String, val year: Int?)

    private val http by lazy { Provider.http.newBuilder().callTimeout(25, TimeUnit.SECONDS).build() }
    private const val ENDPOINT = "https://query.wikidata.org/sparql"
    private const val AGENT = "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)"

    /**
     * The address of a small copy of a Wikimedia Commons picture, straight from Wikimedia's picture store (no redirect
     * through Commons on the way). Its folder is made from the file name's MD5, as Wikimedia lays them out.
     * Photos (.jpg, .jpeg, .png) get a 330-wide copy, a size Wikimedia keeps ready; anything else goes by Commons.
     */
    fun photoUrl(file: String): String {
        val name = file.trim().replace(' ', '_')
        val enc = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("jpg", "jpeg", "png")) return "https://commons.wikimedia.org/wiki/Special:FilePath/$enc?width=330"
        val md5 = java.security.MessageDigest.getInstance("MD5").digest(name.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        return "https://upload.wikimedia.org/wikipedia/commons/thumb/${md5[0]}/${md5.substring(0, 2)}/$enc/330px-$enc"
    }

    /** Someone in films, as Wikidata knows them: its number for them, their name, what they are, and a photo when there is one. */
    class Person(val id: String, val name: String, val about: String, val photo: String)

    private val screenWork = Regex("actor|actress|director|film ?maker|comedian|screenwriter|performer|presenter|entertainer", RegexOption.IGNORE_CASE)

    /**
     * The person a search is for, when it names someone in films (18 December 2026: Kevin searches films by actor).
     * Wikidata's own name search, which doesn't mind capitals; only someone described as an actor, director and the
     * like counts. Null when the words aren't such a person. Blocks; call off the main thread.
     */
    fun findPerson(text: String): Person? {
        val asked = text.trim()
        if (asked.length < 4) return null
        val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=7&search=" + URLEncoder.encode(asked, "UTF-8")
        val found = JsonParser.parseString(wiki(url)).asJsonObject.getAsJsonArray("search") ?: return null
        val hit = found.mapNotNull { runCatching { it.asJsonObject }.getOrNull() }.firstOrNull { o ->
            val about = o.get("description")?.asString.orEmpty()
            screenWork.containsMatchIn(about) && plain(o.get("label")?.asString.orEmpty()) == plain(asked)
        } ?: return null
        val id = hit.get("id").asString
        val photo = runCatching {
            val claims = JsonParser.parseString(wiki("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims&ids=$id")).asJsonObject
                .getAsJsonObject("entities").getAsJsonObject(id).getAsJsonObject("claims")
            val file = claims.getAsJsonArray("P18")?.get(0)?.asJsonObject?.getAsJsonObject("mainsnak")?.getAsJsonObject("datavalue")?.get("value")?.asString
            if (file.isNullOrBlank()) "" else photoUrl(file)
        }.getOrDefault("")
        return Person(id, hit.get("label")?.asString ?: asked, hit.get("description")?.asString.orEmpty(), photo)
    }

    /**
     * People in films whose name fits what has been typed so far, best first (Kevin, 18 December 2026: "tom hank" didn't
     * show Tom Hanks until the s went in; it should narrow down to the possibilities left). Each typed word only has to
     * start a word of their name, so "tom hank" and "hanks" both find him. One search and one photo look-up for them all.
     * Blocks; call off the main thread.
     */
    fun findPeople(text: String, most: Int = 5): List<Person> {
        val asked = text.trim()
        if (asked.length < 3) return emptyList()
        val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=20&search=" + URLEncoder.encode(asked, "UTF-8")
        val hits = pickPeople(wiki(url), asked).take(most)
        if (hits.isEmpty()) return emptyList()
        val photos = runCatching {
            val ids = hits.joinToString("|") { it.id }
            val entities = JsonParser.parseString(wiki("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims&ids=$ids")).asJsonObject.getAsJsonObject("entities")
            hits.associate { h ->
                val file = runCatching {
                    entities.getAsJsonObject(h.id).getAsJsonObject("claims").getAsJsonArray("P18")?.get(0)?.asJsonObject
                        ?.getAsJsonObject("mainsnak")?.getAsJsonObject("datavalue")?.get("value")?.asString
                }.getOrNull()
                h.id to (if (file.isNullOrBlank()) "" else photoUrl(file))
            }
        }.getOrDefault(emptyMap())
        return hits.map { Person(it.id, it.name, it.about, photos[it.id].orEmpty()) }
    }

    /** From Wikidata's name search: the people in films whose name each typed word starts a word of, in its order. */
    internal fun pickPeople(answer: String, asked: String): List<Person> {
        val words = nameWords(asked)
        if (words.isEmpty()) return emptyList()
        val found = JsonParser.parseString(answer).asJsonObject.getAsJsonArray("search") ?: return emptyList()
        return found.mapNotNull { e ->
            val o = runCatching { e.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val label = o.get("label")?.asString.orEmpty()
            val about = o.get("description")?.asString.orEmpty()
            val theirs = nameWords(label)
            if (!screenWork.containsMatchIn(about) || !words.all { w -> theirs.any { it.startsWith(w) } }) return@mapNotNull null
            Person(o.get("id")?.asString ?: return@mapNotNull null, label, about, "")
        }.distinctBy { it.id }
    }

    /** A name's words, lower case, without accents or marks: "Penélope Cruz" is "penelope", "cruz". */
    internal fun nameWords(name: String): List<String> =
        java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().split(' ').filter { it.isNotBlank() }

    private fun wiki(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("Wikidata answered " + r.code) else r.body.string()
        }

    /**
     * The films the person with Wikidata number [id] was in, and the ones they directed, newest first, at most 80 of
     * each. One question to Wikidata for both (there were two, one after the other). Blocks; call off the main thread.
     */
    fun filmsOf(id: String): Pair<List<Film>, List<Film>> {
        if (!Regex("Q\\d+").matches(id)) return emptyList<Film>() to emptyList()
        val query = """
            SELECT ?role ?imdb ?title (MIN(?date) AS ?first) WHERE {
              VALUES (?prop ?role) { (wdt:P161 "acted") (wdt:P57 "directed") }
              ?film ?prop wd:$id ; wdt:P31 wd:Q11424 ; wdt:P345 ?imdb .
              ?film rdfs:label ?title . FILTER(LANG(?title) = "en")
              OPTIONAL { ?film wdt:P577 ?date }
            } GROUP BY ?role ?imdb ?title ORDER BY DESC(?first) LIMIT 160
        """.trimIndent()
        val text = http.newCall(
            Request.Builder().url(ENDPOINT + "?format=json&query=" + URLEncoder.encode(query, "UTF-8")).header("User-Agent", AGENT)
                .header("Accept", "application/sparql-results+json").build(),
        ).execute().use { r -> if (!r.isSuccessful) throw java.io.IOException("Wikidata answered " + r.code) else r.body.string() }
        return parseFilms(text)
    }

    /** Wikidata's answer to [filmsOf], read: (acted, directed). */
    internal fun parseFilms(text: String): Pair<List<Film>, List<Film>> {
        val rows = JsonParser.parseString(text).asJsonObject.getAsJsonObject("results").getAsJsonArray("bindings")
        val acted = ArrayList<Film>()
        val directed = ArrayList<Film>()
        for (row in rows) {
            val o = row.asJsonObject
            val value: (String) -> String? = { k -> o.getAsJsonObject(k)?.get("value")?.asString }
            val imdb = value("imdb")?.takeIf { it.startsWith("tt") } ?: continue
            val film = Film(value("title").orEmpty(), imdb, value("first")?.take(4)?.toIntOrNull())
            if (value("role") == "directed") directed += film else acted += film
        }
        return acted.distinctBy { it.imdb }.take(80) to directed.distinctBy { it.imdb }.take(80)
    }

    /** A title made plain for comparing with the provider's: "EN - The Terminal (2004) 4K" and "The Terminal" are the same. */
    fun plain(name: String): String =
        name.lowercase()
            .replace(Regex("\\(\\d{4}\\)|\\[[^\\]]*]"), " ")
            .replace(Regex("^[a-z]{2,3}\\s*[-:|]\\s*"), "")
            .replace(Regex("\\b(4k|uhd|fhd|hd|sd)\\b"), " ")
            .replace("&", "and")
            .replace(Regex("[^a-z0-9]"), "")
}

/** People kept as favourites (Kevin, 18 December 2026): listed at the top of Search, a tap opens their sheet. */
object FavouritePeople {
    /** Goes up by one each time the list changes, so the screens can follow. */
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: android.content.Context) =
        context.applicationContext.getSharedPreferences(Profiles.scoped(context, "people"), android.content.Context.MODE_PRIVATE)

    fun all(context: android.content.Context): List<Credits.Person> = read(prefs(context).getString("list", "").orEmpty())

    fun has(context: android.content.Context, id: String): Boolean = all(context).any { it.id == id }

    /** Kept when not kept yet, let go when it is. True when it is kept now. */
    fun toggle(context: android.content.Context, p: Credits.Person): Boolean {
        val now = all(context)
        val kept = now.none { it.id == p.id }
        val list = if (kept) listOf(p) + now else now.filter { it.id != p.id }
        prefs(context).edit().putString("list", write(list)).apply()
        changes++
        return kept
    }

    internal fun write(list: List<Credits.Person>): String =
        com.google.gson.JsonArray().apply {
            list.forEach { p ->
                add(com.google.gson.JsonObject().apply { addProperty("id", p.id); addProperty("name", p.name); addProperty("about", p.about); addProperty("photo", p.photo) })
            }
        }.toString()

    internal fun read(text: String): List<Credits.Person> =
        runCatching {
            JsonParser.parseString(text).asJsonArray.mapNotNull { e ->
                val o = e.asJsonObject
                val id = o.get("id")?.asString ?: return@mapNotNull null
                Credits.Person(id, o.get("name")?.asString.orEmpty(), o.get("about")?.asString.orEmpty(), o.get("photo")?.asString.orEmpty())
            }
        }.getOrDefault(emptyList())
}
