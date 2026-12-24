// v2026.12.24
package art.kquinn.kuemoney

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JointTest {
    private val hh = "0123456789abcdef".repeat(4)

    /** Made by the web page's own code (WebCrypto in Node) with a fixed nonce of 1 to 12. */
    private val fromWeb = "AQIDBAUGBwgJCgsMtcCyrKiM5WKjhxFGWoNPJuQr6QCmOlsquaILGghkF6dqD/7PSw47"

    @Test
    fun theLockMatchesTheWebPage() {
        val key = Joint.key("password123", hh)
        assertEquals("{\"v\":1,\"partner\":\"Sam\"}", Joint.open(fromWeb, key))
        assertEquals(fromWeb, Joint.seal("{\"v\":1,\"partner\":\"Sam\"}", key, ByteArray(12) { (it + 1).toByte() }))
        assertNull(Joint.open(fromWeb, Joint.key("wrong password", hh)))
        val again = Joint.seal("hello", key)
        assertEquals("hello", Joint.open(again, key))
    }

    @Test
    fun whatIsJoint() {
        assertTrue(Joint.isJoint("", "Sam"))
        assertTrue(Joint.isJoint("sam ", "Sam"))
        assertFalse(Joint.isJoint("Flat 2", "Sam"))
        assertFalse(Joint.isJoint("Sam", ""))
    }

    @Test
    fun mergingBothSides() {
        val now = 1_000_000_000_000L
        val a = SharedLine("1", "Utilities", "Water", 3000, changed = now - 10)
        val b = a.copy(pence = 3500, changed = now - 5, by = "web")
        val gone = SharedLine("2", changed = now - 1, gone = true)
        val c = SharedLine("2", "Household", "Food shopping", 40000, changed = now - 1)
        val old = SharedLine("3", changed = now - Joint.KEEP_GONE_MS - 1, gone = true)
        val m = Joint.merge(listOf(a, c, old), listOf(b, gone), now)
        assertEquals(2, m.size)
        assertEquals(3500L, m.first { it.id == "1" }.pence)
        assertTrue(m.first { it.id == "2" }.gone)
        // Back into a budget line, keeping this phone's own extras.
        val l = Joint.toLine(b, Line("1", "Utilities", "Water", 3000, category = "Bills", match = "thames water"))
        assertEquals(3500L, l.pence)
        assertEquals("thames water", l.match)
        assertEquals(now - 5, l.changed)
    }
}
