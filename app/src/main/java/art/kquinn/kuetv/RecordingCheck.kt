// v2026.12.27.4
package art.kquinn.kuetv

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.Request

/**
 * Why a recording doesn't start. The player only shows its loading circle while it waits, however long, so the start of
 * the recording is asked for again from here, timed and looked into: said on the screen in a few words, and in the
 * report with the details.
 */
internal object RecordingCheck {
    /** [said]: for the screen, empty when nothing is wrong with it here. [details]: for the report; no addresses. */
    class Found(val said: String, val details: String)

    /** How much of it is looked at. */
    const val LOOK = 2 * 1_048_576
    /** The longest the look takes. */
    private const val LOOK_MS = 8_000L

    /** Whether [url] is a recording: in the cloud, or a file on this device. */
    fun isRecording(context: Context, url: String): Boolean =
        url.startsWith("file:") ||
            (CloudRecorder.isSet(context) && url.startsWith(CloudRecorder.address(context) + "/v/"))

    /** What went into a decoder and what came out, for the report. */
    @OptIn(UnstableApi::class)
    fun counts(c: DecoderCounters?): String {
        if (c == null) return "not begun"
        c.ensureUpdated()
        val out = c.renderedOutputBufferCount + c.skippedOutputBufferCount + c.droppedBufferCount
        return c.queuedInputBufferCount.toString() + " in, " + out + " out"
    }

    /** Pieces have gone into the decoder, and nothing it could play has come out. */
    @OptIn(UnstableApi::class)
    fun nothingOut(c: DecoderCounters?): Boolean {
        if (c == null) return false
        c.ensureUpdated()
        return c.queuedInputBufferCount >= 3 && c.renderedOutputBufferCount == 0
    }

    /** Off the screen's thread. */
    fun look(url: String): Found = if (url.startsWith("file:")) file(url) else cloud(url)

    private fun file(url: String): Found {
        val f = File(Uri.parse(url).path.orEmpty())
        if (!f.exists()) return Found("This recording's file has gone.", "its file is not there")
        if (f.length() == 0L) return Found("This recording is empty.", "its file is empty")
        val start = ByteArray(minOf(LOOK.toLong(), f.length()).toInt())
        return try {
            RandomAccessFile(f, "r").use { it.readFully(start) }
            judged(start, start.size, f.length() / 1_048_576, "on this device")
        } catch (e: IOException) {
            Found("This recording's file can't be read.", "its file can't be read (" + e.javaClass.simpleName + ")")
        }
    }

    private fun cloud(url: String): Found {
        val http =
            Provider.http
                .newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .callTimeout(LOOK_MS + 4_000, TimeUnit.MILLISECONDS)
                .build()
        val began = System.nanoTime()
        val ms = { (System.nanoTime() - began) / 1_000_000 }
        val start = ByteArray(LOOK)
        var got = 0
        var answered = -1L
        var size = 0L
        try {
            http.newCall(Request.Builder().url(url).header("Range", "bytes=0-" + (LOOK - 1)).build()).execute().use { r
                ->
                answered = ms()
                size = r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: r.body.contentLength()
                if (r.code == 404)
                    return Found(
                        "This recording isn't on the cloud recorder any more.",
                        "the recorder says it isn't there",
                    )
                if (r.code == 416 || size == 0L)
                    return Found("This recording is empty.", "the recorder has it as empty")
                if (!r.isSuccessful)
                    return Found("The cloud recorder wouldn't send this.", "the recorder answered " + r.code)
                val from = r.body.byteStream()
                while (got < start.size && ms() < LOOK_MS) {
                    val n = from.read(start, got, start.size - got)
                    if (n < 0) break
                    got += n
                }
            }
        } catch (e: IOException) {
            if (answered < 0)
                return Found(
                    "The cloud recorder isn't answering.",
                    "no answer in " + ms() + " ms: " + e.javaClass.simpleName,
                )
        }
        val took = (ms() - answered).coerceAtLeast(1)
        val mbps = got * 8f / 1_000f / took
        val how = "answered in $answered ms, %.1f Mbps".format(Locale.ROOT, mbps)
        if (got < 188 * 50)
            return Found("The cloud recorder isn't sending this.", "$how: only $got bytes came in $took ms")
        val seen = judged(start, got, size / 1_048_576, how)
        // Too slow for any picture, whatever is in it.
        return if (seen.said.isEmpty() && got < start.size && mbps < SLOW)
            Found("Arriving too slowly to play (%.1f Mbps).".format(Locale.ROOT, mbps), seen.details)
        else seen
    }

