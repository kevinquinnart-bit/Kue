// v2026.12.25
package art.kquinn.kuetv

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone fetching for the TV, tried against pretend servers on this machine. */
class RelayTest {
    private val relays = ArrayList<Relay>()
    private val servers = ArrayList<ServerSocket>()
    private var mayUse = true

    private fun relay(reachable: (InetAddress) -> Boolean = { true }, quietMs: Long = 60_000): Relay =
        Relay(
                0,
                { path, from -> if (path == "/hello") "hello $from" else null },
                { mayUse },
                reachable,
                quietMs,
            )
            .also {
                assertTrue(it.start())
                relays += it
            }

    /** A server that does [talk] with each connection. */
    private fun server(talk: (Socket) -> Unit): Int {
        val s = ServerSocket(0)
        servers += s
        thread(isDaemon = true) {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { c.use { runCatching { talk(it) } } }
            }
        }
        return s.localPort
    }

    /** The lines asked with, up to the empty one. */
    private fun lines(c: Socket): List<String> {
        val text = StringBuilder()
        while (!text.endsWith("\r\n\r\n")) {
            val b = c.getInputStream().read()
            if (b < 0) break
            text.append(b.toChar())
        }
        return text.trimEnd().split("\r\n")
    }

    private fun ask(relay: Relay, head: String): Socket =
        Socket("127.0.0.1", relay.at).apply {
            soTimeout = 10_000
            getOutputStream().write("$head\r\n\r\n".toByteArray())
        }

    @After
    fun close() {
        relays.forEach { it.stop() }
        servers.forEach { it.close() }
    }

    @Test
    fun aPlainPageIsFetchedAsItsOwnServerExpects() {
        var asked = emptyList<String>()
        val port = server { c ->
            asked = lines(c)
            c.getOutputStream().write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\nthe page".toByteArray())
        }
        val r = relay()
        ask(r, "GET http://localhost:$port/a/b?c=d HTTP/1.1\r\nHost: localhost:$port\r\nProxy-Connection: Keep-Alive")
            .use {
                assertEquals("the page", it.getInputStream().readBytes().decodeToString().substringAfter("\r\n\r\n"))
            }
        assertEquals("GET /a/b?c=d HTTP/1.1", asked.first())
        assertTrue(asked.contains("Host: localhost:$port"))
        assertFalse(asked.any { it.startsWith("Proxy-Connection") })
    }

    @Test
    fun whatIsSentUpArrivesToo() {
        var got = ""
        val port = server { c ->
            lines(c)
            got = ByteArray(5).also { b -> repeat(5) { b[it] = c.getInputStream().read().toByte() } }.decodeToString()
            c.getOutputStream().write("HTTP/1.1 204 OK\r\n\r\n".toByteArray())
        }
        ask(relay(), "POST http://localhost:$port HTTP/1.1\r\nHost: localhost\r\nContent-Length: 5").use {
            it.getOutputStream().write("hello".toByteArray())
            assertTrue(it.getInputStream().readBytes().decodeToString().startsWith("HTTP/1.1 204"))
        }
        assertEquals("hello", got)
    }

    @Test
    fun aSecurePagePassesThroughUnread() {
        val data = ByteArray(3_000_000) { (it * 31).toByte() }
        // Sends back what it is sent, from the last byte asked for on, then says it has finished.
        val port = server { c ->
            val sent = c.getInputStream().readBytes()
            c.getOutputStream().write(sent)
        }
        val r = relay()
        ask(r, "CONNECT localhost:$port HTTP/1.1\r\nHost: localhost:$port").use { c ->
            assertEquals("HTTP/1.1 200 Connection established", lines(c).first())
            assertTrue(r.inUse)
            thread {
                c.getOutputStream().write(data)
                c.shutdownOutput()
            }
            assertArrayEquals(data, c.getInputStream().readBytes())
        }
        assertEquals(2L * data.size, r.passed.get())
        for (i in 1..100) if (r.inUse) Thread.sleep(20)
        assertFalse("finished with, nothing is passing", r.inUse)
    }

    @Test
    fun aLongSilentDownloadIsKeptAndAnIdleConnectionIsnt() {
        // Six pieces, each sooner than the quiet time but longer than it all told; then silence.
        val port = server { c ->
            repeat(6) {
                Thread.sleep(150)
                c.getOutputStream().write('x'.code)
            }
            Thread.sleep(20_000)
        }
        ask(relay(quietMs = 500), "CONNECT localhost:$port HTTP/1.1").use { c ->
            lines(c)
            val began = System.nanoTime()
            assertEquals("xxxxxx", c.getInputStream().readBytes().decodeToString())
            assertTrue("closed once quiet", (System.nanoTime() - began) / 1_000_000 < 10_000)
        }
    }

    @Test
    fun onlyTheTvIsFetchedForAndNeverFromTheHomeNetwork() {
        val port = server { it.getOutputStream().write("secret".toByteArray()) }
        fun first(r: Relay, head: String) = ask(r, head).use { lines(it).first() }
        val r = relay(Relay::onTheInternet)
        assertEquals("HTTP/1.1 502 Bad Gateway", first(r, "CONNECT localhost:$port HTTP/1.1"))
        assertEquals("HTTP/1.1 502 Bad Gateway", first(r, "GET http://127.0.0.1:$port/ HTTP/1.1"))
        assertEquals("HTTP/1.1 502 Bad Gateway", first(r, "CONNECT 192.168.1.1:80 HTTP/1.1"))
        mayUse = false
        assertEquals("HTTP/1.1 403 Forbidden", first(relay(), "CONNECT localhost:$port HTTP/1.1"))
        assertEquals("HTTP/1.1 403 Forbidden", first(relay(), "GET /anything HTTP/1.1"))
        assertEquals(
            "hello 127.0.0.1",
            ask(relay(), "GET /hello HTTP/1.1").use {
                it.getInputStream().readBytes().decodeToString().substringAfter("\r\n\r\n")
            },
        )
        fun outside(a: String) = Relay.onTheInternet(InetAddress.getByName(a))
        assertTrue(outside("104.18.0.1") && outside("2606:4700::1"))
        assertFalse(
            listOf(
                    "192.168.1.86",
                    "10.0.0.2",
                    "172.20.1.1",
                    "169.254.1.1",
                    "127.0.0.1",
                    "0.0.0.0",
                    "fd00::1",
                    "fe80::1",
                    "::1",
                )
                .any { outside(it) }
        )
    }

    @Test
    fun namesAndPorts() {
        assertEquals("www.rte.ie" to 443, Relay.hostAndPort("www.rte.ie:443", 80))
        assertEquals("www.rte.ie" to 80, Relay.hostAndPort("www.rte.ie", 80))
        assertEquals("2606:4700::1" to 8443, Relay.hostAndPort("[2606:4700::1]:8443", 443))
        assertEquals("2606:4700::1" to 443, Relay.hostAndPort("[2606:4700::1]", 443))
    }

    @Test
    fun aSecondOneCantTakeThePortAndStoppingFreesIt() {
        val r = relay()
        val port = r.at
        val second = Relay(port, { _, _ -> null }, { true })
        assertFalse(second.start())
        r.stop()
        // The port comes free a moment after.
        assertTrue((1..100).any { second.start().also { ok -> if (!ok) Thread.sleep(20) } })
        second.stop()
    }
}
