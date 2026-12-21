package art.kquinn.kuediary

// v0.1 (21 December 2026): the first KueDiary. Kevin: "Id like to pull on our own diary tbh instead of Google ... needs a
// back up and be syncable ... if someone sends a calendar invite to me from either iOS or Google my app would read it and
// place it."

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** How often an event comes round. */
enum class Freq { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

/**
 * One entry in the diary. Times are milliseconds since 1970 (UTC). An all-day event starts at midnight UTC on its first
 * day and ends at midnight UTC after its last (as Android's own calendar keeps them), so it is the same day everywhere.
 * [skips]: starts of single times of a repeating event that were taken off. [deleted]: kept as a marker so a sync knows it
 * went. [sequence]: an invite's version (a later one replaces an earlier). Pure Kotlin, tested on a computer.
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
    val repeats: Boolean get() = freq != Freq.NONE
    val length: Long get() = (end - start).coerceAtLeast(0L)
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
        val t = when (e.freq) {
            Freq.NONE -> first
            Freq.DAILY -> first.plusDays(k)
            Freq.WEEKLY -> first.plusWeeks(k)
            Freq.MONTHLY -> first.plusMonths(k)
            Freq.YEARLY -> first.plusYears(k)
        }
        return t.toInstant().toEpochMilli()
    }

    /** Every time any of [events] happens between [from] and [to] (ms), in start order. */
    fun between(events: Collection<Event>, from: Long, to: Long, zone: ZoneId = ZoneId.systemDefault()): List<Occurrence> {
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
        day.atStartOfDay(zone).toInstant().toEpochMilli() to day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** What happens on [day]: timed times that touch it, and all-day ones whose days include it. */
    fun on(events: Collection<Event>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Occurrence> {
        val (from, to) = dayRange(day, zone)
        val utc = day.toEpochDay() * DAY
        return between(events, minOf(from, utc), maxOf(to, utc + DAY), zone).filter { o ->
            if (o.event.allDay) o.start <= utc && o.end > utc else o.start < to && maxOf(o.end, o.start + 1) > from
        }
    }

    /** An all-day event's first day and last day. */
    fun days(o: Occurrence): Pair<LocalDate, LocalDate> =
        LocalDate.ofEpochDay(Math.floorDiv(o.start, DAY)) to LocalDate.ofEpochDay(Math.floorDiv(maxOf(o.end - 1, o.start), DAY))

    /** Midnight UTC of [day], as all-day events keep it. */
    fun utcDay(day: LocalDate): Long = day.toEpochDay() * DAY

    /**
     * [incoming] put into [have]: a new one goes in; one already there (by uid) is replaced only when it is as new or newer
     * (a later invite, or changed later); a cancelled one comes out. Gives back the diary after, and what happened.
     */
    fun merge(have: Map<String, Event>, incoming: Event, cancel: Boolean = false): Pair<Map<String, Event>, String> {
        val old = have[incoming.uid]
        if (cancel) {
            if (old == null || old.deleted) return have to "not in the diary"
            return (have + (incoming.uid to old.copy(deleted = true, updated = maxOf(incoming.updated, old.updated + 1)))) to "taken off"
        }
        if (old == null) return (have + (incoming.uid to incoming)) to "added"
        val newer = incoming.sequence > old.sequence || (incoming.sequence == old.sequence && incoming.updated >= old.updated)
        if (!newer) return have to "already up to date"
        // A reminder chosen here is kept over an invite's own.
        val keepReminder = if (incoming.reminder < 0) old.reminder else incoming.reminder
        return (have + (incoming.uid to incoming.copy(reminder = keepReminder, deleted = false))) to "updated"
    }
}
