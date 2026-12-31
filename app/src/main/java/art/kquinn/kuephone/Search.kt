// v2026.12.31
package art.kquinn.kuephone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import okhttp3.Request
import org.json.JSONArray

/** Web search: the search engine, the browser searches open in, suggestions as you type, and recent searches. */
object Search {
    /** Name and the address a search goes to (the words go on the end). */
    val ENGINES =
        listOf(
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
            runCatching { context.startActivity(i.setPackage(null)) }
                .onFailure { Report.note("web search: " + it.message) }
        }
    }

    /** The chosen engine's own page, to type into there. */
    fun openEngine(context: Context) {
        val i =
            Intent(Intent.ACTION_VIEW, Uri.parse(home(ENGINES[Phone.searchEngine].second)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        Phone.searchBrowser?.let { i.setPackage(it) }
        if (runCatching { context.startActivity(i) }.isFailure) {
            runCatching { context.startActivity(i.setPackage(null)) }
                .onFailure {
                    Ui.say("No browser found")
                    Report.note("search page: " + it.message)
                }
        }
    }

    /** The front page of the site a search address is on. */
    fun home(address: String): String =
        address.substringBefore("://") + "://" + address.substringAfter("://").substringBefore('/') + "/"

    /** Which engine, from a hold on its button in the search box. */
    @Composable
    fun EngineSheet() =
        Sheets.Frame("Search with", { Sheets.Emblem(KueSettings.Icons.SEARCH) }) {
            Column {
                ENGINES.forEachIndexed { n, e ->
                    More.ChoiceRow(e.first, Phone.searchEngine == n) {
                        Phone.chooseSearchEngine(n)
                        Nav.sheet = null
                    }
                }
            }
        }

    /** The AI apps a question can be handed to, as the person has on their phone: free, as each is its own app. */
    val AI =
        listOf(
            "com.anthropic.claude" to "Claude",
            "com.openai.chatgpt" to "ChatGPT",
            "com.google.android.apps.bard" to "Gemini",
            "ai.perplexity.app.android" to "Perplexity",
            "com.microsoft.copilot" to "Copilot",
        )

    /** The AI apps on this phone, with their keys (for their icons). */
    fun aiApps(): List<Triple<String, String, String>> = AI.mapNotNull { (pkg, name) ->
        Apps.all.firstOrNull { it.pkg == pkg }?.let { Triple(pkg, name, it.key) }
    }

    /**
     * Hands [text] to the AI app [pkg] as a new question; if it won't take it, opens the app with the question copied.
     */
    fun ask(context: Context, pkg: String, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        Phone.searched(t)
        val i =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, t)
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isSuccess) return
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Question", t))
        runCatching {
            context.packageManager.getLaunchIntentForPackage(pkg)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Ui.say("Question copied: paste it in")
    }

    /**
     * Up to five suggestions for what has been typed (DuckDuckGo's, which keep no record of who asked). Off the main
     * thread.
     */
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
                    val words =
                        if (list != null) (0 until list.length()).map { list.getString(it) }
                        else
                            (0 until a.length()).mapNotNull {
                                a.optJSONObject(it)?.optString("phrase")?.takeIf { p -> p.isNotEmpty() }
                            }
                    words.filter { !it.equals(t, true) }.take(5)
                }
            }
            .getOrDefault(emptyList())
    }

    /** Every browser on the phone, for "Default search browser". */
    fun browsers(): List<AppEntry> = Apps.all.filter { it.browser && !it.otherProfile }
}
