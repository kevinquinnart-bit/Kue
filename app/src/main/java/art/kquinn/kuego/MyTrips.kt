// v2026.12.31
package art.kquinn.kuego

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.google.gson.Gson
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What is kept about journeys: the regular ones, the one being followed, tonight's last way home, the Hopper. */
object MyTrips {
    /** TfL's times are London's, wherever the phone thinks it is. */
    val London: ZoneId = ZoneId.of("Europe/London")

    var regular by mutableStateOf<List<Regular>>(emptyList())
        private set

    /** The journey being followed, where it is to, and where they have got to on it. */
    var following by mutableStateOf<Journey?>(null)
        private set

    var followingTo by mutableStateOf("")
        private set

    var spot by mutableStateOf<Spot?>(null)

    /** Tonight's last train home, by when it leaves, and whether to be told in time. */
    var last by mutableStateOf<Last?>(null)
        private set

    var tapped by mutableStateOf(0L)
        private set

    var began: LocalDateTime = LocalDateTime.now(London)
        private set

    data class Last(val at: Long, val journey: Journey, val to: String, val tell: Boolean)

    private class Kept(val regular: List<Regular>?, val following: Journey?, val to: String?, val began: String?, val last: Last?, val tapped: Long?)

    private lateinit var app: Context
    private val gson = Gson()

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val k = runCatching { gson.fromJson(prefs().getString("kept", "{}"), Kept::class.java) }.onFailure { Report.note("couldn't read journeys: " + it.message) }.getOrNull() ?: return
        regular = k.regular.orEmpty()
        following = k.following
        followingTo = k.to.orEmpty()
        began = runCatching { LocalDateTime.parse(k.began) }.getOrDefault(LocalDateTime.now(London))
        last = k.last
        tapped = k.tapped ?: 0L
        // One left on from another day is over.
        if (following != null && began.isBefore(LocalDateTime.now(London).minusHours(6))) following = null
    }

    private fun prefs() = app.getSharedPreferences("trips", Context.MODE_PRIVATE)

    private fun save() = prefs().edit().putString("kept", gson.toJson(Kept(regular, following, followingTo, began.toString(), last, tapped))).apply()

    fun put(r: Regular) {
        regular = regular.filter { it.id != r.id } + r
        save()
        Bells.set(app)
    }

    fun drop(id: Long) {
        regular = regular.filter { it.id != id }
        save()
        Bells.set(app)
    }

    fun learn(id: Long, minutes: Int) {
        regular = regular.map { if (it.id == id) it.copy(usual = Along.learn(it.usual, minutes)) else it }
        save()
    }

    fun follow(j: Journey, to: String) {
        following = j
        followingTo = to
        began = LocalDateTime.now(London)
        spot = Along.spot(j, began, began, null, 0)
        save()
        // Android stops an app that starts this without being allowed the phone's location.
        if (Where.allowed(app)) runCatching { app.startForegroundService(Intent(app, FollowService::class.java)) }.onFailure { Report.note("couldn't follow: " + it.message) }
    }

    fun stopFollowing() {
        following = null
        spot = null
        save()
        app.stopService(Intent(app, FollowService::class.java))
    }

    fun keepLast(to: Last?) {
        last = to
        save()
        Bells.set(app)
    }

    fun tapBus(at: Long = System.currentTimeMillis()) {
        tapped = at
        save()
    }

    /** Asks TfL for tonight's last train home from [from]. Off the main thread. */
    fun findLast(from: Pt, home: Place, now: LocalDateTime = LocalDateTime.now(London)): Last? {
        val day = DateTimeFormatter.ofPattern("yyyyMMdd")
        val time = DateTimeFormatter.ofPattern("HHmm")
        val found = ArrayList<Pair<LocalDateTime, Journey>>()
        for (ask in Along.asks(now)) {
            val list = runCatching { Tfl.journeys(from.text(), home.pt!!.text(), ask.format(day), ask.format(time)) }.onFailure { Report.note("last way home: " + it.message) }.getOrNull() ?: continue
            for (j in list) {
                val t = runCatching { java.time.LocalTime.parse(j.leaves) }.getOrNull() ?: continue
                var at = ask.toLocalDate().atTime(t)
                if (at.isBefore(ask.minusHours(1))) at = at.plusDays(1)
                found += at to j
            }
        }
        val (at, j) = Along.lastTrain(found, Along.night(now).plusDays(1).atTime(4, 0)) ?: return null
        return Last(at.atZone(London).toInstant().toEpochMilli(), j, home.name, false)
    }
}

