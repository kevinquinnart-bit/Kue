// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Keeping the TV and the phone in step by themselves.
 *
 * Sync with other device: on by itself. Two KueTVs on the same Wi-Fi with Sync on find each other and agree a secret
 * key between them, the lower of their two, with no code. From then on, whenever KueTV is open on both, each asks the
 * other every minute what it has, and takes whatever is newer.
 *
 * The sign-ins are in what they tell each other, so it is sealed with that key ([Sealed]), and the key itself is only
 * ever sent sealed with a secret the two come to first ([Meeting]): nobody listening on the Wi-Fi can read either.
 *
 * What is kept in step is split into parts (provider details, favourites, add-ons, and so on). Each part carries the
 * time it was last changed, and for each part the newer one wins. So a favourite added on the phone and an add-on added
 * on the TV both survive. Two changes to the same part, made on both devices before they next meet, don't: the later
 * one wins.
 *
 * Text size, the small TV and pause-and-rewind are left out on purpose: a TV and a phone want their own.
 */
object Sync {
    const val PORT = 8768
    const val HELLO = "KueTV in step"

    /** One part as a device holds it: when it was last changed, and what it is. */
    data class Part(val at: Long, val body: String)

    var changes by mutableIntStateOf(0)
        private set

    /** What was last taken from the other device, in plain words, with the time. */
    var lastTook by mutableStateOf("")
        private set

    private val partNames =
        mapOf(
            "account" to "provider details",
            "favourites" to "favourites",
            "favouriteOrder" to "favourites order",
            "addOns" to "add-ons",
            "free" to "free channel lists",
            "hidden" to "hidden categories",
            "subtitles" to "subtitles",
            "madeSubtitles" to "made subtitles",
            "places" to "Carry on watching",
            "reminders" to "reminders",
            "stremio" to "Stremio sign-in",
            "categoryOrder" to "category order",
            "vpn" to "VPN details",
            "watched" to "watched marks",
            "recent" to "Recently watched",
            "mycategories" to "your own categories",
            "renames" to "channel names you changed",
            "channelOrder" to "channel order",
            "recordPlans" to "recordings set",
            "recordSeries" to "series set to record",
        )

    /** The parts in plain words: "add-ons, favourites and reminders". */
    fun words(parts: Set<String>): String {
        val names = parts.map { partNames[it] ?: it }.sorted()
        return if (names.size <= 1) names.joinToString("")
        else names.dropLast(1).joinToString(", ") + " and " + names.last()
    }

    fun tookNote(parts: Set<String>) {
        lastTook = "Got: " + words(parts)
    }

    /** When this device last got an answer from another one. */
    var lastMetMs by mutableLongStateOf(0L)
        private set

    /** What this device answers with when a paired device asks. Refreshed every few seconds while the app is open. */
    @Volatile var published: String = ""

    private fun prefs(context: Context) = Safe.prefs(context, "sync")

    /** The secret key shared by paired devices; empty when this one isn't paired. */
    @Synchronized
    fun key(context: Context): String {
        val p = prefs(context)
        // One from when it was sent as it is, for anybody to have heard: another in its place, agreed again unheard.
        if (p.contains("key")) {
            val on = !p.getString("key", "").isNullOrEmpty()
            p.edit().remove("key").remove("lastKey").putString(KEY, if (on) newKey() else "").apply()
        }
        return p.getString(KEY, "").orEmpty()
    }

    fun setKey(context: Context, key: String) {
        val was = key(context)
        val edit = prefs(context).edit().putString(KEY, key)
        // Stopping keeps the key aside, so keep in step can be turned back on with a press.
        if (key.isEmpty() && was.isNotEmpty()) edit.putString(LAST, was)
        edit.apply()
        changes++
    }

    private const val KEY = "secret"
    private const val LAST = "lastSecret"

    private fun newKey() = Sealed.bytes(16).joinToString("") { "%02x".format(it) }

    /** The other device is there, with a KueTV from before what they tell each other was sealed. */
    var otherIsOld by mutableStateOf(false)
        private set

    /** Turns keep in step back on with the key it had before it was stopped. False when there was none. */
    fun resume(context: Context): Boolean {
        val last = prefs(context).getString(LAST, "").orEmpty()
        if (last.isEmpty()) return false
        setKey(context, last)
        return true
    }

    const val BOTH = "both"
    /** This device's changes go to the other; nothing comes back. */
    const val SEND = "send"
    /** This device takes the other's changes; its own stay here. */
    const val TAKE = "take"

    /** Which way this device syncs. */
    fun direction(context: Context): String = prefs(context).getString("direction", BOTH) ?: BOTH

    fun direction(context: Context, way: String) {
        prefs(context).edit().putString("direction", way).apply()
        changes++
    }

    /** Whether Sync with other device is on here. */
    fun isOn(context: Context): Boolean = key(context).isNotEmpty()

