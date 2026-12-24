// v2026.12.24
package art.kquinn.kuehealth

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MenstruationFlowRecord
import androidx.health.connect.client.records.MenstruationPeriodRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/**
 * One day's steps and distance; [parts]: what each source counted; [phoneAdded]: steps only the phone caught; [hours]
 * and [by]: hour by hour and who counted (see [Settled]).
 */
data class Day(
    val date: LocalDate,
    val steps: Long,
    val metres: Double,
    val parts: Map<String, Long> = emptyMap(),
    val phoneAdded: Long = 0,
    val hours: List<Long> = emptyList(),
    val by: List<By> = emptyList(),
    val brisk: Long = 0,
)

/** A day's heart rate: the average for each hour that has one. */
data class Beats(val low: Long?, val high: Long?, val resting: Long?, val hours: List<Pair<Int, Long>>)

/** A stretch of a sleep session: [type] is Health Connect's stage number. */
data class Stage(val type: Int, val start: Instant, val end: Instant)

/** A sleep session as an app wrote it. */
data class Session(val start: Instant, val end: Instant, val stages: List<Stage>, val source: String)

/** One night: everything ending on the morning of [date]. Minutes asleep leave out time awake. */
data class Night(
    val date: LocalDate,
    val start: Instant,
    val end: Instant,
    val asleep: Long,
    val deep: Long,
    val light: Long,
    val rem: Long,
    val awake: Long,
)

/** One heart rate: when, how fast, and the app it came from. */
class Beat(val at: Instant, val bpm: Long, val from: String)

/** Heart rate over a day. [latest]: the newest beat count and when. */
data class Heart(
    val low: Long?,
    val average: Long?,
    val high: Long?,
    val resting: Long?,
    val latest: Pair<Long, Instant>?,
)

/** Everything on the front page, read together. */
data class Reading(
    val days: List<Day>,
    val nights: List<Night>,
    val heart: Heart,
    val stepsFrom: Set<String>,
    val sleepFrom: Set<String>,
    val heartFrom: Set<String>,
    val at: Instant,
    /**
     * The watch's app (any app but this phone) and when its newest reading is from; null when none has shared this
     * week.
     */
    val watch: Pair<String, Instant>? = null,
)

/** The plain sums and words, so the checks can test them. */
object Sums {
    // Health Connect's sleep stage numbers.
    const val AWAKE = 1
    const val OUT_OF_BED = 3
    const val LIGHT = 4
    const val DEEP = 5
    const val REM = 6
    const val AWAKE_IN_BED = 7

    /** Sessions grouped into nights by the day they end; sessions ending after 6 pm count towards the next morning. */
    fun nights(sessions: List<Session>, zone: ZoneId): List<Night> =
        sessions
            .groupBy { s ->
                s.end.atZone(zone).let {
                    if (it.toLocalTime() >= LocalTime.of(18, 0)) it.toLocalDate().plusDays(1) else it.toLocalDate()
                }
            }
            .map { (date, all) ->
                // Two apps sharing the same night are two accounts of one sleep: the fuller one, never both added.
                val list =
                    all.groupBy { it.source }
                        .values
                        .maxWith(
                            compareBy<List<Session>>(
                                { l -> l.any { it.stages.isNotEmpty() } },
                                { l -> l.sumOf { Duration.between(it.start, it.end).toMinutes() } },
                            )
                        )
                var deep = 0L
                var light = 0L
                var rem = 0L
                var awake = 0L
                var whole = 0L
                for (s in list) {
                    whole += Duration.between(s.start, s.end).toMinutes()
                    for (st in s.stages) {
                        val m = Duration.between(st.start, st.end).toMinutes()
                        when (st.type) {
                            DEEP -> deep += m
                            LIGHT -> light += m
                            REM -> rem += m
                            AWAKE,
                            OUT_OF_BED,
                            AWAKE_IN_BED -> awake += m
                        }
                    }
                }
                Night(
                    date,
                    list.minOf { it.start },
                    list.maxOf { it.end },
                    (whole - awake).coerceAtLeast(0),
                    deep,
                    light,
                    rem,
                    awake,
                )
            }
            .sortedByDescending { it.date }

    /** "7 h 12 m", "45 m". */
    fun hours(minutes: Long): String =
        if (minutes < 60) "$minutes m"
        else (minutes / 60).toString() + " h" + (if (minutes % 60 > 0) " " + minutes % 60 + " m" else "")

