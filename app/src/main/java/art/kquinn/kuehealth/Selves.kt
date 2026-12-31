// v2026.12.31
package art.kquinn.kuehealth

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Something felt: a headache, a bad back. [strength] from 1 to 10. */
data class Symptom(val id: String = "", val name: String = "", val at: Long = 0, val strength: Int = 5, val notes: String = "")

/** Something the person measured of themselves here: "pulse", "stands", "balance" or "reaction". */
data class Check(val kind: String = "", val at: Long = 0, val value: Double = 0.0)

/** What a stranger should know in an emergency. [shown]: on the lock screen, for anyone to read. */
data class Card(val blood: String = "", val conditions: String = "", val allergies: String = "", val who: String = "", val phone: String = "", val more: String = "", val shown: Boolean = false)

/** Something given up: since when, and what it used to cost a week. */
data class Quit(val id: String = "", val name: String = "", val since: String = "", val weekly: Double = 0.0)

/** The heart's beat from a fingertip on the camera: each beat darkens it a little. Plain Kotlin, so it can be checked. */
class Pulse {
    private val at = ArrayList<Long>()
    private val bright = ArrayList<Double>()

    /** The wave so far, for drawing: the last few seconds, evened out. */
    fun wave(): List<Float> = even().takeLast(120).map { it.toFloat() }

    fun add(ms: Long, b: Double) {
        if (at.isNotEmpty() && ms <= at.last()) return
        at += ms
        bright += b
        while (at.last() - at.first() > 25_000) {
            at.removeAt(0)
            bright.removeAt(0)
        }
    }

    fun clear() {
        at.clear()
        bright.clear()
    }

    val seconds: Double
        get() = if (at.size < 2) 0.0 else (at.last() - at.first()) / 1000.0

    private fun even(): List<Double> {
        val n = at.size
        if (n < 10) return emptyList()
        val per = (at.last() - at.first()).toDouble() / (n - 1)
        val wide = (900 / per).roundToInt().coerceAtLeast(3)
        val thin = (90 / per).roundToInt().coerceAtLeast(1)
        val sum = DoubleArray(n + 1)
        for (i in 0 until n) sum[i + 1] = sum[i] + bright[i]
        fun mean(i: Int, by: Int): Double {
            val a = (i - by / 2).coerceAtLeast(0)
            val b = (i + by / 2 + 1).coerceAtMost(n)
            return (sum[b] - sum[a]) / (b - a)
        }
        // Darker is a beat, so it is turned over: slow drift taken out, and the camera's own speckle.
        return (0 until n).map { mean(it, wide) - mean(it, thin) }
    }

    /** Beats a minute, and how even they were from 0 to 1; null until there is enough to go by, or if it isn't a pulse. */
    fun read(): Pair<Int, Double>? {
        if (seconds < 8) return null
        val w = even()
        val top = w.sortedDescending().let { it[it.size / 20] }
        if (top <= 0.02) return null
        val beats = ArrayList<Long>()
        for (i in 1 until w.size - 1) {
            if (w[i] < top * 0.45 || w[i] < w[i - 1] || w[i] <= w[i + 1]) continue
            // Hearts don't beat more than about 200 times a minute: of two that close, the taller.
            if (beats.isNotEmpty() && at[i] - beats.last() < 300) {
                val j = at.indexOf(beats.last())
                if (w[i] > w[j]) beats[beats.size - 1] = at[i]
                continue
            }
            beats += at[i]
        }
        val gaps = beats.zipWithNext { a, b -> (b - a).toDouble() }.sorted()
        if (gaps.size < 6) return null
        val mid = gaps[gaps.size / 2]
        val steady = gaps.count { abs(it - mid) < mid * 0.2 } / gaps.size.toDouble()
        val bpm = (60_000 / mid).roundToInt()
        return if (steady < 0.6 || bpm !in 35..200) null else bpm to steady
    }
}

/** Counts standing up from a chair by the way the thigh turns, with the phone in a front pocket. */
class Stands {
    private var sat: FloatArray? = null
    private var up = false
    var count = 0
        private set

