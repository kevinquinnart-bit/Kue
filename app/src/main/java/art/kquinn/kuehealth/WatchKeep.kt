// v2026.12.24
package art.kquinn.kuehealth

// The watch's readings kept in Health Connect, by themselves, without VeryFit.

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Percentage
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Puts what the watch says into Health Connect, where KueHealth, KuePhone and any other app allowed to can read it.
 * Every reading has a name made from its time, so reading the same hour twice replaces it and never adds to it.
 * KueHealth only ever writes its own readings; it can't change another app's.
 */
object WatchKeep {
    val wanted =
        setOf(
            HealthPermission.getWritePermission(StepsRecord::class),
            HealthPermission.getWritePermission(DistanceRecord::class),
            HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getWritePermission(HeartRateRecord::class),
            HealthPermission.getWritePermission(OxygenSaturationRecord::class),
            HealthPermission.getWritePermission(SleepSessionRecord::class),
        )

    /** Reading the watch by itself (Your watch): off until switched on. */
    var on by mutableStateOf(false)
        private set

    /** When the watch last answered; 0 for never. */
    var last by mutableStateOf(0L)
        private set

    private var sleep = ""

    private fun prefs(context: Context) = context.getSharedPreferences("watch", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        on = p.getBoolean("on", false)
        last = p.getLong("last", 0)
        sleep = p.getString("sleep", "").orEmpty()
    }

    /** The heart rate that was on the watch's face when it was last read, and when that was; null for never. */
    fun face(context: Context): Beat? =
        prefs(context).let { p ->
            val at = p.getLong("faceAt", 0)
            if (at == 0L) null else Beat(Instant.ofEpochMilli(at), p.getInt("face", 0).toLong(), context.packageName)
        }

    fun address(context: Context): String? = prefs(context).getString("address", null)

    fun remember(context: Context, address: String) {
        prefs(context).edit().putString("address", address).apply()
    }

    /** Another watch is to be used: this one's place in its days goes too. */
    fun forget(context: Context) {
        prefs(context).edit().remove("address").remove("upTo").remove("older").apply()
    }

    /** The last sleep as the watch sent it, for "Copy problem report". */
    fun sleepLine() = if (sleep.isEmpty()) "" else "\nlast sleep " + sleep

    suspend fun mayWrite(context: Context): Boolean =
        Health.available(context) == HealthConnectClient.SDK_AVAILABLE &&
            runCatching {
                    HealthConnectClient.getOrCreate(context)
                        .permissionController
                        .getGrantedPermissions()
                        .containsAll(wanted)
                }
                .getOrDefault(false)

    fun choose(context: Context, yes: Boolean) {
        on = yes
        prefs(context).edit().putBoolean("on", yes).apply()
        val work = WorkManager.getInstance(context)
        if (yes) schedule(context)
        else {
            work.cancelUniqueWork(EVERY)
            work.cancelUniqueWork(SOON)
        }
    }

    private const val EVERY = "watch"
    private const val SOON = "watch-soon"

