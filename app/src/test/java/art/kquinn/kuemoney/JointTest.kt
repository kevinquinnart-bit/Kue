// v2026.12.25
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

    @Test
    fun onlyJointPaymentsAreShown() {
        val payments =
            listOf(
                Payment("1", "Streaming", 1099),
                Payment("2", "Music", 1000, who = "Sam"),
                Payment("3", "Club", 1500, who = "Me"),
                Payment("4", "Old one", 500, stopped = true),
            )
        assertEquals(listOf("Streaming", "Music"), Joint.fixed(payments, "Sam").map { it.name })
        assertEquals(listOf("Streaming"), Joint.fixed(payments, "").map { it.name })
    }

    @Test
    fun aLineNoLongerSharedIsTakenBack() {
        val now = 1_000_000_000_000L
        val kept = listOf("1", "2", "3").map { SharedLine(it, "Utilities", "Water", 3000, changed = now - 50) }
        val mine = listOf(Line("1", who = "Me", changed = now - 10), Line("2", who = "Sam", changed = now - 10))
        val back = Joint.takenBack(mine, kept, "Sam")
        assertEquals(listOf(SharedLine("1", changed = now - 10, gone = true)), back)
        assertTrue(Joint.merge(back, kept, now).first { it.id == "1" }.gone)
        // Changed since on the other phone: it still goes.
        val later = kept.map { it.copy(pence = 9900, changed = now) }
        assertTrue(Joint.merge(Joint.takenBack(mine, later, "Sam"), later, now + 1).first { it.id == "1" }.gone)
        // Once it is gone there is nothing more to say, so nothing is sent again.
        assertTrue(Joint.takenBack(mine, back, "Sam").isEmpty())
    }
}