    /** Which way is down, from the phone's sensor. The first one is sitting. */
    fun add(x: Float, y: Float, z: Float) {
        val n = sqrt(x * x + y * y + z * z)
        if (n < 1f) return
        val g = floatArrayOf(x / n, y / n, z / n)
        val s = sat
        if (s == null) {
            sat = g
            return
        }
        val turned = Math.toDegrees(acos((g[0] * s[0] + g[1] * s[1] + g[2] * s[2]).coerceIn(-1f, 1f).toDouble()))
        if (!up && turned > 50) {
            up = true
            count++
        } else if (up && turned < 25) up = false
    }

    fun clear() {
        sat = null
        up = false
        count = 0
    }
}

/** Two things about the days that go together: said in the person's own numbers, never as one causing the other. */
data class Link(val title: String, val low: String, val high: String, val sure: Double)

/** The sums behind the person's own checks and what goes with what. Plain Kotlin, so the checks can test them. */
object Selves {
    val common = listOf("Headache", "Back pain", "Joint pain", "Stomach", "Tired", "Dizzy", "Anxious", "Cough", "Rash")

    /**
     * Standing from a chair as often as possible in 30 seconds: fewer than this for the age is counted as below average
     * (CDC's STEADI programme, 2017). Null outside 60 to 94, where it gives none.
     */
    fun standsLeast(age: Int, man: Boolean): Int? {
        val i = (age - 60) / 5
        if (age < 60 || i > 6) return null
        return (if (man) listOf(14, 12, 12, 11, 10, 8, 7) else listOf(12, 11, 10, 10, 9, 8, 4))[i]
    }

    /** Seconds most people of an age stand on one leg with their eyes open (Springer and others, 2007), out of 45. */
    fun balanceUsual(age: Int): Int =
        when {
            age < 40 -> 43
            age < 50 -> 40
            age < 60 -> 37
            age < 70 -> 27
            age < 80 -> 15
            else -> 6
        }

    // What goes with what

    private fun mean(l: List<Double>) = l.sum() / l.size

    private fun spread(l: List<Double>): Double = mean(l).let { m -> l.sumOf { (it - m) * (it - m) } / (l.size - 1).coerceAtLeast(1) }

    /** How sure two groups differ: Welch's t, the plain measure of it. */
    fun sure(a: List<Double>, b: List<Double>): Double {
        if (a.size < 2 || b.size < 2) return 0.0
        val e = sqrt(spread(a) / a.size + spread(b) / b.size)
        return if (e == 0.0) (if (mean(a) == mean(b)) 0.0 else 9.0) else abs(mean(a) - mean(b)) / e
    }

    private const val LEAST = 6
    private const val SURE = 2.3

