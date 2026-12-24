// v2026.12.24
package art.kquinn.kuehealth

// Body age worked out here, in the open (the watch's app has one, but doesn't share it or say how).

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.ln

/**
 * One thing that moves it. [years]: older (+) or younger (-); null when there isn't enough yet. [place]: 0 poor to 1
 * good.
 */
data class Factor(val name: String, val shown: String, val years: Double?, val line: String, val place: Float)

data class Aged(val age: Double, val years: Double, val factors: List<Factor>, val help: String?)

/**
 * "Effective age" (Spiegelhalter, BMC Medical Informatics 2016): the yearly risk of dying goes up about 9% with each
 * birthday, so a habit linked to a 9% higher risk counts as a year. Each habit is set beside a middling one, from:
 * steps, Ding et al, Lancet Public Health 2025; sleep length, Yin et al, J Am Heart Assoc 2017; sleep regularity,
 * Windred et al, Sleep 2023; resting heart rate, Zhang et al, CMAJ 2016. OURS, not theirs: only half of each link is
 * counted (these studies show patterns, not proof), no one thing moves it more than 3 years, the points between the
 * studies' figures are joined by straight lines, and the regularity figures are placed on the score by its quarters.
 */
object BodyAge {
    private val YEAR = ln(1.09)
    private const val HALF = 0.5
    private const val MOST = 3.0

    /** Risk at each number of steps, 2,000 being 1. */
    private val STEPS = listOf(2000.0 to 1.0, 4000.0 to 0.64, 7000.0 to 0.53, 10000.0 to 0.52)
    /** Risk at each regularity score, the least regular fifth being 1. */
    private val REGULAR = listOf(70.0 to 1.0, 76.0 to 0.80, 81.0 to 0.68, 88.0 to 0.52)
    const val MID_STEPS = 5000.0
    private const val MID_REGULAR = 81.0
    private const val MID_HEART = 70.0

    private fun on(line: List<Pair<Double, Double>>, x: Double): Double {
        if (x <= line.first().first) return line.first().second
        if (x >= line.last().first) return line.last().second
        val i = line.indexOfLast { it.first <= x }
        val (a, ra) = line[i]
        val (b, rb) = line[i + 1]
        return ra + (rb - ra) * (x - a) / (b - a)
    }

    private fun years(risk: Double) = (ln(risk) / YEAR * HALF).coerceIn(-MOST, MOST)

    fun steps(n: Double) = years(on(STEPS, n) / on(STEPS, MID_STEPS))

    /** 7 to 8 hours costs nothing; 6% for each hour under, 13% for each over. */
    fun sleep(hours: Double) =
        years(if (hours < 7) Math.pow(1.06, 7 - hours) else if (hours > 8) Math.pow(1.13, hours - 8) else 1.0)

    /**
     * The study's wristbands also saw naps and waking in the night, which our scores miss, so 5 is taken off ours (a
     * guess, on the cautious side).
     */
    fun regular(score: Double) = years(on(REGULAR, score - 5) / on(REGULAR, MID_REGULAR))

    fun heart(bpm: Double) = years(Math.pow(1.09, (bpm - MID_HEART) / 10))

    /**
     * How alike one night is to the next (0 to 100): the share of the day spent in the same state, asleep or awake, as
     * at the same time the day before. Nights next to each other only; null with fewer than three such pairs.
     */
    fun regularity(nights: List<Night>, zone: ZoneId): Double? {
        val by = nights.filter { it.asleep > 0 }.associateBy { it.date }
        fun span(n: Night): Pair<Long, Long> {
            val noon = n.date.minusDays(1).atTime(12, 0).atZone(zone).toInstant()
            return Duration.between(noon, n.start).toMinutes().coerceIn(0, 1440) to
                Duration.between(noon, n.end).toMinutes().coerceIn(0, 1440)
        }
        val pairs = by.keys.mapNotNull { d -> by[d.plusDays(1)]?.let { span(by.getValue(d)) to span(it) } }
        if (pairs.size < 3) return null
        return pairs
            .map { (a, b) ->
                val both = (minOf(a.second, b.second) - maxOf(a.first, b.first)).coerceAtLeast(0)
                val differ = (a.second - a.first) + (b.second - b.first) - 2 * both
                -100 + 200 * (1440 - differ) / 1440.0
            }
            .average()
            .coerceIn(0.0, 100.0)
    }

