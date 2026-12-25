// v2026.12.25
package art.kquinn.kuemoney

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kue.base.Notices as Planned
import kue.base.nowMillis

/**
 * The reminders: at nine in the morning, a notice a week before and the day before a yearly or quarterly payment, the
 * day before any other, and three days and a day before a free trial ends. An iPhone shows notices planned ahead, so
 * those of the next year are planned when KueMoney opens and again as it is left.
 */
object Reminders {
    /** The most notices an iPhone keeps for one app is 64. */
    private const val MOST = 60

    fun schedule(context: Context) {
        if (!Money.ready()) Money.init(context)
        Planned.keep(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        Planned.unplan("pay") {
            if (!Money.remind) return@unplan
            val list = Money.payments.toList()
            val now = nowMillis()
            var day = LocalDate.now()
            val last = day.plusDays(366)
            var left = MOST
            while (left > 0 && day.isBefore(last)) {
                val at = day.atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (at > now)
                    for (d in Sums.remindToday(list, day)) {
                        val p = list.firstOrNull { it.id == d.id } ?: continue
                        val (title, body) = words(d, p, day)
                        val notice =
                            NotificationCompat.Builder(context, "reminders")
                                .setContentTitle(title)
                                .setContentText(body)
                                .build()
                        val key = "pay|" + d.id + "|" + (if (d.trial) "trial" else "pay") + "|" + d.day + "|" + day
                        Planned.plan(key, at, notice)
                        left--
                    }
                day = day.plusDays(1)
            }
        }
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
}
