// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * A searched-for programme in its broadcaster's free player, whichever country's: nothing is left out for where this
 * device is; the row says where it plays, and the player says if it won't.
 */
object LocalPlayers {
    /**
     * [sure]: the player itself, or JustWatch, says it is there; otherwise the programme is that broadcaster's, to look
     * for there.
     */
    class Place(
        val app: TvAppList.TvApp,
        val title: String,
        val sure: Boolean,
        val installed: Boolean,
        val link: Pair<String, String>?,
        val offer: StreamingSearch.Offer?,
        val note: String = "",
        val poster: String = "",
        val about: About = About(),
    )

    /** A show of the searched-for name: who shows it, its poster and what it is about. */
    internal class Found(val title: String, val network: String, val poster: String, val about: About)

    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** Said beside a player of another country than this device's: "plays in Ireland". Nothing for its own. */
    internal fun note(app: TvAppList.TvApp, here: String?): String =
        if (app.country == here) ""
        else
            "plays in " +
                (if (
                    app.country == TvAppList.UK ||
                        app.country == TvAppList.USA ||
                        app.country == TvAppList.NETHERLANDS ||
                        app.country == TvAppList.NORDICS
                )
                    "the "
                else "") +
                app.country

    /** Where RTÉ says a programme plays; nothing where it plays anywhere. */
    internal fun note(show: RteCatchUp.Show): String =
        if (show.anywhere) ""
        else if (show.island) "plays on the island of Ireland"
        else if (show.republic) "plays in the Republic only" else "plays in Ireland"

    /** Off the screen's thread. [offers]: what JustWatch already found for the same words. */
    fun find(context: Context, asked: String, offers: List<StreamingSearch.Offer>): List<Place> {
        val here = TvAppList.countryOf(Weather.country?.uppercase() ?: "GB")
        val onDevice = TvAppsOnDevice.find(context)
        fun installed(app: TvAppList.TvApp) = onDevice.getOrNull(TvAppList.all.indexOf(app)) != null
        val out = LinkedHashMap<String, Place>()
        val shows = runCatching {
            val url = "https://api.tvmaze.com/search/shows?q=" + URLEncoder.encode(asked, "UTF-8")
            http.newCall(Request.Builder().url(url).build()).execute().use {
                if (it.isSuccessful) broadcasters(it.body.string(), asked) else emptyList()
            }
        }
            .getOrDefault(emptyList())
        for ((app, o) in listed(offers, asked)) out.getOrPut(app.title) {
            val s = shows.firstOrNull { playerOf(it.network) == app }
            Place(
                app,
                o.title,
                true,
                installed(app),
                null,
                o,
                "",
                s?.poster.orEmpty().ifBlank { o.poster },
                s?.about ?: About(year = o.year),
            )
        }
        for (s in shows) {
            val app = playerOf(s.network) ?: continue
            if (app.title in out) continue
            if (app.title == "RTÉ Player") {
                val show = runCatching {
                    RteCatchUp.named(s.title)
                }
                    .onFailure { Report.note("RTÉ Player", "couldn't look for ${s.title}: " + it.message) }
                    .getOrNull()
                if (show != null)
                    Report.note("RTÉ Player", s.title + ": found, marked " + show.tags.ifBlank { "nothing" })
                out[app.title] =
                    Place(
                        app,
                        s.title,
                        show != null,
                        installed(app),
                        show?.let { RteCatchUp.link(it) to "com.twentyfouri.tvbridge.rte" },
                        null,
                        show?.let { note(it) } ?: note(app, here),
                        s.poster.ifBlank { show?.image.orEmpty() },
                        s.about.copy(backdrop = show?.image.orEmpty()),
                    )
                continue
            }
            val link = runCatching { CatchUpApps.programmeLink(s.network, s.title) }.getOrNull()
            // Channel 4's address is made from the name, so it isn't proof that the programme is there.
            out[app.title] =
                Place(
                    app,
                    s.title,
                    link != null && app.title == "ITVX",
                    installed(app),
                    link,
                    null,
                    note(app, here),
                    s.poster,
                    s.about,
                )
        }
        return out.values.sortedBy { if (it.installed) 0 else 1 }
    }

