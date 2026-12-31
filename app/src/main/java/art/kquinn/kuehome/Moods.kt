// v2026.12.31
package art.kquinn.kuehome

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.google.gson.Gson
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** The sunrise: lights that come up slowly to be bright at [minute] on [days], over [long] minutes. */
data class Wake(val minute: Int = 7 * 60, val days: Int = 31, val long: Int = 30, val lights: List<String> = emptyList(), val on: Boolean = false)

/** One time a light was turned on or off by hand. */
data class Turned(val at: Long, val address: String, val on: Boolean)

/** What lights can do beyond on and off: a sunrise, following the sun, somebody home, and colours out of a photo. */
object Moods {
    const val WAKE = "@wake"
    const val DAY = "@day"
    const val HOME = "@home"

    var wake by mutableStateOf(Wake())
        private set

    /** The lights that are warm in the evening and cool in the day by themselves. */
    var sun by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Nobody home: the lights go on and off as they did on the same days before. */
    var away by mutableStateOf(false)
        private set

    private class Kept(val wake: Wake?, val sun: Set<String>?, val away: Boolean?, val log: List<Turned>?)

    private val gson = Gson()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("moods", Context.MODE_PRIVATE)

    private fun load(c: Context): Kept = runCatching { gson.fromJson(prefs(c).getString("kept", "{}"), Kept::class.java) }.getOrNull() ?: Kept(null, null, null, null)

    private fun save(c: Context, k: Kept) = prefs(c).edit().putString("kept", gson.toJson(k)).apply()

    fun init(c: Context) {
        val k = load(c)
        wake = k.wake ?: Wake()
        sun = k.sun.orEmpty()
        away = k.away == true
    }

    private fun put(c: Context) {
        save(c, Kept(wake, sun, away, load(c).log))
        Times.schedule(c)
    }

    fun chooseWake(c: Context, w: Wake) {
        wake = w
        put(c)
    }

    fun chooseSun(c: Context, to: Set<String>) {
        sun = to
        put(c)
    }

    fun chooseAway(c: Context, on: Boolean) {
        away = on
        put(c)
    }

    /** A light turned on or off is remembered for four weeks, on this phone, so that Somebody home can do as you do. */
    fun noted(c: Context, addresses: Collection<String>, on: Boolean, now: Long = System.currentTimeMillis()) {
        val k = load(c)
        if (k.away == true) return
        val log = k.log.orEmpty().filter { it.at > now - 28 * DAY_MS }.takeLast(2_000)
        save(c, Kept(k.wake, k.sun, k.away, log + addresses.map { Turned(now, it, on) }))
    }

    fun noticed(c: Context): Int = load(c).log.orEmpty().size

    /** What the moods have coming, for [Times]. */
    fun coming(c: Context, lights: List<Light> = Lights.load(c)): (Long) -> List<Due> {
        val k = load(c)
        return { now -> coming(k.wake ?: Wake(), k.sun.orEmpty(), if (k.away == true) k.log.orEmpty() else null, lights, now, ZoneId.systemDefault()) }
    }

    private const val DAY_MS = 86_400_000L

    fun coming(wake: Wake, sun: Set<String>, log: List<Turned>?, lights: List<Light>, now: Long, zone: ZoneId): List<Due> {
        val out = ArrayList<Due>()
        if (wake.on) {
            // Begun early, so that it is bright at the time asked for. Early enough can be the day before.
            val m = wake.minute - wake.long
            val days = if (m >= 0) wake.days else ((wake.days shr 1) or ((wake.days and 1) shl 6))
            Times.nextDaily((m + 1440) % 1440, days, now, zone)?.let { out += Due(it, WAKE, on = true, timer = false, preset = WAKE) }
        }
        val white = lights.filter { it.address in sun && it.on && it.show == Show.WHITE }
        if (white.isNotEmpty()) {
            val next = (now / SUN_MS + 1) * SUN_MS
            for (l in white) out += Due(next, l.address, on = true, timer = false, preset = DAY)
        }
        if (log != null) out += somebody(log, lights, now, zone)
        return out
    }

    private const val SUN_MS = 20 * 60_000L

