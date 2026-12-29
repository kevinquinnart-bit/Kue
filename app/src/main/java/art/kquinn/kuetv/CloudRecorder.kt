// v2026.12.29.4
package art.kquinn.kuetv

// The server side is cloud-recorder/recorder.py in this repository.

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * KueTV's recorder in the cloud: a small server of the person's that records what is set to record "in the cloud", so
 * neither the TV nor the phone has to be on, keeps the recordings and plays them to KueTV anywhere. Reached by its
 * address and a secret key, given once as one link ("http://1.2.3.4:8090/?key=…") and kept in step between devices.
 */
object CloudRecorder {
    private val http by lazy { Provider.http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build() }

    var changes by mutableIntStateOf(0)
        private set

    data class Recording(
        val id: String,
        val title: String,
        val channel: String,
        val startMs: Long,
        val stopMs: Long,
        val bytes: Long,
        val watched: Boolean,
        /** What the guide said about it, from recorder v5. */
        val about: String = "",
        /** Set by "every showing". */
        val series: Boolean = false,
        /** Made from a locked version of the channel: nothing in it can be played. From recorder v6. */
        val locked: Boolean = false,
        /** The recorder has made subtitles for it. From recorder v7. */
        val subtitles: Boolean = false,
        /** Until when its link works; 0 when it isn't shared. From recorder v8. */
        val sharedUntil: Long = 0,
    )

    /** [provider]: recorded from the provider, on its one connection; false from a free version of the channel. */
    data class Now(
        val id: String,
        val title: String,
        val channel: String,
        val untilMs: Long,
        val provider: Boolean = false,
        val startMs: Long = 0,
        val planId: Int = 0,
    )

    /** [have]: the plans whose episode is already recorded, so they won't be again. */
    data class Status(
        val freeGb: Double,
        val plans: Int,
        val recording: List<Now>,
        val failed: List<String>,
        val have: Set<Int> = emptySet(),
        val bad: Set<String> = emptySet(),
        /** Null before recorder v7. */
        val words: WordsStatus? = null,
        val version: Int = 0,
    )

    /**
     * Where one plan plays from: its addresses, how many at the front are free, and the provider's kept copy
     * afterwards.
     */
    class Sources(val urls: List<String>, val free: Int, val catchUp: String = "")

    /** What is being recorded from the provider now, or null. While it is, KueTV keeps off the provider unless told. */
    var onProvider by mutableStateOf<Now?>(null)
        private set

    /** The recordings kept, by channel and start, for the guide's marks. */
    var kept by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /** What is being recorded now, for the guide's marks. */
    var recordingNow by mutableStateOf<List<Now>>(emptyList())
        private set

    fun nowOf(channel: String, startMs: Long): Now? = recordingNow.firstOrNull {
        mark(it.channel, it.startMs) == mark(channel, startMs)
    }

    /** Free versions the recorder found showing an "offline" card today. */
    @Volatile
    var offline: Set<String> = emptySet()
        private set

    private fun mark(channel: String, startMs: Long) = channel.trim().lowercase() + "|" + startMs / 60_000

    /** Goes up when a recording is shared or no longer is, for a list of them that is showing to be asked for again. */
    var shareChanges by mutableIntStateOf(0)
        private set

    fun shareChanged() {
        shareChanges++
    }

    /** The recording of a programme, by its id, or null. */
    fun recorded(channel: String, startMs: Long): String? = kept[mark(channel, startMs)]

    /** Whether [url] is the provider's own while a recording needs the provider. */
    fun keepOff(context: Context, url: String): Boolean {
        if (onProvider == null) return false
        val server = AccountStore.load(context).server.substringAfter("://").substringBefore('/').substringBefore(':')
        return server.isNotEmpty() && url.substringAfter("://").substringBefore('/').substringBefore(':') == server
    }

    /** Asks what is recording and what is kept. Off the screen's thread. */
    fun look(context: Context) {
        if (!isSet(context)) {
            onProvider = null
            kept = emptyMap()
            recordingNow = emptyList()
            return
        }
        runCatching {
            val s = status(context)
            tell(s.words)
            recordingNow = s.recording
            offline = s.bad
            onProvider = s.recording.firstOrNull { it.provider }
            kept = recordings(context).filterNot { it.locked }.associate { mark(it.channel, it.startMs) to it.id }
        }
            .onFailure {
                onProvider = null
                recordingNow = emptyList()
            }
    }