    /** JustWatch's offers of exactly [asked] on a broadcaster's own player. */
    internal fun listed(
        offers: List<StreamingSearch.Offer>,
        asked: String,
    ): List<Pair<TvAppList.TvApp, StreamingSearch.Offer>> =
        offers
            .filter { CatchUpApps.plain(it.title) == CatchUpApps.plain(asked) }
            .mapNotNull { o ->
                playerOf(StreamingSearch.serviceBase(o.service))
                    ?.takeIf { it.country != TvAppList.STREAMING }
                    ?.let { it to o }
            }

    /** The player a channel, or a service by its own name, plays in. */
    internal fun playerOf(name: String): TvAppList.TvApp? =
        CatchUpApps.appFor(name)
            ?: TvAppList.all.firstOrNull {
                it.country != TvAppList.STREAMING && CatchUpApps.plain(it.title) == CatchUpApps.plain(name)
            }
            ?: if (CatchUpApps.plain(name) in listOf("my5", "channel5", "5"))
                TvAppList.all.firstOrNull { it.title.startsWith("5 (") }
            else null

    /**
     * From TVmaze's answer: the shows of exactly this name, each with who shows it, its poster and what it is about.
     */
    internal fun broadcasters(json: String, asked: String): List<Found> =
        JsonParser.parseString(json).asJsonArray.flatMap { e ->
            runCatching {
                    val s = e.asJsonObject.getAsJsonObject("show")
                    fun text(k: String) = s.get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                    fun part(k: String) = s.get(k)?.takeIf { it.isJsonObject }?.asJsonObject
                    val title = text("name")
                    if (CatchUpApps.plain(title) != CatchUpApps.plain(asked)) return@runCatching emptyList()
                    val image = part("image")
                    val poster =
                        (image?.get("medium") ?: image?.get("original"))
                            ?.takeIf { it.isJsonPrimitive }
                            ?.asString
                            .orEmpty()
                    val about =
                        About(
                            plot = plainWords(text("summary")),
                            genre =
                                s.get("genres")
                                    ?.takeIf { it.isJsonArray }
                                    ?.asJsonArray
                                    ?.map { it.asString }
                                    .orEmpty()
                                    .take(3)
                                    .joinToString(", "),
                            year = text("premiered").take(4),
                            rating =
                                About.rating(
                                    part("rating")?.get("average")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                                ),
                            minutes = text("averageRuntime").toIntOrNull() ?: 0,
                        )
                    listOf("webChannel", "network")
                        .mapNotNull { k -> part(k)?.get("name")?.asString }
                        .map { Found(title, it, poster, about) }
                }
                .getOrDefault(emptyList())
        }

    private val newLine = Regex("</p>\\s*<p>|<br\\s*/?>")
    private val htmlMark = Regex("<[^>]+>")
    private val spaces = Regex("\\s+")

    /** TVmaze's "<p>Words &amp; more</p>" as plain words. */
    internal fun plainWords(html: String): String =
        html
            .replace(newLine, " ")
            .replace(htmlMark, "")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace(spaces, " ")
            .trim()

    /**
     * Opens it in the player: on the programme where the player takes a link, else the player itself; the app store
     * when it isn't here.
     */
    fun open(context: Context, place: Place) {
        Report.note(
            "Search",
            place.title + ": opening " + place.app.title + if (place.installed) "" else " (not installed)",
        )
        if (place.offer != null) {
            StreamingSearch.open(context, place.offer)
            return
        }
        HomeGuard.pause()
        if (place.installed && place.link != null && CatchUpApps.open(context, place.link)) return
        if (place.installed) kueToast(context, "Find \"" + place.title + "\" there.")
        Thread { CatchUpApps.openApp(context, place.app) }.start()
    }
}
