// v2026.12.24
package art.kquinn.kuehealth

// Readings from years past, brought in from the files Samsung, Google, Apple, Garmin and others give out (Bring.kt
// reads them; Past.kt keeps them). Only plain sums here, so the checks can test them.

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TreeMap

/** A day brought in. [low], [mid] and [high]: its heart rate, nought when there is none. */
data class PastDay(val steps: Long = 0, val metres: Double = 0.0, val low: Int = 0, val mid: Int = 0, val high: Int = 0)

/** A night brought in, in minutes; [start] and [end] in milliseconds. */
data class PastNight(
    val start: Long = 0,
    val end: Long = 0,
    val asleep: Long = 0,
    val deep: Long = 0,
    val light: Long = 0,
    val rem: Long = 0,
    val awake: Long = 0,
)

/** One reading brought in. [b]: blood pressure's lower number. */
data class Spot(val at: Long = 0, val a: Double = 0.0, val b: Double = 0.0)

/**
 * Everything brought in from one place ([name], "Samsung Health"). Days are "2019-03-12"; [spots] go by [Measure]'s
 * name.
 */
data class PastFrom(
    val name: String = "",
    val days: Map<String, PastDay> = emptyMap(),
    val nights: Map<String, PastNight> = emptyMap(),
    val spots: Map<String, List<Spot>> = emptyMap(),
) {
    val empty
        get() = days.isEmpty() && nights.isEmpty() && spots.values.all { it.isEmpty() }
}

/**
 * A file nothing was taken from: its name, why, and [detail] for mending KueHealth (column names, never a reading).
 * [first]: it does hold readings, so it matters most.
 */
data class Left(val name: String, val why: String, val detail: String = "", val first: Boolean = false)

/** Collects readings while files are read, then settles them: nothing counted twice. */
class Gather(val zone: ZoneId, private val today: LocalDate) {
    /** Who counted, inside one place's files. The higher [rank] is believed first, then whoever counted more. */
    data class Who(val rank: Int, val name: String)

    private class Box {
        val sums = HashMap<String, HashMap<LocalDate, HashMap<Who, Double>>>()
        val beats = HashMap<LocalDate, DoubleArray>()
        val sleeps = ArrayList<Session>()
        val beds = ArrayList<Session>()
        val spots = HashMap<String, TreeMap<Long, Spot>>()
        var pieces = false
    }

    private val boxes = LinkedHashMap<String, Box>()
    private val files = HashSet<String>()
    private val seen = HashMap<String, Longs>()

    /** Files left out, in the order they were read, and the names of those that gave something. */
    val left = ArrayList<Left>()
    val used = ArrayList<String>()

    /** How many readings have been taken so far; a file that doesn't move it gave nothing. */
    var taken = 0L
        private set

    /** Why the file being read is giving nothing, set by whoever is reading it. */
    var why = ""
    var detail = ""

    private fun box(from: String) = boxes.getOrPut(from) { Box() }

    /** False when the same file has been read already (the same zip picked twice). */
    fun fresh(name: String, size: Long) = files.add("$name|$size")

    fun believable(day: LocalDate) = day.year >= 1990 && !day.isAfter(today)

    /** Adds to a day's total. [at]: when it began; the same moment is never added twice. */
    fun add(from: String, what: String, day: LocalDate, who: Who, amount: Double, at: Long? = null) {
        if (amount <= 0 || !amount.isFinite() || !believable(day)) return
        if (at != null && !seen.getOrPut("$from|$what|${who.name}") { Longs() }.add(at)) {
            taken++
            return
        }
        taken++
        box(from).sums.getOrPut(what) { HashMap() }.getOrPut(day) { HashMap() }.merge(who, amount) { a, b -> a + b }
    }

    /** A total that is already the whole day's: the larger of two is kept. */
    fun whole(from: String, what: String, day: LocalDate, who: Who, amount: Double) {
        if (amount <= 0 || !amount.isFinite() || !believable(day)) return
        taken++
        box(from)
            .sums
            .getOrPut(what) { HashMap() }
            .getOrPut(day) { HashMap() }
            .merge(who, amount) { a, b -> maxOf(a, b) }
    }

    fun beat(from: String, day: LocalDate, bpm: Double, low: Double? = null, high: Double? = null) {
        if (bpm !in 25.0..250.0 || !believable(day)) return
        taken++
        val l = low?.takeIf { it in 25.0..250.0 } ?: bpm
        val h = high?.takeIf { it in 25.0..250.0 } ?: bpm
        val b = box(from).beats.getOrPut(day) { doubleArrayOf(999.0, 0.0, 0.0, 0.0) }
        b[0] = minOf(b[0], l, bpm)
        b[1] = maxOf(b[1], h, bpm)
        b[2] += bpm
        b[3] += 1.0
    }

    /** A sleep. [bed]: only time in bed, used when a night has nothing better. */
    fun sleep(from: String, s: Session, bed: Boolean = false) {
        val minutes = Duration.between(s.start, s.end).toMinutes()
        if (minutes !in 1..1200 || !believable(s.end.atZone(zone).toLocalDate())) return
        taken++
        (if (bed) box(from).beds else box(from).sleeps) += s
    }