    /**
     * What each light did on the same day of the week before, done again today and tomorrow, a few minutes out so that
     * it is never quite the same. The newest week with anything in it is used. With nothing remembered, one light goes
     * on in the evening and off at bedtime.
     */
    fun somebody(log: List<Turned>, lights: List<Light>, now: Long, zone: ZoneId): List<Due> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Nothing but lamps: a heater must never come on in an empty house.
        val lamps = lights.filter { it.isLight }
        val known = lamps.map { it.address }.toSet()
        val out = ArrayList<Due>()
        for (add in 0L..1L) {
            val day = today.plusDays(add)
            var did: List<Pair<Turned, java.time.LocalTime>> = emptyList()
            for (week in 1L..4L) {
                val then = day.minusWeeks(week)
                did = log.filter { it.address in known }.map { it to Instant.ofEpochMilli(it.at).atZone(zone) }.filter { it.second.toLocalDate() == then }.map { it.first to it.second.toLocalTime() }
                if (did.isNotEmpty()) break
            }
            if (did.isEmpty()) lamps.firstOrNull()?.let { l -> did = listOf(Turned(0, l.address, true) to java.time.LocalTime.of(18, 5), Turned(0, l.address, false) to java.time.LocalTime.of(22, 50)) }
            for ((t, time) in did) {
                val shift = ((day.toEpochDay() * 31 + t.address.hashCode() + time.toSecondOfDay()) % 19).toInt().let { if (it < 0) it + 19 else it } - 9
                val at = day.atTime(time.withSecond(0)).atZone(zone).plusMinutes(shift.toLong()).toInstant().toEpochMilli()
                if (at > now) out += Due(at, t.address, t.on, timer = false, preset = HOME)
            }
        }
        return out
    }

    /** How cool the white should be at a time of day: candle warm at night, daylight from mid morning to mid afternoon. */
    fun warmthAt(at: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val h = Instant.ofEpochMilli(at).atZone(zone).let { it.hour + it.minute / 60f }
        val points = listOf(0f to 0, 6f to 5, 9.5f to 85, 14.5f to 85, 18f to 45, 21f to 8, 24f to 0)
        val i = points.indexOfLast { it.first <= h }.coerceIn(0, points.size - 2)
        val (a, x) = points[i]
        val (b, y) = points[i + 1]
        return (x + (y - x) * (h - a) / (b - a)).roundToInt()
    }

    /** A sunrise at [part] of the way: deep red, then orange, then warm white. The brightness climbs as the eye sees it. */
    fun rise(part: Float): Pair<Int, Int> {
        val p = part.coerceIn(0f, 1f)
        val steps = listOf(0f to Triple(255, 20, 0), 0.35f to Triple(255, 70, 5), 0.7f to Triple(255, 140, 40), 1f to Triple(255, 205, 140))
        val i = steps.indexOfLast { it.first <= p }.coerceIn(0, steps.size - 2)
        val (a, x) = steps[i]
        val (b, y) = steps[i + 1]
        val t = (p - a) / (b - a)
        fun mix(m: Int, n: Int) = (m + (n - m) * t).roundToInt()
        return Colours.pack(mix(x.first, y.first), mix(x.second, y.second), mix(x.third, y.third)) to (1 + 99 * p.toDouble().pow(1.8)).roundToInt()
    }

    /**
     * The [n] colours that make a picture what it is, from its dots: strong ones first, each unlike the others, and
     * made vivid enough for a lamp to show.
     */
    fun colours(dots: IntArray, n: Int): List<Int> {
        val sums = HashMap<Int, LongArray>()
        for (d in dots) {
            val r = Colours.r(d)
            val g = Colours.g(d)
            val b = Colours.b(d)
            val (h, s) = Colours.rgbToHs(r, g, b)
            val v = maxOf(r, g, b)
            if (v < 40 || s < 0.15f) continue
            val a = sums.getOrPut((h / 20).toInt()) { LongArray(4) }
            val w = (s * v).toLong()
            a[0] += r * w
            a[1] += g * w
            a[2] += b * w
            a[3] += w
        }
        val got = sums.entries.sortedByDescending { it.value[3] }.map { (k, a) -> k to Triple((a[0] / a[3]).toInt(), (a[1] / a[3]).toInt(), (a[2] / a[3]).toInt()) }
        val out = ArrayList<Pair<Int, Int>>()
        for ((k, c) in got) {
            if (out.any { (o, _) -> minOf(abs(o - k), 18 - abs(o - k)) < 2 }) continue
            val (h, s) = Colours.rgbToHs(c.first, c.second, c.third)
            val (r, g, b) = Colours.hsvToRgb(h, (s * 1.35f).coerceIn(0.35f, 1f), 1f)
            out += k to Colours.pack(r, g, b)
            if (out.size == n) break
        }
        if (out.isEmpty()) return List(n) { Colours.white(30).let { (r, g, b) -> Colours.pack(r, g, b) } }
        return List(n) { out[it % out.size].second }
    }
}

/** Hears the beat in a room: when it comes, and how loud it is beside the last few seconds. Plain Kotlin. */
class Beat(private val rate: Int) {
    private val past = ArrayDeque<Float>()
    private var low = 0f
    private var since = 1f
    private var loudest = 0.01f

