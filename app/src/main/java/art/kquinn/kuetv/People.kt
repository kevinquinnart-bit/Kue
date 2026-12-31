// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * Films an actor was in, or a director made, from Wikidata: the free, open knowledge base behind Wikipedia. No account
 * or key is needed. Each film comes with the number add-ons know it by (its IMDb number), so one that isn't in the
 * provider's list can still be played from the add-ons.
 */
object Credits {
    /** One person in a series' cast, as TVmaze has them: their name, who they play, and TVmaze's number for them. */
    class Role(val person: String, val character: String, val personId: Int, val photo: String = "")

    /**
     * A series someone was in: its name, first year, IMDb number (empty when TVmaze doesn't have one) and its kinds
     * (Drama, Comedy…).
     */
    class Series(
        val name: String,
        val year: Int?,
        val imdb: String,
        val poster: String,
        val genres: List<String> = emptyList(),
    )

    private const val TVMAZE = "https://api.tvmaze.com"

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("TVmaze answered " + r.code) else r.body.string()
        }

    /**
     * The cast of a series, from TVmaze (free, no account): found by its IMDb number when that is known, otherwise by
     * its name. Empty when TVmaze doesn't have it. Blocks; call off the main thread.
     */
    fun seriesCast(name: String, imdb: String?): List<Role> {
        val showId =
            (if (!imdb.isNullOrBlank())
                runCatching {
                    JsonParser.parseString(get("$TVMAZE/lookup/shows?imdb=$imdb")).asJsonObject.get("id").asInt
                }
                    .getOrNull()
            else null)
                ?: runCatching {
                    JsonParser.parseString(get("$TVMAZE/singlesearch/shows?q=" + URLEncoder.encode(name, "UTF-8")))
                        .asJsonObject
                        .get("id")
                        .asInt
                }
                    .getOrNull()
                ?: return emptyList()
        return JsonParser.parseString(get("$TVMAZE/shows/$showId/cast"))
            .asJsonArray
            .mapNotNull { e ->
                runCatching {
                    val o = e.asJsonObject
                    val person = o.getAsJsonObject("person")
                    Role(
                        person.get("name").asString,
                        o.getAsJsonObject("character")?.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                        person.get("id").asInt,
                        // TVmaze's own photo of them, in the same answer.
                        person
                            .getAsJsonObject("image")
                            ?.get("medium")
                            ?.takeIf { it.isJsonPrimitive }
                            ?.asString
                            .orEmpty()
                            .replace("http://", "https://"),
                    )
                }
                    .getOrNull()
            }
            .distinctBy { it.personId }
            .take(10)
    }

    /** The series a person (by TVmaze's number) has been in, newest first. Blocks; call off the main thread. */
    fun seriesOf(personId: Int): List<Series> =
        JsonParser.parseString(get("$TVMAZE/people/$personId/castcredits?embed=show"))
            .asJsonArray
            .mapNotNull { e ->
                runCatching {
                    val show = e.asJsonObject.getAsJsonObject("_embedded").getAsJsonObject("show")
                    Series(
                        show.get("name").asString,
                        show.get("premiered")?.takeIf { it.isJsonPrimitive }?.asString?.take(4)?.toIntOrNull(),
                        show
                            .getAsJsonObject("externals")
                            ?.get("imdb")
                            ?.takeIf { it.isJsonPrimitive }
                            ?.asString
                            .orEmpty(),
                        show.getAsJsonObject("image")?.get("medium")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty(),
                        // TVmaze's own kinds for the series, so a person's series can be picked by kind.
                        genreBuckets(
                            show
                                .getAsJsonArray("genres")
                                ?.mapNotNull { g -> g.takeIf { it.isJsonPrimitive }?.asString }
                                .orEmpty()
                        ),
                    )
                }
                    .getOrNull()
            }
            .distinctBy { it.name }
            .sortedByDescending { it.year ?: 0 }

    /** A film someone was in or made: its title, IMDb number, year, and its kinds (Drama, Comedy…), plain words. */
    class Film(
        val title: String,
        val imdb: String,
        val year: Int?,
        val genres: List<String> = emptyList(),
        val item: String = "",
    )

    private val spaces = Regex("\\s+")
    /** How Wikidata numbers its items. */
    internal val itemNumber = Regex("Q\\d+")

    /**
     * A film's or series' kinds as plain words, so a person's films can be picked by kind. Wikidata says
     * "comedy-drama", "romantic comedy", "science fiction film"…; each goes to the plain kinds in it ("comedy-drama" is
     * Comedy and Drama). A kind not known here keeps its own name. In a fixed order, each once.
     */
    fun genreBuckets(labels: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in labels) {
            val g = raw.lowercase().replace('-', ' ').replace(spaces, " ").trim()
            if (g.isEmpty()) continue
            val hits = kindPatterns.filter { (_, words) -> words.any { it.containsMatchIn(g) } }.map { it.first }
            if (hits.isNotEmpty()) out += hits
            else
                out +=
                    g.removeSuffix(" film")
                        .removeSuffix(" television series")
                        .removeSuffix(" series")
                        .trim()
                        .replaceFirstChar { it.uppercase() }
        }
        return kindOrder.filter { it in out } + out.filter { it !in kindOrder }
    }

    private val kinds =
        listOf(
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
    fun fitsKind(genres: List<String>, picked: String?): Boolean =
        when (picked) {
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
     * through Commons on the way). Its folder is made from the file name's MD5, as Wikimedia lays them out. Photos
     * (.jpg, .jpeg, .png) get a 330-wide copy, a size Wikimedia keeps ready; anything else goes by Commons.
     */
    fun photoUrl(file: String): String {
        val name = file.trim().replace(' ', '_')
        val enc = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("jpg", "jpeg", "png"))
            return "https://commons.wikimedia.org/wiki/Special:FilePath/$enc?width=330"
        val md5 =
            MessageDigest.getInstance("MD5").digest(name.toByteArray(Charsets.UTF_8)).joinToString("") {
                "%02x".format(it)
            }
        return "https://upload.wikimedia.org/wikipedia/commons/thumb/${md5[0]}/${md5.substring(0, 2)}/$enc/330px-$enc"
    }

    /**
     * Someone in films, as Wikidata knows them: its number for them, their name, what they are, and a photo when there
     * is one.
     */
    class Person(val id: String, val name: String, val about: String, val photo: String, val fame: Int = 0)

    private val screenWork =
        Regex(
            "actor|actress|director|film ?maker|comedian|screenwriter|performer|presenter|entertainer",
            RegexOption.IGNORE_CASE,
        )

    /**
     * The person a search is for, when it names someone in films. Wikidata's own name search, which doesn't mind
     * capitals; only someone described as an actor, director and the like counts. Null when the words aren't such a
     * person. Blocks; call off the main thread.
     */
    fun findPerson(text: String): Person? {
        val asked = text.trim()
        if (asked.length < 4) return null
        val url =
            "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=7&search=" +
                URLEncoder.encode(asked, "UTF-8")
        val found = JsonParser.parseString(wiki(url)).asJsonObject.getAsJsonArray("search") ?: return null
        val hit =
            found
                .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                .firstOrNull { o ->
                    val about = o.get("description")?.asString.orEmpty()
                    screenWork.containsMatchIn(about) && plain(o.get("label")?.asString.orEmpty()) == plain(asked)
                } ?: return null
        val id = hit.get("id").asString
        val photo = runCatching {
            val claims =
                JsonParser.parseString(
                        wiki("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims&ids=$id")
                    )
                    .asJsonObject
                    .getAsJsonObject("entities")
                    .getAsJsonObject(id)
                    .getAsJsonObject("claims")
            val file =
                claims
                    .getAsJsonArray("P18")
                    ?.get(0)
                    ?.asJsonObject
                    ?.getAsJsonObject("mainsnak")
                    ?.getAsJsonObject("datavalue")
                    ?.get("value")
                    ?.asString
            if (file.isNullOrBlank()) "" else photoUrl(file)
        }
            .getOrDefault("")
        return Person(id, hit.get("label")?.asString ?: asked, hit.get("description")?.asString.orEmpty(), photo)
    }

    /**
     * People in films whose name fits what has been typed so far, best first. Each typed word only has to start a word
     * of their name, so "tom hank" and "hanks" both find them.
     *
     * Two searches together. Wikidata's name search only matches the start of a name, so it finds Cameron Diaz but not
     * James Cameron; its word search finds a name's words anywhere, kept to people whose work is film or TV. Their
     * answers are taken in turn, then one look-up gives every one's name, what they are and photo. Blocks; call off the
     * main thread.
     */
    fun findPeople(text: String, most: Int = 8): List<Person> {
        val asked = text.trim()
        if (asked.length < 3) return emptyList()
        val q = URLEncoder.encode(asked, "UTF-8")
        // Both searches at once: one after the other was slow.
        val startJob = CompletableFuture.supplyAsync {
            runCatching {
                    pickPeople(
                        wiki(
                            "https://www.wikidata.org/w/api.php?action=wbsearchentities&format=json&language=en&uselang=en&type=item&limit=20&search=$q"
                        ),
                        asked,
                    )
                }
                .getOrDefault(emptyList())
        }
        val wordsJob = CompletableFuture.supplyAsync {
            runCatching {
                    val filter =
                        URLEncoder.encode(" haswbstatement:" + screenJobs.joinToString("|") { "P106=$it" }, "UTF-8")
                    searchIds(
                        wiki(
                            "https://www.wikidata.org/w/api.php?action=query&list=search&format=json&srnamespace=0&srlimit=15&srsearch=$q$filter"
                        )
                    )
                }
                .getOrDefault(emptyList())
        }
        val byStart = startJob.get(30, TimeUnit.SECONDS)
        val ids = takeInTurn(byStart.map { it.id }, wordsJob.get(30, TimeUnit.SECONDS)).take(most * 2)
        if (ids.isEmpty()) return emptyList()
        // One small question for all of them: name, what they are, photo, and how many Wikipedias have a page on them
        // (how well known they are, so the best guess goes first). The whole Wikidata entries were large and slow.
        val read = runCatching {
            val query =
                """
                SELECT ?item ?label ?about ?pic ?links WHERE {
                  VALUES ?item { ${ids.joinToString(" ") { "wd:$it" }} }
                  ${Credits.named("?item", "?label")}
                  OPTIONAL { ?item schema:description ?about . FILTER(LANG(?about) = "en") }
                  OPTIONAL { ?item wdt:P18 ?pic }
                  OPTIONAL { ?item wikibase:sitelinks ?links }
                }
            """
                    .trimIndent()
            readPeople(sparql(query), ids, asked)
        }
            .getOrNull()
        // The look-up failed: those from the name search, as they came, without photos.
        return rankPeople(read ?: byStart, asked).take(most)
    }

    /**
     * The words in a question to Wikidata that put [item]'s name in [name]: the English one, else the one it keeps for
     * every language, where it now has the names that are the same in all of them (Moana, Keanu Reeves).
     */
    internal fun named(item: String, name: String): String =
        "OPTIONAL { $item rdfs:label ${name}En . FILTER(LANG(${name}En) = \"en\") } " +
            "OPTIONAL { $item rdfs:label ${name}Any . FILTER(LANG(${name}Any) = \"mul\") } " +
            "BIND(COALESCE(${name}En, ${name}Any) AS $name) FILTER(BOUND($name))"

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

    /**
     * Best guesses first: their whole name typed, then every typed word a whole word of their name ("cameron" is all of
     * Cameron in James Cameron, only the start of Cameroni), then the best known. Otherwise as found.
     */
    internal fun rankPeople(people: List<Person>, asked: String): List<Person> {
        val words = nameWords(asked)
        return people
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<Person>> { (_, p) ->
                        val theirs = nameWords(p.name)
                        (if (theirs == words) 2 else 0) + (if (words.all { it in theirs }) 1 else 0)
                    }
                    .thenByDescending { it.value.fame }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    /** Whether every typed word is a whole word of [name]: the words name this person, not just start their name. */
    fun namesAll(name: String, asked: String): Boolean {
        val words = nameWords(asked)
        val theirs = nameWords(name)
        return words.isNotEmpty() && words.all { it in theirs }
    }

    /**
     * Wikidata's work for people in film and TV: actor, film actor, TV actor, film director, screenwriter, film
     * producer, comedian.
     */
    private val screenJobs = listOf("Q33999", "Q10800557", "Q10798782", "Q2526255", "Q28389", "Q3282637", "Q245068")

    /** The items in Wikidata's word search answer, best first. */
    internal fun searchIds(answer: String): List<String> =
        JsonParser.parseString(answer)
            .asJsonObject
            .getAsJsonObject("query")
            ?.getAsJsonArray("search")
            ?.mapNotNull {
                runCatching { it.asJsonObject.get("title").asString }.getOrNull()?.takeIf { t -> itemNumber.matches(t) }
            }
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
     * People from Wikidata's answer about [ids], in that order: only those in film or TV work, and whose name each
     * typed word starts a word of (the word search also matches other names they go by, and what they are).
     */
    internal fun readPeople(answer: String, ids: List<String>, asked: String): List<Person> {
        val words = nameWords(asked)
        val rows = JsonParser.parseString(answer).asJsonObject.getAsJsonObject("results").getAsJsonArray("bindings")
        val byId = LinkedHashMap<String, Person>()
        for (row in rows) {
            val o = row.asJsonObject
            val value: (String) -> String? = { k -> o.getAsJsonObject(k)?.get("value")?.asString }
            val id = value("item")?.substringAfterLast('/') ?: continue
            val label = value("label") ?: continue
            val about = value("about").orEmpty()
            val theirs = nameWords(label)
            if (id in byId || !screenWork.containsMatchIn(about) || !words.all { w -> theirs.any { it.startsWith(w) } })
                continue
            // Wikidata gives the photo as Commons' address for it; its file name is the end of that address.
            val file =
                value("pic")?.substringAfterLast('/')?.let {
                    runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrNull()
                }
            byId[id] =
                Person(
                    id,
                    label,
                    about,
                    if (file.isNullOrBlank()) "" else photoUrl(file),
                    value("links")?.toIntOrNull() ?: 0,
                )
        }
        return ids.mapNotNull { byId[it] }
    }

    /** From Wikidata's name search: the people in films whose name each typed word starts a word of, in its order. */
    internal fun pickPeople(answer: String, asked: String): List<Person> {
        val words = nameWords(asked)
        if (words.isEmpty()) return emptyList()
        val found = JsonParser.parseString(answer).asJsonObject.getAsJsonArray("search") ?: return emptyList()
        return found
            .mapNotNull { e ->
                val o = runCatching { e.asJsonObject }.getOrNull() ?: return@mapNotNull null
                val label = o.get("label")?.asString.orEmpty()
                val about = o.get("description")?.asString.orEmpty()
                val theirs = nameWords(label)
                if (!screenWork.containsMatchIn(about) || !words.all { w -> theirs.any { it.startsWith(w) } })
                    return@mapNotNull null
                Person(o.get("id")?.asString ?: return@mapNotNull null, label, about, "")
            }
            .distinctBy { it.id }
    }

    private val accents = Regex("\\p{M}+")
    private val betweenWords = Regex("[^a-z0-9]+")

    /** A name's words, lower case, without accents or marks: "Penélope Cruz" is "penelope", "cruz". */
    internal fun nameWords(name: String): List<String> =
        Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(accents, "")
            .lowercase()
            .replace(betweenWords, " ")
            .trim()
            .split(' ')
            .filter { it.isNotBlank() }

    private fun wiki(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Wikidata answered " + r.code) else r.body.string()
        }

    /**
     * The films the person with Wikidata number [id] was in, and the ones they directed, newest first, at most 80 of
     * each. One question to Wikidata for both. Their kinds come after, from [withGenres]: asked in the same question,
     * the answer for someone with many films takes too long to come. Blocks; call off the main thread.
     */
    fun filmsOf(id: String): Pair<List<Film>, List<Film>> {
        if (!itemNumber.matches(id)) return emptyList<Film>() to emptyList()
        // Kept once found, so a person looked for ahead (the best guess in Search) opens at once.
        filmsKept[id]?.let {
            return it
        }
        val query =
            """
            SELECT ?role ?film ?imdb ?title (MIN(?date) AS ?first) WHERE {
              VALUES (?prop ?role) { (wdt:P161 "acted") (wdt:P57 "directed") }
              ?film ?prop wd:$id ; wdt:P31 wd:Q11424 ; wdt:P345 ?imdb .
              ${Credits.named("?film", "?title")}
              OPTIONAL { ?film wdt:P577 ?date }
            } GROUP BY ?role ?film ?imdb ?title ORDER BY DESC(?first) LIMIT 160
        """
                .trimIndent()
        return parseFilms(sparql(query)).also {
            if (it.first.isNotEmpty() || it.second.isNotEmpty()) filmsKept[id] = it
        }
    }

    /**
     * The same films with their kinds (Drama, Comedy…), in one small question about just those films. Kept with the
     * person's films. Blocks; call off the main thread.
     */
    fun withGenres(id: String, lists: Pair<List<Film>, List<Film>>): Pair<List<Film>, List<Film>> {
        val items = (lists.first + lists.second).map { it.item }.filter { itemNumber.matches(it) }.distinct()
        if (items.isEmpty() || (lists.first + lists.second).all { it.genres.isNotEmpty() }) return lists
        val query =
            """
            SELECT ?film (GROUP_CONCAT(DISTINCT ?gl; separator="|") AS ?genres) WHERE {
              VALUES ?film { ${items.joinToString(" ") { "wd:$it" }} }
              ?film wdt:P136 ?g . ${Credits.named("?g", "?gl")}
            } GROUP BY ?film
        """
                .trimIndent()
        val kinds = parseGenres(sparql(query))
        val add: (Film) -> Film = { f -> kinds[f.item]?.let { Film(f.title, f.imdb, f.year, it, f.item) } ?: f }
        return (lists.first.map(add) to lists.second.map(add)).also { filmsKept[id] = it }
    }

    /** Wikidata's answer to [withGenres], read: each film's kinds, plain, by its Wikidata number. */
    internal fun parseGenres(text: String): Map<String, List<String>> =
        JsonParser.parseString(text)
            .asJsonObject
            .getAsJsonObject("results")
            .getAsJsonArray("bindings")
            .mapNotNull { row ->
                val o = row.asJsonObject
                val film =
                    o.getAsJsonObject("film")?.get("value")?.asString?.substringAfterLast('/') ?: return@mapNotNull null
                film to genreBuckets(o.getAsJsonObject("genres")?.get("value")?.asString.orEmpty().split('|'))
            }
            .toMap()

    private val filmsKept = ConcurrentHashMap<String, Pair<List<Film>, List<Film>>>()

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
            val film =
                Film(
                    value("title").orEmpty(),
                    imdb,
                    value("first")?.take(4)?.toIntOrNull(),
                    genres,
                    value("film")?.substringAfterLast('/').orEmpty(),
                )
            if (value("role") == "directed") directed += film else acted += film
        }
        return acted.distinctBy { it.imdb }.take(80) to directed.distinctBy { it.imdb }.take(80)
    }

    private val yearOrTag = Regex("\\(\\d{4}\\)|\\[[^\\]]*]")
    private val country = Regex("^[a-z]{2,3}\\s*[-:|]\\s*")
    private val quality = Regex("\\b(4k|uhd|fhd|hd|sd)\\b")
    private val notInWords = Regex("[^a-z0-9]")

    /**
     * A title made plain for comparing with the provider's: "EN - The Terminal (2004) 4K" and "The Terminal" are the
     * same.
     */
    fun plain(name: String): String =
        name
            .lowercase()
            .replace(yearOrTag, " ")
            .replace(country, "")
            .replace(quality, " ")
            .replace("&", "and")
            .replace(notInWords, "")
}