    /** Every quarter of an hour, the most often Android allows; it may leave it longer while the phone sleeps. */
    fun schedule(context: Context) {
        if (prefs(context).getBoolean("on", false))
            runCatching {
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(
                        EVERY,
                        ExistingPeriodicWorkPolicy.KEEP,
                        PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES).build(),
                    )
            }
                .onFailure { Report.note("watch timer: " + it.message) }
    }

    /** KuePhone's home screen is being looked at: read the watch now, unless it was tried in the last few minutes. */
    fun soon(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean("on", false) || System.currentTimeMillis() - p.getLong("tried", 0) in 0 until 5 * 60_000L)
            return
        runCatching {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(SOON, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<WatchWorker>().build())
        }
    }

    /** Reads and keeps, when it is on and allowed. True when the watch answered. */
    suspend fun sync(context: Context, quiet: Boolean, pick: String? = null): Boolean {
        load(context)
        if (!on || !WatchLink.allowed(context)) return false
        prefs(context).edit().putLong("tried", System.currentTimeMillis()).apply()
        return WatchLink.go(context, keep = true, quiet = quiet, pick = pick)
    }

    /** Today so far, from a little before the last time. True when Health Connect took it. */
    suspend fun today(context: Context, r: WatchRead): Boolean {
        val since =
            prefs(context).getLong("upTo", 0).let {
                if (it == 0L) Instant.EPOCH else Instant.ofEpochMilli(it).minusSeconds(45 * 60)
            }
        val zone = ZoneId.systemDefault()
        val list =
            steps(r.slots, zone, r.at, since) +
                beats(r, zone).flatMap { heart(it, zone, r.at, since) } +
                oxygen(r.oxygen, zone, r.at, since)
        if (!write(context, list)) return false
        last = r.at.toEpochMilli()
        prefs(context)
            .edit()
            .putLong("last", last)
            .putLong("upTo", last)
            .apply { r.now?.bpm?.let { putInt("face", it).putLong("faceAt", last) } }
            .apply()
        // KuePhone's home screen shows it there and then.
        runCatching {
            context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.steps/today"), null)
        }
        return true
    }

    /**
     * The day's beats, and with them the one on the watch's face now: the newest there is, so whatever shows the latest
     * says what the watch does.
     */
    internal fun beats(r: WatchRead, zone: ZoneId): List<Ido.Points> {
        val had = listOfNotNull(r.heart)
        val now = r.at.minusSeconds(1).atZone(zone)
        val face = Ido.Point(now.toLocalTime().toSecondOfDay().toLong(), r.now?.bpm ?: return had)
        val today = had.filter { it.date == now.toLocalDate() }
        val before = today.flatMap { d -> d.list.filter { it.second < face.second } }
        return had - today.toSet() + Ido.Points(now.toLocalDate(), before + face)
    }

    /**
     * One whole day, or one sleep. True once it is kept; null when there is nothing in it to keep; false when it
     * couldn't be.
     */
    suspend fun saved(context: Context, a: Ido.Answer): Boolean? {
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val list: List<Record> =
            when (a.type) {
                Ido.DAY -> {
                    Ido.total(a)?.takeIf { it.date < today } ?: return null
                    // Pieces that don't add up to the day aren't believed. What was read during the day itself stands.
                    steps(
                        Ido.slots(a)
                            ?: return true.also { Report.note("watch: a saved day's pieces don't add up, left out") },
                        zone,
                        now,
                    )
                }
                Ido.HEART -> heart(Ido.heart(a)?.takeIf { it.date < today } ?: return null, zone, now)
                Ido.OXYGEN -> oxygen(Ido.oxygen(a)?.takeIf { it.date < today } ?: return null, zone, now)
                Ido.SLEEP -> {
                    sleep = (a.head + a.data).joinToString("") { "%02x".format(it) }
                    prefs(context).edit().putString("sleep", sleep).apply()
                    listOfNotNull(night(Ido.slept(a) ?: return null, zone, now) ?: return null)
                }
                else -> return null
            }
        return write(context, list)
    }

    fun olderDue(context: Context) = prefs(context).getString("older", "") != LocalDate.now().toString()

    fun olderDone(context: Context) {
        prefs(context).edit().putString("older", LocalDate.now().toString()).apply()
    }

    /** Sleep is asked for from the small hours to mid-afternoon, and with the days missed. */
    fun sleepDue(context: Context) =
        LocalTime.now().hour in 3..15 || prefs(context).getString("sleep", "").isNullOrEmpty()

    private suspend fun write(context: Context, list: List<Record>): Boolean = runCatching {
        val client = HealthConnectClient.getOrCreate(context)
        for (part in list.chunked(500)) client.insertRecords(part)
        true
    }
        .onFailure { Report.note("watch to Health Connect: " + it.message?.take(160)) }
        .getOrDefault(false)

    // The watch's readings as Health Connect keeps them. Nothing later than [now], and only what ends after [since].

    private fun meta(id: String, now: Instant) =
        Metadata.autoRecorded(
            clientRecordId = "watch-$id",
            clientRecordVersion = now.epochSecond,
            device = Device(type = Device.TYPE_WATCH),
        )

    /** A minute of the watch's day by the clock on the wall, so a day the clocks change still lines up. */
    private fun at(day: LocalDate, second: Long, zone: ZoneId): Instant =
        LocalDateTime.of(day, LocalTime.MIDNIGHT).plusSeconds(second).atZone(zone).toInstant()

    internal fun steps(s: Ido.Slots?, zone: ZoneId, now: Instant, since: Instant = Instant.EPOCH): List<Record> =
        s?.list.orEmpty().flatMap { p ->
            val from = at(s!!.date, p.minute * 60L, zone)
            val to = minOf(from.plusSeconds(p.length * 60L), now)
            if (to <= from || to < since) return@flatMap emptyList<Record>()
            val a = zone.rules.getOffset(from)
            val b = zone.rules.getOffset(to)
            val id = from.epochSecond
            listOfNotNull<Record>(
                StepsRecord(
                    startTime = from,
                    startZoneOffset = a,
                    endTime = to,
                    endZoneOffset = b,
                    count = p.steps.toLong(),
                    metadata = meta("steps-$id", now),
                ),
                if (p.metres > 0)
                    DistanceRecord(
                        startTime = from,
                        startZoneOffset = a,
                        endTime = to,
                        endZoneOffset = b,
                        distance = Length.meters(p.metres.toDouble()),
                        metadata = meta("metres-$id", now),
                    )
                else null,
                if (p.kcal > 0)
                    ActiveCaloriesBurnedRecord(
                        startTime = from,
                        startZoneOffset = a,
                        endTime = to,
                        endZoneOffset = b,
                        energy = Energy.kilocalories(p.kcal.toDouble()),
                        metadata = meta("kcal-$id", now),
                    )
                else null,
            )
        }

    /** A record for each quarter hour that has any beats, so the newest is easy to find. */
    internal fun heart(h: Ido.Points?, zone: ZoneId, now: Instant, since: Instant = Instant.EPOCH): List<Record> =
        h?.list
            .orEmpty()
            .map { at(h!!.date, it.second, zone) to it.value }
            .filter { it.first < now }
            .groupBy { it.first.epochSecond / 900 }
            .mapNotNull { (q, l) ->
                val from = Instant.ofEpochSecond(q * 900)
                val to = l.maxOf { it.first }.plusSeconds(1)
                if (to < since) null
                else
                    HeartRateRecord(
                        startTime = from,
                        startZoneOffset = zone.rules.getOffset(from),
                        endTime = to,
                        endZoneOffset = zone.rules.getOffset(to),
                        samples =
                            l.distinctBy { it.first }.map { HeartRateRecord.Sample(it.first, it.second.toLong()) },
                        metadata = meta("heart-" + from.epochSecond, now),
                    )
            }

    internal fun oxygen(o: Ido.Points?, zone: ZoneId, now: Instant, since: Instant = Instant.EPOCH): List<Record> =
        o?.list
            .orEmpty()
            .map { at(o!!.date, it.second, zone) to it.value }
            .filter { it.first <= now && it.first >= since }
            .distinctBy { it.first }
            .map { (t, v) ->
                OxygenSaturationRecord(
                    time = t,
                    zoneOffset = zone.rules.getOffset(t),
                    percentage = Percentage(v.toDouble()),
                    metadata = meta("oxygen-" + t.epochSecond, now),
                )
            }

    internal fun night(s: Ido.Slept, zone: ZoneId, now: Instant): SleepSessionRecord? {
        val from = s.start.atZone(zone).toInstant()
        val to = s.end.atZone(zone).toInstant()
        if (to <= from || to > now) return null
        var t = from
        val stages =
            s.stages.mapNotNull { (kind, minutes) ->
                val a = t
                val b = minOf(a.plusSeconds(minutes * 60L), to)
                t = b
                val hc =
                    when (kind) {
                        Ido.AWAKE -> SleepSessionRecord.STAGE_TYPE_AWAKE
                        Ido.LIGHT -> SleepSessionRecord.STAGE_TYPE_LIGHT
                        Ido.DEEP -> SleepSessionRecord.STAGE_TYPE_DEEP
                        else -> SleepSessionRecord.STAGE_TYPE_REM
                    }
                if (b > a) SleepSessionRecord.Stage(a, b, hc) else null
            }
        return SleepSessionRecord(
            startTime = from,
            startZoneOffset = zone.rules.getOffset(from),
            endTime = to,
            endZoneOffset = zone.rules.getOffset(to),
            stages = stages,
            metadata = meta("sleep-" + from.epochSecond, now),
        )
    }
}

/** The watch read out of sight. A watch out of reach is simply tried again next time. */
class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Report.init(applicationContext)
        WatchKeep.sync(applicationContext, quiet = true)
        return Result.success()
    }
}