    /** "6,214". */
    fun count(n: Long): String = "%,d".format(n)

    /** "4.2 km" or "850 m", or in miles (Units.kt). */
    fun distance(metres: Double): String = Units.distance(metres)

    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.UK)

    /** "11:20 pm". */
    fun time(at: Instant, zone: ZoneId): String = at.atZone(zone).format(clock).lowercase()

    /** "Mon", "Tue". */
    fun dayName(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK)

    /** An average of the days that have any steps (a day the watch was off doesn't pull it down). */
    fun averageSteps(days: List<Day>): Long? =
        days.filter { it.steps > 0 }.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.steps } / l.size }

    /** "1,200 more than", "about the same as"; null when there is nothing to set it against. */
    fun against(n: Long, usual: Long): String? =
        when {
            usual <= 0 -> null
            abs(n - usual) * 10 < usual -> "About the same as"
            n > usual -> count(n - usual) + " more than"
            else -> count(usual - n) + " fewer than"
        }

    /** Usual steps by this time of day, from the days before (three at least, or it says nothing). */
    fun usualBy(before: List<Day>, time: LocalTime): Long? =
        before
            .filter { it.hours.size >= 24 }
            .takeIf { it.size >= 3 }
            ?.map { d -> d.hours.take(time.hour).sum() + d.hours[time.hour] * time.minute / 60 }
            ?.average()
            ?.toLong()

    /** When something was last seen: "since 9:40 pm" today, "since Sunday" before that. */
    fun since(at: Instant, now: Instant, zone: ZoneId): String {
        val d = at.atZone(zone).toLocalDate()
        val today = now.atZone(zone).toLocalDate()
        return if (d == today) time(at, zone)
        else if (d == today.minusDays(1)) "yesterday at " + time(at, zone)
        else d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)
    }

    /**
     * The heart rate now. What was on the watch's own [face] in the last 20 minutes; else the middle one of [all] in
     * the newest hour there is, so one stray reading is never shown as now. By their own times, not their records', and
     * one ahead of [now] hasn't happened, whichever app put it there.
     */
    fun newest(all: List<Beat>, now: Instant, face: Beat? = null): Beat? {
        val been = (all + listOfNotNull(face)).filter { !it.at.isAfter(now.plusSeconds(60)) }
        if (face != null && face in been && face.at > now.minusSeconds(1200)) return face
        val last = been.maxByOrNull { it.at } ?: return null
        val hour = been.filter { it.at.epochSecond / 3600 == last.at.epochSecond / 3600 }.sortedBy { it.bpm }
        return Beat(last.at, hour[hour.size / 2].bpm, last.from)
    }

    /**
     * A resting heart rate, if it can be one: nobody's is above their day's average. VeryFit shares one of its own
     * limits by mistake (128, on a day that averaged 64).
     */
    fun resting(bpm: Long?, average: Long?): Long? = bpm?.takeIf { it in 30..110 && (average == null || it <= average) }

    fun averageSleep(nights: List<Night>): Long? =
        nights.filter { it.asleep > 0 }.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.asleep } / l.size }
}

/**
 * Reading Health Connect. The only thing KueHealth writes there is what it reads from the watch itself (WatchKeep.kt).
 */
