// v2026.12.25
package art.kquinn.kuesounds

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.RandomAccessFile
import kue.base.Notices
import platform.Foundation.NSHomeDirectory

/**
 * Wake-up music with KueSounds closed. An iPhone doesn't let an app start itself at a set minute, so at the time it
 * shows a notice that plays birdsong for half a minute, and again each minute for a few minutes. A tap on it starts the
 * music chosen. With KueSounds playing through the night (rain, say) the music comes on by itself.
 */
object WakeNotice {
    private const val SOUND = "wake.wav"
    private const val SECONDS = 29
    private const val TIMES = 5

    /** The iPhone keeps 64 notices for an app at most: this many mornings ahead, [TIMES] each. */
    private const val MORNINGS = 7

    fun plan(context: Context) {
        val s = Alarm.read(context)
        Notices.unplan("wake") {
            if (!s.on) return@unplan
            var at = Alarm.next(s)
            repeat(if (s.days == 0) 1 else MORNINGS) {
                if (at > 0) morning(context, at)
                at = Alarm.next(s, at)
            }
        }
        Thread { runCatching { sound() } }.start()
    }

    fun snoozed(context: Context, at: Long) = morning(context, at)

    /** KueSounds is awake and playing: the notices for this time aren't wanted. */
    fun rang(context: Context) = plan(context)

    private fun morning(context: Context, at: Long) {
        Notices.sounds["wake-up"] = SOUND
        Notices.keep(NotificationChannel("wake-up", "Wake-up music", NotificationManager.IMPORTANCE_HIGH))
        // A little after the time, so that an app already awake can start the music first and take these back.
        for (n in 0 until TIMES) Notices.plan("wake|$at|$n", at + 5_000 + n * 60_000L, notice(context, n))
    }

    private fun notice(context: Context, n: Int) =
        NotificationCompat.Builder(context, "wake-up")
            .setContentTitle("Good morning")
            .setContentText("Tap for your wake-up music.")
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    46 + n,
                    Intent(context, WakeActivity::class.java).putExtra("wake", true),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()

    /** The first half minute of the birdsong, rising from quiet, where the iPhone looks for a notice's sound. */
    private fun sound() {
        val to = File(NSHomeDirectory() + "/Library/Sounds", SOUND)
        if (to.length() > 44) return
        val from = Relax.fileFor(mapOf("birds" to 0.8f, "stream" to 0.25f))
        val size = SECONDS * Relax.RATE * 4
        val all = ByteArray(44 + size)
        RandomAccessFile(from, "r").use { it.readFully(all) }
        fun put(at: Int, n: Int) {
            for (i in 0..3) all[at + i] = (n shr (8 * i)).toByte()
        }
        put(4, 36 + size)
        put(40, size)
        val rise = 8 * Relax.RATE
        for (f in 0 until rise) for (side in 0..1) {
            val i = 44 + f * 4 + side * 2
            val v = ((all[i + 1].toInt() shl 8) or (all[i].toInt() and 0xFF)) * (f + rise / 8) / (rise + rise / 8)
            all[i] = v.toByte()
            all[i + 1] = (v shr 8).toByte()
        }
        to.parentFile?.mkdirs()
        to.writeBytes(all)
    }
}
