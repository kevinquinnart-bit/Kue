// v2026.12.24
package art.kquinn.kuesounds

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Wake-up music: at the time chosen, on the days chosen, KueSounds plays your favourites, a playlist, all your music, a
 * radio station or birdsong, starting quiet and rising over a minute. With no internet it plays birdsong, made on the
 * phone, so the alarm never stays silent. A notice on the lock screen has Stop and Snooze.
 */
object Alarm {
    private fun prefs(c: Context) = c.getSharedPreferences("alarm", Context.MODE_PRIVATE)

    /** The choices of what to wake to: its key and name. Playlists are added by their own names. */
    val choices =
        listOf(
            "favourites" to "Your favourites, shuffled",
            "all" to "All your music, shuffled",
            "birds" to "Birdsong (no internet needed)",
        )

    class Plan(val on: Boolean, val hour: Int, val minute: Int, val days: Int, val what: String, val fade: Int)

    fun read(c: Context): Plan {
        val p = prefs(c)
        return Plan(
            p.getBoolean("on", false),
            p.getInt("hour", 7),
            p.getInt("minute", 0),
            p.getInt("days", 0b0011111),
            p.getString("what", "favourites").orEmpty(),
            p.getInt("fade", 60),
        )
    }

    fun write(c: Context, s: Plan) {
        prefs(c)
            .edit()
            .putBoolean("on", s.on)
            .putInt("hour", s.hour)
            .putInt("minute", s.minute)
            .putInt("days", s.days)
            .putString("what", s.what)
            .putInt("fade", s.fade)
            .apply()
        schedule(c)
    }

    private lateinit var app: Context

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    /** "07:00 · Mon to Fri", or "Off", for the front page. */
    fun summary(): String {
        if (!::app.isInitialized) return "Off"
        val s = read(app)
        return if (!s.on) "Off" else String.format("%02d:%02d", s.hour, s.minute) + " · " + daysWords(s.days)
    }

    val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun daysWords(days: Int): String =
        when (days) {
            0b1111111 -> "Every day"
            0b0011111 -> "Mon to Fri"
            0b1100000 -> "Weekends"
            0 -> "Once"
            else -> dayNames.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(" ")
        }

    /** When it next goes off, after [from]; 0 when off. */
    fun next(s: Plan, from: Long = System.currentTimeMillis()): Long {
        if (!s.on) return 0
        val cal =
            Calendar.getInstance().apply {
                timeInMillis = from
                set(Calendar.HOUR_OF_DAY, s.hour)
                set(Calendar.MINUTE, s.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        for (k in 0..7) {
            if (cal.timeInMillis > from) {
                // Calendar: Sunday 1 ... Saturday 7; our days: Monday bit 0 ... Sunday bit 6.
                val bit = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
                if (s.days == 0 || s.days and (1 shl bit) != 0) return cal.timeInMillis
            }
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return 0
    }

    private fun fireIntent(c: Context) =
        PendingIntent.getBroadcast(
            c,
            41,
            Intent(c, WakeReceiver::class.java).setAction(WakeReceiver.RING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun showIntent(c: Context) =
        PendingIntent.getActivity(
            c,
            42,
            Intent(c, WakeActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Whether Android lets KueSounds ring at an exact time. */
    fun canRing(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    /** Sets (or clears) Android's alarm for the next time. Shown on the lock screen as the next alarm. */
    fun schedule(c: Context, at: Long = next(read(c))) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(fireIntent(c))
        if (at <= 0) return
        if (!canRing(c)) {
            Scanner.note("wake-up music: Android hasn't allowed alarms for KueSounds")
            return
        }
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(c)), fireIntent(c)) }
            .onFailure { Scanner.note("wake-up music not set: " + it.message) }
        // Birdsong made ready now, so it can play straight away with no internet.
        Thread {
            runCatching {
                Relax.init(c)
                Relax.fileFor(mapOf("birds" to 0.8f, "stream" to 0.25f))
            }
        }
            .start()
    }

    private var volumeBefore = -1

    /** Time to wake: the notice with Stop and Snooze, the music rising, and the next one set. */
    fun ring(c: Context) {
        val app = c.applicationContext
        init(app)
        val s = read(app)
        notice(app)
        // The phone's music volume brought up to half if it was lower, and put back on Stop.
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val nowVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (nowVol < max / 2) {
            volumeBefore = nowVol
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, max / 2, 0) }
        }
        // A quiet volume inside KueSounds would make the alarm too quiet to wake you: set aside until Stop or Snooze.
        FineVolume.bypass = true
        Playing.whenReady(app) {
            val online = Net.online(app)
            val songs = Scanner.view.songs
            when {
                !online || s.what == "birds" || songs.isEmpty() && !s.what.startsWith("radio:") -> {
                    Relax.init(app)
                    Playing.playRelax(
                        Relax.fileFor(mapOf("birds" to 0.8f, "stream" to 0.25f)),
                        "birds+stream",
                        "Good morning",
                        "Birdsong",
                    )
                }
                s.what == "all" -> Playing.play(songs, 0, shuffled = true)
                s.what.startsWith("playlist:") -> {
                    val list = Playlists.all().firstOrNull { it.id == s.what.removePrefix("playlist:") }
                    val byId = songs.associateBy { it.id }
                    val tracks = list?.ids?.mapNotNull { byId[it] }.orEmpty()
                    if (tracks.isNotEmpty()) Playing.play(tracks, 0, shuffled = true)
                    else Playing.play(songs, 0, shuffled = true)
                }
                else -> {
                    val favs = Sync.favouriteIds()
                    val tracks = songs.filter { it.id in favs }
                    Playing.play(tracks.ifEmpty { songs }, 0, shuffled = true)
                }
            }
            Playing.fadeIn(s.fade)
        }
        // Next time.
        if (s.days != 0) schedule(app) else prefs(app).edit().putBoolean("on", false).apply()
    }

    fun stop(c: Context) {
        Playing.pause()
        FineVolume.bypass = false
        val audio = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (volumeBefore >= 0) {
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBefore, 0) }
            volumeBefore = -1
        }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTICE)
    }

    /** Quiet for 9 minutes, then again. */
    fun snooze(c: Context) {
        Playing.pause()
        FineVolume.bypass = false
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTICE)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = System.currentTimeMillis() + 9 * 60_000L
        val pi =
            PendingIntent.getBroadcast(
                c,
                43,
                Intent(c, WakeReceiver::class.java).setAction(WakeReceiver.RING_SNOOZED),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        if (canRing(c)) runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(c)), pi) }
    }

    const val NOTICE = 4401

    private fun notice(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("wake", "Wake-up music", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
            }
        )
        fun action(a: String, code: Int) =
            PendingIntent.getBroadcast(
                c,
                code,
                Intent(c, WakeReceiver::class.java).setAction(a),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val s = read(c)
        val n =
            NotificationCompat.Builder(c, "wake")
                .setSmallIcon(R.drawable.kue_status)
                .kueLook(c)
                .setContentTitle("Good morning")
                .setContentText("Wake-up music · " + String.format("%02d:%02d", s.hour, s.minute))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setFullScreenIntent(showIntent(c), true)
                .setContentIntent(showIntent(c))
                .setOngoing(true)
                .addAction(0, "Stop", action(WakeReceiver.STOP, 44))
                .addAction(0, "Snooze 9 min", action(WakeReceiver.SNOOZE, 45))
                .build()
        runCatching { nm.notify(NOTICE, n) }
    }
}

