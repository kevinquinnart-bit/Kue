// v2026.12.31
package art.kquinn.kuehealth

// Reminders for medicines, appointments and bed time. One alarm is kept with Android, for the soonest (as KueHome
// does its timers).

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import java.time.ZoneId

object Nudges {
    private const val CHANNEL = "health-reminders"

    private fun prefs(context: Context) = context.getSharedPreferences("nudges", Context.MODE_PRIVATE)

    /** Whether Android lets KueHealth wake at the exact minute (Android 12 on asks for it). */
    fun exact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun openExactSetting(context: Context) {
        if (Build.VERSION.SDK_INT >= 31)
            runCatching {
                context.startActivity(
                    Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + context.packageName),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }

    private fun alarm(context: Context) =
        PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, NudgeReceiver::class.java).setAction("due"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Sets Android's alarm for the soonest reminder, or clears it when there is none. */
    fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val next =
            Records.nudges(
                    Mine.kept,
                    Mine.remindMedicines,
                    Mine.remindAppointments,
                    now,
                    now + 60L * 86_400_000,
                    ZoneId.systemDefault(),
                    Mine.women && Mine.remindPeriods,
                )
                .firstOrNull()
        val pi = alarm(context)
        if (next == null) {
            am.cancel(pi)
            return
        }
        runCatching {
            if (exact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
        }
            .onFailure { Report.note("couldn't set the next reminder: " + it.message) }
    }

    /**
     * Shows everything due since the last look (six hours at most, so a phone left off doesn't pour them out), then
     * sets the next.
     */
    fun show(context: Context, now: Long = System.currentTimeMillis()) {
        val from = maxOf(prefs(context).getLong("shownTo", now - 60_000), now - 6 * 3_600_000L)
        val due =
            Records.nudges(
                Mine.kept,
                Mine.remindMedicines,
                Mine.remindAppointments,
                from,
                now,
                ZoneId.systemDefault(),
                Mine.women && Mine.remindPeriods,
            )
        prefs(context).edit().putLong("shownTo", now).apply()
        for (n in due) notice(context, n)
        schedule(context, now)
    }

    private fun act(context: Context, what: String, n: Nudge) =
        PendingIntent.getBroadcast(
            context,
            (what + n.key).hashCode(),
            Intent(context, NudgeReceiver::class.java)
                .setAction(what)
                .putExtra("dose", n.dose)
                .putExtra("notice", n.key.hashCode()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun notice(context: Context, n: Nudge) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH)
            )
        // Tapping any notice opens the app (every Kue app's rule 5).
        val open =
            PendingIntent.getActivity(
                context,
                7,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val b =
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(context)
                .setContentTitle(n.title)
                .setContentText(n.body)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // A locked phone that hides private notices shows only this.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.kue_status)
                        .setContentTitle("KueHealth reminder")
                        .build()
                )
        if (n.dose != null)
            b.addAction(0, "Taken", act(context, "taken", n)).addAction(0, "In 30 minutes", act(context, "later", n))
        runCatching { manager.notify(n.key.hashCode(), b.build()) }
            .onFailure { Report.note("reminder couldn't show: " + it.message) }
    }
}

/** A reminder is due, one was answered, or the phone has restarted or changed its clock. */
class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        Report.init(app)
        if (!Mine.ready()) Mine.init(app)
        // A restart takes every notice down.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) Emergency.show(app)
        val dose = intent.getStringExtra("dose")
        when (intent.action) {
            "due" -> Nudges.show(app)
            "taken" -> if (dose != null) Mine.take(dose, true)
            "later" ->
                if (dose != null)
                    Mine.change { k ->
                        k.copy(
                            later =
                                k.later.filterNot { it.endsWith(dose) } +
                                    ((System.currentTimeMillis() + 30 * 60_000L).toString() + "|" + dose)
                        )
                    }
            else -> Nudges.show(app)
        }
        if (dose != null) app.getSystemService(NotificationManager::class.java)?.cancel(intent.getIntExtra("notice", 0))
    }
}
