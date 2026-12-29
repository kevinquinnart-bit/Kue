// v2026.12.29
package art.kquinn.kuetv

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** A problem with an add-on the user can read on screen. */
open class AddOnProblem(message: String) : Exception(message)

/** One add-on the user has added: where it answers, its name, and what it can be asked for. */
data class AddOn(
    val base: String,
    val name: String,
    val streams: Boolean,
    val subtitles: Boolean,
    /** The lists of films and series it offers to browse, each written "type|id|name". */
    val catalogues: List<String> = emptyList(),
) {
    fun toJson(): String =
        JsonObject()
            .apply {
                addProperty("base", base)
                addProperty("name", name)
                addProperty("streams", streams)
                addProperty("subtitles", subtitles)
                add("catalogues", JsonArray().apply { catalogues.forEach { add(it) } })
            }
            .toString()

    companion object {
        fun fromJson(text: String): AddOn? = runCatching {
            val o = JsonParser.parseString(text).asJsonObject
            AddOn(
                o.get("base").asString,
                o.get("name").asString,
                o.get("streams").asBoolean,
                o.get("subtitles").asBoolean,
                // One kept by an older version has none noted yet.
                o.get("catalogues")?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString }.orEmpty(),
            )
        }
            .getOrNull()
    }
}

/** A list of films or series to browse, from the film index or an add-on. [type] is "movie" or "series". */
data class Catalogue(val base: String, val type: String, val id: String, val name: String, val from: String) {
    /** What it is known by as a category in Films or Series. */
    val key: String
        get() = PREFIX + base + "|" + type + "|" + id

    companion object {
        const val PREFIX = "cat:"
    }
}

/** One film or series in a catalogue. [id] is the number add-ons know it by. */
data class CatItem(val id: String, val type: String, val name: String, val poster: String, val about: About)

/**
 * What the add-ons gave for a film or episode: its streams, and a subtitle file from a subtitle add-on, if one had it.
 */
class Search(val streams: List<Stream>, val subtitle: String? = null)

/**
 * Add-ons, of the kind made for Stremio: small web services the user adds by a link. Asked about a film or an episode,
 * an add-on answers with places it can be played from. KueTV comes with none.
 *
 * The films and series are the ones already in the provider's lists. To ask an add-on about one, its name is first
 * looked up in a public film index to get the number add-ons know it by.
 */
object AddOns {
    /** The public film and series index, searched by name. */
    var index = "https://v3-cinemeta.strem.io"

    /** The most streams worth lining up for one film; each that fails costs the viewer a wait. */
    const val MOST = 8

    private val http: OkHttpClient by lazy { Provider.http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build() }
    private val ids = HashMap<String, String>()

