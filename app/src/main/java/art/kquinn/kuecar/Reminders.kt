package art.kquinn.kuecar

// v0.1 (13 December 2026): the first KueCar.

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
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
 * The reminders: once a day, about nine in the morning, a notice for anything due in a month, in two weeks, tomorrow
 * or today. One whole-app switch in Settings, on to start. Each reminder is sent once.
 */
object Reminders {
    private const val NAME = "kuecar-reminders"

    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        if (!Garage.ready()) Garage.init(context)
        if (!Garage.remind) { work.cancelUniqueWork(NAME); return }
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(9, 0))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<Worker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        // Kept if already set, so opening KueCar doesn't push the next check back.
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** The words of one reminder. */
    fun words(d: Due, car: Car, today: LocalDate): Pair<String, String> {
        val days = Mot.daysTo(d.day, today)
        val title = d.what + " " + (if (days == 0L) "due today" else "due " + Mot.inWords(days)) + ": " + car.title
        val body = Mot.shown(car.plate) + " · " + Mot.nice(d.day)
        return title to body
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val context = applicationContext
            Report.init(context)
            if (!Garage.ready()) Garage.init(context)
            if (!Garage.remind) return Result.success()
            val today = LocalDate.now()
            val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            val sent = prefs.getStringSet("sent", emptySet())!!.filter { it.substringAfterLast('|') >= today.minusDays(60).toString() }.toMutableSet()
            val cars = Garage.load(context)
            val manager = context.getSystemService(android.app.NotificationManager::class.java) ?: return Result.success()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(android.app.NotificationChannel("reminders", "Reminders", android.app.NotificationManager.IMPORTANCE_DEFAULT))
            }
            for (d in Sums.remindToday(cars, today)) {
                val key = d.carId + "|" + d.what + "|" + d.day + "|" + today
                if (key in sent) continue
                val car = cars.firstOrNull { it.id == d.carId } ?: continue
                val (title, body) = words(d, car, today)
                val open = android.app.PendingIntent.getActivity(
                    context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val notice = androidx.core.app.NotificationCompat.Builder(context, "reminders")
                    .setSmallIcon(R.drawable.kue_status)
                    .setLargeIcon(androidx.core.content.ContextCompat.getDrawable(context, R.drawable.kue_app_car)?.toBitmap(192, 192))
                    .setColor(0xFFFFD23F.toInt())
                    .setContentTitle(title)
                    .setContentText(body)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                runCatching { manager.notify(key.hashCode(), notice) }
                    .onSuccess { sent += key; Report.note("reminded: $title") }
                    .onFailure { Report.note("reminder couldn't show: " + it.message) }
            }
            prefs.edit().putStringSet("sent", sent).apply()
            return Result.success()
        }
    }
}
