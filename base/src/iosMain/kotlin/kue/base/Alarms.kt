// v2026.12.25
package kue.base

import android.app.PendingIntent
import android.os.Handler
import java.lang.Runnable

/**
 * Work set for a time. It is done on time with the app open; one that passed with the app asleep is done as it wakes.
 */
internal object Alarms {
    private class Alarm(val at: Long, val then: PendingIntent, val every: Long)

    private val set = ArrayList<Alarm>()
    private val handler = Handler()
    private val tick = Runnable { look() }

    fun set(at: Long, then: PendingIntent, every: Long = 0) = Phone.onMain {
        set.removeAll { it.then == then }
        set += Alarm(at, then, every)
        look()
    }

    fun cancel(then: PendingIntent) = Phone.onMain { set.removeAll { it.then == then } }

    fun look() {
        val now = nowMillis()
        for (a in set.filter { it.at <= now }) {
            set.remove(a)
            if (a.every > 0) set += Alarm(a.at + ((now - a.at) / a.every + 1) * a.every, a.then, a.every)
            Doors.send(a.then)
        }
        handler.removeCallbacks(tick)
        set.minOfOrNull { it.at }?.let { handler.postDelayed(tick, (it - nowMillis()).coerceIn(50, 3_600_000)) }
    }
}
