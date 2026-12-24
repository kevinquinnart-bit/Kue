// v2026.12.24
package art.kquinn.kuehealth

// Periods, pregnancy and menopause. The sums and words here; the page is WomenPage.kt. The ranges are the NHS's:
// cycles of 21 to 35 days, periods of 2 to 7, ovulation 10 to 16 days before the next period, pregnancy counted from
// the first day of the last period, menopause once there has been no period for 12 months.

import java.time.LocalDate
import java.time.Period as Span
import java.time.temporal.ChronoUnit

/**
 * One period. [end] is empty while it is still going, or when nobody said. [source]: the app it came from, else empty.
 */
data class Period(val id: String, val start: String, val end: String = "", val source: String = "")

/** What was noted on a day. [flow]: 0 nothing said, 1 spotting, 2 light, 3 medium, 4 heavy. */
data class DayNote(val flow: Int = 0, val signs: List<String> = emptyList())

/**
 * [stage]: "periods", "pregnancy" or "menopause". [gone]: starts of shared periods taken off here, so they don't
 * return.
 */
data class Women(
    val stage: String = "periods",
    val periods: List<Period> = emptyList(),
    val days: Map<String, DayNote> = emptyMap(),
    val gone: List<String> = emptyList(),
    val due: String = "",
) {
    val empty
        get() = periods.isEmpty() && days.isEmpty() && due.isEmpty()

    val pregnant
        get() = stage == "pregnancy" && due.isNotEmpty()
}

/**
 * When the next period is expected: the likeliest [day], and the days it could fall between. [known]: from real cycles,
 * not the usual 28.
 */
data class Next(val day: LocalDate, val from: LocalDate, val to: LocalDate, val known: Boolean)

object Cycle {
    val FLOWS = listOf("Spotting", "Light", "Medium", "Heavy")
    val SIGNS =
        listOf(
            "Cramps",
            "Headache",
            "Tired",
            "Bloated",
            "Low mood",
            "Irritable",
            "Back pain",
            "Sore breasts",
            "Spots",
            "Poor sleep",
        )
    val LATER =
        listOf(
            "Hot flushes",
            "Night sweats",
            "Poor sleep",
            "Low mood",
            "Anxious",
            "Brain fog",
            "Aching joints",
            "Headache",
            "Dryness",
            "Pounding heart",
        )

    /** After this many days with no end given, a period is taken as over. */
    private const val OPEN = 10