    /**
     * Looks through the days for things that go together: how long they slept and how far they walked, against how they
     * felt, each symptom, and that night's sleep. Only what is too marked to be chance, with enough days on both sides.
     */
    fun links(days: List<Day>, nights: List<Night>, entries: List<Entry>, symptoms: List<Symptom>, zone: ZoneId): List<Link> {
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val slept = nights.filter { it.asleep > 60 }.associate { it.date to it.asleep.toDouble() }
        val walked = days.filter { it.steps > 200 }.associate { it.date to it.steps.toDouble() }
        val mood = entries.filter { it.kind == Measure.MOOD.name }.groupBy { day(it.at) }.mapValues { (_, l) -> mean(l.map { it.a }) }
        val water = entries.filter { it.kind == Measure.WATER.name }.groupBy { day(it.at) }.mapValues { (_, l) -> l.sumOf { it.a } }
        val out = ArrayList<Link>()
        // The days the diary was kept: a day with nothing written is only "no headache" if it was looked after.
        val began = symptoms.minOfOrNull { it.at }?.let { day(it) }
        val causes = listOf(Triple("sleep", slept, 0L), Triple("steps", walked, 0L), Triple("water", water, 0L))
        fun halves(m: Map<LocalDate, Double>): Double? = if (m.size < LEAST * 2) null else m.values.sorted().let { it[it.size / 2] }
        fun named(kind: String, v: Double) = when (kind) { "sleep" -> Sums.hours(v.toLong()) + " of sleep"; "steps" -> Sums.count(v.toLong() / 100 * 100) + " steps"; else -> Records.number(v / 1000) + " litres of water" }
        for ((kind, m, _) in causes) {
            val cut = halves(m) ?: continue
            val (low, high) = m.keys.partition { m.getValue(it) < cut }
            // How they felt.
            run {
                val a = low.mapNotNull { mood[it] }
                val b = high.mapNotNull { mood[it] }
                val t = sure(a, b)
                if (a.size >= LEAST && b.size >= LEAST && t > SURE) {
                    fun word(l: List<Double>) = Readings.MOODS[(mean(l).roundToInt() - 1).coerceIn(0, 4)].lowercase()
                    if (abs(mean(a) - mean(b)) >= 0.5) out += Link(if (mean(b) > mean(a)) "Calmer days had more " + (if (kind == "steps") "walking" else kind) else "Calmer days had less " + (if (kind == "steps") "walking" else kind), "Under " + named(kind, cut) + ": mostly " + word(a), "Over it: mostly " + word(b), t)
                }
            }
            // Each symptom.
            if (began != null)
                for ((name, l) in symptoms.groupBy { it.name }) {
                    val on = l.map { day(it.at) }.toSet()
                    if (on.size < 4) continue
                    val a = low.filter { it >= began }.map { if (it in on) 1.0 else 0.0 }
                    val b = high.filter { it >= began }.map { if (it in on) 1.0 else 0.0 }
                    if (a.size < LEAST || b.size < LEAST || abs(mean(a) - mean(b)) < 0.2) continue
                    val t = sure(a, b)
                    if (t > SURE) out += Link(name + (if (mean(a) > mean(b)) ": more often with less " else ": more often with more ") + (if (kind == "steps") "walking" else kind), "Under " + named(kind, cut) + ": " + a.sum().toInt() + " of " + a.size + " days", "Over it: " + b.sum().toInt() + " of " + b.size + " days", t)
                }
            // That night's sleep, after the day's walking.
            if (kind == "steps") {
                val a = low.mapNotNull { slept[it.plusDays(1)] }
                val b = high.mapNotNull { slept[it.plusDays(1)] }
                val t = sure(a, b)
                if (a.size >= LEAST && b.size >= LEAST && t > SURE && abs(mean(a) - mean(b)) >= 20) out += Link(if (mean(b) > mean(a)) "You sleep longer after walking more" else "You sleep less after walking more", "Under " + named(kind, cut) + ": " + Sums.hours(mean(a).toLong()) + " that night", "Over it: " + Sums.hours(mean(b).toLong()), t)
            }
        }
        return out.sortedByDescending { it.sure }
    }

    /** Each symptom of the last 30 days, for the doctor: how many days, how strong, and the worst. */
    fun summary(symptoms: List<Symptom>, today: LocalDate, zone: ZoneId): List<String> {
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        return symptoms.filter { day(it.at) > today.minusDays(30) }.groupBy { it.name }.toList().sortedByDescending { it.second.size }.map { (n, l) ->
            val d = l.map { day(it.at) }.distinct().size
            val worst = l.maxByOrNull { it.strength }!!
            n + ": on " + d + (if (d == 1) " day" else " days") + ", " + Records.number((mean(l.map { it.strength.toDouble() }) * 10).roundToInt() / 10.0) + " out of 10 on average, worst " + worst.strength + " on " + Records.date(day(worst.at).toString())
        }
    }

    /** The emergency card's lines, for the lock screen. */
    fun card(c: Card, k: Kept, name: String = ""): String =
        listOf(
                "Allergies" to c.allergies,
                "Conditions" to c.conditions,
                "Medicines" to k.medicines.filter { !it.stopped }.joinToString(", ") { it.name },
                "Blood group" to c.blood,
                "Ring" to listOf(c.who, c.phone).filter { it.isNotBlank() }.joinToString(", "),
                "" to c.more,
            )
            .filter { it.second.isNotBlank() }
            .joinToString("\n") { (if (it.first.isEmpty()) "" else it.first + ": ") + it.second }

    /** Days since something was given up, and what it would have cost by now. */
    fun quit(q: Quit, today: LocalDate): Pair<Long, Double>? {
        val d = runCatching { LocalDate.parse(q.since) }.getOrNull() ?: return null
        val days = java.time.temporal.ChronoUnit.DAYS.between(d, today)
        return if (days < 0) null else days to days * q.weekly / 7
    }
}