    /** Sync on: with the key it had, or a new one. Found and agreed with the other device by itself. */
    fun turnOn(context: Context) {
        prefs(context).edit().putBoolean("offByUser", false).apply()
        if (!resume(context)) keyOrMake(context)
    }

    /** Sync off, by the user: stays off, not turned on again by itself. */
    fun turnOff(context: Context) {
        prefs(context).edit().putBoolean("offByUser", true).apply()
        setKey(context, "")
    }

    /** On by itself the first time, unless the user turned it off. */
    fun onByDefault(context: Context) {
        if (!isOn(context) && !prefs(context).getBoolean("offByUser", false)) turnOn(context)
    }

    /**
     * Another device asking to sync, with its key: both keep the lower of the two, so any number of devices end up on
     * one key. Answers with the key agreed; empty when Sync is off here.
     */
    fun agree(context: Context, theirs: String): String {
        val mine = key(context)
        if (mine.isEmpty() || theirs.length != 32 || !theirs.all { it in '0'..'9' || it in 'a'..'f' }) return ""
        return minOf(mine, theirs)
    }

    /** This device's key, made now if it has none. */
    private fun keyOrMake(context: Context): String {
        key(context)
            .takeIf { it.isNotEmpty() }
            ?.let {
                return it
            }
        return newKey().also { setKey(context, it) }
    }

    fun pack(parts: Map<String, Part>): String =
        JsonObject()
            .apply {
                parts.forEach { (name, part) ->
                    add(
                        name,
                        JsonObject().apply {
                            addProperty("at", part.at)
                            addProperty("body", part.body)
                        },
                    )
                }
            }
            .toString()

    fun unpack(text: String): Map<String, Part>? = runCatching {
        JsonParser.parseString(text).asJsonObject.entrySet().associate { (name, v) ->
            name to Part(v.asJsonObject.get("at").asLong, v.asJsonObject.get("body").asString)
        }
    }
        .getOrNull()

    /**
     * The parts of [theirs] this device should take in place of its own: the ones changed more recently. Parts this
     * version doesn't know are left alone. When two differ but carry the same time (neither has been changed since the
     * devices were paired), the fuller one wins, the same way on both devices.
     */
    fun newer(mine: Map<String, Part>, theirs: Map<String, Part>): Map<String, Part> = theirs.filter { (name, t) ->
        val m = mine[name] ?: return@filter false
        t.body != m.body &&
            (t.at > m.at ||
                (t.at == m.at &&
                    (t.body.length > m.body.length || (t.body.length == m.body.length && t.body > m.body))))
    }

    private fun mark(body: String) = body.length.toString() + ":" + body.hashCode()

    /**
     * This device's parts, with their times. A part found different from last time has been changed here since, and is
     * given the time now. One never seen before is given the oldest time there is.
     */
    fun current(
        context: Context,
        bodies: Map<String, String>,
        now: Long = System.currentTimeMillis(),
    ): Map<String, Part> {
        val p = prefs(context)
        val edit = p.edit()
        val out = bodies.mapValues { (name, body) ->
            val seen = p.getString("mark.$name", null)
            val at =
                when (seen) {
                    mark(body) -> p.getLong("at.$name", 1)
                    null -> 1L
                    else -> now
                }
            if (seen != mark(body)) edit.putString("mark.$name", mark(body)).putLong("at.$name", at)
            Part(at, body)
        }
        edit.apply()
        return out
    }

    /** Notes that a part was taken from another device, as it now stands here, with the time it carried there. */
    fun adopted(context: Context, name: String, body: String, at: Long) {
        prefs(context).edit().putString("mark.$name", mark(body)).putLong("at.$name", at).apply()
    }

    /**
     * Asks each paired device on the Wi-Fi what it has. The ones that answered last time are tried first; if none
     * answers, the network is looked over again, at most every five minutes. Call off the main thread.
     */
    fun pull(context: Context, key: String): List<Map<String, Part>> {
        val mine = PhoneSetup.localAddress() ?: return emptyList()
        val p = prefs(context)
        val known = p.getString("peers", "").orEmpty().split('\n').filter { it.isNotBlank() && it != mine }
        var old = false
        val ask: (String) -> Map<String, Part>? = { host ->
            val said = answerOf(host, key)
            if (said is Said.Old) old = true
            when (said) {
                is Said.Parts -> said.parts
                // A KueTV with Sync on but another key: the two agree one, with no code.
                Said.OtherKey -> {
                    val agreed = meet(host, key)
                    when {
                        agreed.isEmpty() -> null
                        agreed == key -> (answerOf(host, key) as? Said.Parts)?.parts
                        // Their key is the one kept: taken here, and the next round syncs with it.
                        agree(context, agreed) == agreed -> {
                            setKey(context, agreed)
                            null
                        }
                        else -> null
                    }
                }
                else -> null
            }
        }
        var got = known.mapNotNull(ask)
        val now = System.currentTimeMillis()
        // Looked for every minute until the other device is first met, then every five minutes when it isn't there.
        val every = if (lastMetMs == 0L) 60_000 else 5 * 60_000
        if (got.isEmpty() && now - p.getLong("looked", 0) > every) {
            val found = Neighbours.find(mine, PORT, HELLO).filter { it != mine }
            p.edit().putLong("looked", now).putString("peers", found.joinToString("\n")).apply()
            got = found.mapNotNull(ask)
        }
        if (got.isNotEmpty()) lastMetMs = now
        otherIsOld = old && got.isEmpty()
        return got
    }

