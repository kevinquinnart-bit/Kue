// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningTest {
    private var now = 1_000L
    private val o = Opening { now }

    @Test
    fun homeInFrontBeforeTheUnlocking() {
        o.off()
        assertFalse(o.due(front = true, locked = true))
        now += 900
        o.unlocked()
        assertTrue(o.due(true, false))
        // Once only, and not on coming home again.
        assertFalse(o.due(true, false))
        now += 60_000
        assertFalse(o.due(true, false))
    }

    @Test
    fun unlockedFirst() {
        o.off()
        now += 5_000
        o.unlocked()
        assertFalse(o.due(front = false, locked = false))
        now += 400
        assertTrue(o.due(true, false))
    }

    @Test
    fun noLockAndNoWord() {
        o.off()
        now += 90_000
        assertTrue(o.due(true, false))
    }

    @Test
    fun openedToAnotherApp() {
        o.off()
        now += 5_000
        o.unlocked()
        now += 60_000
        assertFalse(o.due(true, false))
        assertFalse(o.due(true, false))
        o.off()
        o.unlocked()
        assertTrue(o.due(true, false))
    }

    @Test
    fun cutShortAtTheStart() {
        o.off()
        o.unlocked()
        assertTrue(o.due(true, false))
        o.cut()
        now += 500
        assertTrue(o.due(true, false))
        o.cut()
        now += 60_000
        assertFalse(o.due(true, false))
    }

    @Test
    fun neverOff() {
        o.unlocked()
        assertFalse(o.due(true, false))
    }
}
