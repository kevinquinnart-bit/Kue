// v2026.12.25
package art.kquinn.kuetv

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Fetches from the internet for another device on the home network, over this device's own connection: an ordinary web
 * proxy. Secure pages pass through as they are, unread. Only the devices [allowed] are fetched for, and only from the
 * internet itself: nothing on the home network can be reached through it.
 */
class Relay(
    private val port: Int,
    /** What this device answers itself, by what was asked and the address asking; null for no. */
    private val answer: (String, String) -> String?,
    /** Whether the device at this address is fetched for. */
    private val allowed: (String) -> Boolean,
    /** Whether an address may be fetched from. */
    private val reachable: (InetAddress) -> Boolean = ::onTheInternet,
    /** How long a connection with nothing passing either way is kept. */
    private val quietMs: Long = 5 * 60_000L,
    /** Told each time something starts or stops passing through. */
    private val onChange: () -> Unit = {},
) {
    @Volatile private var door: ServerSocket? = null
    private var ended = false
    private val open: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val passing = AtomicInteger()

    /** Bytes passed on. */
    val passed = AtomicLong()

    /** Whether anything is passing through now. */
    val inUse: Boolean
        get() = passing.get() > 0

    /** The port it answers at, once open. */
    val at: Int
        get() = door?.localPort ?: 0

    /** Opens it, if it isn't. False when its port is in use, or it has been stopped. */
    @Synchronized
    fun start(): Boolean {
        if (ended) return false
        if (door != null) return true
        val server = runCatching { ServerSocket(port) }.getOrNull() ?: return false
        door = server
        thread(isDaemon = true, name = "relay") {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: continue
                thread(isDaemon = true, name = "relay-one") {
                    open += client
                    runCatching { serve(client) }
                    runCatching { client.close() }
                    open -= client
                }
            }
        }
        return true
    }

    /** Closes it for good, and everything passing through it. */
    @Synchronized
    fun stop() {
        ended = true
        runCatching { door?.close() }
        door = null
        open.forEach { runCatching { it.close() } }
        open.clear()
    }

    private fun serve(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = ASK_MS
        val input = client.getInputStream().buffered(16 * 1024)
        val out = client.getOutputStream()
        val from = client.inetAddress.hostAddress.orEmpty()
        val head = head(input) ?: return
        val (method, target) = head.first().split(' ').takeIf { it.size >= 2 } ?: return
        if (target.startsWith("/")) {
            val said = answer(target, from)
            return if (said == null) say(out, "403 Forbidden") else say(out, "200 OK", said)
        }
        if (!allowed(from)) return say(out, "403 Forbidden")
        // A secure page asks for a way through to its server; a plain one asks for the page itself.
        val secure = method.equals("CONNECT", ignoreCase = true)
        val page = if (target.startsWith("http://", ignoreCase = true)) target.drop(7) else ""
        val place = if (secure) target else page.takeWhile { it !in "/?#" }
        if (place.isEmpty()) return say(out, "400 Bad Request")
        val (host, wanted) = hostAndPort(place, if (secure) 443 else 80)
        val server = reach(host, wanted) ?: return say(out, "502 Bad Gateway")
        open += server
        passing.incrementAndGet()
        onChange()
        try {
            if (secure) out.write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray())
            else server.getOutputStream().write(asked(method, page.removePrefix(place), head))
            passBoth(client, input, server)
        } finally {
            runCatching { server.close() }
            open -= server
            passing.decrementAndGet()
            onChange()
        }
    }

    /** The lines a device asks with, up to the empty one; null when there is no end to them. */
    private fun head(input: InputStream): List<String>? {
        val bytes = ByteArrayOutputStream()
        // How much of the ending (new line, new line) has come.
        var ending = 0
        while (ending < 4) {
            val b = input.read()
            if (b < 0 || bytes.size() > 64 * 1024) return null
            bytes.write(b)
            ending =
                when {
                    b == '\r'.code -> if (ending == 2) 3 else 1
                    b == '\n'.code && ending % 2 == 1 -> ending + 1
                    else -> 0
                }
        }
        return bytes.toString("ISO-8859-1").trimEnd().split("\r\n")
    }

    /** What to ask a plain page's own server: the page alone, and to close after it, so each ask is its own. */
    private fun asked(method: String, page: String, head: List<String>): ByteArray {
        val path = if (page.startsWith("/")) page else "/$page"
        val kept = head.drop(1).filterNot { it.substringBefore(':').trim().lowercase() in betweenUs }
        return ("$method $path HTTP/1.1\r\n" + kept.joinToString("") { it + "\r\n" } + "Connection: close\r\n\r\n")
            .toByteArray(Charsets.ISO_8859_1)
    }

    private fun reach(host: String, port: Int): Socket? {
        val places = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        for (place in places.filter(reachable).sortedBy { it !is Inet4Address }.take(4)) {
            val s = Socket()
            if (runCatching { s.connect(InetSocketAddress(place, port), CONNECT_MS) }.isSuccess) {
                s.tcpNoDelay = true
                return s
            }
            runCatching { s.close() }
        }
        return null
    }

    /** Passes everything on, both ways, until the server has finished or nothing has passed for a while. */
    private fun passBoth(client: Socket, input: InputStream, server: Socket) {
        val look = minOf(LOOK_MS, quietMs).toInt()
        client.soTimeout = look
        server.soTimeout = look
        // When something last passed, either way: a long download is silent on its way up.
        val last = AtomicLong(System.nanoTime())
        thread(isDaemon = true, name = "relay-up") {
            runCatching { pass(input, server.getOutputStream(), last) }
            runCatching { server.shutdownOutput() }
        }
        runCatching { pass(server.getInputStream(), client.getOutputStream(), last) }
    }

    private fun pass(from: InputStream, to: OutputStream, last: AtomicLong) {
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n =
                try {
                    from.read(buffer)
                } catch (e: SocketTimeoutException) {
                    if (System.nanoTime() - last.get() >= quietMs * 1_000_000) return
                    continue
                }
            if (n < 0) return
            to.write(buffer, 0, n)
            last.set(System.nanoTime())
            passed.addAndGet(n.toLong())
        }
    }

    private fun say(out: OutputStream, status: String, words: String = "") {
        val body = words.toByteArray()
        out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body)
        out.flush()
    }

    companion object {
        private const val ASK_MS = 15_000
        private const val CONNECT_MS = 8_000
        private const val LOOK_MS = 30_000L

        /** Lines meant for this device, not the page's server. */
        private val betweenUs = setOf("connection", "proxy-connection", "proxy-authorization", "keep-alive")

        /** "www.rte.ie:443" as its name and port; [usual] with no port given. */
        fun hostAndPort(place: String, usual: Int): Pair<String, Int> =
            if (place.startsWith("["))
                place.substring(1).substringBefore(']') to (place.substringAfter("]:", "").toIntOrNull() ?: usual)
            else place.substringBefore(':') to (place.substringAfter(':', "").toIntOrNull() ?: usual)

        /** Whether an address is out on the internet, not this device's or the home network's. */
        fun onTheInternet(a: InetAddress): Boolean =
            !(a.isAnyLocalAddress ||
                a.isLoopbackAddress ||
                a.isLinkLocalAddress ||
                a.isSiteLocalAddress ||
                a.isMulticastAddress ||
                (a is Inet6Address && (a.address[0].toInt() and 0xfe) == 0xfc))
    }
}