    /** What a device on the Wi-Fi said when asked what it has. */
    internal sealed interface Said {
        class Parts(val parts: Map<String, Part>) : Said

        data object OtherKey : Said

        data object Old : Said

        data object Nothing : Said
    }

    /** Asks [host] what it has. The question has a number of its own, which its answer is sealed with. */
    internal fun answerOf(host: String, key: String, port: Int = PORT): Said {
        val number = Sealed.written(Sealed.bytes(12))
        val r = Neighbours.ask(host, port, "/what?n=$number", 2_000) ?: return Said.Nothing
        return when (r.first) {
            200 ->
                Sealed.open(key, r.second, about(number))?.let { unpack(it) }?.let { Said.Parts(it) } ?: Said.OtherKey
            403 -> Said.Old
            else -> Said.Nothing
        }
    }

    internal fun about(number: String) = "what it has, asked $number"

    /**
     * Agrees a key with [host], whose own is another: the lower of the two. Empty when it came to nothing. Each key is
     * sent only sealed with the secret the two have just come to.
     */
    internal fun meet(host: String, key: String, port: Int = PORT): String {
        val meeting = Meeting()
        val r = Neighbours.ask(host, port, "/meet?h=" + meeting.mine, 3_000)?.takeIf { it.first == 200 } ?: return ""
        val (half, sealed) = r.second.trim().split('.').takeIf { it.size == 2 } ?: return ""
        val secret = meeting.secret(half, asked = meeting.mine) ?: return ""
        val theirs = Sealed.open(secret, sealed, "the key here") ?: return ""
        if (theirs <= key) return theirs
        val said =
            Neighbours.ask(
                host,
                port,
                "/agree?h=" + meeting.mine + "&k=" + Sealed.seal(secret, key, "the key there"),
                3_000,
            )
        return if (said?.first == 200) key else ""
    }
}

/** Answers paired devices that ask what this one has. Runs only while KueTV is on screen. */
class SyncServer(
    private val key: String,
    private val port: Int = Sync.PORT,
    private val onAgree: (String) -> String = { "" },
) {
    @Volatile private var socket: ServerSocket? = null

    /** This device's half of every secret it comes to while it answers. */
    private val meeting by lazy { Meeting() }

    /** Opens its door. With a new key it is opened again just as the one before closes, which can take a moment. */
    fun start(): Boolean {
        val server =
            (0 until TRIES).firstNotNullOfOrNull { n ->
                if (n > 0) Thread.sleep(PAUSE_MS)
                runCatching { ServerSocket(port) }.getOrNull()
            } ?: return false
        socket = server
        thread(isDaemon = true, name = "kuetv-in-step") {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching { answer(client) }
                    runCatching { client.close() }
                }
            }
        }
        return true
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
            path == "/hello" -> send(client, 200, Sync.HELLO)
            // Said to whoever asks, but only a device with the same key can read it.
            path.startsWith("/what?n=") ->
                if (Sync.published.isEmpty()) send(client, 503, "not yet")
                else send(client, 200, Sealed.seal(key, Sync.published, Sync.about(path.removePrefix("/what?n="))))
            // Another KueTV with Sync on, to agree a key: this one's half of a secret, and the key here sealed with it.
            path.startsWith("/meet?h=") -> {
                val theirs = path.removePrefix("/meet?h=")
                val secret = meeting.secret(theirs, asked = theirs)
                if (secret == null || onAgree(key).isEmpty()) send(client, 403, "no")
                else send(client, 200, meeting.mine + "." + Sealed.seal(secret, key, "the key here"))
            }
            // Its own key, the lower of the two.
            path.startsWith("/agree?h=") -> {
                val theirs = path.removePrefix("/agree?h=").substringBefore('&')
                val lower =
                    meeting.secret(theirs, asked = theirs)?.let {
                        Sealed.open(it, path.substringAfter("&k=", ""), "the key there")
                    }
                val agreed = lower?.let(onAgree).orEmpty()
                send(client, if (agreed.isEmpty()) 403 else 200, if (agreed.isEmpty()) "no" else "yes")
            }
            else -> send(client, 403, "no")
        }
    }

    private fun send(client: Socket, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val out = client.getOutputStream()
        out.write(
            ("HTTP/1.1 $status X\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                .toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private companion object {
        const val TRIES = 20
        const val PAUSE_MS = 150L
    }
}
