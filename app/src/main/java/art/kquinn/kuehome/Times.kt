// v2026.12.31
package art.kquinn.kuehome

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A light to be turned on or off at [at]. [timer] marks an off timer (cleared once done) rather than a daily time.
 * [preset] is set when the time belongs to a preset: "on" then puts that preset's look on.
 */
data class Due(val at: Long, val address: String, val on: Boolean, val timer: Boolean, val preset: String? = null)

/**
 * Off timers and daily on and off times. One alarm is kept with Android, for the soonest one; when it comes the light
 * is reached, sent its command and let go, then the next alarm is set. A light out of reach is tried twice more, a
 * minute apart.
 */
object Times {
    /** The next time [minute] (after midnight) comes on one of [days] (Monday bit 0 to Sunday bit 6), after [now]. */
    fun nextDaily(minute: Int, days: Int, now: Long, zone: ZoneId): Long? {
        if (minute < 0 || days and 127 == 0) return null
        val start = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        for (d in 0..7) {
            val day = start.toLocalDate().plusDays(d.toLong())
            val bit = day.dayOfWeek.value - 1
            if (days and (1 shl bit) == 0) continue
            val at = day.atTime(minute / 60 % 24, minute % 60).atZone(zone).toInstant().toEpochMilli()
            if (at > now) return at
        }
        return null
    }

    /** Everything still to come, soonest first: each light's own timer and times, and each preset's times. */
    fun events(
        lights: List<Light>,
        presets: List<Preset>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        /** What the moods have coming (the sunrise, following the sun, somebody home). */
        moods: (Long) -> List<Due> = { emptyList() },
    ): List<Due> {
        val out = ArrayList<Due>(moods(now))
        for (l in lights) {
            if (l.offTimerAt > 0) out += Due(l.offTimerAt, l.address, on = false, timer = true)
            nextDaily(l.dailyOn, l.days, now, zone)?.let { out += Due(it, l.address, on = true, timer = false) }
            nextDaily(l.dailyOff, l.days, now, zone)?.let { out += Due(it, l.address, on = false, timer = false) }
        }
        for (p in presets) {
            val targets = p.targets(lights)
            nextDaily(p.onAt, p.days, now, zone)?.let { at ->
                targets.forEach { out += Due(at, it.address, on = true, timer = false, preset = p.id) }
            }
            nextDaily(p.offAt, p.days, now, zone)?.let { at ->
                targets.forEach { out += Due(at, it.address, on = false, timer = false, preset = p.id) }
            }
        }
        return out.sortedBy { it.at }
    }

    /**
     * What is due when an alarm comes at [now]: off timers that have passed, and daily times within two minutes. When
     * one light has two things due at once, the last one set in the list wins (a preset over the light's own).
     */
    fun dueAt(
        lights: List<Light>,
        presets: List<Preset>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        moods: (Long) -> List<Due> = { emptyList() },
    ): List<Due> =
        events(lights, presets, now - 120_000, zone, moods).filter {
            (it.timer && it.at <= now + 60_000) || (!it.timer && it.at in (now - 120_000)..(now + 60_000))
        }