    private fun judged(start: ByteArray, size: Int, mb: Long, how: String): Found {
        val s = Ts.read(start, size)
        val details = "$mb MB, $how, $s"
        return when {
            s.packets == 0 -> Found("This recording is damaged.", details)
            s.scrambled > s.packets / 2 -> Found("The channel was locked when this was recorded.", details)
            s.kinds.none { it in Ts.PICTURES } -> Found("There's no picture in this recording.", details)
            else -> Found("", details)
        }
    }

    private const val SLOW = 1.5f

    /** What the start of a recording holds. */
    class Ts(
        val packets: Int,
        /** Packets locked with the broadcaster's key. */
        val scrambled: Int,
        /** Its streams, by name. */
        val kinds: List<String>,
        /** How far in the first whole picture starts, in bytes; -1 for none. */
        val firstPicture: Int,
    ) {
        override fun toString() =
            if (packets == 0) "not a TV recording inside"
            else
                kinds.joinToString("+").ifEmpty { "no list of its streams" } +
                    ", first whole picture " +
                    (if (firstPicture < 0) "not found" else "at " + firstPicture / 1024 + " KB") +
                    (if (scrambled > 0) ", $scrambled of $packets packets locked" else "")

        companion object {
            private const val SIZE = 188
            val PICTURES = setOf("H.264", "H.265", "MPEG-2 picture", "MPEG-1 picture")
            private val names =
                mapOf(
                    0x01 to "MPEG-1 picture",
                    0x02 to "MPEG-2 picture",
                    0x1b to "H.264",
                    0x24 to "H.265",
                    0x03 to "MP2",
                    0x04 to "MP2",
                    0x0f to "AAC",
                    0x11 to "AAC (LATM)",
                    0x81 to "AC-3",
                    0x87 to "E-AC-3",
                    0x06 to "other",
                )

            fun read(b: ByteArray, size: Int): Ts {
                fun at(i: Int) = b[i].toInt() and 0xff
                // Where the packets begin: three in a row starting as one does.
                val first =
                    (0 until minOf(SIZE, size - SIZE * 3)).firstOrNull { i ->
                        at(i) == 0x47 && at(i + SIZE) == 0x47 && at(i + SIZE * 2) == 0x47
                    } ?: return Ts(0, 0, emptyList(), -1)
                var packets = 0
                var scrambled = 0
                var list = -1
                var picture = -1
                var firstPicture = -1
                val kinds = ArrayList<String>()
                var p = first
                while (p + SIZE <= size) {
                    if (at(p) != 0x47) {
                        p++
                        continue
                    }
                    packets++
                    val pid = (at(p + 1) and 0x1f shl 8) or at(p + 2)
                    val begins = at(p + 1) and 0x40 != 0
                    if (at(p + 3) and 0xc0 != 0) scrambled++
                    val extra = at(p + 3) and 0x20 != 0
                    val body = p + 4 + if (extra) 1 + at(p + 4) else 0
                    if (extra && at(p + 4) > 0 && at(p + 5) and 0x40 != 0 && pid == picture && firstPicture < 0)
                        firstPicture = p - first
                    if (begins && at(p + 3) and 0x10 != 0 && body < p + SIZE - 20) {
                        val t = body + 1 + at(body)
                        if (pid == 0 && list < 0 && t + 12 <= p + SIZE) list = (at(t + 10) and 0x1f shl 8) or at(t + 11)
                        else if (pid == list && kinds.isEmpty() && t + 12 <= p + SIZE) {
                            val end = minOf(t + 3 + ((at(t + 1) and 0x0f shl 8) or at(t + 2)) - 4, p + SIZE - 4)
                            var s = t + 12 + ((at(t + 10) and 0x0f shl 8) or at(t + 11))
                            while (s + 5 <= end) {
                                val kind = names[at(s)] ?: "kind " + at(s)
                                if (picture < 0 && kind in PICTURES) picture = (at(s + 1) and 0x1f shl 8) or at(s + 2)
                                kinds += kind
                                s += 5 + ((at(s + 3) and 0x0f shl 8) or at(s + 4))
                            }
                        }
                    }
                    p += SIZE
                }
                return Ts(packets, scrambled, kinds, firstPicture)
            }
        }
    }
}
