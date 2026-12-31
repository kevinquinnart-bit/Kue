// v2026.12.31.4
package art.kquinn.kuehealth

// Every reading the watch's app covers, from whichever app shares it, or typed in.

import androidx.compose.ui.graphics.Color
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A kind of reading. [adds]: can be typed in. [daily]: added up by the day rather than read at a moment. */
enum class Measure(
    val word: String,
    val unit: String,
    val icon: String,
    private val hue: Color,
    val adds: Boolean,
    val daily: Boolean,
    val about: String,
) {
    CALORIES(
        "Calories",
        "kcal",
        HealthIcons.FLAME,
        Color(0xFFFF7A45),
        false,
        true,
        "Energy used, as your watch's app works it out.",
    ),
    EXERCISE(
        "Exercise",
        "min",
        HealthIcons.RUN,
        Color(0xFF3DDC97),
        false,
        true,
        "Workouts your watch shares, or brisk walking: 100 steps a minute or more.",
    ),
    ACTIVE(
        "Active hours",
        "hours",
        HealthIcons.CLOCK,
        Color(0xFF5CCEFF),
        false,
        true,
        "Hours of the day with 250 steps or more. The aim is 12.",
    ),
    RESTING(
        "Resting heart rate",
        "bpm",
        HealthIcons.HEART,
        Color(0xFFE5534B),
        false,
        true,
        "Your heart rate when you're at rest.",
    ),
    OXYGEN(
        "Blood oxygen",
        "%",
        HealthIcons.DROP,
        Color(0xFF2EC4D6),
        true,
        false,
        "A watch only estimates this. A finger clip is closer.",
    ),
    MOOD(
        "Mood and stress",
        "",
        HealthIcons.FACE,
        Color(0xFFB388FF),
        true,
        false,
        "How you feel, tapped in. Your watch's stress score isn't shared with other apps.",
    ),
    PRESSURE(
        "Blood pressure",
        "mmHg",
        HealthIcons.GAUGE,
        Color(0xFFFF6B81),
        true,
        false,
        "The NHS counts 135/85 or more, measured at home, as high.",
    ),
    SUGAR(
        "Blood sugar",
        "mmol/L",
        HealthIcons.DROPS,
        Color(0xFF66BB6A),
        true,
        false,
        "From a meter, or a finger-prick test.",
    ),
    WATER("Water", "ml", HealthIcons.GLASS, Color(0xFF4FC3F7), true, true, "What you drink in a day."),
    WEIGHT(
        "Weight",
        "kg",
        HealthIcons.SCALES,
        Color(0xFFFFB74D),
        true,
        false,
        "Same time of day, same scales, for a fair comparison.",
    ),
    VARIABILITY(
        "Heart rate variability",
        "ms",
        HealthIcons.PULSE,
        Color(0xFFF48FB1),
        false,
        false,
        "Small changes between beats. Compare it with your own usual, not with anyone else's.",
    ),
    FITNESS(
        "VO2 max",
        "",
        HealthIcons.LUNGS,
        Color(0xFF9CCC65),
        false,
        false,
        "How well your body uses oxygen. Watches need an outdoor run or brisk walk to work it out.",
    );

    /** Its colour in icons and charts, deep enough to show on either theme. */
    val colour: Color
        get() = KueSettings.deepened(hue)
}

/**
 * One reading. [b]: blood pressure's lower number. [source]: the app's package, or empty when typed in ([id] is then
 * set).
 */
data class Point(val at: Long, val a: Double, val b: Double = 0.0, val source: String = "", val id: String = "")

/** The month behind everything on the Readings tab. */
data class Month(val points: Map<Measure, List<Point>>, val days: List<Day>, val nights: List<Night>)

object Readings {
    val MOODS = listOf("Stressed", "Tense", "OK", "Calm", "Relaxed")

    /** A reading as words: "128/82", "Calm", "71.4". */
    fun shown(m: Measure, p: Point): String =
        when (m) {
            Measure.PRESSURE -> Records.number(Math.rint(p.a)) + "/" + Records.number(Math.rint(p.b))
            Measure.MOOD -> MOODS.getOrElse(Math.round(p.a).toInt() - 1) { "" }
            Measure.WEIGHT -> Units.weightWords(p.a).let { if (Units.weight == "st") it else it.substringBefore(" ") }
            Measure.SUGAR -> Units.sugarWords(p.a)
            Measure.FITNESS -> Records.number(Math.round(p.a * 10) / 10.0)
            else -> Sums.count(Math.round(p.a))
        }

    /** The unit shown beside it. Stones and pounds carry their own. */
    fun unit(m: Measure): String =
        when (m) {
            Measure.WEIGHT -> if (Units.weight == "st") "" else Units.weight
            Measure.SUGAR -> Units.sugarUnit
            else -> m.unit
        }

