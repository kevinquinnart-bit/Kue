// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Search reaching into the streaming apps. Netflix and the rest don't let other apps see what they have, so JustWatch
 * is asked, as for the Trending banner: which service has each title, here, to watch on a subscription or free. OK
 * opens the service's app on the title where the app takes the link, otherwise just the app, or the app store when it
 * isn't on the TV.
 */
object StreamingSearch {
    /** A title on a service. [pkg] is the service's app on this TV, or null. */
    class Offer(
        val title: String,
        val year: String,
        val poster: String,
        val show: Boolean,
        val service: String,
        val link: String,
        val pkg: String?,
    )

    /** Watched as part of a subscription, free, or free with adverts: not rented or bought. */
    private val KINDS = setOf("FLATRATE", "FREE", "ADS")
    private const val MAX = 16

    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /**
     * The titles matching [asked] on the streaming services, the ones whose app is on this TV first. Off the screen's
     * thread.
     */
    fun search(context: Context, asked: String): List<Offer> {
        val country = Weather.country?.uppercase()?.takeIf { it.length == 2 } ?: "GB"
        val body =
            JSONObject()
                .put("operationName", "GetSearchTitles")
                .put(
                    "variables",
                    JSONObject()
                        .put("first", 10)
                        .put("searchTitlesFilter", JSONObject().put("searchQuery", asked))
                        .put("filter", JSONObject().put("bestOnly", true))
                        .put("country", country)
                        .put("language", "en"),
                )
                .put("query", QUERY)
                .toString()
        val request =
            Request.Builder()
                .url("https://apis.justwatch.com/graphql")
                .post(body.toRequestBody("application/json".toMediaType()))
                .header("User-Agent", Provider.USER_AGENT)
                .build()
        val text =
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("answered " + r.code)
                r.body.string()
            }
        val apps = appsHere(context)
        val found =
            parse(text).map { o ->
                Offer(
                    o.title,
                    o.year,
                    o.poster,
                    o.show,
                    o.service,
                    o.link,
                    apps.firstOrNull { (_, name) -> sameService(name, o.service) }?.first,
                )
            }
        Report.note("Search", "streaming apps: " + found.size + " for \"" + asked + "\" (" + country + ")")
        return found.sortedBy { if (it.pkg != null) 0 else 1 }.take(MAX)
    }

    /** The offers in JustWatch's answer, one for each title on each service. */
    internal fun parse(text: String): List<Offer> {
        val edges =
            JSONObject(text).optJSONObject("data")?.optJSONObject("popularTitles")?.optJSONArray("edges")
                ?: return emptyList()
        val out = ArrayList<Offer>()
        val seen = HashSet<String>()
        for (i in 0 until edges.length()) {
            val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
            val c = node.optJSONObject("content") ?: continue
            val title = c.optString("title").takeUnless { it.isBlank() || it == "null" } ?: continue
            val year = c.optInt("originalReleaseYear", 0).takeIf { it > 0 }?.toString().orEmpty()
            val poster = Trending.image(c.optString("posterUrl"), "s332")
            val offers = node.optJSONArray("offers") ?: JSONArray()
            for (j in 0 until offers.length()) {
                val o = offers.optJSONObject(j) ?: continue
                if (o.optString("monetizationType") !in KINDS) continue
                val service =
                    o.optJSONObject("package")?.optString("clearName").orEmpty().takeUnless {
                        it.isBlank() || it == "null"
                    } ?: continue
                // One row for each title on each service, whatever the quality or the plan.
                if (!seen.add(title + "|" + year + "|" + service)) continue
                out +=
                    Offer(
                        title,
                        year,
                        poster,
                        node.optString("objectType") == "SHOW",
                        service,
                        o.optString("standardWebURL").takeUnless { it == "null" }.orEmpty(),
                        null,
                    )
            }
        }
        return out
    }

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

    // As JustWatch's own website asks (field names as in simple-justwatch-python-api, September 2026).
    private const val QUERY =
        "query GetSearchTitles(\$searchTitlesFilter: TitleFilter!, \$country: Country!, \$language: Language!, \$first: Int!, " +
            "\$filter: OfferFilter!) { popularTitles(country: \$country, filter: \$searchTitlesFilter, first: \$first, sortBy: POPULAR, sortRandomSeed: 0) " +
            "{ edges { node { objectType content(country: \$country, language: \$language) { title originalReleaseYear posterUrl } " +
            "... on MovieOrShowOrSeason { offers(country: \$country, platform: WEB, filter: \$filter) { monetizationType standardWebURL " +
            "package { clearName } } } } } } }"
}
