// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Puts the TV to sleep from a phone on the same Wi-Fi: from KueTV on the phone, or from any phone's browser at the TV's
 * address on [PORT]. The TV answers while KueTV runs on it (started when KueTV opens, and by the Home button watcher,
 * which keeps it going whatever app is on screen). Nothing leaves the home network.
 *
 * Also plays a YouTube video sent from the phone: share the link to "Play on the TV", and the TV opens that video in
 * its own YouTube app. Only YouTube links are taken.
 */
object TvRemote {
    const val PORT = 8769
    const val HELLO = "KueTV remote"

    @Volatile private var socket: ServerSocket? = null
    @Volatile private var app: Context? = null
    /** KueTV is on the TV's screen (set by its main screen). */
    @Volatile var inFront = false

    /** Started by the Home button watcher; it keeps running while the watcher does. */
    fun start(context: Context? = null) {
        if (context != null) app = context.applicationContext
        if (socket != null) return
        val server =
            runCatching { ServerSocket(PORT) }.getOrNull()
                ?: run {
                    Report.note("TV remote", "not started: its door is in use")
                    return
                }
        socket = server
        Report.note("TV remote", "listening on " + (PhoneSetup.localAddress() ?: "?") + ":" + PORT)
        thread(isDaemon = true, name = "tv-remote") {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching { answer(client) }
                    runCatching { client.close() }
                }
            }
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun answer(client: Socket) {
        client.soTimeout = 8_000
        val first = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8)).readLine() ?: return
        val path = first.split(' ').getOrNull(1).orEmpty()
        when {
            path == "/hello" -> send(client, "text/plain", HELLO)
            path.startsWith("/play?") -> {
                val link = runCatching {
                    URLDecoder.decode(path.substringAfter("u=").substringBefore('&'), "UTF-8")
                }
                    .getOrDefault("")
                Report.note("TV remote", "asked to play a link by " + (client.inetAddress?.hostAddress ?: "?"))
                send(client, "text/plain", play(link))
            }
            path.startsWith("/search?") -> {
                val words = runCatching {
                    URLDecoder.decode(path.substringAfter("q=").substringBefore('&'), "UTF-8")
                }
                    .getOrDefault("")
                Report.note("TV remote", "asked to search by " + (client.inetAddress?.hostAddress ?: "?"))
                send(client, "text/plain", search(words))
            }
            // A video lent by the phone (or found on the network) to play in KueTV's own player.
            path.startsWith("/video?") -> {
                val q = query(path)
                Report.note("TV remote", "asked to play a video by " + (client.inetAddress?.hostAddress ?: "?"))
                send(client, "text/plain", video(q["u"].orEmpty(), q["n"].orEmpty()))
            }
            // The phone lending its connection to the Irish players here, or taking it back.
            path.startsWith("/through?") -> {
                val asker = client.inetAddress?.hostAddress.orEmpty()
                val answer = app?.let { PhoneLink.asked(it, asker, query(path)) }
                send(client, "text/plain", answer ?: "Open KueTV on the TV first")
            }
            path.startsWith("/sleep") -> {
                Report.note("TV remote", "asked to sleep by " + (client.inetAddress?.hostAddress ?: "?"))
                val ok = HomeGuard.sleepTv()
                send(
                    client,
                    "text/html",
                    page(
                        if (ok) "<h1>The TV is going to sleep</h1><p>Good night. You can close this page.</p>"
                        else
                            "<h1>The TV didn't go to sleep</h1><p>Its Home button watcher isn't running. Use the TV's remote this time.</p>"
                    ),
                )
            }
            else ->
                send(
                    client,
                    "text/html",
                    page(
                        "<h1>KueTV</h1><form method=\"get\" action=\"/sleep\"><button type=\"submit\">Put the TV to sleep</button></form>"
                    ),
                )
        }
    }

    /** What follows the "?" in what was asked: each name and its value. */
    private fun query(path: String): Map<String, String> =
        path
            .substringAfter('?')
            .split('&')
            .mapNotNull { p ->
                p.split('=', limit = 2)
                    .takeIf { it.size == 2 }
                    ?.let { it[0] to runCatching { URLDecoder.decode(it[1], "UTF-8") }.getOrDefault("") }
            }
            .toMap()

    private fun page(inner: String) =
        "<!doctype html><html><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>KueTV</title><style>" +
            "body{font-family:sans-serif;background:#0e1626;color:#fff;margin:0;padding:22px;font-size:18px}h1{font-size:24px}p{color:#b9c2d3}" +
            "button{margin-top:22px;width:100%;padding:22px;font-size:22px;border:0;border-radius:12px;background:#ffd23f;font-weight:bold}" +
            "</style></head><body>$inner</body></html>"

    private fun send(client: Socket, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                .toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    /** The YouTube apps a TV may have: Fire TV's, Android TV's, Google TV's, and the phone one. */
    val youTubeApps =
        listOf(
            "com.amazon.firetv.youtube",
            "com.google.android.youtube.tv",
            "com.google.android.youtube.googletv",
            "com.google.android.youtube",
        )

    /** On the TV: opens the video in the TV's YouTube app. The answer is what the phone shows. */
    private fun play(link: String): String {
        val context = app ?: return "The TV isn't ready. Open KueTV on the TV once, then try again."
        val v = YouTubeLink.parse(link) ?: return "That isn't a YouTube video link."
        val watch = YouTubeLink.watchUrl(v)
        val pm = context.packageManager
        val tries =
            youTubeApps
                .filter { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
                .flatMap { pkg ->
                    listOf(
                        Intent(Intent.ACTION_VIEW, Uri.parse(watch)).setPackage(pkg),
                        Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + v.id)).setPackage(pkg),
                    )
                } + Intent(Intent.ACTION_VIEW, Uri.parse(watch))
        for (intent in tries) {
            val ok = runCatching {
                // Whatever is on screen: the Home button watcher lets KueTV open another app from behind.
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }
                .isSuccess
            if (ok) {
                Report.note(
                    "TV remote",
                    "opened " +
                        v.id +
                        " in " +
                        (intent.`package` ?: "the TV's choice") +
                        (if (inFront) " (KueTV in front)"
                        else if (HomeGuard.running != null) " (Home button watcher on)"
                        else " (KueTV behind another app)"),
                )
                // Android 10 on lets an app behind others open a screen only with the Home button watcher running.
                return if (inFront || HomeGuard.running != null || Build.VERSION.SDK_INT < 29) "Playing on the TV."
                else "Sent. If the TV doesn't change, go to KueTV on the TV and send it again."
            }
        }
        Report.note("TV remote", "no app on the TV opened " + v.id)
        return "The TV has no YouTube app that would open it."
    }

    /** A video for KueTV's player to play, asked for by the phone; taken by the app's screen. */
    var videoAsked by mutableStateOf<Playable?>(null)

    /** Plays [url], a video on this Wi-Fi only (the phone's or a network box's), in KueTV's player. */
    private fun video(url: String, name: String): String {
        val context = app ?: return "The TV isn't ready. Open KueTV on the TV once, then try again."
        if (!onThisWifi(url)) return "That video isn't on this Wi-Fi."
        Handler(Looper.getMainLooper()).post {
            videoAsked = Playable(name.ifBlank { "Video from the phone" }, url)
        }
        showKueTv(context)
        return "Playing on the TV: " + name.ifBlank { "the video" }
    }

    /** Brings KueTV to the front. False when the TV doesn't allow it. */
    internal fun showKueTv(context: Context): Boolean =
        synchronized(PhoneLink.turn) {
            PhoneLink.raised(context) ||
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                }
                    .isSuccess
        }

    /** Whether [url] is a plain web address on a home network (192.168.…, 10.…, 172.16–31.…). */
    internal fun onThisWifi(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull() ?: return false
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        val p = host.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return p[0] == 10 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31)
    }

    /** Words said on the phone: KueTV comes to the front on Search with them. */
    private fun search(words: String): String {
        val context = app ?: return "The TV isn't ready. Open KueTV on the TV once, then try again."
        val w = words.trim().take(80)
        if (w.length < 2) return "Nothing to search for."
        Handler(Looper.getMainLooper()).post { VoiceSearch.ask(w) }
        val shown = showKueTv(context)
        Report.note(
            "TV remote",
            "search for \"" +
                w +
                "\"" +
                if (inFront) " (KueTV in front)"
                else if (shown) " (KueTV brought to the front)" else " (KueTV couldn't come to the front)",
        )
        return if (inFront || HomeGuard.running != null || Build.VERSION.SDK_INT < 29)
            "Searching the TV for \"" + w + "\"."
        else "Sent. If the TV doesn't change, open KueTV on the TV."
    }

    /**
     * From the phone: a video on this Wi-Fi (a NAS's) for the TV to play in KueTV. The answer is what to tell the
     * viewer.
     */
    fun videoFromPhone(context: Context, url: String, name: String): String {
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        val tv =
            findTv(context, mine)
                ?: return "No TV with KueTV found on this Wi-Fi. Is the TV on, and the phone on the same Wi-Fi?"
        val answer =
            Neighbours.ask(
                tv,
                PORT,
                "/video?u=" + URLEncoder.encode(url, "UTF-8") + "&n=" + URLEncoder.encode(name, "UTF-8"),
                3_000,
            ) ?: return "The TV didn't answer. Try again."
        return if (answer.second.startsWith("<!doctype")) "Update KueTV on the TV first." else answer.second.trim()
    }

    /**
     * From the phone: words to search for on the TV. The answer is what to tell the viewer. Off the screen's thread.
     */
    fun searchFromPhone(context: Context, words: String): String {
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        val tv =
            findTv(context, mine)
                ?: return "No TV with KueTV found on this Wi-Fi. Is the TV on, and the phone on the same Wi-Fi?"
        val answer =
            Neighbours.ask(tv, PORT, "/search?q=" + URLEncoder.encode(words, "UTF-8"), 3_000)
                ?: return "The TV didn't answer. Try again."
        return if (answer.second.startsWith("<!doctype")) "Update KueTV on the TV first." else answer.second.trim()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("tv-remote", Context.MODE_PRIVATE)

    /**
     * From the phone: the TV with KueTV on this Wi-Fi (the one found last time first), or null. Without [search], only
     * where it was last time. Off the screen's thread.
     */
    internal fun findTv(context: Context, mine: String, search: Boolean = true): String? {
        val known = prefs(context).getString("tv", "").orEmpty()
        if (known.isNotEmpty() && Neighbours.ask(known, PORT, "/hello", 1_500)?.second == HELLO) return known
        if (!search) return null
        val tv = Neighbours.find(mine, PORT, HELLO).firstOrNull { it != mine } ?: return null
        prefs(context).edit().putString("tv", tv).apply()
        return tv
    }

    /**
     * From the phone: sends a YouTube link to the TV to play. The answer is what to tell the viewer. Off the screen's
     * thread.
     */
    fun playFromPhone(context: Context, link: String): String {
        if (YouTubeLink.parse(link) == null) return "That isn't a YouTube video link."
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        val tv = findTv(context, mine) ?: return "No TV found. Open KueTV on the TV, then send it again."
        val answer =
            Neighbours.ask(tv, PORT, "/play?u=" + URLEncoder.encode(link, "UTF-8"), 3_000)
                ?: return "The TV didn't answer. Try again."
        // A TV still on an older KueTV shows its own page instead of playing.
        return if (answer.second.startsWith("<!doctype")) "Update KueTV on the TV first." else answer.second.trim()
    }

    /**
     * From the phone: finds the TV on the Wi-Fi (the one found last time first) and asks it to sleep. The answer is
     * what to tell the viewer. Off the screen's thread.
     */
    fun sleepFromPhone(context: Context): String {
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        val tv =
            findTv(context, mine)
                ?: return "No TV with KueTV found on this Wi-Fi. Is the TV on, and the phone on the same Wi-Fi?"
        return if (Neighbours.ask(tv, PORT, "/sleep", 2_000)?.first == 200) "The TV is going to sleep."
        else "The TV didn't answer. Try again."
    }
}