    /** What was shared and what was typed in, oldest first. Daily ones are added up to one for each day. */
    fun all(m: Measure, month: Month?, entries: List<Entry>, zone: ZoneId): List<Point> {
        val mine = entries.filter { it.kind == m.name }.map { Point(it.at, it.a, it.b, "", it.id) }
        val both = month?.points?.get(m).orEmpty() + mine
        if (!m.daily) return both.sortedBy { it.at }
        return both
            .groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
            .toSortedMap()
            .map { (d, l) ->
                Point(
                    d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                    if (m == Measure.RESTING) l.map { it.a }.average() else l.sumOf { it.a },
                    0.0,
                    l.firstOrNull { it.source.isNotEmpty() }?.source ?: "",
                )
            }
    }

    /**
     * [all], and what was brought in from [past]. A day that has a reading of its own keeps it, and the same reading
     * from two places shows once.
     */
    fun whole(m: Measure, month: Month?, entries: List<Entry>, zone: ZoneId, past: List<PastFrom>): List<Point> {
        val now = all(m, month, entries, zone)
        val old = past.flatMap { f -> f.spots[m.name].orEmpty().map { Point(it.at, it.a, it.b, f.name) } }
        if (old.isEmpty()) return now
        if (!m.daily) return (now + old).distinctBy { it.at / 60_000 to Math.round(it.a * 10) }.sortedBy { it.at }
        fun day(p: Point) = Instant.ofEpochMilli(p.at).atZone(zone).toLocalDate()
        val have = now.map { day(it) }.toSet()
        return (now + old.groupBy { day(it) }.filterKeys { it !in have }.map { (_, l) -> l.maxBy { it.a } }).sortedBy {
            it.at
        }
    }

    /** Blood pressure beside the NHS's home figures; null when there is nothing to say. */
    fun pressure(upper: Double, lower: Double, pregnant: Boolean = false): String? =
        when {
            // High blood pressure in pregnancy can't wait a few days.
            pregnant && (upper >= 135 || lower >= 85) ->
                "High for pregnancy. Call your midwife or maternity unit now, even if you feel well. A severe headache, blurred vision, chest pain or trouble breathing: call " +
                    (if (Units.uk) "999." else "your emergency number.")
            upper >= 180 || lower >= 120 ->
                "Very high. Rest five minutes and check again. If it's still 180/120 or more, get " +
                    (if (Units.uk) "help from NHS 111 today" else "medical help today") +
                    ". Chest pain, trouble breathing, weakness or trouble speaking: call " +
                    (if (Units.uk) "999." else "your emergency number.")
            upper >= 135 || lower >= 85 ->
                "At or over 135/85, which the NHS counts as high at home. One reading doesn't settle it: check again over a few days and tell your doctor or pharmacist."
            else -> null
        }

    /** Whether a typed reading can be right; otherwise what to say. */
    fun wrong(m: Measure, a: Double?, b: Double?): String? =
        when {
            a == null && m == Measure.WEIGHT -> Units.weightLike
            a == null || (m == Measure.PRESSURE && b == null) -> "That isn't a number."
            m == Measure.PRESSURE && (a !in 60.0..260.0 || b!! !in 30.0..160.0 || b >= a) ->
                "Put the higher number first, like 128 and 82."
            m == Measure.OXYGEN && a !in 50.0..100.0 -> "Blood oxygen is a percentage, like 97."
            m == Measure.SUGAR && a !in 0.5..50.0 -> Units.sugarLike
            m == Measure.WEIGHT && a !in 25.0..350.0 -> Units.weightLike
            m == Measure.WATER && a !in 1.0..5000.0 -> "Use millilitres, like 250."
            else -> null
        }

    /**
     * Minutes of brisk walking in a day: stretches at 100 steps a minute or more, from the source that saw most of
     * them.
     */
    fun brisk(pieces: List<Piece>, day: LocalDate, zone: ZoneId): Long {
        val from = day.atStartOfDay(zone).toInstant()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant()
        return pieces
            .filter { it.start >= from && it.start < to }
            .groupBy { it.source }
            .values
            .maxOfOrNull { l ->
                l.sumOf { p ->
                    val seconds = Duration.between(p.start, p.end).seconds
                    // Longer stretches are an average over standing still too, so they can't say.
                    if (seconds in 30..900 && p.count * 60 >= 100 * seconds) seconds else 0L
                }
            }
            ?.let { it / 60 } ?: 0L
    }

    /** Hours of the day with 250 steps or more. */
    fun activeHours(d: Day): Int = d.hours.count { it >= 250 }

    /** The last month from Health Connect. Anything not shared or not allowed is simply empty. */
    suspend fun read(client: HealthConnectClient, settle: suspend (List<LocalDate>) -> List<Day>?): Month =
        withContext(Dispatchers.Default) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val list = (29L downTo 0L).map { today.minusDays(it) }
            val from = list.first().atStartOfDay(zone).toInstant()
            val range = TimeRangeFilter.between(from, Instant.now())
            val out = HashMap<Measure, List<Point>>()

