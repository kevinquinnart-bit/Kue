// v2026.12.25
package kue.parts.films

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.Thread
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Hands VLC what the app reads for itself: a film that needs a pass, a channel being recorded as it is watched, or the
 * copy kept so that it can be paused. VLC asks for it at an address only this iPhone can reach, and each asking is
 * answered from the app's own source, from the place asked for.
 */
internal object Bridge {
    private class Kept(val uri: Uri, val heads: Map<String, String>, val make: () -> DataSource)

    private val kept = ConcurrentHashMap<String, Kept>()
    private var server: ServerSocket? = null
    private var count = 0

    /** Why the last one couldn't be read. */
    var problem: IOException? = null
        private set

    fun open(uri: Uri, heads: Map<String, String>, make: () -> DataSource): String {
        val port = port()
        val key = (++count).toString()
        kept[key] = Kept(uri, heads, make)
        problem = null
        val end = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").filter { it.isLetterOrDigit() }.take(5)
        return "http://127.0.0.1:$port/$key/film" + if (end.isEmpty()) ".ts" else ".$end"
    }

    fun close(address: String) {
        kept.remove(address.substringAfter("127.0.0.1:").substringAfter('/').substringBefore('/'))
    }

    private fun port(): Int {
        server?.let { if (!it.isClosed) return it.localPort }
        val s = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        server = s
        Thread {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: continue
                Thread {
                    runCatching { answer(c) }
                    runCatching { c.close() }
                }
                    .start()
            }
        }
            .start()
        return s.localPort
    }

    private fun answer(c: Socket) {
        c.soTimeout = 30_000
        val head = head(c.getInputStream()) ?: return
        val asked = head.firstOrNull()?.split(' ') ?: return
        val out = c.getOutputStream()
        val it = kept[asked.getOrNull(1).orEmpty().trim('/').substringBefore('/')]
        if (it == null) return say(out, "404 Not Found", listOf("Content-Length: 0"))
        val range = head.firstOrNull { l -> l.startsWith("range:", true) }?.substringAfter('=')
        val from = range?.substringBefore('-')?.trim()?.toLongOrNull() ?: 0L
        val source = it.make()
        try {
            val left =
                try {
                    source.open(DataSpec(it.uri, it.heads, from))
                } catch (e: IOException) {
                    problem = e
                    return say(out, "502 Bad Gateway", listOf("Content-Length: 0"))
                }
            val long = left != C.LENGTH_UNSET.toLong()
            val lines = ArrayList<String>()
            if (long) {
                lines += "Content-Length: $left"
                lines += "Accept-Ranges: bytes"
                if (range != null) lines += "Content-Range: bytes $from-" + (from + left - 1) + "/" + (from + left)
            }
            say(out, if (range != null && long) "206 Partial Content" else "200 OK", lines)
            if (asked[0] == "HEAD") return
            val room = ByteArray(64 * 1024)
            while (true) {
                val n =
                    try {
                        source.read(room, 0, room.size)
                    } catch (e: IOException) {
                        problem = e
                        return
                    }
                if (n < 0) return
                if (n > 0) out.write(room, 0, n)
            }
        } finally {
            runCatching { source.close() }
        }
    }

    private fun head(from: InputStream): List<String>? {
        val lines = ArrayList<String>()
        val line = StringBuilder()
        while (lines.size < 100) {
            val b = from.read()
            if (b < 0) return null
            if (b == '\n'.code) {
                if (line.isEmpty()) return lines
                lines += line.toString()
                line.clear()
            } else if (b != '\r'.code && line.length < 8192) line.append(b.toChar())
        }
        return lines
    }

    private fun say(out: OutputStream, state: String, lines: List<String>) {
        val all = listOf("HTTP/1.1 $state", "Content-Type: application/octet-stream") + lines + "Connection: close"
        out.write((all.joinToString("\r\n") + "\r\n\r\n").encodeToByteArray())
    }
}
