// v2026.12.31
package art.kquinn.kuediary

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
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
    /** More reminders beside [reminder], minutes before. */
    val also: List<Int> = emptyList(),
    /** The diary it is in ([Shelf]), or "" for the person's own. */
    val book: String = "",
    /** A colour of its own, or 0 for its diary's. */
    val colour: Int = 0,
    /** Every week: the days it is on (1 is Monday), or none for the day it starts on. */
    val days: Set<Int> = emptySet(),
    /** Every month: which one of its weekday it is on (1 to 4, or -1 for the last), or 0 for the same date. */
    val week: Int = 0,
    /** The time zone its times are said in, or "" for the phone's. */
    val zone: String = "",
    /** The answer given to an invite: "yes", "maybe", "no", or "" for none yet. */
    val answer: String = "",
    /** Who is asked: a name, an address, or "Name <address>". */
    val guests: List<String> = emptyList(),
    /** The address of a video call. */
    val link: String = "",
    /** Doesn't take up the time: left out of clashes and free times. */
    val free: Boolean = false,
    /** Something to do, with a box to tick, and the starts it was ticked for. */
    val task: Boolean = false,
    val done: Set<Long> = emptySet(),
    /** Minutes to get there, and minutes getting ready before that. */
    val travel: Int = 0,
    val ready: Int = 0,
    /** What to take. */
    val bring: List<String> = emptyList(),
    /** The year a birthday or anniversary began, or 0. */
    val since: Int = 0,
    /** Counted down to at the top of today. */
    val counting: Boolean = false,
    /** Its notes stay shut until it comes. */
    val sealed: Boolean = false,
    /** Files kept with it: their names in its own folder. */
    val files: List<String> = emptyList(),
) {
    val repeats: Boolean
        get() = freq != Freq.NONE

    val length: Long
        get() = (end - start).coerceAtLeast(0L)

    /** Every reminder, the soonest before it first. */
    val reminders: List<Int>
        get() = (also + reminder).filter { it >= 0 }.distinct().sorted()

    /** A task for some time, with no day yet. */
    val someday: Boolean
        get() = task && start == 0L
}

/** One time an event happens: the event, and this time's start and end. */
data class Occurrence(val event: Event, val start: Long, val end: Long) {
    val done: Boolean
        get() = start in event.done
}

object Events {
    private const val DAY = 86_400_000L

    /** The zone an event's times are counted in when it repeats: UTC for all-day, its own when it has one, or [zone]. */
    private fun zoneOf(e: Event, zone: ZoneId): ZoneId =
        when {
            e.allDay -> ZoneOffset.UTC
            e.zone.isNotEmpty() -> runCatching { ZoneId.of(e.zone) }.getOrDefault(zone)
            else -> zone
        }

    /** The [which] (1 to 4, or -1 for the last) [weekday] of [month]. */
    fun weekdayOf(month: YearMonth, weekday: DayOfWeek, which: Int): LocalDate =
        if (which < 0) month.atEndOfMonth().with(TemporalAdjusters.previousOrSame(weekday))
        else month.atDay(1).with(TemporalAdjusters.nextOrSame(weekday)).plusWeeks(which.coerceIn(1, 4) - 1L)