    @Volatile private var told = ""

    /** For the report: the server, and how it stands with subtitles, each time that changes. */
    private fun tell(words: WordsStatus?) {
        val now = words?.let { w ->
            (if (!w.on) "switched off"
            else w.why.ifEmpty { if (w.now.isEmpty()) "none being made" else "making some" }) +
                " · " +
                w.server.substringBefore(", ") +
                w.server.substringAfter(" free")
        }
        if (now == null || now == told) return
        told = now
        Report.note("Recorder's subtitles", now)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    fun address(context: Context): String = prefs(context).getString("address", "").orEmpty()

    fun key(context: Context): String = prefs(context).getString("key", "").orEmpty()

    fun isSet(context: Context): Boolean = address(context).isNotEmpty() && key(context).isNotEmpty()

    /** The link as given, for the settings: empty when not set. */
    fun link(context: Context): String = if (isSet(context)) address(context) + "/?key=" + key(context) else ""

    /** Keeps the recorder's link; empty takes it away. False when it isn't a recorder link. */
    fun setLink(context: Context, text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) {
            set(context, "", "")
            return true
        }
        val parsed = parse(t) ?: return false
        set(context, parsed.first, parsed.second)
        return true
    }

    fun set(context: Context, address: String, key: String) {
        prefs(context).edit().putString("address", address).putString("key", key).apply()
        RecordOn.load(context)
        Choices.touch()
        changes++
    }

    /** "http://1.2.3.4:8090/?key=abc" (words around it are fine) as (address, key); null when it isn't one. */
    internal fun parse(text: String): Pair<String, String>? {
        val link = Regex("https?://\\S+").find(text)?.value ?: return null
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        val key =
            uri.rawQuery
                .orEmpty()
                .split('&')
                .firstOrNull { it.startsWith("key=") }
                ?.removePrefix("key=")
                ?.takeIf { it.length >= 16 } ?: return null
        val port = if (uri.port > 0) ":" + uri.port else ""
        return (uri.scheme + "://" + host + port) to key
    }

    /** Where a recording plays from. */
    fun videoUrl(context: Context, id: String): String = address(context) + "/v/" + id + ".ts?key=" + key(context)

    /** Which recording of its [url] plays; null for anything else. */
    fun idOf(context: Context, url: String): String? =
        url.takeIf { isSet(context) && it.startsWith(address(context) + "/v/") }
            ?.removePrefix(address(context) + "/v/")
            ?.substringBefore('?')
            ?.removeSuffix(".ts")
            ?.takeIf { it.isNotEmpty() }

    private fun request(context: Context, path: String) =
        Request.Builder().url(address(context) + path).header("X-Key", key(context))

    private fun call(r: Request): Pair<Int, String> = http.newCall(r).execute().use { it.code to it.body.string() }

    /**
     * Sends the plans set to record in the cloud: each with its addresses, the free version of the channel first so the
     * provider's one connection is left for watching. [at]: when the list was last changed on this device; the recorder
     * turns away a list older than the one it has. Returns how many it keeps, or null when it turned it away. Off the
     * screen's thread.
     */
    fun sendPlans(context: Context, at: Long, plans: List<Timed>, sources: (Timed) -> Sources): Int? {
        val list = JsonArray()
        plans.forEach { p ->
            list.add(
                JsonObject().apply {
                    addProperty("id", p.id)
                    addProperty("title", p.title)
                    addProperty("channel", p.channel)
                    addProperty("start", p.startMs)
                    addProperty("stop", p.stopMs)
                    addProperty("ua", Provider.USER_AGENT)
                    val s = sources(p)
                    add("urls", JsonArray().also { a -> s.urls.forEach { a.add(it) } })
                    addProperty("free", s.free)
                    if (s.catchUp.isNotEmpty()) addProperty("catchup", s.catchUp)
                    if (p.ep.isNotEmpty()) addProperty("ep", p.ep)
                    if (p.series) addProperty("series", true)
                    if (p.about.isNotEmpty()) addProperty("about", p.about)
                }
            )
        }
        val body =
            JsonObject()
                .apply {
                    addProperty("at", at)
                    add("plans", list)
                }
                .toString()
        val (code, text) =
            call(request(context, "/api/plans").put(body.toRequestBody("application/json".toMediaType())).build())
        return when (code) {
            200 -> runCatching { JsonParser.parseString(text).asJsonObject.get("plans").asInt }.getOrDefault(plans.size)
            409 -> null
            else -> throw IOException("the recorder answered $code")
        }
    }

