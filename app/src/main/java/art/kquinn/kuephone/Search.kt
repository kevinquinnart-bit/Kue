package art.kquinn.kuephone

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Web search (v2, 13 December 2026: a question handed to an AI app on the phone; v1, 10 December 2026, from Kevin's Microsoft Launcher search settings): the search engine, the browser
 * searches open in, suggestions as you type, and recent searches.
 */
object Search {
    /** Name and the address a search goes to (the words go on the end). */
    val ENGINES = listOf(
        "Google" to "https://www.google.com/search?q=",
        "Bing" to "https://www.bing.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Ecosia" to "https://www.ecosia.org/search?q=",
        "Brave Search" to "https://search.brave.com/search?q=",
        "Startpage" to "https://www.startpage.com/do/search?q=",
    )

    /** Searches the web for [text] with the chosen engine, in the chosen browser. */
    fun web(context: Context, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        Phone.searched(t)
        val url = ENGINES[Phone.searchEngine].second + Uri.encode(t)
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        Phone.searchBrowser?.let { i.setPackage(it) }
        if (runCatching { context.startActivity(i) }.isFailure) {
            runCatching { context.startActivity(i.setPackage(null)) }.onFailure { Report.note("web search: " + it.message) }
        }
    }

    /** The AI apps a question can be handed to, as Kevin has on his phone: free, as each is his own app. */
    val AI = listOf(
        "com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini",
        "ai.perplexity.app.android" to "Perplexity", "com.microsoft.copilot" to "Copilot",
    )

    /** The AI apps on this phone, with their keys (for their icons). */
    fun aiApps(): List<Triple<String, String, String>> = AI.mapNotNull { (pkg, name) -> Apps.all.firstOrNull { it.pkg == pkg }?.let { Triple(pkg, name, it.key) } }

    /** Hands [text] to the AI app [pkg] as a new question; if it won't take it, opens the app with the question copied. */
    fun ask(context: Context, pkg: String, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        Phone.searched(t)
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isSuccess) return
        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Question", t))
        runCatching { context.packageManager.getLaunchIntentForPackage(pkg)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        Ui.say("Question copied: paste it in")
    }

    /** Up to five suggestions for what has been typed (DuckDuckGo's, which keep no record of who asked). Off the main thread. */
    fun suggest(text: String): List<String> {
        val t = text.trim()
        if (t.length < 2) return emptyList()
        return runCatching {
            val req = Request.Builder().url("https://duckduckgo.com/ac/?type=list&q=" + Uri.encode(t)).build()
            Net.http.newCall(req).execute().use { r ->
                val body = r.body.string()
                val a = JSONArray(body)
                // Two forms are read: ["what was typed", ["suggestion", ...]] and [{"phrase": "suggestion"}, ...].
                val list = a.optJSONArray(1)
                val words = if (list != null) (0 until list.length()).map { list.getString(it) }
                else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("phrase")?.takeIf { p -> p.isNotEmpty() } }
                words.filter { !it.equals(t, true) }.take(5)
            }
        }.getOrDefault(emptyList())
    }

    /** Every browser on the phone, for "Default search browser". */
    fun browsers(): List<AppEntry> = Apps.all.filter { it.browser && !it.otherProfile }
}

/**
 * A new wallpaper every day: Bing's picture of the day (v1, 10 December 2026, from Kevin's Microsoft Launcher
 * "Bing daily images").
 */
object Daily {
    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date())

    /** Sets today's picture if it hasn't been set today (or straight away with [now]). Off the main thread. */
    fun run(context: Context, now: Boolean = false): Boolean {
        if (!now && (!Phone.dailyWallpaper || Phone.wallpaperDay() == today())) return false
        return runCatching {
            val info = Net.http.newCall(Request.Builder().url("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=en-GB").build()).execute()
                .use { JSONObject(it.body.string()) }
            val path = info.getJSONArray("images").getJSONObject(0).getString("url")
            val picture = if (path.startsWith("http")) path else "https://www.bing.com$path"
            Net.http.newCall(Request.Builder().url(picture).build()).execute().use { r ->
                if (!r.isSuccessful) error("picture " + r.code)
                r.body.byteStream().use { WallpaperManager.getInstance(context).setStream(it) }
            }
            Phone.markWallpaperDay(today())
            Report.note("daily wallpaper set: $picture")
            true
        }.getOrElse {
            Report.note("daily wallpaper: " + it.message)
            false
        }
    }
}