    /** One stretch of a night (Apple gives each stage by itself). */
    fun stretch(from: String, s: Session) {
        box(from).pieces = true
        sleep(from, s)
    }

    /**
     * A stretch of a night from a file of its own (Samsung), hung on the sleep it falls in when everything is settled.
     */
    private val loose = ArrayList<Stage>()

    fun stage(start: Instant, end: Instant, type: Int) {
        if (end > start) {
            taken++
            loose += Stage(type, start, end)
        }
    }

    private fun hung(all: List<Session>): List<Session> {
        if (loose.isEmpty()) return all
        val l = loose.distinct().sortedBy { it.start }
        return all.map { s ->
            if (s.stages.isNotEmpty()) return@map s
            // Found by halving, as there can be a hundred thousand.
            var i = l.binarySearch { it.start.compareTo(s.start) }.let { if (it < 0) -it - 1 else it }
            while (i > 0 && l[i - 1].start == s.start) i--
            val mine = ArrayList<Stage>()
            var last = s.start
            while (i < l.size && l[i].start < s.end) {
                if (l[i].start >= last && l[i].end <= s.end) {
                    mine += l[i]
                    last = l[i].end
                }
                i++
            }
            s.copy(stages = mine)
        }
    }

    fun spot(from: String, what: String, at: Instant, a: Double, b: Double = 0.0) {
        if (!sane(what, a, b) || !believable(at.atZone(zone).toLocalDate())) return
        taken++
        box(from).spots.getOrPut(what) { TreeMap() }[at.toEpochMilli()] =
            Spot(at.toEpochMilli(), Math.round(a * 100) / 100.0, Math.round(b * 100) / 100.0)
    }

    private fun sane(what: String, a: Double, b: Double): Boolean =
        when (what) {
            "PRESSURE" -> a in 60.0..260.0 && b in 30.0..160.0 && b < a
            "OXYGEN" -> a in 50.0..100.0
            "SUGAR" -> a in 0.5..50.0
            "WEIGHT" -> a in 25.0..350.0
            "FITNESS" -> a in 5.0..100.0
            else -> a > 0
        }

    /** Everything read, settled, one for each place. */
    fun done(): List<PastFrom> =
        boxes
            .map { (name, x) ->
                fun best(what: String): Map<LocalDate, Pair<Who, Double>> =
                    x.sums[what].orEmpty().mapValues { (_, m) ->
                        m.entries.maxWith(compareBy({ it.key.rank }, { it.value })).toPair()
                    }
                val steps = best("STEPS").filterValues { it.second <= 200_000 }
                val far = x.sums["METRES"].orEmpty()
                val days =
                    (steps.keys + x.beats.keys).sorted().associate { d ->
                        val s = steps[d]
                        // The distance from whoever's steps were taken, so the two belong together.
                        val m = if (s == null) 0.0 else far[d]?.let { it[s.first] ?: it.values.max() } ?: 0.0
                        val b = x.beats[d]
                        d.toString() to
                            PastDay(
                                Math.round(s?.second ?: 0.0),
                                Math.rint(m),
                                b?.get(0)?.toInt() ?: 0,
                                b?.let { Math.round(it[2] / it[3]).toInt() } ?: 0,
                                b?.get(1)?.toInt() ?: 0,
                            )
                    }
                val slept =
                    Sums.nights(
                        if (x.pieces) x.sleeps.distinct()
                        else tidy(if (name == Bring.SAMSUNG) hung(x.sleeps) else x.sleeps),
                        zone,
                    )
                val nights =
                    slept.associateBy { it.date } +
                        Sums.nights(tidy(x.beds), zone)
                            .filter { b -> slept.none { it.date == b.date } }
                            .associateBy { it.date }
                val daily = DAILY.associateWith { w ->
                    best(w)
                        .entries
                        .sortedBy { it.key }
                        .map { (d, v) ->
                            Spot(
                                d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                                Math.round(v.second * 10) / 10.0,
                            )
                        }
                }
                PastFrom(
                    name,
                    days,
                    nights
                        .toSortedMap()
                        .entries
                        .associate { (d, n) ->
                            d.toString() to
                                PastNight(
                                    n.start.toEpochMilli(),
                                    n.end.toEpochMilli(),
                                    n.asleep,
                                    n.deep,
                                    n.light,
                                    n.rem,
                                    n.awake,
                                )
                        }
                        .filterValues { it.asleep > 0 },
                    (daily + x.spots.mapValues { it.value.values.toList() }).filterValues { it.isNotEmpty() },
                )
            }
            .filterNot { it.empty }

