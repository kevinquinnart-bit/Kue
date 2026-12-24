// v2026.12.24
package art.kquinn.kuesounds

import android.net.Uri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import com.google.android.gms.cast.MediaQueueItem
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Request

/**
 * Casting a song to a TV or speaker. The TV fetches the song itself over the home Wi-Fi, but it can't sign in to Google
 * Drive, and it can't reach a song kept on the phone. So the phone hands it the song: a small server on the phone, on
 * the home network only, answers each song's own random address with the song, fetched from the Drive with the phone's
 * sign-in or read from the phone. Covers kept on the phone the same way. Podcasts and radio come from their own
 * websites, so the TV fetches those straight.
 */
object CastServer {
    private var server: ServerSocket? = null
    private val links = ConcurrentHashMap<String, String>()
    private val back = ConcurrentHashMap<String, String>()
    private val random = SecureRandom()

    /** The phone's address on the home network, or null when it isn't on Wi-Fi. */
    fun homeAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()
            .toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }
        .getOrNull()

    /**
     * The address the TV fetches [uri] from: the same address for public links; the phone's for Drive and its own
     * files.
     */
    @Synchronized
    fun linkFor(uri: String): String {
        val u = Uri.parse(uri)
        val needsPhone = u.scheme == "file" || u.host?.endsWith("googleapis.com") == true
        if (!needsPhone) return uri
        val port = start() ?: return uri
        val host = homeAddress() ?: return uri
        val key =
            back[uri]
                ?: ByteArray(12)
                    .also { random.nextBytes(it) }
                    .joinToString("") { "%02x".format(it) }
                    .also {
                        links[it] = uri
                        back[uri] = it
                    }
        return "http://$host:$port/s/$key"
    }

    /** The song's own address again, from the one the TV was given. */
    fun originalOf(link: String): String =
        link.substringAfter("/s/", "").takeIf { it.isNotEmpty() }?.let { links[it] } ?: link

    private fun start(): Int? {
        server?.let { if (!it.isClosed) return it.localPort }
        val s = runCatching { ServerSocket(0) }.getOrNull() ?: return null
        server = s
        Thread(
                {
                    while (!s.isClosed) {
                        val c = runCatching { s.accept() }.getOrNull() ?: break
                        Thread(
                                {
                                    runCatching { answer(c) }
                                    runCatching { c.close() }
                                },
                                "cast-song",
                            )
                            .start()
                    }
                },
                "cast-server",
            )
            .apply { isDaemon = true }
            .start()
        return s.localPort
    }

    private fun answer(c: Socket) {
        c.soTimeout = 30_000
        val input = c.getInputStream()
        val head = readHead(input) ?: return
        val first = head.firstOrNull() ?: return
        val parts = first.split(" ")
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty()
        val range = head.firstOrNull { it.startsWith("range:", true) }?.substringAfter(":")?.trim()
        val out = c.getOutputStream()
        val original = path.substringAfter("/s/", "").let { links[it] }
        if (original == null || (method != "GET" && method != "HEAD")) {
            write(out, "404 Not Found", mapOf("Content-Length" to "0"))
            return
        }
        val u = Uri.parse(original)
        if (u.scheme == "file") serveFile(out, File(u.path.orEmpty()), range, method == "HEAD")
        else serveDrive(out, original, range, method == "HEAD")
    }

    private fun serveFile(out: OutputStream, f: File, range: String?, headOnly: Boolean) {
        if (!f.exists()) {
            write(out, "404 Not Found", mapOf("Content-Length" to "0"))
            return
        }
        val size = f.length()
        val (from, to) = span(range, size)
        val partial = range != null
        val heads =
            linkedMapOf(
                "Content-Type" to mimeOf(f.name),
                "Accept-Ranges" to "bytes",
                "Content-Length" to (to - from + 1).toString(),
                "Access-Control-Allow-Origin" to "*",
            )
        if (partial) heads["Content-Range"] = "bytes $from-$to/$size"
        write(out, if (partial) "206 Partial Content" else "200 OK", heads)
        if (headOnly) return
        f.inputStream().use { i ->
            i.skip(from)
            copy(i, out, to - from + 1)
        }
    }

    private fun serveDrive(out: OutputStream, url: String, range: String?, headOnly: Boolean) {
        val token = Google.tokenForBlocking(Uri.parse(url).pathSegments.lastOrNull().orEmpty()).orEmpty()
        val req =
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .apply {
                    if (range != null) header("Range", range)
                    if (headOnly) head()
                }
                .build()
        Drive.http.newCall(req).execute().use { r ->
            val heads = linkedMapOf("Accept-Ranges" to "bytes", "Access-Control-Allow-Origin" to "*")
            r.header("Content-Type")?.let { heads["Content-Type"] = it }
            r.header("Content-Length")?.let { heads["Content-Length"] = it }
            r.header("Content-Range")?.let { heads["Content-Range"] = it }
            write(
                out,
                r.code.toString() +
                    " " +
                    (if (r.code == 206) "Partial Content" else if (r.isSuccessful) "OK" else "Error"),
                heads,
            )
            if (!headOnly) r.body.byteStream().use { copy(it, out, Long.MAX_VALUE) }
        }
    }

    private fun span(range: String?, size: Long): Pair<Long, Long> {
        val m = range?.let { Regex("bytes=(\\d*)-(\\d*)").find(it) } ?: return 0L to size - 1
        val a = m.groupValues[1]
        val b = m.groupValues[2]
        return if (a.isEmpty()) (size - (b.toLongOrNull() ?: size)).coerceAtLeast(0) to size - 1
        else (a.toLong().coerceAtMost(size - 1)) to (b.toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1))
    }

    private fun readHead(i: InputStream): List<String>? {
        val lines = ArrayList<String>()
        val line = StringBuilder()
        var last = 0
        while (true) {
            val b = i.read()
            if (b < 0) return null
            if (b == '\n'.code) {
                val l = line.toString().trimEnd('\r')
                if (l.isEmpty()) return lines
                lines += l
                line.clear()
                if (lines.size > 100) return lines
            } else if (line.length < 8192) line.append(b.toChar())
            last = b
        }
    }

    private fun write(out: OutputStream, status: String, heads: Map<String, String>) {
        val text = StringBuilder("HTTP/1.1 ").append(status).append("\r\n")
        for ((k, v) in heads) text.append(k).append(": ").append(v).append("\r\n")
        text.append("Connection: close\r\n\r\n")
        out.write(text.toString().toByteArray())
        out.flush()
    }

    private fun copy(i: InputStream, out: OutputStream, max: Long) {
        val buf = ByteArray(64 * 1024)
        var left = max
        while (left > 0) {
            val n = i.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) break
            out.write(buf, 0, n)
            left -= n
        }
        out.flush()
    }

    /** The kind of file by its name, for the TV. */
    fun mimeOf(name: String): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a",
            "mp4",
            "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "ogg",
            "oga" -> "audio/ogg"
            "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "jpg",
            "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "audio/mpeg"
        }
}