    private fun fetch(url: String): JsonObject? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", Provider.USER_AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) null else JsonParser.parseString(r.body.string()).asJsonObject
        }
    }
        .getOrNull()

    private fun JsonObject.text(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.list(name: String): List<JsonElement> =
        get(name)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()

    private fun JsonObject.inner(name: String): JsonObject? = get(name)?.takeIf { it.isJsonObject }?.asJsonObject

    // Adding one

    /** The link as typed or pasted, made into the address of the add-on's description. */
    fun tidyLink(typed: String): String {
        var link = typed.trim()
        if (link.startsWith("stremio://", ignoreCase = true)) link = "https://" + link.substring(10)
        if (!link.startsWith("http://", ignoreCase = true) && !link.startsWith("https://", ignoreCase = true))
            link = "https://$link"
        if (!link.substringBefore('?').endsWith("/manifest.json"))
            link = link.substringBefore('?').trimEnd('/') + "/manifest.json"
        return link
    }

    /** Reads an add-on from its link. Call off the main thread. */
    fun read(typed: String): AddOn {
        if (typed.isBlank()) throw AddOnProblem("Paste the add-on's link first.")
        val link = tidyLink(typed)
        val o = fetch(link) ?: throw AddOnProblem("That link didn't answer like an add-on. Check it and try again.")
        return fromManifest(link, o)
    }

    /** An add-on from its description, already fetched (from its link, or from a Stremio account). */
    fun fromManifest(link: String, o: JsonObject): AddOn {
        val offers =
            o.list("resources").map { r ->
                if (r.isJsonObject) r.asJsonObject.text("name") else runCatching { r.asString }.getOrDefault("")
            }
        val streams = "stream" in offers
        val subtitles = "subtitles" in offers
        val catalogues = readCatalogues(o)
        if (!streams && !subtitles && catalogues.isEmpty())
            throw AddOnProblem("That add-on has no streams or subtitles, so KueTV has no use for it.")
        val base = link.substringBefore('?').removeSuffix("/manifest.json")
        return AddOn(
            base,
            o.text("name").ifBlank { base.substringAfter("://").substringBefore('/') },
            streams,
            subtitles,
            catalogues,
        )
    }

    // Catalogues

    /**
     * The lists of films and series an add-on's description offers, each as "type|id|name". Ones that only answer a
     * search, or need something chosen first (a genre, say), are left out.
     */
    fun readCatalogues(manifest: JsonObject): List<String> =
        manifest
            .list("catalogs")
            .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
            .mapNotNull { c ->
                val type = c.text("type")
                val id = c.text("id")
                val needed =
                    c.list("extraRequired").map { runCatching { it.asString }.getOrDefault("") } +
                        c.list("extra")
                            .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                            .filter {
                                it.get("isRequired")?.let { r -> runCatching { r.asBoolean }.getOrDefault(false) } ==
                                    true
                            }
                            .map { it.text("name") }
                // Films, series, and TV channels ("tv"), which go into Live TV.
                if ((type != "movie" && type != "series" && type != "tv") || id.isBlank() || needed.isNotEmpty()) null
                else type + "|" + id + "|" + c.text("name").ifBlank { id }.replace("|", " ")
            }
            .distinct()

    @Volatile private var indexCatalogues: List<Catalogue>? = null

    /** One of an add-on's catalogues, as it is kept ("type|id|name"), ready to ask for. */
    fun catalogueOf(addOn: AddOn, written: String): Catalogue? = toCatalogue(addOn.base, written, addOn.name)

    private fun toCatalogue(base: String, written: String, from: String): Catalogue? {
        val p = written.split("|", limit = 3)
        return if (p.size < 3) null else Catalogue(base, p[0], p[1], p[2], from)
    }

    /**
     * Every list of films and series there is to browse: the film index's own, then each add-on's. Call off the main
     * thread.
     */
    fun catalogues(addOns: List<AddOn>): List<Catalogue> {
        val own =
            indexCatalogues
                ?: fetch("$index/manifest.json")
                    ?.let { m -> readCatalogues(m).mapNotNull { toCatalogue(index, it, "") } }
                    ?.also { indexCatalogues = it }
                ?: emptyList()
        return (own +
                addOns
                    .filter { it.base != index }
                    .flatMap { a -> a.catalogues.mapNotNull { toCatalogue(a.base, it, a.name) } })
            .also { lastCatalogues = it }
    }

    /** What [catalogues] last found, so a screen coming back has them at once. */
    @Volatile
    var lastCatalogues: List<Catalogue> = emptyList()
        private set

    private val figures = Regex("\\d+")

    private fun item(type: String, m: JsonObject): CatItem? {
        val id = m.text("id")
        val name = m.text("name")
        if (id.isBlank() || name.isBlank()) return null
        val genres =
            (m.list("genres").ifEmpty { m.list("genre") })
                .mapNotNull { runCatching { it.asString }.getOrNull() }
                .take(2)
                .joinToString(", ")
        val about =
            About(
                plot = m.text("description"),
                genre = genres,
                year = m.text("releaseInfo").ifEmpty { m.text("year") },
                rating = About.rating(m.text("imdbRating")),
                minutes = figures.find(m.text("runtime"))?.value?.toIntOrNull() ?: 0,
            )
        return CatItem(id, type, name, m.text("poster"), about)
    }

    /** Notes the number a film or series is known by, so asking for its streams by name finds it at once. */
    fun know(type: String, name: String, id: String) = synchronized(ids) { ids["$type:$name"] = id }

    private fun items(type: String, answer: JsonObject): List<CatItem> =
        answer
            .list("metas")
            .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
            .mapNotNull { item(type, it) }
            .onEach { know(type, it.name, it.id) }

    /**
     * One page of a catalogue, starting after the first [skip]; null when it didn't answer. Call off the main thread.
     */
    fun page(c: Catalogue, skip: Int): List<CatItem>? {
        val id = URLEncoder.encode(c.id, "UTF-8").replace("+", "%20")
        val answer =
            fetch(c.base + "/catalog/" + c.type + "/" + id + (if (skip > 0) "/skip=$skip" else "") + ".json")
                ?: return null
        return items(c.type, answer)
    }

    /** Films ("movie") or series the film index finds for what was typed. Call off the main thread. */
    fun search(type: String, typed: String): List<CatItem> {
        val asked = URLEncoder.encode(typed.trim(), "UTF-8").replace("+", "%20")
        return fetch("$index/catalog/$type/top/search=$asked.json")?.let { items(type, it) }.orEmpty()
    }

    /**
     * A film's or series' details (poster, year, kind, rating, what it is about) from the film index; null when it
     * didn't answer.
     */
    fun meta(type: String, id: String): CatItem? =
        fetch("$index/meta/$type/$id.json")?.inner("meta")?.let { item(type, it) }

    /**
     * A series the provider lists but gives no episodes for: found by its name in the film index, so its episodes can
     * be picked and played from the add-ons. Null when it isn't found. Call off the main thread.
     */
    fun seriesByName(name: String): CatItem? {
        val plain =
            name
                .replace(Regex("\\s*[\\[(].*?[\\])]"), "")
                .replace(Regex("^[A-Z]{2,3}\\s*[|:-]\\s*"), "")
                .trim()
                .lowercase()
        if (plain.isEmpty()) return null
        val found = search("series", plain)
        return found.firstOrNull { it.name.trim().lowercase() == plain } ?: found.firstOrNull()
    }

    /** A series' episodes, from the film index, in order; null when it didn't answer. Call off the main thread. */
    fun episodes(id: String): List<Episode>? {
        val meta = fetch("$index/meta/series/$id.json")?.inner("meta") ?: return null
        return meta
            .list("videos")
            .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
            .mapNotNull { v ->
                val season = v.text("season").toIntOrNull() ?: return@mapNotNull null
                val number = (v.text("episode").ifEmpty { v.text("number") }).toIntOrNull() ?: return@mapNotNull null
                // Season 0 is extras and specials, which stream add-ons rarely have.
                if (season < 1) null
                else
                    Episode(
                        v.text("id").ifBlank { "$id:$season:$number" },
                        season,
                        number,
                        v.text("name").ifEmpty { v.text("title") },
                        "",
                        image = v.text("thumbnail"),
                        aired = v.text("released").take(10).ifEmpty { v.text("firstAired").take(10) },
                    )
            }
            .sortedWith(compareBy({ it.season }, { it.number }))
            .distinctBy { it.season to it.number }
    }

    /**
     * How a TV channel from an add-on is addressed: "addon-tv:" then the add-on's link, "|", and the channel's own
     * number.
     */
    const val TV = "addon-tv:"

    /** The add-ons in use now, for playing their TV channels. Set by the app as they load or change. */
    @Volatile var inUse: List<AddOn> = emptyList()

    /** The subtitle language chosen, for the add-ons' TV channels. Set by the app. */
    @Volatile var lang: Lang = Langs.all[0]

    /** Whether [url] is one the small pictures can play straight off: not empty, and not an add-on's TV channel. */
    fun showable(url: String): Boolean = url.isNotEmpty() && !url.startsWith(TV)

    /**
     * Every TV channel the add-ons list in their TV catalogues, as channels for Live TV. Each catalogue is a category,
     * "Free: " and its name. Call off the main thread. At most [perCatalogue] from each.
     */
    fun tvChannels(addOns: List<AddOn>, perCatalogue: Int = 500, leftOut: Set<String> = emptySet()): List<Channel> {
        val out = ArrayList<Channel>()
        for (a in addOns) {
            for (written in a.catalogues) {
                val c = catalogueOf(a, written)?.takeIf { it.type == "tv" } ?: continue
                val seen = HashSet<String>()
                var skip = 0
                while (seen.size < perCatalogue) {
                    val page = page(c, skip) ?: break
                    val fresh = page.filter { seen.add(it.id) }
                    if (fresh.isEmpty()) break
                    for (item in fresh) {
                        // Left out by the viewer after testing the add-on's channels (AddOnChannels).
                        if (AddOnChannels.key(a.base, item.id) in leftOut) continue
                        out +=
                            Channel(
                                Library.FREE + "tv:" + Integer.toHexString((a.base + "|" + item.id).hashCode()),
                                item.name,
                                item.poster,
                                Library.FREE + c.name + " (" + a.name + ")",
                                TV + a.base + "|" + item.id,
                                0,
                            )
                    }
                    skip += page.size
                }
            }
        }
        return out.distinctBy { it.id }
    }

    /** A TV channel from an add-on, ready for the player: its streams are asked of the add-ons when it is played. */
    fun tvPlayable(name: String, address: String, lang: Lang): Playable {
        val id = address.removePrefix(TV).substringAfter('|')
        return Playable(
            name,
            "",
            find = {
                withContext(Dispatchers.IO) {
                    streamsFor(inUse, "tv", name, lang = lang, knownId = id)
                }
            },
        )
    }

    /** A film's name as plain words, for telling whether the provider lists the same film. */
    fun titleKey(name: String): String = plain(title(name).first)

    /** The year in a provider's name for a film, when it gives one. */
    fun titleYear(name: String): Int? = title(name).second

    // Which film is it

    private val year = Regex("[(\\[]((?:19|20)\\d{2})[)\\]]|\\s-\\s*((?:19|20)\\d{2})\\s*$")
    private val bareYear = Regex("\\s((?:19|20)\\d{2})$")
    private val languagePrefix = Regex("^[A-Z]{2,3}\\s*[-|:]\\s*")
    private val marks = Regex("[^\\p{L}\\p{N}]+")
    private val emptyBrackets = Regex("[(\\[]\\s*[)\\]]")
    private val spaces = Regex("\\s+")

    /** A provider's name for a film ("EN - A Film 4K (2024)") as its plain title and its year, when it gives one. */
    fun title(name: String): Pair<String, Int?> {
        var text = Versions.read(name).name
        val found = year.findAll(text).lastOrNull()
        val y = found?.let { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull() }
        if (found != null) text = text.removeRange(found.range)
        text = languagePrefix.replace(text.trim(), "")
        text =
            text
                .replace(emptyBrackets, " ")
                .replace(spaces, " ")
                .trimStart { !it.isLetterOrDigit() }
                .trimEnd { !it.isLetterOrDigit() && it !in ")!?." }
        return (if (text.isEmpty()) name.trim() else text) to y
    }

    private fun plain(text: String): String = marks.replace(text.lowercase().replace("&", " and "), " ").trim()

    /**
     * The number add-ons know a film ("movie") or series by, found by its name and year; null when it can't be told.
     */
    fun idFor(type: String, name: String): String? {
        val key = "$type:$name"
        synchronized(ids) { ids[key] }
            ?.let {
                return it
            }
        val first = title(name)
        var id = look(type, first.first, first.second)
        if (id == null && first.second == null) {
            // "A Film 2024" may be a film called "A Film 2024", tried above, or "A Film" from 2024.
            val end = bareYear.find(first.first)
            if (end != null) id = look(type, first.first.removeRange(end.range).trim(), end.groupValues[1].toInt())
        }
        if (id != null) synchronized(ids) { ids[key] = id }
        return id
    }

    private fun look(type: String, title: String, y: Int?): String? {
        if (title.isBlank()) return null
        val asked = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val metas =
            fetch("$index/catalog/$type/top/search=$asked.json")?.list("metas").orEmpty().mapNotNull {
                runCatching { it.asJsonObject }.getOrNull()
            }
        val same = metas.filter { it.text("id").startsWith("tt") && plain(it.text("name")) == plain(title) }
        val match =
            if (y == null) same.firstOrNull()
            else
                same.firstOrNull { m ->
                    // A series' year reads "2019-2022"; a film in the provider's list can be a year out either way.
                    val theirs = m.text("releaseInfo").ifEmpty { m.text("year") }.take(4).toIntOrNull()
                    theirs != null && abs(theirs - y) <= 1
                }
        return match?.text("id")
    }

    /** Who is in a film or series, and who directed it, as the film index has them. */
    class People(val cast: List<String>, val directors: List<String>)

    /**
     * Asks the film index who is in [name] and who directed it. Null when it isn't found. Blocks; call off the main
     * thread.
     */
    fun people(type: String, name: String): People? {
        val id = idFor(type, name) ?: return null
        val meta = fetch("$index/meta/$type/$id.json")?.inner("meta") ?: return null
        val names: (String) -> List<String> = { key ->
            meta.list(key).mapNotNull { runCatching { it.asString.trim() }.getOrNull() }.filter { it.isNotEmpty() }
        }
        val linked: (String) -> List<String> = { category ->
            meta
                .list("links")
                .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                .filter { it.text("category").equals(category, ignoreCase = true) }
                .map { it.text("name").trim() }
                .filter { it.isNotEmpty() }
        }
        val cast = names("cast").ifEmpty { linked("Cast") }.distinct().take(8)
        val directors = names("director").ifEmpty { linked("Directors") }.distinct().take(3)
        return if (cast.isEmpty() && directors.isEmpty()) null else People(cast, directors)
    }

    /** An add-on whose "streams" are only news about other add-ons. */
    fun statusOnly(addOn: AddOn): Boolean = addOn.name.trim().equals("Stremio Status", ignoreCase = true)

    /**
     * A subtitle file in [lang] from the subtitle add-ons, for a film or episode playing from the provider's own copy.
     * An episode is named "Show · S1 E2". Null when no subtitle add-on has one. Blocks; call off the main thread.
     */
    fun subtitleFor(addOns: List<AddOn>, name: String, lang: Lang): String? {
        val givers = addOns.filter { it.subtitles }
        if (givers.isEmpty() || name.isBlank()) return null
        val episode = Regex("^(.*) · S(\\d+) E(\\d+)$").find(name)
        val type = if (episode != null) "series" else "movie"
        val id = idFor(type, episode?.groupValues?.get(1) ?: name) ?: return null
        val asked = if (episode != null) id + ":" + episode.groupValues[2] + ":" + episode.groupValues[3] else id
        for (a in givers) {
            val url = runCatching {
                fetch(a.base + "/subtitles/" + type + "/" + asked + ".json")
                    ?.list("subtitles")
                    .orEmpty()
                    .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                    .firstOrNull { Langs.matches(lang, it.text("lang")) }
                    ?.text("url")
                    ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            }
                .getOrNull()
            if (url != null) return url
        }
        return null
    }

    // Finding streams

    /**
     * Everything the add-ons can play [name] from, the best to try first. For an episode, give its [season] and
     * [episode]. Blocks while the add-ons are asked; call off the main thread.
     */
    fun streamsFor(
        addOns: List<AddOn>,
        type: String,
        name: String,
        season: Int? = null,
        episode: Int? = null,
        /** The language subtitles are wanted in. Streams that come with them are tried first. */
        lang: Lang = Langs.all[0],
        /** The number add-ons know it by, when that is already known; otherwise it is found from [name]. */
        knownId: String? = null,
    ): Search {
        // Stremio Status sends messages about the add-ons, not films: each one failed as "not a video" before the real
        // streams were tried.
        val givers = addOns.filter { it.streams && !statusOnly(it) }
        if (givers.isEmpty()) return Search(emptyList())
        val id = knownId ?: idFor(type, name) ?: return Search(emptyList())
        val asked = if (season != null && episode != null) "$id:$season:$episode" else id
        val pool = Executors.newFixedThreadPool((addOns.size).coerceIn(1, 6))
        try {
            // All the add-ons are asked at once, and their answers kept in the order the add-ons were added.
            val answers = givers.map { a ->
                pool.submit(
                    Callable { fetch(a.base + "/stream/" + type + "/" + asked + ".json")?.list("streams").orEmpty() }
                )
            }
            val subtitleAnswers =
                addOns
                    .filter { it.subtitles }
                    .map { a ->
                        pool.submit(
                            Callable {
                                fetch(a.base + "/subtitles/" + type + "/" + asked + ".json")
                                    ?.list("subtitles")
                                    .orEmpty()
                            }
                        )
                    }
            val each = answers.map { a -> runCatching { a.get(15, TimeUnit.SECONDS) }.getOrNull() }
            val rows = each.flatMap { it.orEmpty() }.mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
            // Which add-on each stream came from, for its details.
            val from = IdentityHashMap<JsonObject, String>()
            each.forEachIndexed { i, got ->
                got.orEmpty().forEach { e ->
                    runCatching { e.asJsonObject }.getOrNull()?.let { from[it] = givers[i].name }
                }
            }
            val spare =
                subtitleAnswers
                    .asSequence()
                    .flatMap { runCatching { it.get(15, TimeUnit.SECONDS) }.getOrDefault(emptyList()).asSequence() }
                    .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                    .firstOrNull { Langs.matches(lang, it.text("lang")) }
                    ?.text("url")
                    ?.takeIf { it.startsWith("http") }
            val ownSub: (JsonObject) -> String? = { row ->
                row.list("subtitles")
                    .mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                    .firstOrNull { Langs.matches(lang, it.text("lang")) }
                    ?.text("url")
                    ?.takeIf { it.startsWith("http") }
            }
            // Subtitles first. With a subtitle add-on's file to hand, every stream has them. Without one,
            // a stream that brings its own is tried before one that only says it has some, and that before the rest.
            val subScore: (JsonObject) -> Int = { row ->
                when {
                    spare != null -> 0
                    ownSub(row) != null -> 150
                    hasMark(words(row), "SUBS?", "ESUBS?", "MSUBS?", "SUBTITLES?", "SUBBED") -> 40
                    else -> 0
                }
            }
            // A stream is either a web address to play from, or a torrent, known by its fingerprint.
            val web: (JsonObject) -> Boolean = {
                it.text("url").startsWith("http://") || it.text("url").startsWith("https://")
            }
            val address: (JsonObject) -> String = { row ->
                if (web(row)) row.text("url")
                else
                    magnet(
                        row.text("infoHash"),
                        row.list("sources").map { runCatching { it.asString }.getOrDefault("") },
                        row.text("fileIdx").toIntOrNull(),
                        season,
                        episode,
                    )
            }
            // A stream whose file name is plainly another film's is left out.
            val streamText: (JsonObject) -> String = { r ->
                r.text("title") +
                    "\n" +
                    r.text("description") +
                    "\n" +
                    r.inner("behaviorHints")?.text("filename").orEmpty()
            }
            val found = rows.filter { web(it) || it.text("infoHash").isNotBlank() }
            val playable = found.filter { !otherTitle(streamText(it), name) }
            if (playable.size < found.size)
                Report.note(
                    "Add-ons",
                    "left out " +
                        (found.size - playable.size) +
                        " streams named as another title than \"" +
                        name +
                        "\"",
                )
            // What each add-on gave, in the Report, so one whose streams never show can be seen.
            Report.note(
                "Add-ons",
                "asked for " +
                    asked +
                    ": " +
                    givers.indices.joinToString(", ") { i ->
                        val got = each[i]?.mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
                        givers[i].name +
                            " " +
                            when {
                                got == null -> "didn't answer"
                                got.isEmpty() -> "none"
                                else ->
                                    got.size.toString() +
                                        " (" +
                                        got.count { web(it) } +
                                        " web, " +
                                        got.count { !web(it) && it.text("infoHash").isNotBlank() } +
                                        " torrents)" +
                                        if (got.size == 1)
                                            " \"" +
                                                Report.clean(
                                                        got[0].text("title").ifBlank { got[0].text("description") }
                                                    )
                                                    .take(60) +
                                                "\""
                                        else ""
                            }
                    },
            )
            // Web streams first, then torrents: a web one starts at once, and torrents can fail where web ones play.
            // Ones in another language only, or filmed in a cinema, go after both. Up to [MOST] of each kind, so
            // torrents never crowd out the web streams.
            val group: (JsonObject) -> Int = { row ->
                (if (score(words(row)) > -150) 0 else 2) + if (web(row)) 0 else 1
            }
            val kept = IntArray(2)
            val ranked =
                playable
                    .withIndex()
                    .sortedWith(
                        compareBy<IndexedValue<JsonObject>> { group(it.value) }
                            .thenByDescending {
                                score(words(it.value)) +
                                    subScore(it.value) +
                                    if (web(it.value)) 0 else torrentScore(words(it.value))
                            }
                            .thenBy { it.index }
                    )
                    .distinctBy { address(it.value) }
                    .filter {
                        val k = if (web(it.value)) 0 else 1
                        kept[k]++ < MOST
                    }
                    .map { (_, row) ->
                        val own = ownSub(row)
                        val headers =
                            row.inner("behaviorHints")
                                ?.inner("proxyHeaders")
                                ?.inner("request")
                                ?.entrySet()
                                ?.filter { it.value.isJsonPrimitive }
                                ?.associate { it.key to it.value.asString }
                                .orEmpty()
                        val hints = row.inner("behaviorHints")
                        val info =
                            StreamInfo.read(
                                row.text("name") + "\n" + row.text("title") + "\n" + row.text("description"),
                                hints?.text("filename").orEmpty(),
                                hints
                                    ?.get("videoSize")
                                    ?.takeIf { it.isJsonPrimitive }
                                    ?.let { runCatching { it.asLong }.getOrNull() },
                                from[row].orEmpty(),
                                !web(row),
                            )
                        Stream(info.short, address(row), headers, own ?: spare, info)
                    }
            return Search(ranked, spare)
        } finally {
            pool.shutdownNow()
        }
    }

    // Torrents

    private val openTrackers =
        listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
        )

    /** What a torrent's address asks for: the torrent itself, and which file in it. */
    class Magnet(val magnet: String, val file: Int?, val season: Int?, val episode: Int?)

    /**
     * A torrent's address: its fingerprint, where to ask who has it, and, for KueTV's own use at the end, which file in
     * it is wanted (by number when the add-on gave one, else by season and episode).
     */
    fun magnet(infoHash: String, sources: List<String>, file: Int?, season: Int?, episode: Int?): String {
        val trackers =
            (sources.filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") } + openTrackers)
                .distinct()
                .take(12)
        return "magnet:?xt=urn:btih:" +
            infoHash.trim().lowercase() +
            trackers.joinToString("") { "&tr=" + URLEncoder.encode(it, "UTF-8") } +
            (if (file != null) "&x.kue.file=$file" else "") +
            (if (season != null && episode != null) "&x.kue.se=${season}x$episode" else "")
    }

    fun readMagnet(address: String): Magnet {
        val file = Regex("&x\\.kue\\.file=(\\d+)").find(address)?.groupValues?.get(1)?.toIntOrNull()
        val se = Regex("&x\\.kue\\.se=(\\d+)x(\\d+)").find(address)
        return Magnet(
            address.replace(Regex("&x\\.kue\\.[a-z]+=[^&]*"), ""),
            file,
            se?.groupValues?.get(1)?.toIntOrNull(),
            se?.groupValues?.get(2)?.toIntOrNull(),
        )
    }

    private val filmEndings = setOf("mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts")

    /**
     * Which file in a torrent is the film: the one the add-on named; else, for an episode, the biggest film file whose
     * name carries that season and episode; else the biggest film file. Null when none.
     */
    fun pickFile(paths: List<String>, sizes: List<Long>, named: Int?, season: Int?, episode: Int?): Int? {
        if (named != null && named in paths.indices) return named
        val films =
            paths.indices.filter { i ->
                val name = paths[i].substringAfterLast('/').lowercase()
                name.substringAfterLast('.', "") in filmEndings && !name.contains("sample")
            }
        if (season != null && episode != null) {
            val marks = Regex("(?i)(s0*${season}[ ._-]*e0*$episode(?!\\d))|((?<!\\d)0*${season}x0*$episode(?!\\d))")
            films
                .filter { marks.containsMatchIn(paths[it].substringAfterLast('/')) }
                .maxByOrNull { sizes[it] }
                ?.let {
                    return it
                }
            // A torrent of a whole season with no episode named that way can't be told apart: better none than the
            // wrong one.
            if (films.size > 1) return null
        }
        return films.maxByOrNull { sizes[it] }
    }

    private val sharers = Regex("\\uD83D\\uDC64\\s*(\\d+)")
    private val howBig = Regex("(\\d+(?:\\.\\d+)?)\\s*(GB|MB)")

    /**
     * What counts for or against a torrent, on top of [score]. A web address is quicker to start, so a torrent sits
     * just behind one of the same quality. One with almost nobody sharing it rarely plays, and a very big one may not
     * fit in the storage here.
     */
    fun torrentScore(text: String): Int {
        var s = -10
        val sharing = sharers.find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (sharing != null && sharing < 3) s -= 300
        val size =
            howBig
                .findAll(text)
                .map { it.groupValues[1].toDouble() * if (it.groupValues[2] == "GB") 1.0 else 0.001 }
                .maxOrNull()
        if (size != null && size > 6.0) s -= 150
        return s
    }

    /** Everything an add-on says about a stream, in capitals. Used to judge it, never shown. */
    private val noise = setOf("the", "a", "an", "of", "and", "on", "in", "to", "at", "for", "with")
    private val edition =
        setOf(
            "extended",
            "directors",
            "director",
            "cut",
            "uncut",
            "remastered",
            "imax",
            "edition",
            "theatrical",
            "unrated",
            "proper",
            "repack",
            "complete",
            "collection",
            "special",
            "anniversary",
            "version",
            "final",
            "redux",
            "us",
            "uk",
        )

    private val betweenWords = Regex("[^a-z0-9]+")
    private val aYear = Regex("(19|20)\\d\\d")
    /** What comes straight after a title in a release's name. */
    private val afterTitle = Regex("^((19|20)\\d\\d|\\d{3,4}p|s\\d{1,2}e\\d{1,3}|s\\d{1,2}|2160p|4k|uhd)$")

    private fun titleWords(text: String): List<String> =
        text.lowercase().replace("'", "").replace("’", "").replace("&", " and ").split(betweenWords).filter {
            it.isNotEmpty()
        }

    /**
     * Whether a stream's text names a different title than [name]: a line of it reading as a release name
     * ("Title.Words. 2026.1080p…", "Show.Name.S01E02…") whose title words leave out a word of [name], or add two or
     * more of their own. A stream with no such line is kept: its name can't be told. Plain Kotlin, so it can be
     * checked.
     */
    internal fun otherTitle(text: String, name: String): Boolean {
        val asked = titleWords(name).filter { it !in noise && !aYear.matches(it) }
        if (asked.isEmpty()) return false
        val verdicts =
            text.lines().mapNotNull { line ->
                val t = titleWords(line)
                val at = t.indexOfFirst { afterTitle.matches(it) }
                if (at <= 0) return@mapNotNull null
                val theirs = t.subList(0, at).filter { it !in noise }
                if (theirs.isEmpty()) return@mapNotNull null
                // Written together or apart ("MobLand", "Mob.Land") is the same name.
                if (theirs.joinToString("") == asked.joinToString("")) return@mapNotNull false
                val same: (String, String) -> Boolean = { a, b ->
                    a == b || (a.length >= 4 && b.length >= 4 && (a.startsWith(b) || b.startsWith(a)))
                }
                val missing = asked.any { a -> theirs.none { same(a, it) } }
                val extra = theirs.count { w -> w !in edition && asked.none { same(it, w) } }
                missing || extra >= 2
            }
        return verdicts.isNotEmpty() && verdicts.all { it }
    }

    private fun words(row: JsonObject): String =
        (row.text("name") +
                " " +
                row.text("title") +
                " " +
                row.text("description") +
                " " +
                row.inner("behaviorHints")?.text("filename").orEmpty())
            .uppercase()

    private val flag = Regex("[\\uD83C][\\uDDE6-\\uDDFF][\\uD83C][\\uDDE6-\\uDDFF]")
    private const val FLAG_GB = "🇬🇧"
    private const val FLAG_US = "🇺🇸"

    /**
     * How good a stream is to try, from what the add-on says about it; higher is tried sooner. Full HD comes first,
     * then HD, then 4K (the heaviest to carry), then anything else. A stream marked as another language with no sign of
     * English goes to the back, as do copies filmed in a cinema. Sound this app's player can't be sure of playing (DTS,
     * TrueHD) counts against a stream.
     */
    fun score(text: String): Int {
        var s =
            when {
                hasMark(text, "1080P", "1080I", "FHD", "FULL ?HD") -> 300
                hasMark(text, "720P") -> 200
                hasMark(text, "2160P", "4K", "UHD") -> 100
                hasMark(text, "480P", "576P", "360P", "SD") -> 0
                else -> 50
            }
        if (hasMark(text, "DTS", "DTS-?HD", "DTS-?X", "TRUEHD", "TRUE-HD")) s -= 150
        if (hasMark(text, "REMUX")) s -= 60
        if (hasMark(text, "DV", "DOVI", "DOLBY ?VISION")) s -= 30
        if (hasMark(text, "3D", "HSBS", "SBS")) s -= 400
        if (hasMark(text, "CAM", "HDCAM", "CAMRIP", "TS", "HDTS", "TELESYNC", "TELECINE", "SCR", "SCREENER")) s -= 500
        val english =
            hasMark(text, "ENG", "ENGLISH", "MULTI", "DUAL", "DUAL ?AUDIO") ||
                text.contains(FLAG_GB) ||
                text.contains(FLAG_US)
        val other =
            hasMark(
                text,
                "ITA",
                "ITALIAN",
                "FRENCH",
                "TRUEFRENCH",
                "VFF",
                "VFQ",
                "VOSTFR",
                "GERMAN",
                "DEUTSCH",
                "SPANISH",
                "LATINO",
                "CASTELLANO",
                "ESP",
                "RUS",
                "RUSSIAN",
                "HINDI",
                "TAMIL",
                "TELUGU",
                "POLISH",
                "LEKTOR",
                "DUBLADO",
                "PORTUGUESE",
                "TURKISH",
                "DUBBED",
            ) || flag.findAll(text).any { it.value != FLAG_GB && it.value != FLAG_US }
        if (other && !english) s -= 1000
        return s
    }
}
