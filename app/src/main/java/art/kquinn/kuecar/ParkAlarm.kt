// v2026.12.31
package art.kquinn.kuecar

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/** The parking notices: the ticket nearly out, and "Parked?" when the phone leaves the car's own Bluetooth. */
object ParkAlarm {
    /** How long before the ticket ends the notice comes. */
    const val BEFORE = 15 * 60_000L

    private fun ring(context: Context) =
        PendingIntent.getBroadcast(
            context,
            21,
            Intent(context, ParkReceiver::class.java).setAction("ticket"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun set(context: Context, p: Parked?) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(ring(context))
        context.getSystemService(NotificationManager::class.java)?.cancel(21)
        val now = System.currentTimeMillis()
        if (p == null || p.until <= now) return
        val at = maxOf(p.until - BEFORE, now + 1_000)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring(context))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring(context))
    }

    fun show(context: Context, id: Int, title: String, body: String, page: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("parking", "Parking", NotificationManager.IMPORTANCE_HIGH))
        val open =
            PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java)
                    .putExtra(KuePanelProvider.OPEN, page)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val n =
            NotificationCompat.Builder(context, "parking")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(context)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        runCatching { nm.notify(id, n) }.onFailure { Report.note("parking notice couldn't show: " + it.message) }
    }
}

/** Hears the ticket's alarm, the phone starting again, and the car's Bluetooth going. */
class ParkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Report.init(context)
        KueSettings.init(context)
        Kit.init(context)
        when (intent.action) {
            "ticket" -> {
                val p = Kit.parked ?: return
                val left = ((p.until - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
                ParkAlarm.show(context, 21, if (left > 0) "Parking runs out in $left min" else "Parking has run out", "Tap for the way back to the car", "parked")
            }
            Intent.ACTION_BOOT_COMPLETED -> ParkAlarm.set(context, Kit.parked)
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (Kit.radio.isEmpty()) return
                @Suppress("DEPRECATION")
                val gone = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.address
                if (gone == Kit.radio) ParkAlarm.show(context, 22, "Parked?", "Tap to keep where the car is", "park")
            }
        }
    }
}