            suspend fun <T : Record> take(name: String, get: suspend () -> List<T>): List<T> = runCatching {
                get()
            }
                .onFailure { Report.note("$name: " + it.message?.take(120)) }
                .getOrDefault(emptyList())
            fun <T : Record> source(r: T) = r.metadata.dataOrigin.packageName
            fun noon(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            fun day(t: Instant) = t.atZone(zone).toLocalDate()
            /**
             * Added up by the day for each app; the app that shared most that day is believed, so two never add
             * together.
             */
            fun byDay(all: List<Triple<Instant, String, Double>>) =
                all.groupBy { day(it.first) }
                    .map { (d, l) ->
                        l.groupBy { it.second }
                            .map { (s, x) -> Point(noon(d), x.sumOf { it.third }, 0.0, s) }
                            .maxBy { it.a }
                    }

            val days = runCatching { settle(list) }.getOrNull().orEmpty()
            val nights =
                Health.nightsOf(
                    take("sleep month") {
                        Health.everything<SleepSessionRecord>(
                            client,
                            TimeRangeFilter.between(from.minus(Duration.ofDays(1)), Instant.now()),
                        )
                    },
                    zone,
                )

            val active = take("calories") { Health.everything<ActiveCaloriesBurnedRecord>(client, range) }
            val total =
                if (active.isEmpty())
                    take("total calories") { Health.everything<TotalCaloriesBurnedRecord>(client, range) }
                else emptyList()
            out[Measure.CALORIES] =
                byDay(
                    active.map { Triple(it.startTime, source(it), it.energy.inKilocalories) } +
                        total.map { Triple(it.startTime, source(it), it.energy.inKilocalories) }
                )
            val sessions =
                byDay(
                        take("exercise") { Health.everything<ExerciseSessionRecord>(client, range) }
                            .map {
                                Triple(
                                    it.startTime,
                                    source(it),
                                    Duration.between(it.startTime, it.endTime).toMinutes().toDouble(),
                                )
                            }
                    )
                    .associateBy { day(Instant.ofEpochMilli(it.at)) }
            out[Measure.EXERCISE] = list.mapNotNull { d ->
                val s = sessions[d]
                val walked = days.firstOrNull { it.date == d }?.brisk?.toDouble() ?: 0.0
                if (s != null && s.a >= walked) s
                else if (walked > 0) Point(noon(d), walked, 0.0, Consensus.PHONE) else null
            }
            out[Measure.ACTIVE] =
                days
                    .filter { it.hours.isNotEmpty() }
                    .map { Point(noon(it.date), activeHours(it).toDouble(), 0.0, it.parts.keys.firstOrNull() ?: "") }
            out[Measure.RESTING] =
                take("resting") { Health.everything<RestingHeartRateRecord>(client, range) }
                    .filter { Sums.resting(it.beatsPerMinute, null) != null }
                    .map { Point(it.time.toEpochMilli(), it.beatsPerMinute.toDouble(), 0.0, source(it)) }
            out[Measure.OXYGEN] =
                take("oxygen") { Health.everything<OxygenSaturationRecord>(client, range) }
                    .map { Point(it.time.toEpochMilli(), it.percentage.value, 0.0, source(it)) }
            out[Measure.PRESSURE] =
                take("pressure") { Health.everything<BloodPressureRecord>(client, range) }
                    .map {
                        Point(
                            it.time.toEpochMilli(),
                            it.systolic.inMillimetersOfMercury,
                            it.diastolic.inMillimetersOfMercury,
                            source(it),
                        )
                    }
            out[Measure.SUGAR] =
                take("sugar") { Health.everything<BloodGlucoseRecord>(client, range) }
                    .map { Point(it.time.toEpochMilli(), it.level.inMillimolesPerLiter, 0.0, source(it)) }
            out[Measure.WATER] =
                byDay(
                    take("water") { Health.everything<HydrationRecord>(client, range) }
                        .map { Triple(it.startTime, source(it), it.volume.inMilliliters) }
                )
            out[Measure.WEIGHT] =
                take("weight") { Health.everything<WeightRecord>(client, range) }
                    .map { Point(it.time.toEpochMilli(), it.weight.inKilograms, 0.0, source(it)) }
            out[Measure.VARIABILITY] =
                take("variability") { Health.everything<HeartRateVariabilityRmssdRecord>(client, range) }
                    .map { Point(it.time.toEpochMilli(), it.heartRateVariabilityMillis, 0.0, source(it)) }
            out[Measure.FITNESS] =
                take("vo2") { Health.everything<Vo2MaxRecord>(client, range) }
                    .map { Point(it.time.toEpochMilli(), it.vo2MillilitersPerMinuteKilogram, 0.0, source(it)) }
            // Which kinds came and from where, never the readings.
            Report.note(
                "month: " +
                    out.filterValues { it.isNotEmpty() }
                        .map { (m, l) -> m.name.lowercase() + " from " + l.map { it.source }.toSet() }
                        .joinToString("; ")
            )
            Month(out, days, nights)
        }

