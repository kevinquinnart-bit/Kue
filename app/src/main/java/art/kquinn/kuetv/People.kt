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

    /** A series someone was in: its name, first year, IMDb number (empty when TVmaze doesn't have one) and its kinds (Drama, Comedy…). */
    class Series(val name: String, val year: Int?, val imdb: String, val poster: String, val genres: List<String> = emptyList())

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
                    // TVmaze's own kinds for the series, so a person's series can be picked by kind (Kevin, 20 December 2026).
                    genreBuckets(show.getAsJsonArray("genres")?.mapNotNull { g -> g.takeIf { it.isJsonPrimitive }?.asString }.orEmpty()),
                )
            }.getOrNull()
        }.distinctBy { it.name }.sortedByDescending { it.year ?: 0 }

    /** A film someone was in or made: its title, IMDb number, year, and its kinds (Drama, Comedy…), plain words. */
    class Film(val title: String, val imdb: String, val year: Int?, val genres: List<String> = emptyList())

    /**
     * A film's or series' kinds as plain words, so a person's films can be picked by kind (Kevin, 20 December 2026:
     * "looking for straight serious acting films by Jim Carrey instead of funny ones"). Wikidata says "comedy-drama",
     * "romantic comedy", "science fiction film"…; each goes to the plain kinds in it ("comedy-drama" is Comedy and
     * Drama). A kind not known here keeps its own name. In a fixed order, each once.
     */
    fun genreBuckets(labels: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in labels) {
            val g = raw.lowercase().replace('-', ' ').replace(Regex("\\s+"), " ").trim()
            if (g.isEmpty()) continue
            val hits = kindPatterns.filter { (_, words) -> words.any { it.containsMatchIn(g) } }.map { it.first }
            if (hits.isNotEmpty()) out += hits
            else out += g.removeSuffix(" film").removeSuffix(" television series").removeSuffix(" series").trim().replaceFirstChar { it.uppercase() }
        }
        return kindOrder.filter { it in out } + out.filter { it !in kindOrder }
    }

    private val kinds = listOf(
        "Drama" to listOf("drama", "dramedy", "melodrama", "tragedy"),
        "Comedy" to listOf("comed", "dramedy", "satir", "parody", "spoof", "slapstick", "sitcom", "mockumentary"),
        "Action" to listOf("action", "martial arts", "superhero", "disaster"),
        "Adventure" to listOf("adventure", "swashbuckl"),
        "Thriller" to listOf("thriller", "suspense", "espionage", "spy"),
        "Crime" to listOf("crime", "gangster", "heist", "noir", "detective", "police"),
        "Mystery" to listOf("mystery", "whodunit"),
        "Horror" to listOf("horror", "slasher", "zombie"),
        "Science fiction" to listOf("science fiction", "sci fi", "cyberpunk", "space opera", "dystopia"),
        "Fantasy" to listOf("fantasy"),
        "Romance" to listOf("romance", "romantic"),
        "War" to listOf("war\\b", "military"),
        "Western" to listOf("western"),
        "History" to listOf("histor", "period"),
        "Biography" to listOf("biograph", "biopic"),
        "Animation" to listOf("animat", "anime", "cartoon"),
        "Family" to listOf("family", "children", "kids"),
        "Music" to listOf("music"),
        "Sport" to listOf("sport"),
        "Documentary" to listOf("documentar"),
    )
    /** The pick that keeps out anything listed as a comedy: serious films only. */
    const val NOT_COMEDY = "Not comedy"

    /** Whether something of [genres] fits the kind picked: everything when none is picked. */
    fun fitsKind(genres: List<String>, picked: String?): Boolean = when (picked) {
        null -> true
        NOT_COMEDY -> genres.isNotEmpty() && "Comedy" !in genres
        else -> picked in genres
    }

    /**
     * The kinds to pick from for a list, the commonest first, each with how many it has; "Not comedy" after them when
     * there are both comedies and other films with kinds listed. At most [most] kinds.
     */
    fun kindsIn(lists: List<List<String>>, most: Int = 10): List<Pair<String, Int>> {
        val counts = LinkedHashMap<String, Int>()
        lists.forEach { g -> g.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val top = counts.entries.sortedByDescending { it.value }.take(most).map { it.key to it.value }
        val serious = lists.count { fitsKind(it, NOT_COMEDY) }
        return if ((counts["Comedy"] ?: 0) > 0 && serious > 0) top + (NOT_COMEDY to serious) else top
    }

    private val kindOrder = kinds.map { it.first }
    private val kindPatterns = kinds.map { (k, words) -> k to words.map { Regex("\\b$it") } }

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
     * start a word of their name, so "tom hank" and "hanks" both find him.
     *
     * Two searches together (Kevin, 20 December 2026: "Cameron" didn't find James Cameron). Wikidata's name search only
     * matches the start of a name, so it finds Cameron Diaz but not James Cameron; its word search finds a name's words
     * anywhere, kept to people whose work is film or TV. Their answers are taken in turn, then one look-up gives every
     * one's name, what they are and photo. Blocks; call off the main thread.
     */
    fun findPeople(text: String, most: Int = 8): List<Person> {
        val asked = text.trim()
        if (asked.length < 3) return emptyList()
        val q = URLEncoder.encode(asked, "UTF-8")
        val byStart = runCatching {
            pickPeople(wiki("https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=20&search=$q"), asked)
        }.getOrDefault(emptyList())
        val byWords = runCatching {
            val filter = URLEncoder.encode(" haswbstatement:" + screenJobs.joinToString("|") { "P106=$it" }, "UTF-8")
            searchIds(wiki("https://www.wikidata.org/w/api.php?action=query&list=search&format=json&srnamespace=0&srlimit=15&srsearch=$q$filter"))
        }.getOrDefault(emptyList())
        val ids = takeInTurn(byStart.map { it.id }, byWords).take(most * 2)
        if (ids.isEmpty()) return emptyList()
        val read = runCatching {
            readPeople(wiki("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=labels|descriptions|claims&languages=en&ids=" + ids.joinToString("|")), ids, asked)
        }.getOrNull()
        // The look-up failed: those from the name search, as they came, without photos.
        return (read ?: byStart).take(most)
    }

    /** Wikidata's work for people in film and TV: actor, film actor, TV actor, film director, screenwriter, film producer, comedian. */
    private val screenJobs = listOf("Q33999", "Q10800557", "Q10798782", "Q2526255", "Q28389", "Q3282637", "Q245068")

    /** The items in Wikidata's word search answer, best first. */
    internal fun searchIds(answer: String): List<String> =
        JsonParser.parseString(answer).asJsonObject.getAsJsonObject("query")?.getAsJsonArray("search")
            ?.mapNotNull { runCatching { it.asJsonObject.get("title").asString }.getOrNull()?.takeIf { t -> Regex("Q\\d+").matches(t) } }
            .orEmpty()

    /** Two lists taken one from each in turn, each item once: [a]'s first, [b]'s first, [a]'s second… */
    internal fun takeInTurn(a: List<String>, b: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let { out += it }
            b.getOrNull(i)?.let { out += it }
        }
        return out.toList()
    }

    /**
     * People from Wikidata's look-up of [ids], in that order: only those in film or TV work, and whose name each typed
     * word starts a word of (the word search also matches other names they go by, and what they are).
     */
    internal fun readPeople(answer: String, ids: List<String>, asked: String): List<Person> {
        val words = nameWords(asked)
        val entities = JsonParser.parseString(answer).asJsonObject.getAsJsonObject("entities") ?: return emptyList()
        return ids.mapNotNull { id ->
            val e = runCatching { entities.getAsJsonObject(id) }.getOrNull() ?: return@mapNotNull null
            val label = runCatching { e.getAsJsonObject("labels").getAsJsonObject("en").get("value").asString }.getOrNull() ?: return@mapNotNull null
            val about = runCatching { e.getAsJsonObject("descriptions").getAsJsonObject("en").get("value").asString }.getOrDefault("")
            val theirs = nameWords(label)
            if (!screenWork.containsMatchIn(about) || !words.all { w -> theirs.any { it.startsWith(w) } }) return@mapNotNull null
            val file = runCatching {
                e.getAsJsonObject("claims").getAsJsonArray("P18")?.get(0)?.asJsonObject?.getAsJsonObject("mainsnak")?.getAsJsonObject("datavalue")?.get("value")?.asString
            }.getOrNull()
            Person(id, label, about, if (file.isNullOrBlank()) "" else photoUrl(file))
        }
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
            SELECT ?role ?imdb ?title (MIN(?date) AS ?first) (GROUP_CONCAT(DISTINCT ?gl; separator="|") AS ?genres) WHERE {
              VALUES (?prop ?role) { (wdt:P161 "acted") (wdt:P57 "directed") }
              ?film ?prop wd:$id ; wdt:P31 wd:Q11424 ; wdt:P345 ?imdb .
              ?film rdfs:label ?title . FILTER(LANG(?title) = "en")
              OPTIONAL { ?film wdt:P577 ?date }
              OPTIONAL { ?film wdt:P136 ?g . ?g rdfs:label ?gl . FILTER(LANG(?gl) = "en") }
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
            val genres = genreBuckets(value("genres").orEmpty().split('|'))
            val film = Film(value("title").orEmpty(), imdb, value("first")?.take(4)?.toIntOrNull(), genres)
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
