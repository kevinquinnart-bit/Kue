// v2026.12.25
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The health square in the Kue card. Everything is read from Health Connect, where Android keeps what the phone and any
 * watch's app write, so a watch shows here once its own app is set to share with Health Connect. Four are shown; which
 * four is picked in Settings › Kue card.
 */
object Health {

    /**
     * The apps that have put today's steps into Health Connect, by name: a check the person can make themselves that
     * their watch's app is sharing. Empty when none have, null when not allowed.
     */
    suspend fun sources(context: Context): List<String>? {
        if (!Steps.available(context)) return null
        val client = runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() ?: return null
        if (
            Steps.PERMISSION !in
                runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        )
            return null
        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val pkgs = runCatching {
            client
                .readRecords(
                    ReadRecordsRequest(
                        StepsRecord::class,
                        TimeRangeFilter.between(midnight, Instant.now()),
                        pageSize = 500,
                    )
                )
                .records
                .map { it.metadata.dataOrigin.packageName }
                .distinct()
        }
            .getOrDefault(emptyList())
        // This phone's own count, whether Health Connect or KueHealth keeps it.
        val kue = withContext(Dispatchers.IO) { Steps.fromKueHealth(context) }
        val mine =
            if (pkgs.any { Consensus.isPhone(it) } || (kue != null && kue.together && kue.pieces.isNotEmpty()))
                listOf("this phone")
            else emptyList()
        return mine +
            pkgs
                .filterNot { Consensus.isPhone(it) }
                .map { p ->
                    runCatching {
                            context.packageManager
                                .getApplicationLabel(context.packageManager.getApplicationInfo(p, 0))
                                .toString()
                        }
                        .getOrDefault(p)
                }
    }

    /**
     * One reading: its name in Settings, its unit, its drawn icon (filled or in lines) and colour, and its permission.
     */
    class Kind(
        val key: String,
        val name: String,
        val unit: String,
        val icon: String,
        val filled: Boolean,
        val colour: Color,
        val permission: String,
    )

    val ALL =
        listOf(
            Kind(
                "steps",
                "Steps",
                "steps",
                "",
                true,
                Color(0xFF3DE554),
                HealthPermission.getReadPermission(StepsRecord::class),
            ),
            Kind(
                "distance",
                "Distance",
                "miles",
                "M6 20c0-3 3-3 6-6s6-3 6-6M6 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 20a2 2 0 1 0 0-4 2 2 0 0 0 0 4z",
                false,
                Color(0xFF2FB57A),
                HealthPermission.getReadPermission(DistanceRecord::class),
            ),
            Kind(
                "sleep",
                "Sleep",
                "sleep",
                "M19.5 14.5A8 8 0 1 1 9.5 4.5a6.5 6.5 0 0 0 10 10z",
                true,
                Color(0xFFA45CFF),
                HealthPermission.getReadPermission(SleepSessionRecord::class),
            ),
            Kind(
                "heart",
                "Heart rate",
                "bpm",
                "M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z",
                true,
                Color(0xFFFF2D55),
                HealthPermission.getReadPermission(HeartRateRecord::class),
            ),
            Kind(
                "calories",
                "Calories",
                "kcal",
                "M12.2 2.5C12.8 5.6 15.4 7.2 16 9.6C16.5 9.2 16.8 8.4 16.9 7.6C18.4 9.6 19 11.8 19 14A7 7 0 0 1 5 14C5 9.8 10.6 7.6 12.2 2.5Z",
                true,
                Color(0xFFFF6A1F),
                HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            ),
            Kind(
                "oxygen",
                "Blood oxygen",
                "oxygen",
                "M12 3s6 6.6 6 11a6 6 0 0 1-12 0c0-4.4 6-11 6-11z",
                true,
                Color(0xFF3EC6D8),
                HealthPermission.getReadPermission(OxygenSaturationRecord::class),
            ),
        )

