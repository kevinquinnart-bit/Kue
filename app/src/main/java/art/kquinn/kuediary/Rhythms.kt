// v2026.12.31
package art.kquinn.kuediary

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What comes round in a diary without ever being set to repeat: the haircut every five weeks, the dentist twice a year,
 * lunch with Maura. Found from the entries themselves, so the diary can say when one is due again, and what was done
 * the last time. Pure Kotlin, tested on a computer.
 */
object Rhythms {
    /** One that comes round: its name, about how many days between, when it last was and when it is due. */
    data class Rhythm(
        val key: String,
        val name: String,
        val every: Int,
        val last: LocalDate,
        val due: LocalDate,
        /** The last one, to make the next from. */
        val model: Event,
        /** Someone seen, rather than something done. */
        val person: Boolean,
    )

    /** Subjects that are one thing however they are written: "Dentist" and "Dental checkup". */
    private val ONE = setOf("dentist", "haircut", "optician", "vet", "boiler")

    private val WITH = Regex("\\b(?:with|and) (\\p{Lu}[\\p{L}'’-]+)")
    private val NOT_NAMES =
        setOf("The", "My", "Our", "A", "An", "Family", "Friends", "Work", "Team", "Everyone", "Kids", "Mr", "Mrs", "Dr")

    private fun plain(title: String): String =
        title.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\d' ]+"), " ").replace(Regex("\\s+"), " ").trim()

    /** What [title] is counted under. */
    fun key(title: String): String = Pictures.of(title)?.id?.takeIf { it in ONE } ?: plain(title)

    /** Who an entry is with: "Lunch with Maura" is Maura. */
    fun people(e: Event): List<String> =
        (WITH.findAll(e.title).map { it.groupValues[1].removeSuffix("'s") }.toList() +
                e.guests.map { it.substringBefore('<').trim().substringBefore(' ') }.filter { '@' !in it })
            .filter { it.isNotEmpty() && it !in NOT_NAMES }
            .distinct()

    private fun middle(list: List<Int>): Int = list.sorted().let { it[it.size / 2] }

    private fun one(key: String, person: Boolean, times: List<Pair<LocalDate, Event>>, today: LocalDate): Rhythm? {
        // Already in the diary to come: nothing to say.
        if (times.any { it.first >= today }) return null
        val days = times.map { it.first }.distinct().sorted()
        if (days.size < 3) return null
        val gaps = days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
        val every = middle(gaps)
        if (every < 6 || every > 800) return null
        // Regular enough to say so: most of the gaps are near the middle one.
        if (gaps.count { abs(it - every) <= maxOf(3, every * 2 / 5) } * 10 < gaps.size * 6) return null
        val last = days.last()
        val due = last.plusDays(every.toLong())
        // From a little before it is due, until so long after that it has plainly stopped.
        if (today < due.minusDays(maxOf(2L, every / 10L)) || today > last.plusDays(every * 3L)) return null
        val model = times.last { it.first == last }.second
        val name = if (person) people(model).first { plain(it) == key.substringAfter(':') } else model.title
        return Rhythm(key, name, every, last, due, model, person)
    }