    /** Two devices' accounts of one sleep in the same files: the one with stages, else the longer, never both. */
    private fun tidy(all: List<Session>): List<Session> {
        val out = ArrayList<Session>()
        fun long(s: Session) = Duration.between(s.start, s.end).toMillis()
        for (s in all.distinct().sortedWith(compareBy({ it.stages.isEmpty() }, { -long(it) }))) {
            if (
                out.none { o ->
                    o.source == s.source &&
                        minOf(o.end, s.end).toEpochMilli() - maxOf(o.start, s.start).toEpochMilli() > long(s) / 2
                }
            )
                out += s
        }
        return out.sortedBy { it.start }
    }

    companion object {
        val DAILY = listOf("CALORIES", "EXERCISE", "RESTING", "WATER")
    }
}

/** A set of moments, small enough for millions. */
class Longs {
    private var t = LongArray(1024)
    private var n = 0
    private var nought = false

    fun add(v: Long): Boolean {
        if (v == 0L) return !nought.also { nought = true }
        if (n * 2 >= t.size) {
            val old = t
            t = LongArray(old.size * 2)
            n = 0
            for (x in old) if (x != 0L) put(x)
        }
        return put(v)
    }

    private fun put(v: Long): Boolean {
        var i = (v * -7046029254386353131L ushr 20).toInt() and (t.size - 1)
        while (t[i] != 0L) {
            if (t[i] == v) return false
            i = (i + 1) and (t.size - 1)
        }
        t[i] = v
        n++
        return true
    }
}

/** Sums over what has been brought in. */
object PastSums {
    /** The same place brought in again: days it already had keep the fuller of the two. */
    fun join(a: PastFrom, b: PastFrom): PastFrom {
        val days = a.days.toMutableMap()
        for ((d, x) in b.days) days.merge(d, x) { p, q -> day(p, q) }
        val nights = a.nights.toMutableMap()
        for ((d, x) in b.nights) nights.merge(d, x) { p, q -> night(p, q) }
        val spots =
            (a.spots.keys + b.spots.keys).associateWith { k ->
                (a.spots[k].orEmpty() + b.spots[k].orEmpty()).associateBy { it.at }.toSortedMap().values.toList()
            }
        return PastFrom(b.name, days.toSortedMap(), nights.toSortedMap(), spots)
    }

    private fun day(p: PastDay, q: PastDay): PastDay {
        val s = if (q.steps >= p.steps) q else p
        val h = if (q.mid > 0) q else p
        return PastDay(s.steps, s.metres, h.low, h.mid, h.high)
    }

    private fun staged(n: PastNight) = n.deep + n.light + n.rem > 0

    private fun night(p: PastNight, q: PastNight) =
        if (staged(p) != staged(q)) (if (staged(q)) q else p) else if (q.asleep >= p.asleep) q else p

    /** Several places as one: each day from whichever saw the most of it, never added together. */
    fun all(list: List<PastFrom>): PastFrom = list.fold(PastFrom()) { a, b -> join(a, b) }

    /** "Mar 2014 to Nov 2021"; empty when there is nothing. */
    fun span(p: PastFrom, zone: ZoneId): String {
        val d =
            p.days.keys +
                p.nights.keys +
                p.spots.values
                    .flatMap { l -> listOfNotNull(l.firstOrNull(), l.lastOrNull()) }
                    .map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString() }
        if (d.isEmpty()) return ""
        val f = DateTimeFormatter.ofPattern("MMM yyyy", Locale.UK)
        val a = LocalDate.parse(d.min()).format(f)
        val b = LocalDate.parse(d.max()).format(f)
        return if (a == b) a else "$a to $b"
    }

    /** What was found, a line for each kind: "2,410 days of steps". [word]: a measure's name in words. */
    fun lines(p: PastFrom, word: (String) -> String): List<String> {
        fun n(c: Int, one: String, many: String) =
            if (c == 0) null else Sums.count(c.toLong()) + " " + if (c == 1) one else many
        return listOfNotNull(
            n(p.days.values.count { it.steps > 0 }, "day of steps", "days of steps"),
            n(p.nights.size, "night of sleep", "nights of sleep"),
            n(p.days.values.count { it.mid > 0 }, "day of heart rate", "days of heart rate"),
        ) +
            p.spots
                .filterValues { it.isNotEmpty() }
                .map { (k, l) ->
                    word(k) +
                        ": " +
                        Sums.count(l.size.toLong()) +
                        if (k in Gather.DAILY) (if (l.size == 1) " day" else " days")
                        else if (l.size == 1) " reading" else " readings"
                }
    }

    /** The average of the days that have any, for each month of [year]; nought for a month with none. */
    fun months(days: Map<LocalDate, Long>, year: Int): List<Long> {
        val by = days.filterKeys { it.year == year }.filterValues { it > 0 }.entries.groupBy { it.key.monthValue }
        return (1..12).map { m -> by[m]?.let { l -> l.sumOf { it.value } / l.size } ?: 0L }
    }

    /**
     * Real readings picked evenly, about [most] of them, so years of them still draw quickly. The newest always stays.
     */
    fun <T> thin(l: List<T>, most: Int): List<T> =
        if (l.size <= most) l else l.chunked((l.size + most - 1) / most).map { it.last() }
}
