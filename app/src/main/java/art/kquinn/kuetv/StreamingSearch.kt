// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.gson.JsonParser
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.Request

/**
 * Search reaching into the streaming apps. Netflix and the rest don't let other apps see what they have, so two open
 * sources are asked: TVmaze, which knows whose series is whose (Stranger Things is Netflix's own), and Wikidata, which
 * keeps the address of a film's or series' page on each service. A page there doesn't promise that it can be watched in
 * this country now, so that is only a "maybe", and only for apps on this TV. OK opens the service's app on the title
 * where the app takes the link, otherwise just the app, or the app store when it isn't on the TV.
 */
object StreamingSearch {
    /** A title on a service. [pkg] is the service's app on this TV, or null. [sure]: it is the service's own series. */
    class Offer(
        val title: String,
        val year: String,
        val poster: String,
        val show: Boolean,
        val service: String,
        val link: String,
        val pkg: String?,
        val sure: Boolean = true,
    )

    private const val MAX = 16
    private const val ENDPOINT = "https://query.wikidata.org/sparql"
    private const val AGENT = "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)"

    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** Wikidata's name for a kind of address, the service it is on, and the address ("$" for the title's part). */
    private class Page(val kind: String, val service: String, val address: String)

    // The first that a title has on a service is the one used.
    private val pages =
        listOf(
            Page("P1874", "Netflix", "https://www.netflix.com/title/$"),
            Page("P14462", "Prime Video", "https://app.primevideo.com/detail?gti=$"),
            Page("P14440", "Prime Video", "https://www.primevideo.com/detail/$"),
            Page("P8055", "Prime Video", "https://www.primevideo.com/detail/$"),
            Page("P13902", "Disney+", "https://www.disneyplus.com/browse/$"),
            Page("P7595", "Disney+", "https://www.disneyplus.com/movies/wd/$"),
            Page("P7596", "Disney+", "https://www.disneyplus.com/series/wp/$"),
            Page("P13147", "Paramount+", "https://www.paramountplus.com/shows/video/$/"),
            // HBO Max's addresses there are from before it last changed them: its app is opened, no more.
            Page("P8298", "HBO Max", ""),
        )

    /** The services whose own series TVmaze knows, by its names for them, that are shown even when not on this TV. */
    private val services =
        mapOf(
            "Netflix" to "Netflix",
            "Prime Video" to "Prime Video",
            "Disney+" to "Disney+",
            "Apple TV" to "Apple TV",
            "Apple TV+" to "Apple TV",
            "Paramount+" to "Paramount+",
            "HBO Max" to "HBO Max",
            "Max" to "HBO Max",
            "discovery+" to "discovery+",
            "Crunchyroll" to "Crunchyroll",
            "BritBox" to "BritBox",
            "YouTube" to "YouTube",
        )

    /**
     * The titles matching [asked] on the streaming services, the ones whose app is on this TV first. Off the screen's
     * thread.
     */
    fun search(context: Context, asked: String): List<Offer> {
        val own = CompletableFuture.supplyAsync {
            runCatching { originals(Maze.search(asked), asked) }
                .onFailure { Report.note("Search", "TVmaze: " + it.message) }
                .getOrDefault(emptyList())
        }
        val linked =
            runCatching { linked(wikidata(asked), asked) }
                .onFailure { Report.note("Search", "Wikidata: " + it.message) }
                .getOrDefault(emptyList())
        val apps = appsHere(context)
        val found =
            together(own.get(), linked).map { o ->
                val pkg = apps.firstOrNull { (_, name) -> sameService(name, o.service) }?.first
                Offer(o.title, o.year, o.poster, o.show, o.service, o.link, pkg, o.sure)
            }
        Report.note("Search", "streaming apps: " + found.size + " for \"" + asked + "\"")
        return found
            .filter { it.sure || it.pkg != null }
            .sortedWith(compareBy({ it.pkg == null }, { titleKey(it.title) != titleKey(asked) }, { !it.sure }))
            .take(MAX)
    }

    /** Both sources' titles, each once on each service: the service's own series from TVmaze first. */
    internal fun together(own: List<Offer>, linked: List<Offer>): List<Offer> =
        (own + linked).distinctBy {
            titleKey(it.title) + "|" + (if (it.show) "series" else it.year) + "|" + it.service
        }

    /** From TVmaze's answer: the series that are a streaming service's own. */
    internal fun originals(text: String, asked: String): List<Offer> =
        with(Maze) {
            array(text).mapNotNull { e ->
                val s = e.takeIf { it.isJsonObject }?.asJsonObject?.part("show") ?: return@mapNotNull null
                val title = s.words("name")
                val service = services[s.part("webChannel")?.words("name").orEmpty()] ?: return@mapNotNull null
                // Not one that is only announced: it can't be watched anywhere yet.
                val began = s.words("premiered").ifEmpty { return@mapNotNull null }
                if (began > LocalDate.now().toString() || !fits(title, asked)) return@mapNotNull null
                Offer(
                    title,
                    began.take(4),
                    s.part("image")?.words("medium").orEmpty(),
                    true,
                    service,
                    s.words("officialSite").takeIf { it.startsWith("https://") }.orEmpty(),
                    null,
                )
            }
        }

    /** Whether each word [asked] for starts a word of [title]: TVmaze also answers with names that only look alike. */
    internal fun fits(title: String, asked: String): Boolean {
        val has = norm(title).split(' ')
        return norm(asked).split(' ').all { w -> has.any { it.startsWith(w) } }
    }

    /** Wikidata's answer about the titles with [asked] in their name that have a page on a service. Blocks. */
    private fun wikidata(asked: String): String {
        val question = question(asked) ?: return ""
        val r =
            Request.Builder()
                .url(ENDPOINT)
                .post(FormBody.Builder().add("query", question).build())
                .header("Accept", "application/sparql-results+json")
                .header("User-Agent", AGENT)
                .build()
        return http.newCall(r).execute().use { a ->
            if (!a.isSuccessful) throw IOException("answered " + a.code) else a.body.string()
        }
    }

    /** The question for Wikidata: letters and numbers only, so nothing typed can change it. Null for no words. */
    internal fun question(asked: String): String? {
        val words = asked.lowercase().split(notLetters).filter { it.isNotEmpty() }.take(6)
        if (words.isEmpty()) return null
        val named = words.joinToString(" ") { "inlabel:$it" }
        val has = "haswbstatement:" + pages.joinToString("|") { it.kind }
        val kinds = pages.joinToString(" ") { "(wdt:" + it.kind + " \"" + it.kind + "\")" }
        return """
            SELECT ?i ?t ?show ?y ?k ?v WHERE {
              SERVICE wikibase:mwapi { bd:serviceParam wikibase:api "Search" ; wikibase:endpoint "www.wikidata.org" ;
                mwapi:srsearch "$named $has" ; mwapi:srlimit "20" ; mwapi:srqiprofile "popular_inclinks" .
                ?i wikibase:apiOutputItem mwapi:title . }
              VALUES (?p ?k) { $kinds }
              ?i ?p ?v . ${Credits.named("?i", "?t")}
              BIND(EXISTS { ?i wdt:P31/wdt:P279* wd:Q15416 } && NOT EXISTS { ?i wdt:P31/wdt:P279* wd:Q11424 } AS ?show)
              ?i wdt:P577|wdt:P580 ?d . BIND(YEAR(?d) AS ?y)
            } LIMIT 600
        """
            .trimIndent()
    }

    /** From Wikidata's answer: each title once on each service it has a page on. */
    internal fun linked(text: String, asked: String): List<Offer> {
        if (text.isBlank()) return emptyList()
        class Title(val name: String, val show: Boolean, var year: Int, val on: MutableMap<String, String>)
        val titles = LinkedHashMap<String, Title>()
        val rows = JsonParser.parseString(text).asJsonObject.getAsJsonObject("results").getAsJsonArray("bindings")
        for (row in rows) {
            val value: (String) -> String = { k -> row.asJsonObject.getAsJsonObject(k)?.get("value")?.asString.orEmpty() }
            val name = value("t")
            // One season of a series, sold by itself, is not a title of its own.
            if (oneSeason.containsMatchIn(name) || !fits(name, asked)) continue
            val year = value("y").toIntOrNull() ?: continue
            val t = titles.getOrPut(value("i")) { Title(name, value("show") == "true", year, LinkedHashMap()) }
            if (year < t.year) t.year = year
            t.on.putIfAbsent(value("k"), value("v"))
        }
        return titles.values.flatMap { t ->
            pages
                .filter { it.kind in t.on }
                .distinctBy { it.service }
                .map { p ->
                    val link = p.address.replace("$", t.on.getValue(p.kind))
                    Offer(t.name, t.year.toString(), "", t.show, p.service, link, null, sure = false)
                }
        }
    }

    private val notLetters = Regex("[^\\p{L}\\p{N}]+")
    private val oneSeason = Regex(", (season|series) \\d+$", RegexOption.IGNORE_CASE)
    private val notInWords = Regex("[^a-z0-9 ]")
    private val spaces = Regex("\\s+")
    private val country = Regex("^(\\[[^]]*]|\\|[^|]*\\||[A-Z]{2,4}\\s*[-:|]\\s)\\s*")
    private val yearAtEnd = Regex("\\s*[(\\[]((19|20)\\d\\d)[)\\]]\\s*$")
    private val withAds = Regex("\\s+(standard |basic )?with ads$", RegexOption.IGNORE_CASE)

    /** Words only, "+" as "plus": "Disney+" and "Disney Plus" are the same. */
    internal fun norm(s: String): String =
        s.lowercase().replace("+", " plus").replace(notInWords, " ").replace(spaces, " ").trim()

    /** A title as people read it: no country mark in front ("UK: ", "[UK] ", "|UK| ") and no year at the end. */
    internal fun bareTitle(name: String): String =
        name.trim().replace(country, "").replace(yearAtEnd, "").trim().ifBlank { name.trim() }

    /**
     * The same title from anywhere gives the same key: "The Young Pope (2016)", "UK: The Young Pope" and "Young Pope".
     */
    internal fun titleKey(name: String): String =
        norm(bareTitle(name)).removePrefix("the ").removePrefix("a ").replace(" and ", " ")

    /** One name for a service whatever its plan: "Netflix Standard with Ads" is Netflix. */
    internal fun serviceBase(service: String): String = service.replace(withAds, "").trim()

    /**
     * Whether an app on the TV is the service: one name holds the other, as whole words ("Prime Video" in "Amazon Prime
     * Video").
     */
    internal fun sameService(appName: String, service: String): Boolean {
        val a = norm(appName)
        val s = norm(service)
        if (a.length < 3 || s.length < 3) return false
        return " $s ".contains(" $a ") || " $a ".contains(" $s ")
    }

    /** Every app that can be opened on this TV: its package and its name, without drawing their pictures. */
    private fun appsHere(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val out = LinkedHashMap<String, String>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val list = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
            }
                .getOrDefault(emptyList())
            for (info in list) {
                val a = info.activityInfo ?: continue
                if (a.packageName == context.packageName || a.packageName in out) continue
                out[a.packageName] = runCatching { info.loadLabel(pm).toString() }.getOrDefault(a.packageName)
            }
        }
        return out.toList()
    }

    /** How Search names it: "Netflix (installed)", or "Maybe Netflix (installed)" when it only has a page there. */
    internal fun label(offer: Offer): String =
        (if (offer.sure) "" else "Maybe ") +
            serviceBase(offer.service) +
            if (offer.pkg != null) " (installed)" else " (not installed)"

    /**
     * Opens the title in its service's app; just the app when it won't take the link; the app store when it isn't here.
     */
    fun open(context: Context, offer: Offer) {
        HomeGuard.pause()
        val pkg = offer.pkg
        if (pkg == null) {
            Report.note("Search", offer.service + " isn't on this TV: app store for it")
            if (!TvAppsOnDevice.openStore(context, offer.service))
                kueToast(context, offer.service + " isn't on this TV, and the app store wouldn't open.")
            return
        }
        val onTitle =
            offer.link.isNotBlank() &&
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(offer.link))
                            .setPackage(pkg)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                    .isSuccess
        Report.note(
            "Search",
            offer.service +
                ": " +
                if (onTitle) "opened on " + offer.title else "opened the app (it didn't take the link)",
        )
        if (!onTitle && !TvAppsOnDevice.open(context, pkg)) kueToast(context, offer.service + " wouldn't open.")
    }
}
