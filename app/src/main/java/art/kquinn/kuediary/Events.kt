// v2026.12.27
package art.kquinn.kuediary

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.TreeSet

/** How often an event comes round. */
enum class Freq {
    NONE,
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY,
}

/**
 * One entry in the diary. Times are milliseconds since 1970 (UTC). An all-day event starts at midnight UTC on its first
 * day and ends at midnight UTC after its last (as Android's own calendar keeps them), so it is the same day everywhere.
 * [skips]: starts of single times of a repeating event that were taken off. [deleted]: kept as a marker so a sync knows
 * it went. [sequence]: an invite's version (a later one replaces an earlier). Pure Kotlin, tested on a computer.
 */
data class Event(
    val uid: String,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    val place: String = "",
    val notes: String = "",
    val freq: Freq = Freq.NONE,
    val interval: Int = 1,
    /** The last a repeat may start (ms), or 0 for no end. */
    val until: Long = 0L,
    /** How many times it comes round in all, or 0 for no count. */
    val count: Int = 0,
    val skips: Set<Long> = emptySet(),
    /** Minutes before to be reminded, or -1 for none. */
    val reminder: Int = -1,
    /** Who sent it, when it came as an invite. */
    val organizer: String = "",
    val sequence: Int = 0,
    val updated: Long = 0L,
    val deleted: Boolean = false,
) {
    val repeats: Boolean
        get() = freq != Freq.NONE

    val length: Long
        get() = (end - start).coerceAtLeast(0L)
}

/** One time an event happens: the event, and this time's start and end. */
data class Occurrence(val event: Event, val start: Long, val end: Long)

object Events {
    private const val DAY = 86_400_000L

    /** The zone an event's times are counted in when it repeats: UTC for all-day, else [zone]. */
    private fun zoneOf(e: Event, zone: ZoneId): ZoneId = if (e.allDay) ZoneOffset.UTC else zone