/** People kept as favourites: listed at the top of Search, a tap opens their sheet. */
object FavouritePeople {
    /** Goes up by one each time the list changes, so the screens can follow. */
    var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(
            Profiles.scoped(context, "people"),
            Context.MODE_PRIVATE,
        )

    fun all(context: Context): List<Credits.Person> = read(prefs(context).getString("list", "").orEmpty())

    fun has(context: Context, id: String): Boolean = all(context).any { it.id == id }

    /** Kept when not kept yet, let go when it is. True when it is kept now. */
    fun toggle(context: Context, p: Credits.Person): Boolean {
        val now = all(context)
        val kept = now.none { it.id == p.id }
        val list = if (kept) listOf(p) + now else now.filter { it.id != p.id }
        prefs(context).edit().putString("list", write(list)).apply()
        changes++
        return kept
    }

    internal fun write(list: List<Credits.Person>): String =
        JsonArray()
            .apply {
                list.forEach { p ->
                    add(
                        JsonObject().apply {
                            addProperty("id", p.id)
                            addProperty("name", p.name)
                            addProperty("about", p.about)
                            addProperty("photo", p.photo)
                        }
                    )
                }
            }
            .toString()

    internal fun read(text: String): List<Credits.Person> = runCatching {
        JsonParser.parseString(text).asJsonArray.mapNotNull { e ->
            val o = e.asJsonObject
            val id = o.get("id")?.asString ?: return@mapNotNull null
            Credits.Person(
                id,
                o.get("name")?.asString.orEmpty(),
                o.get("about")?.asString.orEmpty(),
                o.get("photo")?.asString.orEmpty(),
            )
        }
    }
        .getOrDefault(emptyList())
}
