// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.Html
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * Who took each photo of a person, and what it may be used under. The photos are Wikimedia Commons', where most
 * photographers let any app use theirs as long as they are named beside it. Asked of Commons a page of photos at a time,
 * and kept on the device for three months.
 */
object PhotoCredits {
    /** A photo's file on Commons, who took it and its licence; both empty when Commons couldn't be asked. */
    class Credit(val file: String, val who: String = "", val licence: String = "") {
        /** "Photo: Gage Skidmore, CC BY-SA 3.0"; where to look when the name isn't known. */
        val line: String
            get() {
                val named = listOf(who, licence).filter { it.isNotBlank() }
                return if (named.isEmpty()) "Photo: Wikimedia Commons, $file" else "Photo: " + named.joinToString(", ")
            }

        /** The photo's own page, with its licence in full. */
        val page: String
            get() =
                "https://commons.wikimedia.org/wiki/File:" +
                    URLEncoder.encode(file.replace(' ', '_'), "UTF-8").replace("+", "%20")
    }

    private const val API = "https://commons.wikimedia.org/w/api.php"
    private const val AGENT = "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)"
    private const val AT_ONCE = 20
    private const val MOST = 1500
    private const val LONGEST_WAIT = 10L
    private const val KEEP_MS = 90 * 24 * 60 * 60_000L

    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    internal class Kept(val credit: Credit, val at: Long)

    /** By the photo's file, the longest kept first; null until it has been read from the device. */
    private var kept: LinkedHashMap<String, Kept>? = null

