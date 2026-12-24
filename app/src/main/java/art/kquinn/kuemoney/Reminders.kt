// v2026.12.24
package art.kquinn.kuemoney

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * The reminders: once a day, about nine in the morning, a notice a week before and the day before a yearly or quarterly
 * payment, the day before any other, and three days and a day before a free trial ends. One whole-app switch in
 * Settings, on to start. Each reminder is sent once.
 */
object Reminders {
    private const val NAME = "kuemoney-reminders"

    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        if (!Money.ready()) Money.init(context)
        if (!Money.remind) {
            work.cancelUniqueWork(NAME)
            return
        }
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(9, 0))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request =
            PeriodicWorkRequestBuilder<Worker>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
        // Kept if already set, so opening KueMoney doesn't push the next check back.
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** The words of one reminder. */
    fun words(c: Coming, p: Payment, today: LocalDate): Pair<String, String> {
        val days = Sums.inWords(Sums.daysTo(c.day, today))
        return if (c.trial)
            (c.what + " free trial ends " + days) to
                ("After that it's " + Sums.money(p.pence) + " " + Sums.everyWords(p.every) + ".")
        else
            (c.what + " " + Sums.money(c.pence) + " " + days) to
                (Sums.nice(c.day) + (if (p.from.isNotEmpty()) " · " + p.from else ""))
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val context = applicationContext
            Report.init(context)
            if (!Money.ready()) Money.init(context)
            if (!Money.remind) return Result.success()
            val today = LocalDate.now()
            val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            val sent =
                prefs
                    .getStringSet("sent", emptySet())!!
                    .filter { it.substringAfterLast('|') >= today.minusDays(60).toString() }
                    .toMutableSet()
            val list = Money.load(context)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return Result.success()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        "reminders",
                        "Reminders",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                )
            }
            for (d in Sums.remindToday(list, today)) {
                val key = d.id + "|" + (if (d.trial) "trial" else "pay") + "|" + d.day + "|" + today
                if (key in sent) continue
                val p = list.firstOrNull { it.id == d.id } ?: continue
                val (title, body) = words(d, p, today)
                val open =
                    PendingIntent.getActivity(
                        context,
                        1,
                        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                val notice =
                    NotificationCompat.Builder(context, "reminders")
                        .setSmallIcon(R.drawable.kue_status)
                        .kueLook(context)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setContentIntent(open)
                        .setAutoCancel(true)
                        .build()
                runCatching { manager.notify(key.hashCode(), notice) }
                    .onSuccess {
                        sent += key
                        Report.note("reminded: $title")
                    }
                    .onFailure { Report.note("reminder couldn't show: " + it.message) }
            }
            prefs.edit().putStringSet("sent", sent).apply()
            return Result.success()
        }
    }
}
