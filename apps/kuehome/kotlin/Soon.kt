// v2026.12.25
package art.kquinn.kuehome

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kue.base.Notices
import kue.base.nowMillis

/**
 * The lights' times with KueHome closed. An iPhone doesn't let an app wake itself at a set minute, so at each time it
 * shows a notice instead, and a tap on it does what was due. With KueHome open the lights change by themselves.
 */
object Soon {
    const val WORDS =
        "With KueHome open, your lights change by themselves at their times. With it closed, your iPhone shows a notice at the time: tap it and it's done."

    /** The most notices an iPhone keeps for one app is 64. */
    private const val MOST = 60

    fun plan(context: Context) {
        Notices.keep(NotificationChannel("times", "Times", NotificationManager.IMPORTANCE_DEFAULT))
        Notices.hushed += "time"
        val lights = Lights.list.toList().ifEmpty { Lights.load(context) }
        val presets = if (Lights.list.isNotEmpty()) Lights.presets.toList() else Lights.loadPresets(context)
        Notices.unplan("time") {
            var at = nowMillis()
            val last = at + 14 * 86_400_000L
            for (n in 1..MOST) {
                val next = Times.events(lights, presets, at).filter { it.at > at }
                at = next.firstOrNull()?.at?.takeIf { it < last } ?: break
                show(context, at, next.filter { it.at == at }.associateBy { it.address }.values.toList(), lights)
            }
        }
    }

    private fun show(context: Context, at: Long, due: List<Due>, lights: List<Light>) {
        val open =
            Intent(context, MainActivity::class.java)
                .putExtra(
                    "due",
                    due.joinToString(";") {
                        listOf(it.address, if (it.on) "1" else "0", if (it.timer) "1" else "0", it.preset ?: "")
                            .joinToString(",")
                    },
                )
        val notice =
            NotificationCompat.Builder(context, "times")
                .setContentTitle(words(due, lights))
                .setContentText("Tap to do it now.")
                .setContentIntent(PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_IMMUTABLE))
                .build()
        Notices.plan("time|$at", at, notice)
    }

    /** What is due, in a few words. */
    fun words(due: List<Due>, lights: List<Light>): String {
        val what =
            if (due.size == 1) lights.firstOrNull { it.address == due[0].address }?.name ?: "Your light"
            else due.size.toString() + " lights"
        return when {
            due.all { it.on } -> "$what: time to go on"
            due.none { it.on } -> "$what: time to go off"
            else -> "$what: time to change"
        }
    }

    /** KueHome opened from one of those notices: what was due is done. */
    fun opened(context: Context, intent: Intent?) {
        val due = intent?.getStringExtra("due") ?: return
        intent.removeExtra("due")
        TimeReceiver().onReceive(context, Intent().putExtra("retry", due))
    }
}
