// v2026.12.25
package art.kquinn.kuecar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kue.base.Notices

/**
 * The reminders: a notice at nine in the morning a month, two weeks and a day before anything is due, and on the day.
 * An iPhone shows notices planned ahead, so all of them are planned when KueCar opens and again as it is left.
 */
object Reminders {
    /** The most notices an iPhone keeps for one app is 64. */
    private const val MOST = 60

    fun schedule(context: Context) {
        if (!Garage.ready()) Garage.init(context)
        Notices.keep(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        Notices.unplan("due") {
            if (!Garage.remind) return@unplan
            val cars = Garage.cars.toList()
            Sums.dues(cars)
                .flatMap { d ->
                    val day = runCatching { LocalDate.parse(d.day) }.getOrNull() ?: return@flatMap emptyList()
                    Sums.remindAt.map { day.minusDays(it) to d }
                }
                .sortedBy { it.first }
                .mapNotNull { (day, d) ->
                    val at = day.atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val car = cars.firstOrNull { it.id == d.carId }
                    if (at <= kue.base.nowMillis() || car == null) null else Triple(at, d, words(d, car, day))
                }
                .take(MOST)
                .forEach { (at, d, words) ->
                    val notice =
                        NotificationCompat.Builder(context, "reminders")
                            .setContentTitle(words.first)
                            .setContentText(words.second)
                            .build()
                    Notices.plan("due|" + d.carId + "|" + d.what + "|" + at, at, notice)
                }
        }
    }

    /** The words of one reminder. */
    fun words(d: Due, car: Car, today: LocalDate): Pair<String, String> {
        val days = Mot.daysTo(d.day, today)
        val title = d.what + " " + (if (days == 0L) "due today" else "due " + Mot.inWords(days)) + ": " + car.title
        val body = Mot.shown(car.plate) + " · " + Mot.nice(d.day)
        return title to body
    }
}
