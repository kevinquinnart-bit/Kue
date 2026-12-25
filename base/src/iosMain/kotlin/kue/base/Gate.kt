// v2026.12.25
package kue.base

import java.lang.InterruptedException
import java.lang.Thread
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

/** Something to wait at, from inside a block locked on it. The lock is let go for as long as the wait lasts. */
class Gate {
    private val bell = NSCondition()
    private var rung = 0

    fun notifyAll() {
        bell.lock()
        rung++
        bell.broadcast()
        bell.unlock()
    }

    fun wait(ms: Long) {
        val until = NSDate.dateWithTimeIntervalSinceNow(ms / 1000.0)
        val held = Monitors.of(this)
        bell.lock()
        val was = rung
        held.unlock()
        while (rung == was && bell.waitUntilDate(until)) continue
        bell.unlock()
        held.lock()
        if (Thread.interrupted()) throw InterruptedException()
    }
}