    fun recordings(context: Context): List<Recording> {
        val (code, text) = call(request(context, "/api/recordings").build())
        if (code != 200) throw IOException("the recorder answered $code")
        return readRecordings(text)
    }

    internal fun readRecordings(text: String): List<Recording> =
        JsonParser.parseString(text).asJsonArray.mapNotNull { e ->
            runCatching {
                val o = e.asJsonObject
                Recording(
                    o.get("id").asString,
                    o.get("title").asString,
                    o.get("channel")?.asString.orEmpty(),
                    o.get("start").asLong,
                    o.get("stop").asLong,
                    o.get("bytes")?.asLong ?: 0,
                    o.get("watched")?.asBoolean ?: false,
                    o.get("about")?.asString.orEmpty(),
                    o.get("series")?.asBoolean ?: false,
                    o.get("locked")?.asBoolean ?: false,
                    o.get("words")?.asString == "made",
                    o.get("shared")?.asLong ?: 0,
                )
            }
                .getOrNull()
        }

    fun status(context: Context): Status {
        val (code, text) = call(request(context, "/api/status").build())
        if (code != 200) throw IOException("the recorder answered $code")
        knock(context, text)
        return readStatus(text)
    }

    /** Where the recorder answers with its secure links. */
    internal var securePort = 443
    @Volatile internal var knockedAt = 0L

    /**
     * Comes in by the recorder's secure port when nothing has yet, by what it says of itself in [status]. That shows
     * the recorder that the port is open to the outside, which is what it waits for to fetch a certificate for its
     * links.
     */
    private fun knock(context: Context, status: String) {
        val secure = runCatching { JsonParser.parseString(status).asJsonObject.getAsJsonObject("secure") }.getOrNull()
        val host = runCatching { URI(address(context)).host }.getOrNull()
        val now = System.currentTimeMillis()
        if (secure == null || host == null || now - knockedAt < TimeUnit.MINUTES.toMillis(10)) return
        if (runCatching { secure.get("asked").asBoolean }.getOrDefault(true)) return
        knockedAt = now
        thread(isDaemon = true, name = "knock") {
            runCatching {
                Socket().use {
                    it.connect(InetSocketAddress(host, securePort), 5_000)
                    // How a secure connection begins; no more is needed.
                    it.getOutputStream().write(0x16)
                }
            }
        }
    }