/**
 * A YouTube video link in its parts: the video and where to start (seconds, 0 for the start). Plain Kotlin, so the
 * checks can test it.
 */
object YouTubeLink {
    data class Video(val id: String, val start: Int)

    private val idShape = Regex("^[A-Za-z0-9_-]{11}$")

    /** The first YouTube video link in [text] (a share often carries words around the link), or null. */
    fun parse(text: String): Video? {
        val link = Regex("https?://\\S+").find(text)?.value ?: return null
        val uri = runCatching { URI(link.trimEnd('.', ',', ')')) }.getOrNull() ?: return null
        val host =
            uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") ?: return null
        val path = uri.path.orEmpty()
        val query =
            uri.rawQuery
                .orEmpty()
                .split('&')
                .mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
                .toMap()
        val id =
            when {
                host == "youtu.be" -> path.trim('/').substringBefore('/')
                host == "youtube.com" && path == "/watch" -> query["v"].orEmpty()
                host == "youtube.com" &&
                    (path.startsWith("/shorts/") || path.startsWith("/live/") || path.startsWith("/embed/")) ->
                    path.split('/').getOrNull(2).orEmpty()
                else -> ""
            }
        if (!idShape.matches(id)) return null
        return Video(id, seconds(query["t"] ?: query["start"]))
    }

    /** "90", "90s", "1m30s", "1h2m3s" to seconds. */
    fun seconds(t: String?): Int {
        if (t.isNullOrBlank()) return 0
        t.toIntOrNull()?.let {
            return it
        }
        var total = 0
        for (m in Regex("(\\d+)([hms])").findAll(t)) total +=
            m.groupValues[1].toInt() *
                when (m.groupValues[2]) {
                    "h" -> 3600
                    "m" -> 60
                    else -> 1
                }
        return total
    }

    fun watchUrl(v: Video): String =
        "https://www.youtube.com/watch?v=" + v.id + if (v.start > 0) "&t=" + v.start + "s" else ""
}