/**
 * Songs as the TV is given them (see [CastServer]): the address it can reach, the kind of file, and the cover. Turned
 * back into the song's own address when the music comes back to the phone.
 */
object CastItems : MediaItemConverter {
    private val plain = DefaultMediaItemConverter()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val uri = mediaItem.localConfiguration?.uri?.toString().orEmpty()
        val track = Scanner.data.tracks.firstOrNull { it.id == mediaItem.mediaId }
        val mime =
            mediaItem.localConfiguration?.mimeType
                ?: track
                    ?.mime
                    ?.takeIf { it.startsWith("audio/") }
                    ?.let {
                        if (it == "audio/mp3" || it == "audio/mpeg3" || it == "audio/x-mpeg-3") "audio/mpeg"
                        else if (it == "audio/x-m4a" || it == "audio/m4a") "audio/mp4" else it
                    }
                ?: track?.let { CastServer.mimeOf(Library.realName(it)) }
                ?: CastServer.mimeOf(Uri.parse(uri).lastPathSegment.orEmpty())
        val art = mediaItem.mediaMetadata.artworkUri?.toString()?.let { CastServer.linkFor(it) }
        val forTv =
            mediaItem
                .buildUpon()
                .setUri(CastServer.linkFor(uri))
                .setMimeType(mime)
                .setMediaMetadata(mediaItem.mediaMetadata.buildUpon().setArtworkUri(art?.let { Uri.parse(it) }).build())
                .build()
        return plain.toMediaQueueItem(forTv)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val m = plain.toMediaItem(mediaQueueItem)
        val uri = m.localConfiguration?.uri?.toString() ?: return m
        val art = m.mediaMetadata.artworkUri?.toString()
        return m.buildUpon()
            .setUri(CastServer.originalOf(uri))
            .setMediaMetadata(
                m.mediaMetadata.buildUpon().setArtworkUri(art?.let { Uri.parse(CastServer.originalOf(it)) }).build()
            )
            .build()
    }
}