    /** Everything that comes round and is due with nothing in the diary for it; the longest overdue first. */
    fun find(events: Collection<Event>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Rhythm> {
        val from = today.minusYears(4)
        val things = HashMap<String, ArrayList<Pair<LocalDate, Event>>>()
        val people = HashMap<String, ArrayList<Pair<LocalDate, Event>>>()
        val set = HashSet<String>()
        for (e in events) {
            if (e.deleted || e.someday || e.answer == "no") continue
            if (e.repeats) {
                // Set to repeat already: it looks after itself.
                set += key(e.title)
                for (p in people(e)) set += "with:" + plain(p)
                continue
            }
            val day = Events.dayOf(Occurrence(e, e.start, e.end), zone)
            if (day < from) continue
            things.getOrPut(key(e.title)) { ArrayList() } += day to e
            for (p in people(e)) people.getOrPut("with:" + plain(p)) { ArrayList() } += day to e
        }
        val out =
            things.filter { it.key !in set && it.key.isNotEmpty() }.mapNotNull { (k, t) -> one(k, false, t, today) }
        // Someone is said once, not again for each thing done with them.
        val met = people.filter { it.key !in set }.mapNotNull { (k, t) -> one(k, true, t, today) }
        return (out + met.filter { m -> out.none { it.model.uid == m.model.uid } }).sortedBy { it.due }
    }

    /** The last time something like [title] was in the diary before [now], and how many times it has been. */
    fun before(events: Collection<Event>, title: String, now: Long, but: String? = null): Pair<Event, Int>? {
        val k = key(title)
        if (k.length < 3) return null
        val same = events.filter { !it.deleted && !it.someday && it.uid != but && it.start < now && key(it.title) == k }
        return same.maxByOrNull { it.start }?.let { it to same.size }
    }

    /** "5 weeks", "6 months": [days] as people say it. */
    fun span(days: Int): String {
        fun of(n: Int, what: String) = if (n == 1) "a $what".replace("a hour", "an hour") else "$n ${what}s"
        return when {
            days < 12 -> if (days == 7) "a week" else of(days, "day")
            days < 56 -> of((days / 7f).roundToInt(), "week")
            days < 690 -> of((days / 30.44f).roundToInt(), "month").let { if (it == "12 months") "a year" else it }
            else -> of((days / 365.25f).roundToInt(), "year")
        }
    }

    /** What to say about one that is due. */
    fun say(r: Rhythm, today: LocalDate): String {
        val ago = span(ChronoUnit.DAYS.between(r.last, today).toInt())
        return if (r.person) "Usually every ${span(r.every).removePrefix("a ")}. Last seen $ago ago."
        else "Usually every ${span(r.every).removePrefix("a ")}. Last was $ago ago."
    }
}

/** The free time between things: for fitting something in, and for telling someone when. Pure Kotlin. */
object Gaps {
    /** The hours looked at for fitting things in. */
    val FROM: LocalTime = LocalTime.of(9, 0)
    val TO: LocalTime = LocalTime.of(20, 0)

    /** The gaps on [day] of at least [minutes], from [now] on, between [from] and [to]. */
    fun on(
        events: Collection<Event>,
        day: LocalDate,
        minutes: Int,
        now: LocalDateTime,
        from: LocalTime = FROM,
        to: LocalTime = TO,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Pair<LocalDateTime, LocalDateTime>> {
        val open = day.atTime(from)
        val close = day.atTime(to)
        var at = if (now > open) quarter(now) else open
        val out = ArrayList<Pair<LocalDateTime, LocalDateTime>>()
        fun add(end: LocalDateTime) {
            if (ChronoUnit.MINUTES.between(at, end) >= minutes) out += at to end
        }
        for (o in Events.on(events, day, zone)) {
            val e = o.event
            if (e.allDay || e.free || e.task || e.answer == "no") continue
            val s = local(o.start, zone).minusMinutes((e.travel + e.ready).toLong())
            val end = local(o.end, zone).plusMinutes(e.travel.toLong())
            if (s > at) add(minOf(s, close))
            if (end > at) at = quarter(end)
            if (at >= close) break
        }
        if (at < close) add(close)
        return out
    }

    /** The first gap that [minutes] fits in on each of the next few days that has one: [most] of them. */
    fun first(
        events: Collection<Event>,
        minutes: Int,
        now: LocalDateTime,
        most: Int = 3,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LocalDateTime> {
        val out = ArrayList<LocalDateTime>()
        for (i in 0L until 21L) {
            if (out.size >= most) break
            on(events, now.toLocalDate().plusDays(i), minutes, now, zone = zone).firstOrNull()?.let { out += it.first }
        }
        return out
    }

    private fun local(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()

    /** [t], or the next quarter of an hour after it. */
    fun quarter(t: LocalDateTime): LocalDateTime {
        val m = t.minute % 15
        val on = t.withSecond(0).withNano(0)
        return if (m == 0 && t.second == 0) on else on.plusMinutes(15L - m)
    }

    /** How full [day] is, from 0 for clear to 1 for eight hours or six things. */
    fun load(events: Collection<Event>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Float =
        load(Events.on(events, day, zone))

    fun load(list: List<Occurrence>): Float {
        val taken = list.filter { !it.event.free && it.event.answer != "no" }
        val hours = taken.filter { !it.event.allDay && !it.event.task }.sumOf { minOf(it.end - it.start, 43_200_000L) }
        return maxOf(hours / 28_800_000f, taken.size / 6f).coerceIn(0f, 1f)
    }

    /** The clearest day within three of [day], today or later, when it is a good deal clearer than [day] is. */
    fun clearer(
        events: Collection<Event>,
        day: LocalDate,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LocalDate? {
        val here = load(events, day, zone)
        if (here < 0.6f) return null
        return listOf(1L, -1L, 2L, -2L, 3L, -3L)
            .map { day.plusDays(it) }
            .filter { it >= today }
            .minByOrNull { load(events, it, zone) }
            ?.takeIf { load(events, it, zone) <= here / 2 }
    }
}
