// v2026.12.25
package art.kquinn.kuetv

import android.net.Network
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The other KueTVs on the home network: finding them, and asking them things. Nothing here leaves that network. */
object Neighbours {
    /**
     * Asks [host] for [path]: its answer's number and words, or null when nothing answered. With a VPN on here it is
     * asked [over] the home network beside it; where the VPN forbids that, as usual, which works when the VPN leaves
     * the home network alone.
     */
    fun ask(
        host: String,
        port: Int,
        path: String,
        timeoutMs: Int,
        over: Network? = PhoneSetup.besideVpn(),
    ): Pair<Int, String>? = runCatching {
        Socket().use { socket ->
            if (over != null) runCatching { over.bindSocket(socket) }
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = 8_000
            socket.getOutputStream().apply {
                write("GET $path HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
                flush()
            }
            val text = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            val status = text.substringBefore("\r\n").split(' ').getOrNull(1)?.toIntOrNull() ?: 0
            status to text.substringAfter("\r\n\r\n", "")
        }
    }
        .getOrNull()

    /** Every address on this device's part of the home network ("192.168.1.") that answers with [hello] on [port]. */
    fun find(mine: String, port: Int, hello: String): List<String> {
        val prefix = mine.substringBeforeLast('.', "") + "."
        if (prefix == ".") return emptyList()
        val over = PhoneSetup.besideVpn()
        val pool = Executors.newFixedThreadPool(48)
        try {
            val asks =
                (1..254).map { n ->
                    val host = prefix + n
                    pool.submit(Callable { if (ask(host, port, "/hello", 700, over)?.second == hello) host else null })
                }
            return asks.mapNotNull { runCatching { it.get(20, TimeUnit.SECONDS) }.getOrNull() }
        } finally {
            pool.shutdownNow()
        }
    }
}