    /** The [n]th start of [e] after its first (0 is the first), counted in its zone so 9 o'clock stays 9 o'clock. */
    private fun nth(e: Event, n: Int, zone: ZoneId): Long {
        val first = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.start), zoneOf(e, zone))
        val k = n.toLong() * e.interval.coerceAtLeast(1)
        val t =
            when (e.freq) {
                Freq.NONE -> first
                Freq.DAILY -> first.plusDays(k)
                Freq.WEEKLY -> first.plusWeeks(k)
                Freq.MONTHLY -> first.plusMonths(k)
                Freq.YEARLY -> first.plusYears(k)
            }
        return t.toInstant().toEpochMilli()
    }

    /** Every time any of [events] happens between [from] and [to] (ms), in start order. */
    fun between(
        events: Collection<Event>,
        from: Long,
        to: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Occurrence> {
        val out = ArrayList<Occurrence>()
        for (e in events) {
            if (e.deleted) continue
            if (!e.repeats) {
                if (e.start < to && maxOf(e.end, e.start + 1) > from) out += Occurrence(e, e.start, e.end)
                continue
            }
            var n = 0
            while (n < 20_000) {
                if (e.count > 0 && n >= e.count) break
                val s = nth(e, n, zone)
                if (e.until > 0 && s > e.until) break
                if (s >= to) break
                val en = s + e.length
                if (maxOf(en, s + 1) > from && s !in e.skips) out += Occurrence(e, s, en)
                n++
            }
        }
        return out.sortedWith(compareBy({ it.start }, { !it.event.allDay }, { it.event.title }))
    }

    /** The start and end (ms) of [day] in [zone]. */
    fun dayRange(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> =
        day.atStartOfDay(zone).toInstant().toEpochMilli() to
            day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** What happens on [day]: timed times that touch it, and all-day ones whose days include it. */
    fun on(events: Collection<Event>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Occurrence> {
        val (from, to) = dayRange(day, zone)
        val utc = day.toEpochDay() * DAY
        return between(events, minOf(from, utc), maxOf(to, utc + DAY), zone).filter { o ->
            if (o.event.allDay) o.start <= utc && o.end > utc else o.start < to && maxOf(o.end, o.start + 1) > from
        }
    }

    /** The days from [from] to [to] that something starts on, with [also] among them, in order. */
    fun stops(
        events: Collection<Event>,
        from: LocalDate,
        to: LocalDate,
        also: Set<LocalDate>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LocalDate> {
        val out = TreeSet(also)
        for (o in between(events, dayRange(from, zone).first - DAY, dayRange(to, zone).second + DAY, zone)) {
            val d = if (o.event.allDay) days(o).first else Instant.ofEpochMilli(o.start).atZone(zone).toLocalDate()
            if (d in from..to) out += d
        }
        return out.toList()
    }

    /** An all-day event's first day and last day. */
    fun days(o: Occurrence): Pair<LocalDate, LocalDate> =
        LocalDate.ofEpochDay(Math.floorDiv(o.start, DAY)) to
            LocalDate.ofEpochDay(Math.floorDiv(maxOf(o.end - 1, o.start), DAY))

    /** Midnight UTC of [day], as all-day events keep it. */
    fun utcDay(day: LocalDate): Long = day.toEpochDay() * DAY

    private fun plain(s: String): String = s.replace('\u2019', '\'').trim().replace(Regex("\\s+"), " ").lowercase()

    private fun sameOrBlank(a: String, b: String): Boolean = a.isBlank() || b.isBlank() || plain(a) == plain(b)

    /** An all-day entry that comes round every year with no set number of times: a birthday or an anniversary. */
    private fun yearlyDay(e: Event): Boolean = e.allDay && e.freq == Freq.YEARLY && e.interval == 1 && e.count == 0

    /**
     * Whether [a] and [b] are the same entry kept twice under two ids: same name, time, length and repeat, and nothing
     * in the place, sender or notes that disagrees. A yearly day may have begun in different years and have other
     * notes.
     */
    fun twins(a: Event, b: Event): Boolean {
        if (a.uid == b.uid || a.deleted || b.deleted) return false
        if (plain(a.title) != plain(b.title) || a.allDay != b.allDay || a.length != b.length) return false
        if (a.freq != b.freq || a.interval != b.interval || a.until != b.until || a.count != b.count) return false
        if (!sameOrBlank(a.place, b.place) || !sameOrBlank(a.organizer, b.organizer)) return false
        if (yearlyDay(a)) {
            val x = LocalDate.ofEpochDay(Math.floorDiv(a.start, DAY))
            val y = LocalDate.ofEpochDay(Math.floorDiv(b.start, DAY))
            return x.month == y.month && x.dayOfMonth == y.dayOfMonth
        }
        return a.start == b.start && sameOrBlank(a.notes, b.notes)
    }

    /** [a] and its twin [b] as one, under [a]'s id. [a] starts no later than [b]. */
    private fun join(a: Event, b: Event, now: Long): Event =
        a.copy(
            place = a.place.ifBlank { b.place },
            organizer = a.organizer.ifBlank { b.organizer },
            notes = if (sameOrBlank(a.notes, b.notes)) a.notes.ifBlank { b.notes } else a.notes + "\n" + b.notes,
            // A time stays off only where neither of the two showed it.
            skips = a.skips.filter { it < b.start || it in b.skips }.toSet(),
            reminder = listOf(a.reminder, b.reminder).filter { it >= 0 }.minOrNull() ?: -1,
            sequence = maxOf(a.sequence, b.sequence),
            updated = now,
        )

    private val OLD_NAME = Regex("^artist'?s? date(?::\\s*|\\s*$)", RegexOption.IGNORE_CASE)

    /** Entries put in by the journal's old habits lose the name those had, and keep what they are. */
    fun renamed(have: Map<String, Event>, now: Long = System.currentTimeMillis()): Map<String, Event> =
        have.mapValues { (_, e) ->
            val title = OLD_NAME.replace(e.title, "")
            if (title == e.title) e else e.copy(title = title.ifBlank { "Something for me" }, updated = now)
        }

    /** [have] with each entry kept twice made one: the earliest stays, its twins are marked as taken off. */
    fun tidy(have: Map<String, Event>, now: Long = System.currentTimeMillis()): Map<String, Event> {
        val out = LinkedHashMap(have)
        for (group in have.values.filter { !it.deleted }.groupBy { plain(it.title) }.values) {
            if (group.size < 2) continue
            val kept = ArrayList<Event>()
            for (e in group.sortedWith(compareBy({ it.start }, { it.uid }))) {
                val i = kept.indexOfFirst { twins(it, e) }
                if (i < 0) {
                    kept += e
                    continue
                }
                kept[i] = join(kept[i], e, now)
                out[kept[i].uid] = kept[i]
                out[e.uid] = e.copy(deleted = true, updated = now)
            }
        }
        return out
    }

    /**
     * [incoming] put into [have]: a new one goes in; one already there (by uid) is replaced only when it is as new or
     * newer (a later invite, or changed later); a cancelled one comes out. Gives back the diary after, and what
     * happened.
     */
    fun merge(have: Map<String, Event>, incoming: Event, cancel: Boolean = false): Pair<Map<String, Event>, String> {
        val old = have[incoming.uid]
        if (cancel) {
            if (old == null || old.deleted) return have to "not in the diary"
            return (have +
                (incoming.uid to old.copy(deleted = true, updated = maxOf(incoming.updated, old.updated + 1)))) to
                "taken off"
        }
        if (old == null) return (have + (incoming.uid to incoming)) to "added"
        val newer =
            incoming.sequence > old.sequence || (incoming.sequence == old.sequence && incoming.updated >= old.updated)
        if (!newer) return have to "already up to date"
        // A reminder chosen here is kept over an invite's own.
        val keepReminder = if (incoming.reminder < 0) old.reminder else incoming.reminder
        return (have + (incoming.uid to incoming.copy(reminder = keepReminder, deleted = false))) to "updated"
    }
}