    /** Body age from the month, or null: no birthday, or too little to go on. */
    fun bodyAge(k: Kept, month: Month?, zone: ZoneId): Aged? {
        if (k.women.pregnant) return null
        val today = LocalDate.now(zone)
        val age = BodyAge.ageOn(k.born, today) ?: return null
        if (month == null) return null
        return BodyAge.work(
            age,
            month.days.filter { it.date < today },
            month.nights,
            all(Measure.RESTING, month, emptyList(), zone)
                .takeLast(7)
                .takeIf { it.isNotEmpty() }
                ?.map { it.a }
                ?.average(),
            zone,
        )
    }

    /** Everything a doctor might ask for, as plain words to send or print. */
    fun doctor(k: Kept, month: Month?, zone: ZoneId, women: Boolean = true, number: String = ""): String {
        val today = LocalDate.now(zone)
        val out = StringBuilder("Health summary, " + Records.date(today.toString()) + "\n")
        fun head(t: String) {
            out.append("\n").append(t).append("\n")
        }
        if (k.born.isNotEmpty()) out.append("Born " + Records.date(k.born) + "\n")
        if (number.isNotEmpty()) out.append(number + "\n")
        val meds = k.medicines.filter { !it.stopped }
        if (meds.isNotEmpty()) {
            head("Medicines")
            for (m in meds) out.append(
                "- " +
                    m.name +
                    (if (m.dose.isEmpty()) "" else ", " + m.dose) +
                    (if (m.times.isEmpty()) ", when needed"
                    else ", at " + m.times.joinToString(", ") { Records.time(it) }) +
                    (if (m.notes.isEmpty()) "" else " (" + m.notes + ")") +
                    "\n"
            )
        }
        val bits = ArrayList<String>()
        month?.days?.let { l ->
            Sums.averageSteps(l.filter { it.date < today })?.let { bits += "Steps: " + Sums.count(it) + " a day" }
        }
        month?.nights?.let { l -> Sums.averageSleep(l)?.let { bits += "Sleep: " + Sums.hours(it) + " a night" } }
        for (m in
            listOf(
                Measure.RESTING,
                Measure.EXERCISE,
                Measure.OXYGEN,
                Measure.PRESSURE,
                Measure.SUGAR,
                Measure.WEIGHT,
            )) {
            val l =
                all(m, month, k.entries, zone).filter {
                    it.at >= today.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli()
                }
            if (l.isEmpty()) continue
            val mean = Point(0, l.map { it.a }.average(), l.map { it.b }.average())
            val unit = unit(m).let { if (it.isEmpty() || it == "%") it else " $it" }
            bits +=
                when (m) {
                    Measure.WEIGHT ->
                        m.word +
                            ": " +
                            shown(m, l.last()) +
                            unit +
                            " on " +
                            Records.date(Instant.ofEpochMilli(l.last().at).atZone(zone).toLocalDate().toString())
                    else ->
                        m.word +
                            ": " +
                            shown(m, mean) +
                            unit +
                            " on average, from " +
                            l.size +
                            if (l.size == 1) " reading" else " readings"
                }
        }
        if (bits.isNotEmpty()) {
            head("The last 30 days")
            for (b in bits) out.append("- $b\n")
        }
        Selves.summary(k.symptoms, today, zone).let { l ->
            if (l.isNotEmpty()) {
                head("Symptoms, the last 30 days")
                for (b in l) out.append("- $b\n")
            }
        }
        if (women)
            Cycle.summary(k.women, today).let { l ->
                if (l.isNotEmpty()) {
                    head("Women's health")
                    for (b in l) out.append("- $b\n")
                }
            }
        if (k.results.isNotEmpty()) {
            head("Latest test results")
            for (l in Records.byTest(k.results)) l.first().let { r ->
                out.append(
                    "- " +
                        r.name +
                        ": " +
                        Records.number(r.value) +
                        (if (r.unit.isEmpty()) "" else " " + r.unit) +
                        (if (r.day.isEmpty()) "" else ", " + Records.date(r.day)) +
                        (if (Records.range(r).isEmpty()) ""
                        else " (range " + Records.range(r) + ", " + Records.against(r).lowercase() + ")") +
                        "\n"
                )
            }
        }
        out.append("\nFrom a watch, a phone and what I typed in. Not from medical equipment unless it says so.\n")
        return out.toString()
    }
}
