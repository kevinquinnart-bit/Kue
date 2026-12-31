// v2026.12.31
package art.kquinn.kuetools

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.google.gson.Gson

/** A timer: how long it is for, and when it ends, or how much it had left when it was held. All in ms. */
data class Countdown(val id: Long, val name: String, val whole: Long, val ends: Long, val held: Long = -1L) {
    fun left(now: Long): Long = if (held >= 0) held else (ends - now).coerceAtLeast(0L)

    val going: Boolean
        get() = held < 0
}

/** The stopwatch: what it had when it was last stopped, when it was started again (0 when it is stopped), its laps. */
data class Watch(val before: Long = 0L, val began: Long = 0L, val laps: List<Long> = emptyList()) {
    fun now(t: Long): Long = before + if (began > 0) t - began else 0L
}

/** As many timers as you like, each ringing at its own time with KueTools closed, and the stopwatch. */
object Timers {
    var all by mutableStateOf<List<Countdown>>(emptyList())
        private set

    var watch by mutableStateOf(Watch())
        private set

    private lateinit var app: Context
    private val gson = Gson()

    private class Kept(val all: List<Countdown>?, val watch: Watch?)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val k = runCatching { gson.fromJson(prefs().getString("kept", "{}"), Kept::class.java) }.getOrNull()
        all = k?.all.orEmpty()
        watch = k?.watch ?: Watch()
    }

    private fun prefs() = app.getSharedPreferences("timers", Context.MODE_PRIVATE)

    private fun keep(to: List<Countdown> = all, w: Watch = watch) {
        all = to
        watch = w
        prefs().edit().putString("kept", gson.toJson(Kept(to, w))).apply()
        schedule()
    }

    fun start(name: String, ms: Long, now: Long = System.currentTimeMillis()) =
        keep(all + Countdown(now, name.trim(), ms, now + ms))

    fun hold(t: Countdown, now: Long = System.currentTimeMillis()) =
        change(t.id) { if (it.going) it.copy(held = it.left(now)) else it.copy(ends = now + it.held, held = -1L) }

    fun add(t: Countdown, ms: Long, now: Long = System.currentTimeMillis()) =
        change(t.id) { if (it.going) it.copy(ends = maxOf(it.ends, now) + ms, whole = it.whole + ms) else it.copy(held = it.held + ms, whole = it.whole + ms) }

    fun again(t: Countdown, now: Long = System.currentTimeMillis()) = change(t.id) { it.copy(ends = now + it.whole, held = -1L) }

    fun remove(id: Long) {
        keep(all.filter { it.id != id })
        app.getSystemService(NotificationManager::class.java)?.cancel(id.hashCode())
    }

    private fun change(id: Long, to: (Countdown) -> Countdown) = keep(all.map { if (it.id == id) to(it) else it })

    // The stopwatch

    fun go(now: Long = System.currentTimeMillis()) =
        keep(w = if (watch.began > 0) watch.copy(before = watch.now(now), began = 0L) else watch.copy(began = now))

    fun lap(now: Long = System.currentTimeMillis()) = keep(w = watch.copy(laps = watch.laps + watch.now(now)))

    fun clear() = keep(w = Watch())

    // Ringing

    fun exact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun openExact(context: Context) {
        if (Build.VERSION.SDK_INT >= 31)
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }

    private fun page() =
        PendingIntent.getActivity(
            app,
            3,
            Intent(app, MainActivity::class.java)
                .putExtra(KuePanelProvider.OPEN, "timer")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** One alarm is kept with Android, for the soonest. */
    fun schedule() {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi =
            PendingIntent.getBroadcast(
                app,
                1,
                Intent(app, TimerReceiver::class.java).setAction("due"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val rung = prefs().getLong("rung", 0L)
        val next = all.filter { it.going && it.ends > rung }.minOfOrNull { it.ends }
        if (next == null) return am.cancel(pi)
        runCatching {
            if (exact(app)) am.setAlarmClock(AlarmManager.AlarmClockInfo(next, page()), pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
            .onFailure { Report.note("timer couldn't be set: " + it.message) }
    }

    /** Those that have ended since the last look ring. */
    fun ring(now: Long = System.currentTimeMillis()) {
        val rung = prefs().getLong("rung", 0L)
        for (t in all) if (t.going && t.ends in (rung + 1)..now) runCatching { notice(t) }
        prefs().edit().putLong("rung", now).apply()
        schedule()
    }

    private fun notice(t: Countdown) {
        val m = app.getSystemService(NotificationManager::class.java) ?: return
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        m.createNotificationChannel(
            NotificationChannel("timers", "Timers", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                enableVibration(true)
            }
        )
        fun act(what: String) =
            PendingIntent.getBroadcast(
                app,
                (what + t.id).hashCode(),
                Intent(app, TimerReceiver::class.java).setAction(what).putExtra("id", t.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val n =
            NotificationCompat.Builder(app, "timers")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(app)
                .setContentTitle(t.name.ifEmpty { "Timer" } + " is up")
                .setContentText(Clock.say(t.whole) + " gone.")
                .setContentIntent(page())
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setAutoCancel(true)
                // Rings for ten minutes at most, if nobody is there.
                .setTimeoutAfter(600_000L)
                .setDeleteIntent(act("stop"))
                .addAction(0, "Stop", act("stop"))
                .addAction(0, "1 more minute", act("more"))
                .build()
        // It rings on until it is answered.
        n.flags = n.flags or Notification.FLAG_INSISTENT
        m.notify(t.id.hashCode(), n)
    }
}

/** Times as people read them. Pure, tested. */
object Clock {
    /** "1:02:03", or "2:03" under an hour. */
    fun show(ms: Long): String {
        val s = (ms + 999) / 1000
        val h = s / 3600
        return (if (h > 0) "$h:" + (s / 60 % 60).toString().padStart(2, '0') else (s / 60).toString()) + ":" + (s % 60).toString().padStart(2, '0')
    }

    /** With hundredths, for the stopwatch. */
    fun fine(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        return (if (h > 0) "$h:" + (s / 60 % 60).toString().padStart(2, '0') else (s / 60).toString()) + ":" + (s % 60).toString().padStart(2, '0') + "." + (ms / 10 % 100).toString().padStart(2, '0')
    }

    /** "1 hour 30 minutes". */
    fun say(ms: Long): String {
        val s = ms / 1000
        fun of(n: Long, w: String) = if (n == 0L) null else "$n $w" + if (n == 1L) "" else "s"
        return listOfNotNull(of(s / 3600, "hour"), of(s / 60 % 60, "minute"), of(s % 60, "second")).joinToString(" ").ifEmpty { "No time" }
    }
}

/** A timer is up, its notice was answered, or the phone has restarted. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Report.init(context)
        Tools.init(context)
        Timers.init(context)
        val id = intent.getLongExtra("id", 0L)
        when (intent.action) {
            "stop" -> Timers.remove(id)
            "more" -> {
                Timers.all.firstOrNull { it.id == id }?.let { Timers.add(it, 60_000L) }
                context.getSystemService(NotificationManager::class.java)?.cancel(id.hashCode())
            }
            else -> Timers.ring()
        }
    }
}