    internal fun readStatus(text: String): Status {
        val o = JsonParser.parseString(text).asJsonObject
        val now =
            o.getAsJsonArray("recording")
                ?.mapNotNull { e ->
                    runCatching {
                        val r = e.asJsonObject
                        val start = r.get("start")?.asLong ?: 0
                        Now(
                            r.get("id").asString + "-" + start / 1000,
                            r.get("title").asString,
                            r.get("channel")?.asString.orEmpty(),
                            r.get("until").asLong,
                            r.get("provider")?.asBoolean ?: false,
                            start,
                            r.get("id").asString.toIntOrNull() ?: 0,
                        )
                    }
                        .getOrNull()
                }
                .orEmpty()
        val failed =
            o.getAsJsonArray("failed")
                ?.mapNotNull { e ->
                    runCatching {
                        val f = e.asJsonObject
                        // With why, from recorder v3.
                        f.get("title").asString +
                            (f.get("why")?.asString?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
                    }
                        .getOrNull()
                }
                .orEmpty()
        return Status(
            o.get("free_gb")?.asDouble ?: 0.0,
            o.get("plans")?.asInt ?: 0,
            now,
            failed,
            o.getAsJsonArray("have")?.mapNotNull { runCatching { it.asInt }.getOrNull() }.orEmpty().toSet(),
            o.getAsJsonArray("bad")?.mapNotNull { runCatching { it.asString }.getOrNull() }.orEmpty().toSet(),
            WordsStatus.read(o),
            o.get("version")?.asInt ?: 0,
        )
    }

    /**
     * The subtitles made of a recording, from [fromMs] of it on (recorder v7). One of before that has none to give. Off
     * the screen's thread.
     */
    internal fun words(context: Context, id: String, fromMs: Long): RecorderWords.Part {
        val (code, text) = call(request(context, "/s/$id?from=$fromMs").build())
        if (code == 404) return RecorderWords.Part(0, whole = false, never = true, emptyList())
        if (code != 200) throw IOException("the recorder answered $code")
        return RecorderWords.read(text)
    }

    /** Whether the recorder makes subtitles, for every recording. Off the screen's thread. */
    internal fun makeWords(context: Context, on: Boolean) {
        val body = JsonObject().apply { addProperty("on", on) }.toString()
        runCatching {
            call(request(context, "/api/words").put(body.toRequestBody("application/json".toMediaType())).build())
        }
    }

    /** A picture taken from the recording itself (recorder v5). */
    fun photoUrl(context: Context, id: String): String = address(context) + "/p/" + id + ".jpg?key=" + key(context)

    /**
     * Takes one off, stopping it if it is recording now. The server's answer: 200, 404 before v5, 0 for none. Off the
     * screen's thread.
     */
    fun cancel(context: Context, planId: Int, keep: Boolean): Int = runCatching {
        call(request(context, "/api/plans/" + planId + (if (keep) "?keep=1" else "")).delete().build()).first
    }
        .getOrDefault(0)

    /** Records one after all that was taken off. */
    fun again(context: Context, planId: Int) {
        if (isSet(context))
            runCatching {
                call(request(context, "/api/plans/$planId/again").post(ByteArray(0).toRequestBody()).build())
            }
    }

    fun watched(context: Context, id: String) {
        runCatching { call(request(context, "/api/recordings/$id/watched").post(ByteArray(0).toRequestBody()).build()) }
    }

    /** A recording's own link and until when it works, or [why] there is none. */
    class Shared(val link: String?, val untilMs: Long, val why: String = "")

    /** Has the recorder make a link that plays this one recording to whoever has it. Off the screen's thread. */
    fun share(context: Context, id: String): Shared {
        val (code, text) =
            call(request(context, "/api/recordings/$id/share").post(ByteArray(0).toRequestBody()).build())
        if (code == 200) {
            val o = JsonParser.parseString(text).asJsonObject
            val whole = o.get("link")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val link = whole.takeIf { it.startsWith("https://") } ?: (address(context) + o.get("path").asString)
            return Shared(link, o.get("until").asLong)
        }
        val old = code == 404 && runCatching { status(context).version < 8 }.getOrDefault(false)
        val why =
            when {
                old -> "Your recorder is about to update itself for this. Try again in an hour."
                code == 507 -> "The recorder is too full to share it. Delete a recording first."
                code == 409 -> "It's from a locked channel, so it can't be played."
                code == 404 -> "The recorder no longer has it."
                else -> "The recorder didn't answer. Try again."
            }
        return Shared(null, 0, why)
    }

    /**
     * Why the recorder's links don't open the secure way, for the report; from recorder v9. Off the screen's thread.
     */
    fun whyNotSecure(context: Context): String = runCatching {
        val (_, text) = call(request(context, "/api/status").build())
        val o = JsonParser.parseString(text).asJsonObject.getAsJsonObject("secure") ?: return "a recorder before v9"
        val why = o.get("why").asString
        why.ifEmpty { if (o.get("asked").asBoolean) "no certificate yet" else "nothing has come in by port 443" }
    }
        .getOrDefault("it didn't say")

    /** Ends a recording's link. Off the screen's thread. */
    fun unshare(context: Context, id: String): Boolean =
        call(request(context, "/api/recordings/$id/share").delete().build()).first == 200

    fun delete(context: Context, id: String): Boolean = runCatching {
        call(request(context, "/api/recordings/$id").delete().build()).first == 200
    }
        .getOrDefault(false)
}