    /** A file's name as Commons writes it: spaces, and a capital first. */
    private fun plain(name: String): String = name.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }

    /** The file on Commons behind a photo's address (see [Credits.photoUrl]); null for a photo from anywhere else. */
    internal fun fileOf(photo: String): String? {
        val path = photo.substringBefore('?')
        val name =
            when {
                "upload.wikimedia.org/wikipedia/commons/thumb/" in path -> path.substringBeforeLast('/')
                "upload.wikimedia.org/wikipedia/commons/" in path -> path
                "commons.wikimedia.org/wiki/Special:FilePath/" in path -> path
                else -> return null
            }.substringAfterLast('/')
        // A "+" in an address is a plus, not a space.
        return runCatching { plain(URLDecoder.decode(name.replace("+", "%2B"), "UTF-8")) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** What is known already, by the photo's address. */
    @Synchronized
    private fun known(photos: List<String>): Map<String, Credit> =
        photos.mapNotNull { p -> fileOf(p)?.let { f -> kept?.get(f) }?.let { p to it.credit } }.toMap()

    /**
     * The credits of [photos], by their addresses; those not from Commons are left out, and one Commons couldn't be
     * asked about says where to look. Blocks; call off the screen's thread.
     */
    fun of(context: Context, photos: List<String>): Map<String, Credit> {
        val files = photos.mapNotNull { p -> fileOf(p)?.let { p to it } }.toMap()
        if (files.isEmpty()) return emptyMap()
        val now = System.currentTimeMillis()
        val store = File(context.filesDir, "photocredits.json")
        val ask =
            synchronized(this) {
                val k = kept ?: runCatching { read(store.readText()) }.getOrDefault(LinkedHashMap()).also { kept = it }
                files.values.distinct().filter { f -> k[f].let { it == null || now - it.at > KEEP_MS } }
            }
        val fresh = HashMap<String, Credit>()
        for (some in ask.chunked(AT_ONCE)) {
            runCatching { fresh += parse(asked(some), some) }
                .onFailure { Report.note("Photo credits", "Commons: " + it.message) }
        }
        synchronized(this) {
            val k = kept!!
            if (fresh.isNotEmpty()) {
                for ((f, c) in fresh) {
                    k.remove(f)
                    k[f] = Kept(c, now)
                }
                while (k.size > MOST) k.remove(k.keys.first())
                runCatching { store.writeText(write(k)) }
            }
            return files.mapValues { (_, f) -> k[f]?.credit ?: Credit(f) }
        }
    }

    private fun asked(files: List<String>): String {
        val url =
            API +
                "?action=query&format=json&formatversion=2&redirects=1&prop=imageinfo&iiprop=extmetadata" +
                "&iiextmetadatalanguage=en&iiextmetadatafilter=" +
                URLEncoder.encode("Artist|Attribution|LicenseShortName", "UTF-8") +
                "&titles=" +
                URLEncoder.encode(files.joinToString("|") { "File:$it" }, "UTF-8")
        val call = Request.Builder().url(url).header("User-Agent", AGENT).build()
        // When it is busy, Commons says how many seconds to wait before asking again: done once, if that is soon.
        val wait =
            http.newCall(call).execute().use { r ->
                if (r.isSuccessful) return r.body.string()
                val soon = r.header("Retry-After")?.toLongOrNull()?.takeIf { it <= LONGEST_WAIT }
                if (r.code != 429 && r.code != 503 || soon == null) throw IOException("answered " + r.code)
                soon.coerceAtLeast(1)
            }
        Thread.sleep(wait * 1000)
        return http.newCall(call).execute().use { r ->
            if (!r.isSuccessful) throw IOException("answered " + r.code) else r.body.string()
        }
    }

    /** Commons' answer about [files]: each one's credit, by its name as it was asked for. */
    internal fun parse(text: String, files: List<String>): Map<String, Credit> =
        with(Maze) {
            val query = JsonParser.parseString(text).asJsonObject.part("query") ?: throw IOException("no answer")
            // A renamed file answers under its new name.
            val moved = HashMap<String, String>()
            for (list in listOf("normalized", "redirects")) {
                query.get(list)?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { e ->
                    val o = e.asJsonObject
                    moved[o.words("from")] = o.words("to")
                }
            }
            val pages =
                query.get("pages")?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty().associate { e ->
                    val o = e.asJsonObject
                    val about = o.get("imageinfo")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()?.asJsonObject
                    o.words("title") to about?.part("extmetadata")
                }
            files
                .mapNotNull { f ->
                    var title = "File:$f"
                    repeat(3) { title = moved[title] ?: title }
                    val m = pages[title] ?: return@mapNotNull null
                    val say = { key: String -> words(m.part(key)?.words("value").orEmpty()) }
                    // How they asked to be named, when they did; else who Commons says took it.
                    val who = say("Attribution").takeIf { it.length in 1..160 } ?: say("Artist")
                    val licence = say("LicenseShortName").replace("Public domain", "public domain")
                    if (who.isEmpty() && licence.isEmpty()) null
                    else f to Credit(title.removePrefix("File:"), nobody.replace(who, ""), licence)
                }
                .toMap()
        }

    private val nobody = Regex("^(unknown( ?author| ?photographer)?\\s*)+$", RegexOption.IGNORE_CASE)
    /** Notes in an answer that Commons' own pages keep out of sight. */
    private val hidden = Regex("<(\\w+)[^>]*display:\\s*none[^>]*>.*?</\\1>", RegexOption.DOT_MATCHES_ALL)
    private val spaces = Regex("[\\s\\u00a0]+")
    private val picture = Regex("\\ufffc")

    /** Commons' "<a href=…>Gage&nbsp;Skidmore</a>" as plain words. */
    internal fun words(html: String): String =
        Html.fromHtml(html.replace(hidden, ""), Html.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace(picture, "")
            .replace(spaces, " ")
            .trim()
            .removePrefix("Photo by ")
            .removePrefix("Photo: ")

    internal fun write(k: Map<String, Kept>): String =
        JSONObject()
            .apply {
                k.forEach { (f, v) ->
                    val c = v.credit
                    put(f, JSONObject().put("file", c.file).put("who", c.who).put("licence", c.licence).put("at", v.at))
                }
            }
            .toString()

    internal fun read(text: String): LinkedHashMap<String, Kept> {
        val o = JSONObject(text)
        val all =
            o.keys().asSequence().map { f ->
                val c = o.getJSONObject(f)
                f to Kept(Credit(c.getString("file"), c.getString("who"), c.getString("licence")), c.getLong("at"))
            }
        return all.sortedBy { it.second.at }.toMap(LinkedHashMap())
    }

    /** The credits of [photos] for a page that shows them: those known at once, the rest when Commons has answered. */
    @Composable
    internal fun shown(photos: List<String>): Map<String, Credit> {
        val context = LocalContext.current.applicationContext
        val some = remember(photos) { photos.filter { it.isNotBlank() }.distinct() }
        val found by
            produceState(remember(some) { known(some) }, some) {
                value = known(some)
                // Not for each letter of a name being typed in Search.
                delay(300)
                value = withContext(Dispatchers.IO) { runCatching { of(context, some) }.getOrDefault(value) }
            }
        return found
    }

    /** One photo's credit, under it; on a phone a tap opens its page on Commons. */
    @Composable
    internal fun Line(photo: String) {
        val credit = shown(remember(photo) { listOf(photo) })[photo] ?: return
        val context = LocalContext.current
        // Names, so not put into another language with the rest of the page.
        androidx.compose.material3.Text(
            credit.line,
            color = Soft,
            fontSize = Sizes.here(12.sp),
            modifier =
                if (LocalPhone.current)
                    Modifier.clickable(onClickLabel = "Open the photo's page") { open(context, credit) }
                else Modifier,
        )
    }

    /** At the end of a page of photos: opens the list of who took them. */
    @Composable
    internal fun Row(people: List<Credits.Person>) {
        val some = remember(people) { people.filter { fileOf(it.photo) != null }.distinctBy { it.photo } }
        if (some.isEmpty()) return
        var open by remember { mutableStateOf(false) }
        FocusRow("Photo credits", { open = true }, Modifier.padding(top = 4.dp), look = Look.OTHER, arrow = false)
        if (open) PhotoCreditsSheet(some) { open = false }
    }

    /** Opens the photo's page on Commons, where its licence is in full. */
    internal fun open(context: Context, credit: Credit) {
        val go = Intent(Intent.ACTION_VIEW, Uri.parse(credit.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(go) }.isFailure)
            kueToast(context, "No browser here to open it. On a phone or computer, look for " + credit.file + " on commons.wikimedia.org.")
    }
}
