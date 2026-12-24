// v2026.12.24
package art.kquinn.kuehealth

// Shared by KueHealth and KuePhone, the same in each bar the first line, so both show one step count.

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Some steps counted by one [source] between two times. */
data class Piece(val source: String, val start: Instant, val end: Instant, val count: Long)

/** Who an hour's steps were taken from. */
enum class By {
    NONE,
    BOTH,
    PHONE,
    WATCH,
}

/**
 * A day settled between its sources: the [total], what each counted, and what the phone added that the rest missed.
 * [hours] and [by]: the steps hour by hour and who counted them; [hours] is empty when the only count is one for the
 * day.
 */
data class Settled(
    val total: Long,
    val parts: Map<String, Long>,
    val phoneAdded: Long,
    val hours: List<Long> = emptyList(),
    val by: List<By> = emptyList(),
)

/**
 * One count from several. The same walk is counted by the watch AND the phone, so they are never added together. Each
 * hour is settled by itself: counts close to the highest agree, and their middle is taken; one far below means that
 * device wasn't on the person for that hour, so it is left out. A watch on the bedside table is filled in by the phone,
 * and a phone on the desk by the watch.
 */
object Consensus {
    /** The phone's own count, kept by Health Connect. */
    const val PHONE = "phone"
    /** The phone's own count, kept by Google Play services (the same feet as [PHONE], so never a second opinion). */
    const val PHONE_PLAY = "phone-play"

    /** Within a fifth of the highest is agreeing. */
    private const val CLOSE = 0.8
    private val LONG = Duration.ofMinutes(75).toMillis()
    private const val HOUR = 3_600_000L

    /**
     * Health Connect's names for steps counted by the phone itself: "android" before June 2026, a made-up one since.
     */
    fun isPhone(pkg: String) = pkg == "android" || pkg.startsWith("com.android.healthconnect.phone")

    /** One source's count for each hour, and the hours it only gave a lump for. */
    private class Kept(hours: Int) {
        val n = DoubleArray(hours)
        val lump = BooleanArray(hours)

        fun sum(r: IntRange) = r.sumOf { n[it] }
    }

    fun settle(pieces: List<Piece>, day: LocalDate, zone: ZoneId): Settled {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val hours = ((to - from + HOUR - 1) / HOUR).toInt() // 23 or 25 when the clocks change.
        val kept = HashMap<String, Kept>()
        // Hours that can only be compared together: a source gave one count across them (some apps share one a day).
        val joined = BooleanArray(hours)
        for (p in pieces) {
            val a = p.start.toEpochMilli()
            val b = p.end.toEpochMilli().coerceAtLeast(a + 1)
            if (b <= from || a >= to || p.count <= 0) continue
            val first = ((a.coerceAtLeast(from) - from) / HOUR).toInt()
            val last = ((b.coerceAtMost(to) - 1 - from) / HOUR).toInt()
            val mine = kept.getOrPut(p.source) { Kept(hours) }
            for (h in first..last) {
                val over = minOf(b, from + (h + 1) * HOUR) - maxOf(a, from + h * HOUR)
                mine.n[h] += p.count * over.toDouble() / (b - a)
                if (b - a > LONG) {
                    mine.lump[h] = true
                    if (h < last) joined[h] = true
                }
            }
        }
        var total = 0.0
        var added = 0.0
        var known = true
        val parts = LinkedHashMap<String, Double>()
        val shown = DoubleArray(hours)
        val by = Array(hours) { By.NONE }
        var h = 0
        while (h < hours) {
            var end = h
            while (joined[end]) end++
            val span = h..end
            val here = kept.toMutableMap()
            // The phone counted twice over is still one phone: whichever kept more.
            here.remove(PHONE_PLAY)?.let { play ->
                if (play.sum(span) > (here[PHONE]?.sum(span) ?: -1.0)) here[PHONE] = play
            }
            val sums = here.mapValues { it.value.sum(span) }
            for ((s, n) in sums) parts[s] = (parts[s] ?: 0.0) + n
            val top = sums.values.maxOrNull() ?: 0.0
            if (top > 0) {
                val agree = sums.filterValues { it >= top * CLOSE }
                val settled = agree.values.average()
                total += settled
                if (agree.keys == setOf(PHONE) && sums.size > 1)
                    added += settled - sums.filterKeys { it != PHONE }.values.max()
                val who = if (agree.keys == setOf(PHONE)) By.PHONE else if (PHONE in agree) By.BOTH else By.WATCH
                // A lump over several hours is laid out the way a source that kept the hours saw them.
                val shape =
                    if (h == end) here.getValue(agree.keys.first())
                    else
                        here
                            .filter { (s, k) -> sums.getValue(s) > 0 && span.none { k.lump[it] } }
                            .maxByOrNull { sums.getValue(it.key) }
                            ?.value
                if (shape == null) known = false
                else
                    for (i in span) if (shape.n[i] > 0) {
                        shown[i] = settled * shape.n[i] / shape.sum(span)
                        by[i] = who
                    }
            }
            h = end + 1
        }
        return Settled(
            Math.round(total),
            parts.mapValues { Math.round(it.value) }.filterValues { it > 0 },
            Math.round(added),
            if (known && total > 0) shown.map { Math.round(it) } else emptyList(),
            if (known && total > 0) by.toList() else emptyList(),
        )
    }

    /**
     * How far the settled steps went. The watch's own distance when its count stands; otherwise stretched or shrunk to
     * match; on a day it has none, the week's usual step length ([stride], metres).
     */
    fun metres(settled: Long, steps: Long, metres: Double, stride: Double?): Double =
        when {
            settled == steps -> metres
            steps > 0 && metres / steps in SANE -> metres * settled / steps
            stride != null && stride in SANE -> settled * stride
            else -> metres
        }

    /** A believable step length. */
    private val SANE = 0.3..1.5
}