    fun kind(key: String?): Kind? = ALL.firstOrNull { it.key == key }

    /** The ones on the home screen, in the order above. */
    val chosen: List<Kind>
        get() {
            val l = Store.layout
            val on =
                (l.panelWidgets.values + l.bars.values.flatMap { b -> b.items.map { it.key } }).mapNotNull {
                    Panels.reading(it)
                }
            return ALL.filter { it.key in on }
        }

    /** The ones an earlier version's health square showed. */
    fun picked(): List<String> = ALL.filter { it.key in Phone.cardHealth }.take(4).map { it.key }

    /** Permissions for everything picked (steps always). */
    val permissions: Set<String>
        get() = (chosen.map { it.permission } + Steps.PERMISSION).toSet()

    /** Whether every picked reading is allowed. */
    suspend fun allowed(context: Context): Boolean = runCatching {
        Steps.available(context) &&
            HealthConnectClient.getOrCreate(context)
                .permissionController
                .getGrantedPermissions()
                .containsAll(permissions)
    }
        .getOrDefault(false)

    /** When the heart rate and blood oxygen showing were taken: each is one moment's reading, not the day so far. */
    var taken by mutableStateOf<Map<String, Instant>>(emptyMap())
        private set

    /**
     * What stands under a reading taken at [at] once it is half an hour old, in place of its unit: "12:05", or "Tue"
     * from the day before (short, so it stays large enough to read); null while it is fresh. A watch's app can be hours
     * behind the watch, so an old reading mustn't look like one from now.
     */
    fun since(at: Instant?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (at == null || Duration.between(at, now).toMinutes() < 30) return null
        val day = at.atZone(zone).toLocalDate()
        return if (day == now.atZone(zone).toLocalDate()) Clocks.at(Date.from(at))
        else day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK)
    }

    /** One heart rate: when, how fast, and the app it came from. */
    class Beat(val at: Instant, val bpm: Long, val from: String)

    /**
     * The heart rate now, as KueHealth works it out too, so both say the same. What was on the watch's own [face] in
     * the last 20 minutes; else the middle one of [all] in the newest hour there is, so one stray reading is never
     * shown as now. By their own times, not their records', and one ahead of [now] hasn't happened, whichever app put
     * it there.
     */
    fun newest(all: List<Beat>, now: Instant, face: Beat? = null): Beat? {
        val been = (all + listOfNotNull(face)).filter { !it.at.isAfter(now.plusSeconds(60)) }
        if (face != null && face in been && face.at > now.minusSeconds(1200)) return face
        val last = been.maxByOrNull { it.at } ?: return null
        val hour = been.filter { it.at.epochSecond / 3600 == last.at.epochSecond / 3600 }.sortedBy { it.bpm }
        return Beat(last.at, hour[hour.size / 2].bpm, last.from)
    }

    /** What each app's last heart rate was, for the problem report; once, until one of them says something else. */
    private fun told(all: List<Beat>, now: Instant) {
        val each =
            (all.groupBy { it.from }.values.map { l -> l.maxBy { it.at } } + listOfNotNull(Steps.face)).joinToString {
                it.from + " " + it.bpm + " " + Duration.between(it.at, now).toMinutes() + " min ago"
            }
        if (each != lastTold) Report.note("heart: $each")
        lastTold = each
    }

    private var lastTold = ""

    /**
     * The picked readings (not steps, which the card already reads), as shown: key to value, null when there's none.
     */
    suspend fun read(context: Context): Map<String, String?> {
        if (!Steps.available(context)) return emptyMap()
        val client = runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() ?: return emptyMap()
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val out = HashMap<String, String?>()
        val times = HashMap<String, Instant>()
        for (k in chosen) {
            if (k.key == "steps") continue
            if (k.permission !in granted) {
                out[k.key] = null
                continue
            }
            out[k.key] =
                runCatching {
                    when (k.key) {
                        "distance" ->
                            client
                                .aggregate(
                                    AggregateRequest(
                                        setOf(DistanceRecord.DISTANCE_TOTAL),
                                        TimeRangeFilter.between(midnight, now),
                                    )
                                )[DistanceRecord.DISTANCE_TOTAL]
                                ?.let { String.format(Locale.UK, "%.2f", it.inMeters / 1609.344) }
                        // Last night: from 6pm yesterday to now.
                        "sleep" ->
                            client
                                .aggregate(
                                    AggregateRequest(
                                        setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                                        TimeRangeFilter.between(midnight.minus(Duration.ofHours(6)), now),
                                    )
                                )[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                                ?.takeIf { !it.isZero }
                                ?.let {
                                    it.toHours().toString() + "h " + (it.toMinutes() % 60).toString().padStart(2, '0')
                                }
                        // The heart rate now, or the last there is in a day.
                        "heart" ->
                            client
                                .readRecords(
                                    ReadRecordsRequest(
                                        HeartRateRecord::class,
                                        TimeRangeFilter.between(now.minus(Duration.ofDays(1)), now),
                                        ascendingOrder = false,
                                        pageSize = 200,
                                    )
                                )
                                .records
                                .flatMap { r ->
                                    val from = r.metadata.dataOrigin.packageName
                                    r.samples.map { Beat(it.time, it.beatsPerMinute, from) }
                                }
                                .also { told(it, now) }
                                .let { newest(it, now, Steps.face) }
                                ?.also { times[k.key] = it.at }
                                ?.bpm
                                ?.toString()
                        "calories" ->
                            client
                                .aggregate(
                                    AggregateRequest(
                                        setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                                        TimeRangeFilter.between(midnight, now),
                                    )
                                )[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]
                                ?.let { Math.round(it.inKilocalories).toString() }
                        "oxygen" ->
                            client
                                .readRecords(
                                    ReadRecordsRequest(
                                        OxygenSaturationRecord::class,
                                        TimeRangeFilter.after(now.minus(Duration.ofDays(1))),
                                        ascendingOrder = false,
                                        pageSize = 1,
                                    )
                                )
                                .records
                                .firstOrNull()
                                ?.also { times[k.key] = it.time }
                                ?.percentage
                                ?.value
                                ?.let { Math.round(it).toString() + "%" }
                        else -> null
                    }
                }
                    .onFailure { Report.note("health connect " + k.key + ": " + it.message) }
                    .getOrNull()
        }
        taken = times
        return out
    }

    // The data behind each reading

    /** KueHealth's package, and the word it reads to open a reading's own page. */
    const val KUEHEALTH = "art.kquinn.kuehealth"
    const val SHOW = "art.kquinn.kue.SHOW_HEALTH"

    /** Whether KueHealth is on this phone. */
    fun kueHealthOn(context: Context): Boolean = runCatching {
        context.packageManager.getLaunchIntentForPackage(KUEHEALTH) != null
    }
        .getOrDefault(false)

    /**
     * A reading tapped: its page in KueHealth when KueHealth is on this phone, otherwise KuePhone's own week for it.
     */
    fun show(context: Context, key: String) {
        val open = runCatching { context.packageManager.getLaunchIntentForPackage(KUEHEALTH) }.getOrNull()
        if (
            open != null &&
                runCatching {
                    context.startActivity(open.putExtra(SHOW, key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                    .onFailure { Report.note("open KueHealth: " + it.message) }
                    .isSuccess
        )
            return
        Nav.sheet = Sheet.HealthWeek(key)
    }

    /** One day of a reading: its value (steps, miles, kcal, average bpm, minutes asleep, average %), null when none. */
    class Day(val date: LocalDate, val value: Double?)

    /** A value as shown on the card: "8,412", "3.10", "7h 05", "68", "97%". */
    fun words(key: String, v: Double): String =
        when (key) {
            "steps" -> "%,d".format(Locale.UK, Math.round(v))
            "distance" -> String.format(Locale.UK, "%.2f", v)
            "sleep" -> Math.round(v).let { (it / 60).toString() + "h " + (it % 60).toString().padStart(2, '0') }
            "oxygen" -> Math.round(v).toString() + "%"
            else -> Math.round(v).toString()
        }

    /**
     * The last seven days of one reading, oldest first, today last. Null when Health Connect isn't there or the reading
     * isn't allowed. [stepsToday]: the card's own settled count, so today's steps match the card exactly.
     */
    suspend fun week(context: Context, key: String, stepsToday: Int? = null): List<Day>? {
        val k = kind(key) ?: return null
        if (!Steps.available(context)) return null
        val client = runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() ?: return null
        if (
            k.permission !in
                runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        )
            return null
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val first = today.minusDays(6)
        val now = Instant.now()
        val got: Map<LocalDate, Double> = runCatching {
            when (key) {
                "steps" -> byDay(client, StepsRecord.COUNT_TOTAL, first, zone) { it.toDouble() }
                "distance" -> byDay(client, DistanceRecord.DISTANCE_TOTAL, first, zone) { it.inMeters / 1609.344 }
                "calories" ->
                    byDay(client, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, first, zone) { it.inKilocalories }
                "heart" -> byDay(client, HeartRateRecord.BPM_AVG, first, zone) { it.toDouble() }
                // Each night as the card counts it: from 6pm the day before.
                "sleep" ->
                    (0L..6L)
                        .associate { i ->
                            val d = first.plusDays(i)
                            val from = d.atStartOfDay(zone).toInstant().minus(Duration.ofHours(6))
                            val to = minOf(d.atStartOfDay(zone).toInstant().plus(Duration.ofHours(18)), now)
                            d to
                                (client
                                    .aggregate(
                                        AggregateRequest(
                                            setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                                            TimeRangeFilter.between(from, to),
                                        )
                                    )[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                                    ?.takeIf { !it.isZero }
                                    ?.toMinutes()
                                    ?.toDouble() ?: -1.0)
                        }
                        .filterValues { it >= 0 }
                // No total for oxygen: each day's readings averaged.
                "oxygen" -> {
                    val all = ArrayList<OxygenSaturationRecord>()
                    var page: String? = null
                    do {
                        val r =
                            client.readRecords(
                                ReadRecordsRequest(
                                    OxygenSaturationRecord::class,
                                    TimeRangeFilter.between(first.atStartOfDay(zone).toInstant(), now),
                                    pageSize = 1000,
                                    pageToken = page,
                                )
                            )
                        all += r.records
                        page = r.pageToken
                    } while (!page.isNullOrEmpty())
                    all.groupBy { it.time.atZone(zone).toLocalDate() }
                        .mapValues { (_, l) -> l.map { it.percentage.value }.average() }
                }
                else -> emptyMap()
            }
        }
            .onFailure { Report.note("health week $key: " + it.message) }
            .getOrDefault(emptyMap())
        return (0L..6L).map { i ->
            val d = first.plusDays(i)
            Day(
                d,
                if (key == "steps" && d == today && stepsToday != null) stepsToday.toDouble()
                else got[d]?.takeIf { it > 0 },
            )
        }
    }

    /** One total for each day from [from] to now. */
    private suspend fun <T : Any> byDay(
        client: HealthConnectClient,
        metric: AggregateMetric<T>,
        from: LocalDate,
        zone: ZoneId,
        of: (T) -> Double,
    ): Map<LocalDate, Double> =
        client
            .aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    setOf(metric),
                    TimeRangeFilter.between(from.atStartOfDay(), LocalDateTime.now(zone)),
                    Period.ofDays(1),
                )
            )
            .mapNotNull { g -> g.result[metric]?.let { g.startTime.toLocalDate() to of(it) } }
            .toMap()
}