    /** One piece of sound; gives back whether a beat came in it, and how loud it is from 0 to 1. */
    fun hear(s: ShortArray, n: Int = s.size): Pair<Boolean, Float> {
        // Only what is under about 150 a second counts as the beat.
        val k = (2 * Math.PI * 150 / rate).toFloat().coerceAtMost(1f)
        var sum = 0f
        for (i in 0 until n) {
            low += k * (s[i] / 32768f - low)
            sum += low * low
        }
        val now = sqrt(sum / n.coerceAtLeast(1))
        val usual = if (past.isEmpty()) now else past.average().toFloat()
        past.addLast(now)
        if (past.size > rate * 1.2f / n.coerceAtLeast(1)) past.removeFirst()
        since += n / rate.toFloat()
        loudest = maxOf(loudest * 0.998f, now, 0.01f)
        val beat = past.size > 5 && now > usual * 1.35f && now > 0.006f && since > 0.22f
        if (beat) since = 0f
        return beat to (now / loudest).coerceIn(0f, 1f)
    }
}

/** The slow changes, seen through with KueHome closed: the sunrise, and fading to sleep. A notice shows while one runs. */
class Glow : Service() {
    private var job: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        Report.init(this)
        KueSettings.init(this)
        val what = i?.getStringExtra("what").orEmpty()
        show(if (what == Moods.WAKE) "Sunrise" else "Fading to sleep")
        if (what.isEmpty() || what == "stop") {
            job?.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        job?.cancel()
        job =
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { if (what == Moods.WAKE) rise() else fall(i?.getStringArrayListExtra("lights").orEmpty(), i?.getIntExtra("long", 20) ?: 20) }.onFailure { Report.note("glow: " + it.message) }
                Times.schedule(applicationContext)
                withContext(Dispatchers.Main) { stopSelf() }
            }
        return START_NOT_STICKY
    }

    private suspend fun step(to: List<Pair<Light, ByteArray>>, how: (Light) -> Light) {
        val done = Ble.sendNow(this, to)
        val lights = Lights.load(this).map { if (it.address in done) how(it) else it }
        Lights.save(this, lights)
        withContext(Dispatchers.Main) { if (Lights.list.isNotEmpty()) for (n in Lights.list.indices) if (Lights.list[n].address in done) Lights.list[n] = how(Lights.list[n]) }
    }

    private suspend fun rise() {
        Moods.init(this)
        val w = Moods.wake
        val who = Lights.load(this).filter { (w.lights.isEmpty() || it.address in w.lights) && !Lan.plug(it.address) }
        val steps = w.long * 3
        for (n in 0..steps) {
            val began = System.currentTimeMillis()
            val (c, bright) = Moods.rise(n / steps.toFloat())
            step(who.flatMap { l -> listOfNotNull(if (n == 0) Protocol.power(l.kind, true) else null, Protocol.colour(l.kind, Colours.r(c), Colours.g(c), Colours.b(c)), Protocol.brightness(l.kind, bright)).map { l to it } }) { it.copy(on = true, colour = c, show = Show.COLOUR, brightness = bright) }
            delay((20_000 - (System.currentTimeMillis() - began)).coerceAtLeast(500))
        }
        if (!Lights.inFront) who.forEach { Ble.drop(it.address) }
    }

    private suspend fun fall(which: List<String>, long: Int) {
        val who = Lights.load(this).filter { it.address in which && it.on }
        val steps = long * 3
        for (n in 1..steps) {
            val began = System.currentTimeMillis()
            val part = 1f - n / steps.toFloat()
            step(who.filter { !Lan.plug(it.address) }.map { l -> l to Protocol.brightness(l.kind, (l.brightness * part * part).roundToInt().coerceAtLeast(1)) }) { it }
            delay((20_000 - (System.currentTimeMillis() - began)).coerceAtLeast(500))
        }
        step(who.map { it to Protocol.power(it.kind, false) }) { it.copy(on = false) }
        if (!Lights.inFront) who.forEach { Ble.drop(it.address) }
    }

    private fun show(title: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel("glow", "Slow changes", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 8, Intent(this, Glow::class.java).putExtra("what", "stop"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 9, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "glow").setSmallIcon(R.drawable.kue_status).kueLook(this).setContentTitle(title).setContentText("Your lights are changing slowly").setContentIntent(open).setOngoing(true).addAction(R.drawable.kue_status, "Stop", stop).build()
        runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(81, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(81, n) }.onFailure { Report.note("glow couldn't show: " + it.message) }
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(c: Context, what: String, lights: Collection<String> = emptyList(), long: Int = 20) {
            runCatching { c.startForegroundService(Intent(c, Glow::class.java).putExtra("what", what).putStringArrayListExtra("lights", ArrayList(lights)).putExtra("long", long)) }.onFailure { Report.note("glow didn't start: " + it.message) }
        }
    }
}

/** Every light, from the tiles above the notices. */
class LightsTile : TileService() {
    override fun onStartListening() = draw(Lights.load(this).any { it.isLight && it.on })

    private fun draw(on: Boolean) {
        val t = qsTile ?: return
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Lights"
        t.updateTile()
    }

    override fun onClick() {
        val on = Lights.load(this).any { it.isLight && it.on }
        draw(!on)
        val app = applicationContext
        Thread { runCatching { runBlocking { KuePanels.act(app, if (on) "all:off" else "all:on") } } }.start()
    }
}