/** The notices about journeys, each at its own time: look at a regular one, and the last way home. */
object Bells {
    private const val EARLY = 20 * 60_000L

    private fun intent(context: Context, what: String, id: Long = 0L) =
        PendingIntent.getBroadcast(context, (what + id).hashCode(), Intent(context, BellReceiver::class.java).setAction(what).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun set(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = LocalDateTime.now(MyTrips.London)
        val prefs = context.getSharedPreferences("bells", Context.MODE_PRIVATE)
        for (id in prefs.getStringSet("ids", emptySet()).orEmpty()) id.toLongOrNull()?.let { am.cancel(intent(context, "regular", it)) }
        prefs.edit().putStringSet("ids", MyTrips.regular.map { it.id.toString() }.toSet()).apply()
        for (r in MyTrips.regular) Along.lookAt(r, now)?.let { ring(am, it.atZone(MyTrips.London).toInstant().toEpochMilli(), intent(context, "regular", r.id)) }
        am.cancel(intent(context, "last"))
        val l = MyTrips.last
        if (l != null && l.tell && l.at > System.currentTimeMillis()) ring(am, maxOf(l.at - EARLY, System.currentTimeMillis() + 1_000), intent(context, "last"))
    }

    private fun ring(am: AlarmManager, at: Long, what: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, what)
    }

    fun channels(context: Context): NotificationManager? {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        nm.createNotificationChannel(NotificationChannel("journeys", "Your journeys", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("following", "The journey you're on", NotificationManager.IMPORTANCE_LOW))
        return nm
    }

    fun open(context: Context, page: String): PendingIntent =
        PendingIntent.getActivity(context, page.hashCode(), Intent(context, MainActivity::class.java).putExtra(KuePanelProvider.OPEN, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun say(context: Context, id: Int, title: String, body: String, page: String) {
        val n = NotificationCompat.Builder(context, "journeys").setSmallIcon(R.drawable.kue_status).kueLook(context).setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(open(context, page)).setAutoCancel(true).build()
        runCatching { channels(context)?.notify(id, n) }.onFailure { Report.note("notice couldn't show: " + it.message) }
    }
}

class BellReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Report.init(context)
        KueSettings.init(context)
        Go.init(context)
        MyTrips.init(context)
        when (intent.action) {
            "last" -> MyTrips.last?.let { Bells.say(context, 31, "Last train to " + it.to + " soon", "Leave at " + it.journey.leaves + " to catch it. After that it's night buses or a cab.", "last") }
            "regular" -> {
                val r = MyTrips.regular.firstOrNull { it.id == intent.getLongExtra("id", 0L) } ?: return
                val held = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                            val now = LocalDateTime.now(MyTrips.London)
                            val at = Along.next(r, now) ?: return@runCatching
                            val list = Tfl.journeys(r.from.pt!!.text(), r.to.pt!!.text(), at.format(DateTimeFormatter.ofPattern("yyyyMMdd")), at.format(DateTimeFormatter.ofPattern("HHmm")), r.arrive)
                            Along.morning(r, list)?.let { (title, body) -> Bells.say(context, r.id.hashCode(), title, body, "regular:" + r.id) }
                            list.minByOrNull { it.minutes }?.let { MyTrips.learn(r.id, it.minutes) }
                        }
                        .onFailure {
                            Report.note("regular journey: " + it.message)
                            Bells.say(context, r.id.hashCode(), "Time to look at the trains for " + r.name, "TfL couldn't be reached. Tap to try again.", "regular:" + r.id)
                        }
                    Bells.set(context)
                    held.finish()
                }
                return
            }
        }
        Bells.set(context)
    }
}