    private fun d(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    private fun days(a: LocalDate, b: LocalDate) = ChronoUnit.DAYS.between(a, b).toInt()

    fun sorted(list: List<Period>): List<Period> = list.filter { d(it.start) != null }.sortedBy { it.start }

    /** How long a period usually lasts, from those with an end; five days until there are any. */
    fun usualDays(list: List<Period>): Int =
        list
            .mapNotNull { p ->
                val a = d(p.start)
                val b = d(p.end)
                if (a == null || b == null) null else days(a, b) + 1
            }
            .takeLast(6)
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.let { Math.round(it).toInt() } ?: 5

    /** The last day of [p] as far as is known: today while it is going; a guess once an unfinished one is old. */
    fun endOf(p: Period, list: List<Period>, today: LocalDate): LocalDate {
        val a = d(p.start) ?: return today
        d(p.end)?.let {
            return maxOf(it, a)
        }
        return if (days(a, today) < OPEN) maxOf(today, a) else a.plusDays(usualDays(list) - 1L)
    }

    /** The period [day] falls in. */
    fun on(list: List<Period>, day: LocalDate, today: LocalDate): Period? = list.firstOrNull { p ->
        d(p.start)?.let { !day.isBefore(it) && !day.isAfter(endOf(p, list, today)) } == true
    }

    /**
     * Days from the first day of each period to the first day of the next, with the day each began. Gaps over 90 days
     * are a missed note, a pregnancy or a pause, not a cycle.
     */
    fun lengths(list: List<Period>): List<Pair<LocalDate, Int>> =
        sorted(list).mapNotNull { d(it.start) }.zipWithNext { a, b -> a to days(a, b) }.filter { it.second in 15..90 }

    /** The usual cycle: the middle one of the last six. */
    fun usual(list: List<Period>): Int? =
        lengths(list)
            .takeLast(6)
            .map { it.second }
            .sorted()
            .takeIf { it.isNotEmpty() }
            ?.let { l ->
                if (l.size % 2 == 1) l[l.size / 2] else Math.round((l[l.size / 2 - 1] + l[l.size / 2]) / 2.0).toInt()
            }

    fun next(list: List<Period>): Next? {
        val last = sorted(list).lastOrNull()?.let { d(it.start) } ?: return null
        val real = lengths(list).takeLast(6).map { it.second }
        val n = usual(list) ?: 28
        val day = last.plusDays(n.toLong())
        if (real.size < 2) return Next(day, day.minusDays(3), day.plusDays(3), real.isNotEmpty())
        // Never surer than two days either way.
        return Next(
            day,
            minOf(last.plusDays(real.min().toLong()), day.minusDays(2)),
            maxOf(last.plusDays(real.max().toLong()), day.plusDays(2)),
            true,
        )
    }

    /**
     * Ovulation, usually 10 to 16 days before the next period. Only with three cycles that keep within a week of each
     * other.
     */
    fun ovulation(list: List<Period>): Pair<LocalDate, LocalDate>? {
        val real = lengths(list).takeLast(6).map { it.second }
        if (real.size < 3 || real.max() - real.min() > 7) return null
        return next(list)?.let { it.day.minusDays(16) to it.day.minusDays(10) }
    }

    /** "Day 12 of your cycle", "Period, day 2", "3 days later than usual". */
    fun now(list: List<Period>, today: LocalDate): String {
        val start = sorted(list).lastOrNull { it.start <= today.toString() }?.let { d(it.start) } ?: return ""
        if (on(list, today, today) != null) return "Period, day " + (days(start, today) + 1)
        val n = next(list)
        val late = if (n != null && n.known) days(n.to, today) else 0
        return if (late > 0) "$late " + (if (late == 1) "day" else "days") + " later than usual"
        else "Day " + (days(start, today) + 1) + " of your cycle"
    }

    /** Worth telling a doctor about; null when there's nothing to say. Never a diagnosis. */
    fun worth(list: List<Period>): String? {
        val real = lengths(list).takeLast(6).map { it.second }
        val long =
            sorted(list).takeLast(3).count { p ->
                val a = d(p.start)
                val b = d(p.end)
                a != null && b != null && days(a, b) + 1 > 7
            }
        return when {
            real.size >= 3 && real.average() < 21 ->
                "Your cycles are averaging under 21 days. 21 to 35 is the usual range, so it's worth telling your doctor."
            real.size >= 3 && real.average() > 35 ->
                "Your cycles are averaging over 35 days. 21 to 35 is the usual range, so it's worth telling your doctor."
            long >= 2 -> "Your last periods went on longer than 7 days. That's worth telling your doctor."
            else -> null
        }
    }

    /** A period began on [day]. Near one already there, that one is stretched instead of adding a second. */
    fun started(list: List<Period>, day: LocalDate, today: LocalDate, id: String): List<Period> {
        if (day.isAfter(today) || on(list, day, today) != null) return list
        val after = sorted(list).firstOrNull { it.start > day.toString() }
        if (after != null && days(day, d(after.start)!!) <= 5)
            return list.map { if (it.id == after.id) it.copy(start = day.toString()) else it }
        // One from a while back has finished: its usual length is filled in, to be put right with a tap.
        val end =
            if (days(day, today) < OPEN && after == null) ""
            else
                day.plusDays(usualDays(list) - 1L)
                    .let { if (after != null) minOf(it, d(after.start)!!.minusDays(1)) else it }
                    .toString()
        return sorted(list + Period(id, day.toString(), end))
    }

    /** The period that could have run to [day]: the newest begun in the two weeks before it. */
    fun reaching(list: List<Period>, day: LocalDate): Period? =
        sorted(list).lastOrNull { it.start <= day.toString() }?.takeIf { days(d(it.start)!!, day) < 15 }

    fun finished(list: List<Period>, day: LocalDate): List<Period> =
        reaching(list, day)?.let { p -> list.map { if (it.id == p.id) it.copy(end = day.toString()) else it } } ?: list

    /** Takes a period off, remembering a shared one so it doesn't come straight back. */
    fun without(w: Women, p: Period): Women =
        w.copy(
            periods = w.periods.filterNot { it.id == p.id },
            gone = if (p.source.isEmpty()) w.gone else (w.gone + p.id).distinct(),
        )

    /** Periods shared by another app, added where nothing here covers them already. What was typed here always wins. */
    fun merge(w: Women, shared: List<Period>, flows: Map<String, Int>, today: LocalDate): Women {
        var list = w.periods
        for (p in sorted(shared)) {
            if (p.id in w.gone) continue
            val old = list.firstOrNull { it.id == p.id }
            if (old != null) {
                if (old.source.isNotEmpty() && old.end < p.end)
                    list = list.map { if (it.id == p.id) it.copy(end = p.end) else it }
                continue
            }
            val a = d(p.start)!!
            val b = d(p.end) ?: a
            if (list.any { q -> d(q.start)!!.minusDays(2) <= b && endOf(q, list, today).plusDays(2) >= a }) continue
            list = list + p
        }
        val notes = w.days.toMutableMap()
        for ((day, f) in flows) if (f > 0 && (notes[day]?.flow ?: 0) == 0)
            notes[day] = (notes[day] ?: DayNote()).copy(flow = f)
        return w.copy(periods = sorted(list), days = notes)
    }

    /**
     * Days with bleeding made into periods, for apps that share only how heavy each day was. Two days' gap is still one
     * period.
     */
    fun fromFlows(flows: Map<String, Int>, source: String): List<Period> {
        val out = ArrayList<Period>()
        for (x in flows.filterValues { it >= 2 }.keys.mapNotNull { d(it) }.sorted()) {
            val last = out.lastOrNull()
            if (last != null && days(d(last.end)!!, x) <= 3) out[out.lastIndex] = last.copy(end = x.toString())
            else out += Period("shared|$x", x.toString(), x.toString(), source)
        }
        return out
    }

    /** Sets a day's note; an empty one is taken away. */
    fun note(w: Women, day: LocalDate, n: DayNote): Women =
        w.copy(days = if (n == DayNote()) w.days - day.toString() else w.days + (day.toString() to n))

    /** What was noted in the last [span] days and on how many of them, the most first. */
    fun counted(w: Women, today: LocalDate, span: Long): List<Pair<String, Int>> =
        w.days
            .filterKeys { it > today.minusDays(span).toString() && it <= today.toString() }
            .values
            .flatMap { it.signs }
            .groupingBy { it }
            .eachCount()
            .toList()
            .sortedWith(compareBy({ -it.second }, { it.first }))

    // Pregnancy

    /** Due 280 days after the first day of the last period, moved by however much the usual cycle differs from 28. */
    fun due(lastPeriod: LocalDate, cycle: Int = 28): LocalDate =
        lastPeriod.plusDays(280L + (cycle - 28).coerceIn(-7, 14))

    /** Weeks and days along; null when the date can't be right. */
    fun along(due: String, today: LocalDate): Pair<Int, Int>? =
        d(due)?.let { 280 - days(today, it) }?.takeIf { it in 0..308 }?.let { it / 7 to it % 7 }

    fun alongWords(due: String, today: LocalDate): String =
        along(due, today)?.let { (w, x) ->
            "$w " + (if (w == 1) "week" else "weeks") + if (x == 0) "" else " and $x " + if (x == 1) "day" else "days"
        } ?: ""

    fun third(weeks: Int): String =
        if (weeks < 13) "First trimester" else if (weeks < 28) "Second trimester" else "Third trimester"

    // Menopause

    fun last(w: Women): LocalDate? = sorted(w.periods).lastOrNull()?.let { d(it.start) }

    /** "5 months", "1 year and 2 months", "12 days". */
    fun since(from: LocalDate, today: LocalDate): String {
        val s = Span.between(from, today)
        fun n(x: Int, w: String) = "$x $w" + if (x == 1) "" else "s"
        return when {
            s.years > 0 -> n(s.years, "year") + if (s.months > 0) " and " + n(s.months, "month") else ""
            s.months > 0 -> n(s.months, "month")
            else -> n(s.days, "day")
        }
    }

    fun reached(w: Women, today: LocalDate): Boolean = last(w)?.let { !it.plusYears(1).isAfter(today) } == true

    /**
     * Bleeding, even spotting, noted after a year or more with no period: always one for the doctor. The day, or null.
     */
    fun bledAfter(w: Women): LocalDate? {
        val starts = sorted(w.periods).mapNotNull { d(it.start) }
        // Several periods since the gap means they came back (after a baby, say), which isn't this.
        starts
            .takeLast(3)
            .zipWithNext()
            .lastOrNull { (a, b) -> !a.plusYears(1).isAfter(b) }
            ?.let {
                return it.second
            }
        val last = starts.lastOrNull() ?: return null
        return w.days
            .filterValues { it.flow > 0 }
            .keys
            .mapNotNull { d(it) }
            .filter { !last.plusYears(1).isAfter(it) }
            .minOrNull()
    }

    /** For the doctor's summary: plain lines, or none. */
    fun summary(w: Women, today: LocalDate): List<String> {
        val out = ArrayList<String>()
        if (w.pregnant)
            out += "Pregnant: " + alongWords(w.due, today).ifEmpty { "date to check" } + ", due " + Records.date(w.due)
        last(w)?.let { out += "Last period began " + Records.date(it.toString()) }
        if (w.stage == "periods") {
            val real = lengths(w.periods).takeLast(6).map { it.second }
            if (real.isNotEmpty())
                out +=
                    "Cycle: " +
                        usual(w.periods) +
                        " days usually" +
                        if (real.size > 1) ", from " + real.min() + " to " + real.max() + " over the last " + real.size
                        else ""
            if (w.periods.any { it.end.isNotEmpty() }) out += "Period: " + usualDays(w.periods) + " days usually"
        }
        if (w.stage == "menopause")
            bledAfter(w)?.let {
                out += "Bleeding after a year or more without a period, on " + Records.date(it.toString())
            }
        counted(w, today, 90).take(6).let { l ->
            if (l.isNotEmpty())
                out +=
                    "Noted in the last 90 days: " +
                        l.joinToString(", ") {
                            it.first.lowercase() + " (" + it.second + (if (it.second == 1) " day)" else " days)")
                        }
        }
        return out
    }
}
