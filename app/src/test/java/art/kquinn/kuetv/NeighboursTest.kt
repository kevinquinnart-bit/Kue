// v2026.12.24
package art.kquinn.kuetv

import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finding the other KueTVs on the home network, tried against a pretend one on this machine. */
class NeighboursTest {
    @Test
    fun oneThatAnswersWithTheRightWordIsFound() {
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) runCatching {
                    server.accept().use { c ->
                        c.getInputStream().bufferedReader().readLine()
                        c.getOutputStream().write("HTTP/1.1 200 X\r\nContent-Length: 5\r\n\r\nhello".toByteArray())
                    }
                }
            }
            assertEquals(200 to "hello", Neighbours.ask("127.0.0.1", server.localPort, "/hello", 1_000))
            assertTrue(Neighbours.find("127.0.0.77", server.localPort, "hello").contains("127.0.0.1"))
            assertEquals(emptyList<String>(), Neighbours.find("127.0.0.77", server.localPort, "another word"))
            assertEquals(emptyList<String>(), Neighbours.find("nonsense", server.localPort, "hello"))
        }
    }
}