/** Goes along with a journey with KueGo closed: a notice that says what's next, and wakes you to get off. */
class FollowService : Service(), LocationListener {
    private val hand = Handler(Looper.getMainLooper())
    private var fix: Pt? = null
    private var fixAt = 0L
    private var woken = -1
    private var leg = 0
    private val tick =
        object : Runnable {
            override fun run() {
                look()
                hand.postDelayed(this, 15_000)
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Report.init(this)
        KueSettings.init(this)
        Go.init(this)
        MyTrips.init(this)
        if (intent?.action == "stop" || MyTrips.following == null) {
            // Android wants the notice shown even by a service that is only being told to stop.
            show("Finished", "")
            MyTrips.stopFollowing()
            stopSelf()
            return START_NOT_STICKY
        }
        show(MyTrips.spot?.words ?: "Following your journey", "")
        begin()
        hand.removeCallbacks(tick)
        hand.post(tick)
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun begin() {
        if (!Where.allowed(this)) return
        val lm = getSystemService(LocationManager::class.java) ?: return
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) runCatching { lm.requestLocationUpdates(p, 5_000L, 10f, this, Looper.getMainLooper()) }
    }

    override fun onLocationChanged(l: Location) {
        // A rough one from the masts doesn't replace a good one that is still fresh.
        if (l.accuracy > 200 && System.currentTimeMillis() - fixAt < 60_000) return
        fix = Pt(l.latitude, l.longitude)
        fixAt = System.currentTimeMillis()
        Where.last = fix
        look()
    }

    @Deprecated("Android's own") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

    override fun onProviderEnabled(p: String) {}

    override fun onProviderDisabled(p: String) {}

    private fun look() {
        val j = MyTrips.following ?: return stopSelf()
        // With nothing heard for a minute and a half it is most likely a tunnel, so the timetable is gone by.
        val at = fix.takeIf { System.currentTimeMillis() - fixAt < 90_000 }
        val s = Along.spot(j, MyTrips.began, LocalDateTime.now(MyTrips.London), at, leg)
        if (s.leg != leg && j.legs[s.leg].mode == "bus") MyTrips.tapBus()
        leg = s.leg
        MyTrips.spot = s
        val next = j.legs.getOrNull(s.leg + 1)
        show(s.words, if (s.there) "" else if (next == null) "Then you're there, about " + j.arrives else "Then " + (if (next.mode == "walking") "walk to " + next.to.ifEmpty { MyTrips.followingTo } else next.line.ifEmpty { Tfl.modeWord(next.mode) } + " to " + next.to))
        if (s.off && woken != s.leg) {
            woken = s.leg
            wake()
        }
        if (s.there) {
            Bells.say(this, 34, "You're there", MyTrips.followingTo, "")
            MyTrips.stopFollowing()
        }
    }

    private fun wake() {
        val v = getSystemService(Vibrator::class.java)
        runCatching { v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 250, 500, 250, 900), -1)) }
        // An alarm's sound is heard even with the phone on silent.
        runCatching {
            val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            r.play()
        }
        Bells.say(this, 33, MyTrips.spot?.words ?: "Get off next", "Your stop is coming up", "follow")
    }

    private fun show(title: String, body: String) {
        Bells.channels(this)
        val stop = PendingIntent.getService(this, 35, Intent(this, FollowService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, "following").setSmallIcon(R.drawable.kue_status).kueLook(this).setContentTitle(title).setContentText(body).setContentIntent(Bells.open(this, "follow")).setOngoing(true).setOnlyAlertOnce(true).addAction(R.drawable.kue_status, "Stop", stop).build()
        runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(32, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(32, n) }.onFailure { Report.note("following: " + it.message) }
    }

    override fun onDestroy() {
        hand.removeCallbacks(tick)
        runCatching { getSystemService(LocationManager::class.java)?.removeUpdates(this) }
        super.onDestroy()
    }
}
