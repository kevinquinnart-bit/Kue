// v2026.12.25
package art.kquinn.kuehealth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.time.ZoneId
import kue.base.Notices
import kue.base.nowMillis

/**
 * Reminders for medicines, appointments and bed time. An iPhone shows notices planned ahead, so all those of the next
 * weeks are planned each time something changes, and again as KueHealth is left.
 */
object Nudges {
    private const val CHANNEL = "health-reminders"

    /** The most notices an iPhone keeps for one app is 64. */
    private const val MOST = 60

    fun exact(context: Context): Boolean = true

    fun openExactSetting(context: Context) {}

    fun schedule(context: Context, now: Long = nowMillis()) {
        Notices.keep(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        Notices.unplan("nudge") {
            Records.nudges(
                    Mine.kept,
                    Mine.remindMedicines,
                    Mine.remindAppointments,
                    now,
                    now + 60L * 86_400_000,
                    ZoneId.systemDefault(),
                    Mine.women && Mine.remindPeriods,
                )
                .take(MOST)
                .forEach { Notices.plan("nudge|" + it.key, it.at, notice(context, it)) }
        }
    }

    private fun act(context: Context, what: String, n: Nudge) =
        PendingIntent.getBroadcast(
            context,
            (what + n.key).hashCode(),
            Intent(context, NudgeReceiver::class.java).setAction(what).putExtra("dose", n.dose),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun notice(context: Context, n: Nudge) =
        NotificationCompat.Builder(context, CHANNEL)
            .setContentTitle(n.title)
            .setContentText(n.body)
            .apply {
                if (n.dose != null)
                    addAction(0, "Taken", act(context, "taken", n))
                        .addAction(0, "In 30 minutes", act(context, "later", n))
            }
            .build()
}

/** A reminder was answered from its notice. */
class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        Report.init(app)
        if (!Mine.ready()) Mine.init(app)
        val dose = intent.getStringExtra("dose") ?: return
        when (intent.action) {
            "taken" -> Mine.take(dose, true)
            "later" ->
                Mine.change { k ->
                    val again = (nowMillis() + 30 * 60_000L).toString() + "|" + dose
                    k.copy(later = k.later.filterNot { it.endsWith(dose) } + again)
                }
        }
        Nudges.schedule(app)
    }
}
