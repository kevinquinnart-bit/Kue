// v2026.12.30
package art.kquinn.kuesounds

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The sleep timer's time has come: Audible is paused, even with KueSounds long closed. */
class AudibleSleepReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Audible.init(context)
        AudibleSleep.ring(context)
    }
}

/**
 * The sleep timer for Audible, set from KueSounds: it pauses Audible after a while, or at the end of the chapter. It is
 * one of Android's own alarms, as KueSounds may be asleep itself by then.
 */
object AudibleSleep {
    /** When it stops the playing; 0 for off. */
    var at by mutableStateOf(0L)
        private set

    /** Whether it stops at the end of the chapter. */
    var atEnd by mutableStateOf(false)
        private set

    private var chapter = ""

    val on: Boolean
        get() = atEnd || at > System.currentTimeMillis()

    val words: String
        get() =
            when {
                atEnd -> "Chapter end"
                on -> ((at - System.currentTimeMillis() + 59_999) / 60_000).toString() + " min"
                else -> "Sleep"
            }

    /** Stops it [minutes] from now; 0 turns the timer off. */
    fun after(context: Context, minutes: Int) {
        atEnd = false
        at = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        arm(context, at)
    }

    fun atChapterEnd(context: Context) {
        val n = Audible.now ?: return
        atEnd = true
        at = 0L
        chapter = n.chapter
        heard(context, n)
    }

    /** What Audible's player has just said: with the chapter's end waited for, how long that is now. */
    internal fun heard(context: Context, n: Audible.Now) {
        if (!atEnd) return
        if (n.chapter != chapter) return ring(context)
        arm(context, if (n.playing) endsAt(n, System.currentTimeMillis()) else 0L)
    }

    /** When what is playing ends, just short of it so that the next chapter isn't begun; 0 when that isn't known. */
    internal fun endsAt(n: Audible.Now, now: Long): Long =
        if (n.lengthMs <= 0) 0L
        else now + (((n.lengthMs - n.positionMs()) / n.speed.coerceAtLeast(0.25f)).toLong() - 400L).coerceAtLeast(0L)

    internal fun ring(context: Context) {
        at = 0L
        atEnd = false
        arm(context, 0L)
        Audible.pause(context)
    }

    private fun arm(context: Context, time: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val its =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, AudibleSleepReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        if (time <= 0L) return alarms.cancel(its)
        runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, its) }
            .onFailure { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, its) }
    }
}