    fun ageOn(born: String, today: LocalDate): Double? = runCatching {
        ChronoUnit.DAYS.between(LocalDate.parse(born), today) / 365.25
    }
        .getOrNull()
        ?.takeIf { it in 18.0..110.0 }

    /** [days] and [nights]: the last month, today left out. Null until there is something to go on. */
    fun work(age: Double, days: List<Day>, nights: List<Night>, resting: Double?, zone: ZoneId): Aged? {
        val walked = days.filter { it.steps > 0 }
        val steps = walked.takeIf { it.size >= 3 }?.map { it.steps.toDouble() }?.average()
        val slept = nights.filter { it.asleep > 0 }.takeIf { it.size >= 3 }?.map { it.asleep / 60.0 }?.average()
        val score = regularity(nights, zone)
        val few = "Needs a few more days"
        val factors =
            listOf(
                Factor(
                    "Steps",
                    steps?.let { Sums.count(it.toLong()) + " a day" } ?: "",
                    steps?.let(::steps),
                    if (steps == null) few
                    else if (steps >= 7000) "At or past 7,000, where most of the good is done."
                    else "The good builds quickly up to about 7,000 a day.",
                    ((steps ?: 0.0) / 10000).toFloat().coerceIn(0f, 1f),
                ),
                Factor(
                    "Sleep length",
                    slept?.let { Sums.hours(Math.round(it * 60)) + " a night" } ?: "",
                    slept?.let(::sleep),
                    if (slept == null) "Needs a few more nights"
                    else if (slept < 7) "Under the 7 to 8 hours linked to the lowest risk."
                    else if (slept > 8) "Over the 7 to 8 hours linked to the lowest risk."
                    else "Inside the 7 to 8 hours linked to the lowest risk.",
                    slept?.let { (1 - Math.abs(it - 7.5) / 4).toFloat().coerceIn(0f, 1f) } ?: 0f,
                ),
                Factor(
                    "Sleep regularity",
                    score?.let {
                        if (it >= 86) "Very regular"
                        else if (it >= 78) "Fairly regular" else if (it >= 70) "A bit irregular" else "Irregular"
                    } ?: "",
                    score?.let(::regular),
                    if (score == null) "Needs four nights in a row"
                    else if (score >= 78) "You sleep at much the same times each night."
                    else "Going to bed and getting up at steadier times helps most here.",
                    score?.let { ((it - 50) / 45).toFloat().coerceIn(0f, 1f) } ?: 0f,
                ),
                Factor(
                    "Resting heart rate",
                    resting?.let { Math.round(it).toString() + " bpm" } ?: "",
                    resting?.let(::heart),
                    if (resting == null) "No app is sharing this yet"
                    else if (resting <= MID_HEART) "Lower is better, within reason."
                    else "Walking and fitness bring it down over weeks.",
                    resting?.let { ((100 - it) / 50).toFloat().coerceIn(0f, 1f) } ?: 0f,
                ),
            )
        val known = factors.filter { it.years != null }
        if (known.isEmpty()) return null
        val total = known.sumOf { it.years ?: 0.0 }
        return Aged(age + total, total, factors, help(steps, slept, score))
    }

    /** The one change that would take the most off. */
    private fun help(steps: Double?, slept: Double?, score: Double?): String? =
        listOfNotNull(
                steps?.takeIf { it < 7000 }?.let { (steps(it) - steps(it + 1000)) to "another 1,000 steps a day" },
                slept
                    ?.takeIf { it < 7 }
                    ?.let { (sleep(it) - sleep(minOf(it + 0.5, 7.0))) to "half an hour more sleep" },
                score?.takeIf { it < 86 }?.let { (regular(it) - regular(it + 5)) to "steadier bed times" },
            )
            .filter { it.first >= 0.1 }
            .maxByOrNull { it.first }
            ?.let { "What would help most: " + it.second + ", about " + "%.1f".format(it.first) + " years." }

    /** "+0.9 years", "-0.3 years", "0 years". */
    fun words(years: Double): String =
        "%.1f".format(Math.abs(years)).let {
            if (it == "0.0") "0 years" else (if (years > 0) "+" else "-") + it + " years"
        }
}
