// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * What each app is for, from its Play Store page. Only apps the sort can't place by itself are looked up. The page
 * names the app's category (its own "applicationCategory", such as SOCIAL or FINANCE); that is kept on the phone, so an
 * app is looked up once. An app not on the Play Store is remembered as such and left in Misc. Nothing about KuePhone is
 * sent: only the app's package name, as any browser opening its Play Store page would.
 */
object StoreLookup {
    private const val PREFS = "kuecard"
    private const val KEY = "storeCats"

    /** Running now (so two looks never overlap). */
    @Volatile private var busy = false

    /** The answers kept from before, into [Categories.store]. */
    fun restore(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        Categories.store =
            runCatching {
                    val o = JSONObject(p.getString(KEY, null) ?: "{}")
                    o.keys().asSequence().associateWith { o.getString(it) }
                }
                .getOrDefault(emptyMap())
    }

    private fun keep(context: Context) {
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, JSONObject(Categories.store).toString())
            .apply()
    }

    /**
     * The Play Store category named on an app page's HTML ("SOCIAL", "GAME_PUZZLE"), or null. Pure, so it is tested.
     */
    fun parse(html: String): String? {
        Regex("\"applicationCategory\"\\s*:\\s*\"([A-Z_]+)\"").find(html)?.let {
            return it.groupValues[1]
        }
        return Regex("/store/apps/category/([A-Z_]+)").find(html)?.groupValues?.get(1)
    }

    /**
     * Looks up the apps in [pkgs] not asked about before. Returns how many got an answer. Network off the main thread;
     * an app whose page couldn't be reached (no signal) is asked again next time, one not on the Play Store isn't.
     */
    suspend fun look(context: Context, pkgs: Collection<String>): Int {
        if (busy) return 0
        busy = true
        try {
            val todo = pkgs.filter { it !in Categories.store && !it.startsWith("art.kquinn.") }.distinct().take(200)
            if (todo.isEmpty()) return 0
            var found = 0
            var notThere = 0
            for (pkg in todo) {
                val answer = withContext(Dispatchers.IO) { fetch(pkg) } ?: continue
                Categories.store = Categories.store + (pkg to answer)
                if (answer.isEmpty()) notThere++ else found++
                delay(250)
            }
            keep(context)
            Report.note("play store look-up: $found found, $notThere not on the Play Store, of " + todo.size)
            return found
        } finally {
            busy = false
        }
    }

    /** The category for [pkg]; "" when the Play Store has no page for it; null when the page couldn't be reached. */
    private fun fetch(pkg: String): String? = runCatching {
        val req =
            Request.Builder()
                .url("https://play.google.com/store/apps/details?id=$pkg&hl=en_GB&gl=GB")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36",
                )
                .header("Accept-Language", "en-GB,en;q=0.9")
                .build()
        Net.http.newCall(req).execute().use { r ->
            when {
                r.code == 404 -> ""
                !r.isSuccessful -> null
                else -> parse(r.body.string()) ?: ""
            }
        }
    }
        .getOrNull()

    /**
     * Looks up every app the sort leaves in Misc, then moves apps in Misc folders into the folder they now belong in
     * (the folder of that name; two or more of a kind with none get a new one). The person's own choices are never
     * moved.
     */
    suspend fun sortMisc(context: Context, say: Boolean) {
        if (!Apps.loaded) return
        val misc = Apps.facts().filter { Categories.folderOf(it) == Categories.MISC }
        val found = look(context, misc.map { it.pkg })
        val facts = Apps.facts().associateBy { it.key }
        val inMisc =
            (Store.layout.dock + Store.layout.home).filterIsInstance<FolderItem>().filter {
                it.name.trim().equals(Categories.MISC, true)
            }
        val moves =
            inMisc
                .flatMap { it.apps }
                .distinct()
                .mapNotNull { k ->
                    facts[k]?.let { f -> Categories.folderOf(f).takeIf { it != Categories.MISC }?.let { k to it } }
                }
        if (moves.isNotEmpty()) {
            val card = Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page >= 0 }
            Store.update { Categories.refile(it, moves, card) { Store.newId() } }
        }
        Report.note(
            "misc after look-up: moved " +
                moves.size +
                (if (moves.isEmpty()) ""
                else " (" + moves.joinToString(", ") { (k, kind) -> (Apps.byKey[k]?.label ?: k) + " to " + kind } + ")")
        )
        if (say && moves.isNotEmpty()) Ui.say(moves.size.toString() + " apps moved out of Misc into their folders")
        else if (say && found == 0 && misc.isNotEmpty()) Ui.say("No more apps could be placed")
    }
}