object Health {
    val wanted =
        setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(OxygenSaturationRecord::class),
            HealthPermission.getReadPermission(BloodPressureRecord::class),
            HealthPermission.getReadPermission(BloodGlucoseRecord::class),
            HealthPermission.getReadPermission(HydrationRecord::class),
            HealthPermission.getReadPermission(WeightRecord::class),
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(Vo2MaxRecord::class),
        )

    /** Periods another app keeps. Never asked for with the rest: only from the Women's health page. */
    val PERIODS = HealthPermission.getReadPermission(MenstruationPeriodRecord::class)
    var periodsAllowed by mutableStateOf(false)

    var reading by mutableStateOf<Reading?>(null)
    var month by mutableStateOf<Month?>(null)
    /** Kinds of reading KueHealth could read but hasn't been allowed to yet. */
    var notAllowed by mutableStateOf(0)
    var told by mutableStateOf("")
    /** "ok", "missing" (not on the phone), "update" (needs updating), "ask" (not allowed yet), "" (not checked). */
    var state by mutableStateOf("")

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("health", Context.MODE_PRIVATE)

    /** Steps a day aimed for (Settings), 8,000 to start. */
    var stepGoal by mutableStateOf(8000L)
        private set

    /** Minutes of sleep aimed for, 7 h 30 m to start. */
    var sleepGoal by mutableStateOf(450L)
        private set

    fun loadGoals() {
        stepGoal = prefs().getLong("steps", 8000)
        sleepGoal = prefs().getLong("sleep", 450)
        together = prefs().getBoolean("together", true)
    }

    fun chooseStepGoal(n: Long) {
        stepGoal = n
        prefs().edit().putLong("steps", n).apply()
    }

    fun chooseSleepGoal(n: Long) {
        sleepGoal = n
        prefs().edit().putLong("sleep", n).apply()
    }

    /** Steps worked out from the watch and the phone together (Settings), on to start. */
    var together by mutableStateOf(true)
        private set

    /**
     * The phone's own counting: "on", "ask" (not allowed yet), "no" (this phone can't), "" (not checked, or switched
     * off).
     */
    var phone by mutableStateOf("")

    fun chooseTogether(on: Boolean) {
        together = on
        prefs().edit().putBoolean("together", on).apply()
        if (!on) {
            phone = ""
            PhoneSteps.stop(app)
        }
    }

    /** True once a day: the day's goal has just been reached, so it is marked with a burst of confetti. */
    fun cheer(): Boolean {
        val day = LocalDate.now().toString()
        if (prefs().getString("cheered", "") == day) return false
        prefs().edit().putString("cheered", day).apply()
        return true
    }

    /** True the first time only: the newer kinds of reading are asked for once, when Readings is first opened. */
    fun firstMore(): Boolean =
        !prefs().getBoolean("askedMore", false).also { prefs().edit().putBoolean("askedMore", true).apply() }

    /** True the first time only: the phone's question is put once by itself, and after that only when pressed. */
    fun firstAsk(): Boolean =
        !prefs().getBoolean("askedPhone", false).also { prefs().edit().putBoolean("askedPhone", true).apply() }

    fun available(context: Context): Int = HealthConnectClient.getSdkStatus(context)

    /** Works out whether Health Connect is here and KueHealth may read it; then reads, when it may. */
    suspend fun refresh(context: Context) {
        when (available(context)) {
            HealthConnectClient.SDK_UNAVAILABLE -> {
                state = "missing"
                return
            }
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                state = "update"
                return
            }
        }
        val client = HealthConnectClient.getOrCreate(context)
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        notAllowed = wanted.count { it !in granted }
        periodsAllowed = PERIODS in granted
        if (periodsAllowed && Mine.women)
            runCatching { periods(client) }.onFailure { Report.note("periods: " + it.message?.take(120)) }
        if (granted.none { it in wanted }) {
            state = "ask"
            return
        }
        state = "ok"
        runCatching { reading = read(context, client) }
            .onFailure {
                Report.note("Health Connect read failed: " + it.message)
                told = "Couldn't read Health Connect just now."
            }
        runCatching {
            month =
                Readings.read(client) { list ->
                    if (together)
                        settled(context, client, list, emptyMap(), ZoneId.systemDefault(), Instant.now(), HashMap())
                    else plain(client, list)
                }
            // Today's body age is kept, so its line grows day by day.
            Readings.bodyAge(Mine.kept, month, ZoneId.systemDefault())?.let { a ->
                val day = LocalDate.now().toString()
                val years = Math.round(a.years * 10) / 10.0
                if (Mine.kept.ages[day] != years)
                    Mine.change { k ->
                        k.copy(
                            ages =
                                (k.ages + (day to years)).toSortedMap().entries.toList().takeLast(400).associate {
                                    it.key to it.value
                                }
                        )
                    }
            }
        }
            .onFailure { Report.note("month: " + it.message) }
    }

    /** Periods shared in the last month, kept here so cycles build up over time. */
    private suspend fun periods(client: HealthConnectClient) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val range = TimeRangeFilter.between(today.minusDays(29).atStartOfDay(zone).toInstant(), Instant.now())
        fun day(t: Instant) = t.atZone(zone).toLocalDate()
        val whole =
            everything<MenstruationPeriodRecord>(client, range).map { r ->
                // An end at midnight means the day before.
                Period(
                    "shared|" + day(r.startTime),
                    day(r.startTime).toString(),
                    maxOf(day(r.startTime), day(r.endTime.minusSeconds(1))).toString(),
                    r.metadata.dataOrigin.packageName,
                )
            }
        val days = everything<MenstruationFlowRecord>(client, range)
        // Health Connect's light, medium and heavy are 1 to 3; here spotting is 1.
        val flows =
            days
                .groupBy { day(it.time).toString() }
                .mapValues { (_, l) -> l.maxOf { if (it.flow in 1..3) it.flow + 1 else 0 } }
        val all = whole.ifEmpty { Cycle.fromFlows(flows, days.firstOrNull()?.metadata?.dataOrigin?.packageName ?: "") }
        val new = Cycle.merge(Mine.kept.women, all, flows, today)
        if (new != Mine.kept.women) Mine.change { it.copy(women = Cycle.merge(it.women, all, flows, today)) }
    }

    /** Every record of one kind since [range] began, however many pages it takes. */
    internal suspend inline fun <reified T : Record> everything(
        client: HealthConnectClient,
        range: TimeRangeFilter,
    ): List<T> {
        val all = ArrayList<T>()
        var page: String? = null
        do {
            val got = client.readRecords(ReadRecordsRequest(T::class, range, pageSize = 5000, pageToken = page))
            all += got.records
            page = got.pageToken
        } while (!page.isNullOrEmpty())
        return all
    }

    /** Health Connect's own total for each day (Watch and phone together switched off). */
    private suspend fun plain(client: HealthConnectClient, list: List<LocalDate>): List<Day> {
        val by =
            client
                .aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        setOf(StepsRecord.COUNT_TOTAL, DistanceRecord.DISTANCE_TOTAL),
                        TimeRangeFilter.between(list.first().atStartOfDay(), list.last().plusDays(1).atStartOfDay()),
                        Period.ofDays(1),
                    )
                )
                .associate { g ->
                    g.startTime.toLocalDate() to
                        Day(
                            g.startTime.toLocalDate(),
                            g.result[StepsRecord.COUNT_TOTAL] ?: 0L,
                            g.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0,
                        )
                }
        return list.map { by[it] ?: Day(it, 0, 0.0) }
    }

    /** Sleep records as nights. */
    fun nightsOf(sessions: List<SleepSessionRecord>, zone: ZoneId): List<Night> =
        Sums.nights(
            sessions.map { s ->
                Session(
                    s.startTime,
                    s.endTime,
                    s.stages.map { Stage(it.stage, it.startTime, it.endTime) },
                    s.metadata.dataOrigin.packageName,
                )
            },
            zone,
        )

    /**
     * The week's days settled between every app that shares steps and the phone itself. Null when the steps can't be
     * read.
     */
    private suspend fun settled(
        context: Context,
        client: HealthConnectClient,
        week: List<LocalDate>,
        plain: Map<LocalDate, Day>,
        zone: ZoneId,
        now: Instant,
        seen: MutableMap<String, Instant>,
    ): List<Day>? {
        val from = week.first().atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(from, week.last().plusDays(1).atStartOfDay(zone).toInstant())
        val shared =
            runCatching { everything<StepsRecord>(client, range) }
                .onFailure { Report.note("steps one by one: " + it.message) }
                .getOrNull() ?: return null
        val pieces =
            shared
                .map { r ->
                    r.metadata.dataOrigin.packageName.let {
                        Piece(if (Consensus.isPhone(it)) Consensus.PHONE else it, r.startTime, r.endTime, r.count)
                    }
                }
                .toMutableList()
        for (p in pieces) if (p.source != Consensus.PHONE)
            seen.merge(p.source, minOf(p.end, now)) { a, b -> maxOf(a, b) }
        val own = PhoneSteps.read(context, from, now)
        own?.let { pieces += it }
        phone =
            when {
                own != null || pieces.any { it.source == Consensus.PHONE } -> "on"
                !PhoneSteps.allowed(context) -> "ask"
                else -> "no"
            }
        val days = week.map { it to Consensus.settle(pieces, it, zone) }

        // The distance goes by whichever app shared the most of it, its own steps beside it.
        val far = runCatching { everything<DistanceRecord>(client, range) }.getOrDefault(emptyList())
        val by =
            far.groupBy { it.metadata.dataOrigin.packageName }
                .maxByOrNull { (_, l) -> l.sumOf { it.distance.inMeters } }
        val name = by?.key?.let { if (Consensus.isPhone(it)) Consensus.PHONE else it }
        val metres =
            by?.value
                .orEmpty()
                .groupBy { it.startTime.atZone(zone).toLocalDate() }
                .mapValues { (_, l) -> l.sumOf { it.distance.inMeters } }
        val walked = days.filter { (d, s) -> (metres[d] ?: 0.0) > 0 && (s.parts[name] ?: 0) > 0 }
        val stride =
            walked
                .sumOf { (_, s) -> s.parts[name] ?: 0 }
                .takeIf { it > 0 }
                ?.let { n -> walked.sumOf { (d, _) -> metres[d] ?: 0.0 } / n }
        return days.map { (d, s) ->
            val m =
                if (name == null) plain[d]?.metres ?: 0.0
                else Consensus.metres(s.total, s.parts[name] ?: 0, metres[d] ?: 0.0, stride)
            Day(d, s.total, m, s.parts, s.phoneAdded, s.hours, s.by, Readings.brisk(pieces, d, zone))
        }
    }

    private suspend fun read(context: Context, client: HealthConnectClient): Reading {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val weekStart = today.minusDays(6)
        val now = Instant.now()

        val grouped = runCatching {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL, DistanceRecord.DISTANCE_TOTAL),
                    timeRangeFilter =
                        TimeRangeFilter.between(weekStart.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                    timeRangeSlicer = Period.ofDays(1),
                )
            )
        }
            .onFailure { Report.note("steps: " + it.message) }
            .getOrDefault(emptyList())
        var stepsFrom: Set<String> = emptySet()
        val byDay = grouped.associate { g ->
            stepsFrom += g.result.dataOrigins.map { it.packageName }
            g.startTime.toLocalDate() to
                Day(
                    g.startTime.toLocalDate(),
                    g.result[StepsRecord.COUNT_TOTAL] ?: 0L,
                    g.result[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0,
                )
        }
        val week = (0L..6L).map { weekStart.plusDays(it) }
        val seen = HashMap<String, Instant>()
        val both = if (together) settled(context, client, week, byDay, zone, now, seen) else null
        if (both != null) stepsFrom = both.flatMap { it.parts.keys }.toSet()
        val days = both ?: week.map { byDay[it] ?: Day(it, 0, 0.0) }

        val sessions = runCatching {
            client
                .readRecords(
                    ReadRecordsRequest(
                        SleepSessionRecord::class,
                        TimeRangeFilter.between(weekStart.minusDays(1).atStartOfDay(zone).toInstant(), now),
                    )
                )
                .records
        }
            .onFailure { Report.note("sleep: " + it.message) }
            .getOrDefault(emptyList())
        for (s in sessions) seen.merge(s.metadata.dataOrigin.packageName, minOf(s.endTime, now)) { a, b -> maxOf(a, b) }
        val sleepFrom = sessions.map { it.metadata.dataOrigin.packageName }.toSet()
        val nights = nightsOf(sessions, zone)

        val dayRange = TimeRangeFilter.between(today.atStartOfDay(zone).toInstant(), now)
        val heartSums = runCatching {
            client.aggregate(
                AggregateRequest(
                    setOf(
                        HeartRateRecord.BPM_MIN,
                        HeartRateRecord.BPM_AVG,
                        HeartRateRecord.BPM_MAX,
                        RestingHeartRateRecord.BPM_AVG,
                    ),
                    dayRange,
                )
            )
        }
            .onFailure { Report.note("heart: " + it.message) }
            .getOrNull()
        val newest = runCatching {
            client
                .readRecords(
                    ReadRecordsRequest(
                        HeartRateRecord::class,
                        TimeRangeFilter.between(weekStart.atStartOfDay(zone).toInstant(), now),
                        ascendingOrder = false,
                        pageSize = 200,
                    )
                )
                .records
                .flatMap { r ->
                    r.samples.map { Beat(it.time, it.beatsPerMinute, r.metadata.dataOrigin.packageName) }
                }
                .let { Sums.newest(it, now, WatchKeep.face(context)) }
        }
            .getOrNull()
        newest?.let { seen.merge(it.from, it.at) { a, b -> maxOf(a, b) } }
        // Shown as the latest only when it is from the last day.
        val latest = newest?.takeIf { it.at > now.minus(Duration.ofDays(1)) }
        val heartFrom =
            heartSums?.dataOrigins?.map { it.packageName }?.toSet().orEmpty() + listOfNotNull(newest?.from)
        val heart =
            Heart(
                heartSums?.get(HeartRateRecord.BPM_MIN),
                heartSums?.get(HeartRateRecord.BPM_AVG),
                heartSums?.get(HeartRateRecord.BPM_MAX),
                Sums.resting(heartSums?.get(RestingHeartRateRecord.BPM_AVG), heartSums?.get(HeartRateRecord.BPM_AVG)),
                latest?.let { it.bpm to it.at },
            )
        Report.note("read: steps from " + stepsFrom + ", sleep from " + sleepFrom + ", heart from " + heartFrom)
        val watch = seen.filterKeys { !Consensus.isPhone(it) }.maxByOrNull { it.value }?.toPair()
        return Reading(days, nights, heart, stepsFrom, sleepFrom, heartFrom, now, watch)
    }

    /** A day's heart rate, an average for each hour. Empty when there is none. */
    suspend fun beats(context: Context, date: LocalDate): Beats {
        val none = Beats(null, null, null, emptyList())
        if (available(context) != HealthConnectClient.SDK_AVAILABLE) return none
        val zone = ZoneId.systemDefault()
        val from = date.atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(from, date.plusDays(1).atStartOfDay(zone).toInstant())
        return runCatching {
                val client = HealthConnectClient.getOrCreate(context)
                val day =
                    client.aggregate(
                        AggregateRequest(
                            setOf(
                                HeartRateRecord.BPM_MIN,
                                HeartRateRecord.BPM_AVG,
                                HeartRateRecord.BPM_MAX,
                                RestingHeartRateRecord.BPM_AVG,
                            ),
                            range,
                        )
                    )
                val hours =
                    client
                        .aggregateGroupByDuration(
                            AggregateGroupByDurationRequest(setOf(HeartRateRecord.BPM_AVG), range, Duration.ofHours(1))
                        )
                        .mapNotNull { g ->
                            g.result[HeartRateRecord.BPM_AVG]?.let { g.startTime.atZone(zone).hour to it }
                        }
                        .distinctBy { it.first }
                        .sortedBy { it.first }
                Beats(
                    day[HeartRateRecord.BPM_MIN],
                    day[HeartRateRecord.BPM_MAX],
                    Sums.resting(day[RestingHeartRateRecord.BPM_AVG], day[HeartRateRecord.BPM_AVG]),
                    hours,
                )
            }
            .onFailure { Report.note("heart for a day: " + it.message) }
            .getOrDefault(none)
    }

    /** An app's name from its package ("com.veryfit2hr.second" to "VeryFit"). */
    fun appName(context: Context, pkg: String): String =
        if (pkg == Consensus.PHONE || Consensus.isPhone(pkg)) "This phone"
        else if (pkg == context.packageName) "Your watch"
        else
            runCatching {
                    val pm = context.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }
                .getOrDefault(pkg)

    /** Opens the watch's own app, which is when most of them fetch from the watch and share. */
    fun openWatchApp(context: Context, pkg: String) {
        val go = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (go == null || runCatching { context.startActivity(go) }.isFailure)
            told = "Couldn't open " + appName(context, pkg) + "."
    }

    /** Health Connect's own settings, to see and change which apps share what. */
    fun openSettings(context: Context) {
        // Android 14 on has Health Connect built in, under its own name for the page; before that it is an app.
        val tries =
            listOf(
                "android.health.connect.action.HEALTH_HOME_SETTINGS",
                HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS,
            )
        for (action in tries) {
            if (
                runCatching {
                    context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                    .isSuccess
            )
                return
        }
        told = "Couldn't open Health Connect."
    }

    /** Health Connect on the Play Store, when it is missing or old (before Android 14). */
    fun getIt(context: Context) {
        val intent =
            Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(
                        "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
                    ),
                )
                .setPackage("com.android.vending")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure {
                runCatching {
                    context.startActivity(
                        Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                    "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"
                                ),
                            )
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
    }
}