/** Android's alarm, Stop and Snooze from the notice, and setting the alarm again after the phone restarts. */
class WakeReceiver : BroadcastReceiver() {
    companion object {
        const val RING = "art.kquinn.kuesounds.WAKE"
        const val RING_SNOOZED = "art.kquinn.kuesounds.WAKE_AGAIN"
        const val STOP = "art.kquinn.kuesounds.WAKE_STOP"
        const val SNOOZE = "art.kquinn.kuesounds.WAKE_SNOOZE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            RING,
            RING_SNOOZED -> {
                val done = goAsync()
                Alarm.ring(context)
                Handler(Looper.getMainLooper()).postDelayed({ done.finish() }, 8_000)
            }
            STOP -> Alarm.stop(context)
            SNOOZE -> Alarm.snooze(context)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> Alarm.schedule(context)
        }
    }
}

/** The wake-up screen, over the lock screen: the time, what is playing, Stop and Snooze. */
class WakeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        Playing.connect(this)
        setContent {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(1000)
                    now = System.currentTimeMillis()
                }
            }
            Column(
                Modifier.fillMaxSize().background(K.Back).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(MoreIcons.SUN, 72.dp, K.Accent, 2f)
                Ui.Words(
                    SimpleDateFormat("HH:mm", Locale.UK).format(Date(now)),
                    56,
                    bold = true,
                )
                Ui.Words("Good morning", 24, K.KueBlue, bold = true)
                if (Playing.title.isNotEmpty())
                    Ui.Words(
                        Playing.title + if (Playing.artist.isNotEmpty()) " · " + Playing.artist else "",
                        15,
                        K.Soft,
                        centre = true,
                    )
                Spacer(Modifier.height(24.dp))
                Ui.Button("Stop", modifier = Modifier.fillMaxWidth()) {
                    Alarm.stop(this@WakeActivity)
                    finish()
                }
                Ui.Button("Snooze 9 minutes", main = false, modifier = Modifier.fillMaxWidth()) {
                    Alarm.snooze(this@WakeActivity)
                    finish()
                }
                Ui.Button("Keep the music on", main = false, modifier = Modifier.fillMaxWidth()) {
                    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(Alarm.NOTICE)
                    startActivity(
                        Intent(this@WakeActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    finish()
                }
            }
        }
    }
}