    /**
     * The starts of [e] one after another, counted in its zone so 9 o'clock stays 9 o'clock, up to its last. Skipped
     * ones are among them. Those that end well before [from] may be left out.
     */
    fun starts(e: Event, zone: ZoneId = ZoneId.systemDefault(), from: Long = Long.MIN_VALUE): Sequence<Long> =
        sequence {
            if (!e.repeats) {
                yield(e.start)
                return@sequence
            }
            val z = zoneOf(e, zone)
            val first = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.start), z)
            val step = e.interval.coerceAtLeast(1).toLong()
            val byDays = e.freq == Freq.WEEKLY && e.days.isNotEmpty()
            // Straight to the times asked about, unless they have to be counted from the first.
            var k = 0L
            if (from > e.start && !(byDays && e.count > 0)) {
                val to = ZonedDateTime.ofInstant(Instant.ofEpochMilli(from - e.length), z)
                val unit =
                    when (e.freq) {
                        Freq.DAILY -> ChronoUnit.DAYS
                        Freq.WEEKLY -> ChronoUnit.WEEKS
                        Freq.MONTHLY -> ChronoUnit.MONTHS
                        else -> ChronoUnit.YEARS
                    }
                k = (unit.between(first, to) / step - 2).coerceAtLeast(0L)
            }
            val monday = first.toLocalDate().minusDays(first.dayOfWeek.value - 1L)
            var n = k
            var rounds = 0
            while (rounds++ < 20_000) {
                val now: List<ZonedDateTime> =
                    if (byDays)
                        e.days.sorted().map { d ->
                            monday.plusWeeks(k * step).plusDays(d - 1L).atTime(first.toLocalTime()).atZone(z)
                        }
                    else
                        listOf(
                            when (e.freq) {
                                Freq.NONE -> first
                                Freq.DAILY -> first.plusDays(k * step)
                                Freq.WEEKLY -> first.plusWeeks(k * step)
                                Freq.MONTHLY ->
                                    if (e.week == 0) first.plusMonths(k * step)
                                    else
                                        weekdayOf(YearMonth.from(first).plusMonths(k * step), first.dayOfWeek, e.week)
                                            .atTime(first.toLocalTime())
                                            .atZone(z)
                                Freq.YEARLY -> first.plusYears(k * step)
                            }
                        )
                for (t in now) {
                    val at = t.toInstant().toEpochMilli()
                    if (at < e.start) continue
                    if (e.count > 0 && n >= e.count) return@sequence
                    if (e.until > 0 && at > e.until) return@sequence
                    yield(at)
                    n++
                }
                k++
            }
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
            if (e.deleted || e.someday) continue
            if (!e.repeats) {
                if (e.start < to && maxOf(e.end, e.start + 1) > from) out += Occurrence(e, e.start, e.end)
                continue
            }
            for (s in starts(e, zone, from)) {
                if (s >= to) break
                val en = s + e.length
                if (maxOf(en, s + 1) > from && s !in e.skips) out += Occurrence(e, s, en)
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
        if (a.task != b.task || a.days != b.days || a.week != b.week || a.someday) return false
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
            .let { own(it, b) }

    /** [e] with what only the person puts on an entry taken from [from], where [e] has none of it. */
    private fun own(e: Event, from: Event): Event =
        e.copy(
            also = e.also.ifEmpty { from.also },
            book = e.book.ifEmpty { from.book },
            colour = if (e.colour == 0) from.colour else e.colour,
            answer = e.answer.ifEmpty { from.answer },
            guests = e.guests.ifEmpty { from.guests },
            link = e.link.ifEmpty { from.link },
            done = e.done + from.done,
            travel = if (e.travel == 0) from.travel else e.travel,
            ready = if (e.ready == 0) from.ready else e.ready,
            bring = e.bring.ifEmpty { from.bring },
            since = if (e.since == 0) from.since else e.since,
            counting = e.counting || from.counting,
            sealed = e.sealed || from.sealed,
            files = e.files.ifEmpty { from.files },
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
        val now = own(incoming.copy(reminder = keepReminder, deleted = false), old)
        return (have + (incoming.uid to now)) to "updated"
    }

    /**
     * [e] cut in two at its time starting [at]: what stays as it was before then, and the rest under the id [uid],
     * starting there, to be changed on its own. The first is null when [at] is its very first time.
     */
    fun split(e: Event, at: Long, uid: String, zone: ZoneId = ZoneId.systemDefault()): Pair<Event?, Event> {
        val gone = if (e.count > 0) starts(e, zone).takeWhile { it < at }.count() else 0
        val rest =
            e.copy(
                uid = uid,
                start = at,
                end = at + e.length,
                count = if (e.count > 0) (e.count - gone).coerceAtLeast(1) else 0,
                skips = e.skips.filter { it >= at }.toSet(),
                done = e.done.filter { it >= at }.toSet(),
            )
        if (at <= e.start) return null to rest
        return e.copy(
            until = at - 1,
            count = 0,
            skips = e.skips.filter { it < at }.toSet(),
            done = e.done.filter { it < at }.toSet(),
        ) to rest
    }

    /** Just the time of [e] starting [at], as an entry of its own under [uid]. */
    fun alone(e: Event, at: Long, uid: String): Event =
        e.copy(
            uid = uid,
            start = at,
            end = at + e.length,
            freq = Freq.NONE,
            interval = 1,
            until = 0L,
            count = 0,
            days = emptySet(),
            week = 0,
            skips = emptySet(),
            done = e.done.filter { it == at }.toSet(),
        )

    /** The last time of each task that has gone by unticked, up to the start of [today]; the oldest first. */
    fun overdue(
        events: Collection<Event>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Occurrence> {
        val (from, _) = dayRange(today, zone)
        val out = ArrayList<Occurrence>()
        for (e in events) {
            if (!e.task || e.deleted || e.someday) continue
            val end = if (e.allDay) utcDay(today) else from
            val last =
                if (!e.repeats) e.start.takeIf { it < end }
                else starts(e, zone, end - 40 * DAY).takeWhile { it < end }.lastOrNull { it !in e.skips }
            if (last != null && last !in e.done) out += Occurrence(e, last, last + e.length)
        }
        return out.sortedBy { it.start }
    }

    /**
     * When the reminder [m] minutes before [o] comes up. A whole day has none in the night: 0 is [morning] of that day,
     * and anything up to a day before is [morning] of the day before.
     */
    fun remindAt(o: Occurrence, m: Int, zone: ZoneId = ZoneId.systemDefault(), morning: LocalTime = MORNING): Long =
        if (o.event.allDay)
            dayOf(o, zone).minusDays((m + 1439L) / 1440L).atTime(morning).atZone(zone).toInstant().toEpochMilli()
        else o.start - m * 60_000L

    /** When a whole day's reminders come up unless another time is chosen. */
    val MORNING: LocalTime = LocalTime.of(9, 0)

    /** The day an occurrence starts on. */
    fun dayOf(o: Occurrence, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        if (o.event.allDay) days(o).first else Instant.ofEpochMilli(o.start).atZone(zone).toLocalDate()

    /** The timed ones of [list] that take up some of the time from [start] to [end], leaving out entry [but]. */
    fun clashes(list: List<Occurrence>, start: Long, end: Long, but: String? = null): List<Occurrence> =
        list.filter { o ->
            val e = o.event
            !e.allDay && !e.free && !e.task && e.answer != "no" && e.uid != but && o.start < end && o.end > start
        }

    /** One thing set beside others that overlap it: which column of how many. */
    data class Slot(val occurrence: Occurrence, val column: Int, val columns: Int)

    /**
     * Timed [list] set out side by side where they overlap, as few columns as will do. [least]: the shortest any is
     * drawn (ms), so what is drawn never overlaps either.
     */
    fun beside(list: List<Occurrence>, least: Long = 0L): List<Slot> {
        val out = ArrayList<Slot>()
        var group = ArrayList<Pair<Occurrence, Int>>()
        var ends = ArrayList<Long>()
        fun close() {
            for ((o, c) in group) out += Slot(o, c, ends.size)
            group = ArrayList()
            ends = ArrayList()
        }
        for (o in list.sortedWith(compareBy({ it.start }, { -it.end }))) {
            if (ends.isNotEmpty() && ends.all { it <= o.start }) close()
            val end = maxOf(o.end, o.start + least, o.start + 1)
            val c = ends.indexOfFirst { it <= o.start }
            if (c >= 0) ends[c] = end else ends += end
            group += o to (if (c >= 0) c else ends.size - 1)
        }
        close()
        return out
    }
}
