// v2026.12.24
package art.kquinn.kuesounds

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.abs
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Lyrics that follow the song, line by line, for singing along. From LRCLIB, a free, open library of song words with
 * their timings: no account, no key and nothing to pay. Kept on the phone once fetched.
 */
object Lyrics {
    /** One line: when it is sung (milliseconds into the song) and its words. */
    data class Line(val at: Long, val words: String)

    /** A song's words: [timed] when LRCLIB has them line by line, else [plain]; [none] when it has neither. */
    data class Words(val timed: List<Line> = emptyList(), val plain: String = "", val instrumental: Boolean = false) {
        val none: Boolean
            get() = timed.isEmpty() && plain.isBlank() && !instrumental
    }

    private const val WHO = "KueSounds/1.0 (https://github.com/kevinquinnart-bit/Kue)"
    private lateinit var folder: File

    fun init(context: Context) {
        // "lyrics2": words kept before could be another version's timings (see [choose]).
        folder = File(context.filesDir, "lyrics2").apply { mkdirs() }
    }

    /**
     * Reads "[01:23.45] words" lines: the time each is sung and its words, in order. Lines with no time are left out.
     */
    fun parse(lrc: String): List<Line> {
        val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")
        val out = ArrayList<Line>()
        for (raw in lrc.lines()) {
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) continue
            val words = raw.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val part = m.groupValues[3]
                val ms =
                    when (part.length) {
                        0 -> 0L
                        1 -> part.toLong() * 100
                        2 -> part.toLong() * 10
                        else -> part.take(3).toLong()
                    }
                out += Line(min * 60_000 + sec * 1000 + ms, words)
            }
        }
        return out.sortedBy { it.at }
    }

    /** The line being sung at [ms] into the song: its place in [lines], or -1 before the first. */
    fun lineAt(lines: List<Line>, ms: Long): Int {
        var found = -1
        for ((i, l) in lines.withIndex()) if (l.at <= ms) found = i else break
        return found
    }

    /**
     * How far a song's words are moved to fit its recording, in milliseconds (later when above 0). The library's
     * timings are for one recording; another of the same song can start seconds sooner (Up Where We Belong has two sets
     * there, 8 seconds apart) and its length doesn't tell which is which. Set by ear in karaoke (Fix timing), and kept
     * with the song across devices.
     */
    fun shift(id: String): Long = Sync.get("lyr:$id")?.toLongOrNull() ?: 0L

    fun setShift(id: String, ms: Long) =
        Sync.put("lyr:$id", if (ms == 0L) "" else ms.coerceIn(-120_000, 120_000).toString())

    /**
     * The shift when the line timed at [at] is tapped, as it is heard, at [position]: a tap comes a little after the
     * ear.
     */
    fun shiftFor(at: Long, position: Long): Long = position - TAP_LAG - at

    private const val TAP_LAG = 400L

    /** Words come up a little before they are sung, so there is time to read them. */
    private const val LEAD = 300L

    /** The line to show at [position] with the words moved by [shift]. */
    fun lineNow(lines: List<Line>, position: Long, shift: Long): Int = lineAt(lines, position + LEAD - shift)

    /** "Words 8.4 seconds later", for under Fix timing. */
    fun shiftWords(ms: Long): String {
        if (abs(ms) < 50) return "Words as they came"
        val s = abs(ms) / 100 / 10.0
        return "Words " +
            (if (s % 1.0 == 0.0) s.toInt().toString() else s.toString()) +
            (if (s == 1.0) " second " else " seconds ") +
            if (ms > 0) "later" else "earlier"
    }

    /** Where a song's words are kept once fetched. */
    fun keptFile(id: String): File? =
        if (::folder.isInitialized)
            File(folder, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(80) + ".json")
        else null

    /** A song's kept words as plain lines, without timings; empty when none are kept. For Find by the words. */
    fun keptText(id: String): String {
        val f = keptFile(id) ?: return ""
        if (!f.exists()) return ""
        val w = runCatching { read(f.readText()) }.getOrNull() ?: return ""
        return if (w.timed.isNotEmpty()) w.timed.joinToString("\n") { it.words } else w.plain
    }

    /** One answer from LRCLIB read into words. */
    fun read(json: String): Words {
        val o =
            JsonParser.parseString(json).let {
                if (it.isJsonArray) it.asJsonArray.firstOrNull()?.asJsonObject else it.asJsonObject
            } ?: return Words()
        val timed = o.get("syncedLyrics")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        return Words(
            timed = parse(timed),
            plain = o.get("plainLyrics")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            instrumental = o.get("instrumental")?.takeIf { !it.isJsonNull }?.asBoolean == true,
        )
    }

    /**
     * A song's words: kept ones, or asked of LRCLIB by its artist, name, album and length; failing that, searched for
     * by artist and name, the first with timings kept. Call off the main thread.
     */
    fun get(id: String, artist: String, title: String, album: String, seconds: Long): Words {
        val kept =
            if (::folder.isInitialized)
                File(folder, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(80) + ".json")
            else null
        if (kept != null && kept.exists())
            runCatching {
                return read(kept.readText())
            }
        val name = Library.withoutBrackets(title)
        // By name and length only: LRCLIB matches the length to within 2 seconds. The album isn't asked, as it
        // is often named differently.
        val exact =
            "https://lrclib.net/api/get"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("artist_name", artist)
                .addQueryParameter("track_name", name)
                .apply { if (seconds > 0) addQueryParameter("duration", seconds.toString()) }
                .build()
        var json = if (seconds > 0) ask(exact) else null
        // No timings in that one: another version of the same length may have them.
        if (json == null || read(json).timed.isEmpty()) {
            val search =
                "https://lrclib.net/api/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("artist_name", artist)
                    .addQueryParameter("track_name", name)
                    .build()
            val chosen = ask(search)?.let { choose(it, seconds) }
            if (chosen != null && (json == null || read(json).none || read(chosen).timed.isNotEmpty())) json = chosen
        }
        var words = json?.let { read(it) } ?: Words()
        // Not in LRCLIB: lyrics.ovh, a second free library with no key. Its words carry no timings, so they move down
        // the cover with the song rather than line by line.
        if (words.none) {
            val other = runCatching {
                ask(
                    "https://api.lyrics.ovh/v1/"
                        .toHttpUrl()
                        .newBuilder()
                        .addPathSegment(artist)
                        .addPathSegment(name)
                        .build()
                )
            }
                .getOrNull()
                ?.let { JsonParser.parseString(it).asJsonObject.get("lyrics")?.takeIf { l -> !l.isJsonNull }?.asString }
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            if (other != null) {
                json = JsonObject().apply { addProperty("plainLyrics", other) }.toString()
                words = read(json)
            }
        }
        // Kept only when words were found: a song with none is asked again another time.
        if (json != null && kept != null && !words.none) runCatching { kept.writeText(json) }
        return words
    }

    /**
     * Which of LRCLIB's versions to use. Timings are only taken from a version within 4 seconds of the song's own
     * length, as another version's words come in early or late. With no version that long, the words are taken without
     * their timings, and move down the cover with the song instead.
     */
    fun choose(list: String, seconds: Long): String? {
        val all =
            JsonParser.parseString(list)
                .takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject } ?: return null
        fun length(o: JsonObject) = o.get("duration")?.takeIf { !it.isJsonNull }?.asDouble ?: -1.0
        fun gap(o: JsonObject) = if (seconds <= 0) 0.0 else abs(length(o) - seconds)
        fun has(o: JsonObject, field: String) = o.get(field)?.takeIf { !it.isJsonNull }?.asString?.isNotBlank() == true
        all.filter { has(it, "syncedLyrics") && gap(it) <= 4.0 }
            .minByOrNull { gap(it) }
            ?.let {
                return it.toString()
            }
        val plain = all.filter { has(it, "plainLyrics") }.minByOrNull { gap(it) } ?: return null
        return JsonObject().apply { add("plainLyrics", plain.get("plainLyrics")) }.toString()
    }

    private fun ask(url: HttpUrl): String? {
        val request = Request.Builder().url(url).header("User-Agent", WHO).build()
        return Drive.http.newCall(request).execute().use { r ->
            when {
                r.isSuccessful -> r.body.string()
                r.code == 404 -> null
                else -> throw IOException("the lyrics library answered " + r.code)
            }
        }
    }
}