    private fun pending(context: Context, extras: Intent.() -> Unit = {}, code: Int = 1): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, TimeReceiver::class.java).apply(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Whether Android lets KueHome wake at the exact minute (Android 12 on asks for it). */
    fun exact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun openExactSetting(context: Context) {
        if (Build.VERSION.SDK_INT >= 31)
            runCatching {
                context.startActivity(
                    Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + context.packageName),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
    }

    private fun set(context: Context, at: Long, pi: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching {
            if (exact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
            .onFailure { Report.note("couldn't set the next time: " + it.message) }
    }

    /** Whether a light is to change in the next few minutes. */
    fun isNear(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        events(Lights.load(context), Lights.loadPresets(context), now, moods = Moods.coming(context)).any { it.at in now..now + NEAR_MS }

    private const val NEAR_MS = 10 * 60_000L

    /** Sets Android's alarm for the soonest time to come (or clears it when there is none). */
    fun schedule(context: Context) {
        val lights = if (Lights.list.isNotEmpty()) Lights.list.toList() else Lights.load(context)
        val presets = if (Lights.list.isNotEmpty()) Lights.presets.toList() else Lights.loadPresets(context)
        val next = events(lights, presets, System.currentTimeMillis(), moods = Moods.coming(context, lights)).firstOrNull()
        val pi = pending(context)
        if (next == null) {
            context.getSystemService(AlarmManager::class.java)?.cancel(pi)
            return
        }
        set(context, maxOf(next.at, System.currentTimeMillis() + 1_000), pi)
    }

    /** Tries the ones that didn't answer again in a minute. */
    fun retry(context: Context, failed: List<Due>, attempt: Int) {
        if (failed.isEmpty() || attempt > 3) return
        val pi =
            pending(
                context,
                {
                    putExtra(
                        "retry",
                        failed.joinToString(";") {
                            it.address +
                                "," +
                                (if (it.on) "1" else "0") +
                                "," +
                                (if (it.timer) "1" else "0") +
                                "," +
                                (it.preset ?: "")
                        },
                    )
                    putExtra("attempt", attempt)
                },
                code = 2,
            )
        set(context, System.currentTimeMillis() + 60_000, pi)
    }
}

/** An alarm has come: the due lights are turned on or off. */
class TimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                Report.init(app)
                val lights = Lights.load(app)
                val presets = Lights.loadPresets(app)
                val now = System.currentTimeMillis()
                val retry = intent.getStringExtra("retry")
                val attempt = intent.getIntExtra("attempt", 0)
                val due =
                    if (retry != null)
                        retry.split(";").mapNotNull { part ->
                            val bits = part.split(",")
                            if (bits.size >= 3)
                                Due(now, bits[0], bits[1] == "1", bits[2] == "1", bits.getOrNull(3)?.ifEmpty { null })
                            else null
                        }
                    else Times.dueAt(lights, presets, now, moods = Moods.coming(app, lights))
                // The sunrise is a slow thing of its own.
                if (due.any { it.preset == Moods.WAKE }) Glow.start(app, Moods.WAKE)
                // One thing per light: the last one due wins.
                val perLight = due.filter { it.preset != Moods.WAKE }.associateBy { it.address }.values.toList()
                val commands = perLight.flatMap { d ->
                    val l = lights.firstOrNull { it.address == d.address } ?: return@flatMap emptyList()
                    val p = d.preset?.let { id -> presets.firstOrNull { it.id == id } }
                    if (d.preset == Moods.DAY) listOf(l to Protocol.white(l.kind, Moods.warmthAt(now)))
                    else if (d.on && p != null) Lights.presetCommands(p, l).map { l to it.second }
                    else listOf(l to Protocol.power(l.kind, d.on))
                }
                val done = if (commands.isEmpty()) emptySet() else Ble.sendNow(app, commands)
                Report.note(
                    "time came: " +
                        perLight.joinToString { d ->
                            (lights.firstOrNull { l -> l.address == d.address }?.name ?: "?") +
                                (if (d.on) " on" else " off") +
                                (d.preset?.let { id ->
                                    " (" + (presets.firstOrNull { it.id == id }?.name ?: "preset") + ")"
                                } ?: "") +
                                if (d.address in done) "" else " (not reached)"
                        }
                )
                // What was done is saved; off timers that went off are cleared.
                val updated = lights.map { l ->
                    val mine = due.filter { it.address == l.address }
                    if (mine.isEmpty()) l
                    else {
                        var n = l
                        if (l.address in done) {
                            val last = mine.last()
                            val p = last.preset?.let { id -> presets.firstOrNull { it.id == id } }
                            n = if (last.preset == Moods.DAY) n.copy(warmth = Moods.warmthAt(now))
                                else if (last.on && p != null) Lights.withPreset(n, p) else n.copy(on = last.on)
                        }
                        if (mine.any { it.timer } && (l.address in done || attempt >= 3)) n = n.copy(offTimerAt = 0L)
                        n
                    }
                }
                Lights.save(app, updated)
                withContext(Dispatchers.Main) {
                    if (Lights.list.isNotEmpty())
                        for (i in Lights.list.indices) updated
                            .firstOrNull { it.address == Lights.list[i].address }
                            ?.let { Lights.list[i] = it }
                }
                // Let go straight away, so the remote app or another phone can reach the lights.
                if (!Lights.inFront) for (d in done) Ble.drop(d)
                Times.retry(app, perLight.filter { it.address !in done }, attempt + 1)
                Times.schedule(app)
            } finally {
                result.finish()
            }
        }
    }
}

/** After a restart or a change of time, the next alarm is set again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val known =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
            )
        if (intent.action !in known) return
        Times.schedule(context.applicationContext)
    }
}
