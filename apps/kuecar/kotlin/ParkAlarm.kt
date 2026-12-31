// v2026.12.31
package art.kquinn.kuecar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kue.base.Notices
import kue.base.nowMillis

/** The parking notice: the ticket nearly out. An iPhone shows it at its time by itself, KueCar open or not. */
object ParkAlarm {
    /** How long before the ticket ends the notice comes. */
    private const val BEFORE = 15 * 60_000L

    fun set(context: Context, p: Parked?) {
        Notices.keep(NotificationChannel("parking", "Parking", NotificationManager.IMPORTANCE_HIGH))
        Notices.unplan("parking") {
            val now = nowMillis()
            if (p == null || p.until <= now) return@unplan
            val at = maxOf(p.until - BEFORE, now + 1_000)
            val left = (p.until - at) / 60_000
            val open = Intent(context, MainActivity::class.java).putExtra(KuePanelProvider.OPEN, "parked")
            val notice =
                NotificationCompat.Builder(context, "parking")
                    .setContentTitle(if (left > 0) "Parking runs out in $left min" else "Parking has run out")
                    .setContentText("Tap for the way back to the car")
                    .setContentIntent(PendingIntent.getActivity(context, 21, open, PendingIntent.FLAG_IMMUTABLE))
                    .build()
            Notices.plan("parking", at, notice)
        }
    }
}