/**
 * Sing along: the singer turned down. A singer is nearly always in the middle of a stereo song, the same in both
 * speakers, so taking one side from the other leaves the band and takes away the voice. Some of the bass and drums go
 * with it, which is the usual cost of doing this without a separate backing track; songs recorded in mono can't be
 * changed this way.
 */
object SingAlong : BaseAudioProcessor() {
    /** Turned on and off from the lyrics screen; takes effect straight away. */
    @Volatile var on = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Only plain 16-bit stereo; anything else goes through untouched.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2)
            return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        if (!on) {
            out.put(inputBuffer)
        } else {
            while (inputBuffer.remaining() >= 4) {
                val left = inputBuffer.getShort().toInt()
                val right = inputBuffer.getShort().toInt()
                val band = ((left - right) / 2).toShort()
                out.putShort(band)
                out.putShort(band)
            }
            // A stray half sample at the end is passed on as it is.
            while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        }
        out.flip()
    }
}

/**
 * Set as ringtone: the song is copied into the phone's Ringtones folder and made the ringtone. Android asks once for
 * KueSounds to be allowed to change the phone's settings; without that the song is still in the Ringtones folder to
 * choose in the phone's own sound settings.
 */
object Ringtone {
    /** Does it. Gives back what happened, in words for the screen. Call off the main thread. */
    suspend fun set(context: Context, t: Track): String {
        val ending = Library.ending(Library.realName(t)).ifEmpty { "mp3" }
        val local = Offline.fileFor(t) ?: File(context.cacheDir, "ringtone." + ending).also { Drive.download(t.id, it) }
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    (t.artist + " - " + t.title).replace(Regex("""[\\/:*?"<>|]"""), " ").take(80) + "." + ending,
                )
                put(MediaStore.MediaColumns.MIME_TYPE, t.mime.ifBlank { "audio/mpeg" })
                put(MediaStore.Audio.Media.TITLE, t.title)
                put(MediaStore.Audio.Media.ARTIST, t.artist)
                put(MediaStore.Audio.Media.IS_RINGTONE, true)
                put(MediaStore.Audio.Media.IS_MUSIC, false)
                if (Build.VERSION.SDK_INT >= 29)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_RINGTONES,
                    )
            }
        val collection =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: return "The phone wouldn't take the song as a ringtone."
        resolver.openOutputStream(uri)?.use { out -> local.inputStream().use { it.copyTo(out) } }
            ?: return "The phone wouldn't take the song as a ringtone."
        if (local.parentFile == context.cacheDir) local.delete()
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.System.canWrite(context)) {
            runCatching {
                context.startActivity(
                    Intent(
                            android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:" + context.packageName),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return "It's in your phone's Ringtones now. To make it the ringtone straight from here, allow KueSounds on the page that opened, then try again; or choose it in the phone's Sound settings."
        }
        RingtoneManager.setActualDefaultRingtoneUri(
            context,
            RingtoneManager.TYPE_RINGTONE,
            uri,
        )
        return "\"" + t.title + "\" is your ringtone now."
    }
}
