// v2026.12.24
package art.kquinn.kuetv

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * A video on the phone played on the TV: the phone lends that one file over the Wi-Fi, by an address only the TV is
 * given, and the TV plays it in KueTV's player, seeking and all. The phone can be used for other things meanwhile; a
 * notice on it says the video is being lent, with Stop. It stops by itself after six hours.
 */
object PhoneShare {
    const val PORT = 8771

    /** The video being lent, by its secret part of the address. */
    private class Lent(val uri: Uri, val name: String)

    private val lent = ConcurrentHashMap<String, Lent>()
    @Volatile private var socket: ServerSocket? = null
    @Volatile private var app: Context? = null

    /** What is being lent now, for the notice: its name, or empty. */
    var sharing by mutableStateOf("")
        private set

    /**
     * Lends [uri] and asks the TV on the Wi-Fi to play it. The answer is what to tell the viewer. Off the screen's
     * thread.
     */
    fun playOnTv(context: Context, uri: String, name: String): String {
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        val tv =
            TvRemote.findTv(context, mine)
                ?: return "No TV with KueTV found on this Wi-Fi. Is the TV on, and the phone on the same Wi-Fi?"
        if (!start(context)) return "The phone couldn't open its door to lend the video. Try again."
        val token = ByteArray(12).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        lent.clear()
        lent[token] = Lent(Uri.parse(uri), name)
        sharing = name
        runCatching { context.startForegroundService(Intent(context, ShareService::class.java)) }
        val address = "http://$mine:$PORT/f/$token"
        val answer =
            Neighbours.ask(
                tv,
                TvRemote.PORT,
                "/video?u=" + URLEncoder.encode(address, "UTF-8") + "&n=" + URLEncoder.encode(name, "UTF-8"),
                3_000,
            ) ?: return "The TV didn't answer. Try again."
        return if (answer.second.startsWith("<!doctype")) "Update KueTV on the TV first." else answer.second.trim()
    }

    /** Stops lending. */
    fun stop(context: Context) {
        lent.clear()
        sharing = ""
        runCatching { socket?.close() }
        socket = null
        runCatching { context.stopService(Intent(context, ShareService::class.java)) }
    }

    private fun start(context: Context): Boolean {
        app = context.applicationContext
        if (socket != null) return true
        val server = runCatching { ServerSocket(PORT) }.getOrNull() ?: return false
        socket = server
        thread(isDaemon = true, name = "phone-share") {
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

    /**
     * The byte range asked for ("bytes=100-", "bytes=100-199"), within [size]: (first, last), or null for all of it.
     */
    internal fun range(header: String?, size: Long): Pair<Long, Long>? {
        val m = Regex("bytes=(\\d*)-(\\d*)").find(header ?: return null) ?: return null
        val (a, b) = m.destructured
        if (size <= 0) return null
        val first: Long
        val last: Long
        if (a.isEmpty()) {
            val n = b.toLongOrNull() ?: return null
            first = (size - n).coerceAtLeast(0)
            last = size - 1
        } else {
            first = a.toLong()
            last = (b.toLongOrNull() ?: (size - 1)).coerceAtMost(size - 1)
        }
        return if (first > last || first >= size) null else first to last
    }

    private fun answer(client: Socket) {
        client.soTimeout = 30_000
        val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.ISO_8859_1))
        val first = reader.readLine() ?: return
        val headers = generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.toList()
        val method = first.substringBefore(' ')
        val path = first.split(' ').getOrNull(1).orEmpty()
        val out = client.getOutputStream()
        val item = lent[path.removePrefix("/f/").substringBefore('?')]
        val context = app
        if (!path.startsWith("/f/") || item == null || context == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        val resolver = context.contentResolver
        val size = runCatching { resolver.openAssetFileDescriptor(item.uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        val type = resolver.getType(item.uri) ?: "video/mp4"
        val asked =
            range(headers.firstOrNull { it.startsWith("Range:", ignoreCase = true) }?.substringAfter(':')?.trim(), size)
        val (from, to) = asked ?: (0L to size - 1)
        val length = if (size > 0) to - from + 1 else -1L
        val head = StringBuilder()
        head.append(if (asked != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        head.append("Content-Type: $type\r\nAccept-Ranges: bytes\r\nConnection: close\r\n")
        if (length >= 0) head.append("Content-Length: $length\r\n")
        if (asked != null) head.append("Content-Range: bytes $from-$to/$size\r\n")
        head.append("\r\n")
        out.write(head.toString().toByteArray())
        if (method == "HEAD") {
            out.flush()
            return
        }
        resolver.openInputStream(item.uri)?.use { input ->
            var skip = from
            while (skip > 0) {
                val s = input.skip(skip)
                if (s <= 0) break
                skip -= s
            }
            val buf = ByteArray(256 * 1024)
            var left = if (length >= 0) length else Long.MAX_VALUE
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n <= 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        out.flush()
    }
}

/** Keeps the phone lending a video to the TV with KueTV's screens closed, with a notice that says so. */
class ShareService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { Notices.hold(this, 43, "Lending a video to the TV: " + PhoneShare.sharing.ifBlank { "a video" }) }
            .onFailure { stopSelf() }
        // Six hours at most, so it never runs on forgotten.
        Handler(Looper.getMainLooper()).postDelayed({ PhoneShare.stop(applicationContext) }, 6 * 60 * 60_000L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY
}
