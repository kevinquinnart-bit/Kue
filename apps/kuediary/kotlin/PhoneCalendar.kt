// v2026.12.31
package art.kquinn.kuediary

import android.Manifest
import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kue.base.nowMillis
import kue.base.synchronized
import kue.parts.Calendars
import platform.EventKit.EKAlarm
import platform.EventKit.EKCalendar
import platform.EventKit.EKCalendarEventAvailabilityFree
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventAvailabilityBusy
import platform.EventKit.EKEventAvailabilityFree
import platform.EventKit.EKParticipant
import platform.EventKit.EKParticipantStatus
import platform.EventKit.EKRecurrenceDayOfWeek
import platform.EventKit.EKRecurrenceEnd
import platform.EventKit.EKRecurrenceFrequency
import platform.EventKit.EKRecurrenceRule
import platform.EventKit.EKSource
import platform.EventKit.EKSourceType
import platform.EventKit.EKSpan
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.timeZoneWithName
import platform.UIKit.UIColor

/**
 * A calendar of KueDiary's own among the iPhone's calendars, holding a copy of the diary, so the Calendar app and its
 * widgets show it. KueDiary is the one that writes it: after each change the entries that changed are copied again, so
 * it is never out of step. The reminders in it are only for a phone where KueDiary's own notices are off ([Notices]), or
 * each would come twice. Needs the yes to the calendar.
 */
object PhoneCalendar {
    /** Which of the iPhone's entries is the copy of one of the diary's, and what the diary's was like when copied. */
    @Serializable private data class Copy(val id: String, val like: Int)

    private const val NAME = "KueDiary"
    private val lock = Any()

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun allowed(context: Context): Boolean = Calendars.allowed

    private fun prefs(context: Context) = context.getSharedPreferences("phonecalendar", Context.MODE_PRIVATE)

    private fun ours(context: Context): EKCalendar? =
        prefs(context).getString("id", null)?.let { Calendars.store.calendarWithIdentifier(it) }

    /** KueDiary's calendar, made the first time: with the person's own iCloud calendars, else on the phone alone. */
    private fun calendar(context: Context): EKCalendar? {
        ours(context)?.let {
            return it
        }
        val store = Calendars.store
        val sources = store.sources.filterIsInstance<EKSource>()
        val places =
            sources.filter { it.sourceType == EKSourceType.EKSourceTypeCalDAV && it.title.equals("iCloud", true) } +
                sources.filter { it.sourceType == EKSourceType.EKSourceTypeLocal } +
                listOfNotNull(store.defaultCalendarForNewEvents?.source)
        for (place in places) {
            val made = EKCalendar.calendarForEntityType(EKEntityType.EKEntityTypeEvent, store)
            made.title = NAME
            made.source = place
            made.CGColor = UIColor(red = 0.0, green = 0.675, blue = 0.757, alpha = 1.0).CGColor
            if (!store.saveCalendar(made, true, null)) continue
            prefs(context).edit().putString("id", made.calendarIdentifier).remove("copies").apply()
            return made
        }
        Report.note("phone calendar: none of " + places.size + " places took a new one")
        return null
    }

    private fun copies(context: Context): Map<String, Copy> = runCatching {
        Json.decodeFromString<Map<String, Copy>>(prefs(context).getString("copies", null) ?: "{}")
    }
        .getOrDefault(emptyMap())

    /** Makes KueDiary's calendar hold exactly [events]. Call off the main thread. */
    fun mirror(context: Context, events: List<Event>) =
        synchronized(lock) {
            if (!allowed(context)) return@synchronized
            val calendar = calendar(context) ?: return@synchronized
            val store = Calendars.store
            val before = copies(context)
            val after = HashMap<String, Copy>()
            val skipping = ArrayList<Pair<EKEvent, Event>>()
            val remind = !Notices.allowed(context)
            runCatching {
                for (e in events) {
                    // What is done is off everyone's list.
                    if (e.task && !e.repeats && e.start in e.done) continue
                    val shut = e.sealed && e.start > nowMillis()
                    // Written out, as that comes to the same number each time KueDiary is opened.
                    val plain = e.copy(updated = 0, sequence = 0, done = emptySet(), files = emptyList())
                    val like = (Diary.pack(plain) + remind + shut).hashCode()
                    val old = before[e.uid]
                    val was = old?.let { store.eventWithIdentifier(it.id) }
                    if (old != null && was != null && old.like == like) {
                        after[e.uid] = old
                        continue
                    }
                    was?.let { store.removeEvent(it, EKSpan.EKSpanFutureEvents, false, null) }
                    val made = made(e, calendar, remind, shut)
                    if (!store.saveEvent(made, EKSpan.EKSpanFutureEvents, false, null)) continue
                    if (e.skips.isNotEmpty() && e.repeats) skipping += made to e
                    after[e.uid] = Copy(made.eventIdentifier.orEmpty(), like)
                }
                for ((uid, copy) in before) if (uid !in after)
                    store.eventWithIdentifier(copy.id)?.let {
                        store.removeEvent(it, EKSpan.EKSpanFutureEvents, false, null)
                    }
                store.commit(null)
                for ((made, e) in skipping) skip(made, e, calendar)
                store.commit(null)
                prefs(context).edit().putString("copies", Json.encodeToString(after.toMap())).apply()
            }
                .onFailure {
                    store.reset()
                    Report.note("phone calendar copy: " + it.message)
                }
            Unit
        }

    private fun made(e: Event, calendar: EKCalendar, remind: Boolean, shut: Boolean): EKEvent {
        val made = EKEvent.eventWithEventStore(Calendars.store)
        made.calendar = calendar
        made.title = e.title
        made.location = e.place.ifEmpty { null }
        made.notes = e.notes.takeIf { it.isNotEmpty() && !shut }
        Links.of(e)?.let { (_, address) -> made.URL = NSURL.URLWithString(address) }
        made.allDay = e.allDay
        if (e.zone.isNotEmpty() && !e.allDay) NSTimeZone.timeZoneWithName(e.zone)?.let { made.timeZone = it }
        if (calendar.supportedEventAvailabilities and EKCalendarEventAvailabilityFree != 0uL)
            made.availability = if (e.free) EKEventAvailabilityFree else EKEventAvailabilityBusy
        val from = if (e.allDay) Calendars.local(e.start) else e.start
        made.startDate = Calendars.date(from)
        made.endDate =
            Calendars.date(if (e.allDay) maxOf(from, Calendars.local(e.end - Calendars.DAY)) else maxOf(e.end, from))
        if (remind)
            for (m in e.reminders) {
                // A whole day's come up at nine, that morning or as many before.
                val after = if (e.allDay) 540 - (m + 1439) / 1440 * 1440 else -m
                made.addAlarm(EKAlarm.alarmWithRelativeOffset(60.0 * after))
            }
        if (e.repeats) {
            val often =
                when (e.freq) {
                    Freq.DAILY -> EKRecurrenceFrequency.EKRecurrenceFrequencyDaily
                    Freq.WEEKLY -> EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly
                    Freq.MONTHLY -> EKRecurrenceFrequency.EKRecurrenceFrequencyMonthly
                    else -> EKRecurrenceFrequency.EKRecurrenceFrequencyYearly
                }
            val ends =
                if (e.count > 0) EKRecurrenceEnd.recurrenceEndWithOccurrenceCount(e.count.toULong())
                else if (e.until > 0) EKRecurrenceEnd.recurrenceEndWithEndDate(Calendars.date(e.until)) else null
            // Their week starts on Sunday, which is 1.
            val on =
                if (e.freq == Freq.WEEKLY && e.days.isNotEmpty())
                    e.days.sorted().map { EKRecurrenceDayOfWeek(it % 7 + 1L, 0) }
                else if (e.freq == Freq.MONTHLY && e.week != 0) listOf(EKRecurrenceDayOfWeek(weekday(e) % 7 + 1L, e.week.toLong()))
                else null
            made.addRecurrenceRule(
                EKRecurrenceRule(often, maxOf(e.interval, 1).toLong(), on, null, null, null, null, null, ends)
            )
        }
        return made
    }

    /** The day of the week [e] first starts on, where it is held: 1 is Monday. */
    private fun weekday(e: Event): Int {
        val zone = if (e.allDay) ZoneOffset.UTC else runCatching { ZoneId.of(e.zone) }.getOrDefault(ZoneId.systemDefault())
        return Instant.ofEpochMilli(e.start).atZone(zone).dayOfWeek.value
    }

    /** Takes the single times that were taken off out of the copy of a repeat. */
    private fun skip(made: EKEvent, e: Event, calendar: EKCalendar) {
        for (at in e.skips) {
            val from = if (e.allDay) Calendars.local(at) else at
            Calendars.between(from, from + 60_000, listOf(calendar))
                .firstOrNull {
                    it.calendarItemIdentifier == made.calendarItemIdentifier && Calendars.ms(it.startDate!!) == from
                }
                ?.let { Calendars.store.removeEvent(it, EKSpan.EKSpanThisEvent, false, null) }
        }
    }

    /** Another calendar on the phone (iCloud, Google, Outlook…) that can be brought in. */
    data class Other(val id: Long, val account: String, val name: String, val count: Int)

    private fun others(context: Context, which: (EKCalendar) -> Boolean): List<EKCalendar> {
        val own = ours(context)?.calendarIdentifier
        return Calendars.all().filter { it.calendarIdentifier != own && which(it) }
    }

    /** Every calendar on the phone but KueDiary's own, with how many entries each holds. Call off the main thread. */
    fun others(context: Context): List<Other> {
        if (!allowed(context)) return emptyList()
        val now = nowMillis()
        val list = others(context) { true }
        val counts = HashMap<String, HashSet<String>>()
        for (e in Calendars.between(now - 1400 * Calendars.DAY, now + 1400 * Calendars.DAY, list)) counts.getOrPut(
            e.calendar?.calendarIdentifier.orEmpty()
        ) {
            HashSet()
        } += e.calendarItemIdentifier
        return list
            .map {
                Other(
                    Calendars.number(it),
                    it.source?.title.orEmpty(),
                    it.title,
                    counts[it.calendarIdentifier]?.size ?: 0,
                )
            }
            .sortedWith(compareBy({ it.count == 0 }, { it.account }, { it.name }))
    }

    /**
     * The entries in phone calendar [id] as diary entries: repeats, skipped times and reminders kept; a single time of
     * a repeat that was changed comes in on its own and the repeat skips it. [since]: leave out ones over before then
     * (ms; 0 for all). Each keeps the calendar's own id, so bringing it in again only updates it. Call off the main
     * thread.
     */
    fun read(
        context: Context,
        id: Long,
        since: Long,
        @Suppress("UNUSED_PARAMETER") row: Long? = null,
        /** The diary they go in. */
        book: String = "",
    ): List<Event> = runCatching {
        val calendar = others(context) { Calendars.number(it) == id }.firstOrNull() ?: return@runCatching emptyList()
        val zone = ZoneId.systemDefault()
        val now = nowMillis()
        val from = if (since > 0) since else now - 40 * 366 * Calendars.DAY
        val to = now + 5 * 366 * Calendars.DAY
        val out = ArrayList<Event>()
        val times = Calendars.between(from, to, listOf(calendar)).groupBy { it.calendarItemIdentifier }
        for ((_, all) in times) {
            for (one in all.filter { it.isDetached }) out += entry(one, zone, book).copy(freq = Freq.NONE, days = emptySet(), week = 0)
            val plain = all.filter { !it.isDetached }
            val some = plain.firstOrNull() ?: continue
            // The first time of a repeat may be long before the times looked at.
            val first = Calendars.store.calendarItemWithIdentifier(some.calendarItemIdentifier) as? EKEvent ?: some
            val e = entry(first, zone, book)
            if (!e.repeats) {
                out += e
                continue
            }
            // The times it should have come round but didn't are the ones taken off or changed on their own.
            val there = plain.map { Calendars.times(it).first }.toSet()
            val due = Events.between(listOf(e), from, to, zone).map { it.start }
            out += e.copy(skips = due.filter { it !in there }.toSet())
        }
        out
    }
        .onFailure { Report.note("reading phone calendar $id: " + it.message) }
        .getOrDefault(emptyList())

    private fun entry(e: EKEvent, zone: ZoneId, book: String): Event {
        val (from, to) = Calendars.times(e)
        val again = Ics.repeat(Calendars.rule(e), zone)
        val own = e.calendarItemExternalIdentifier ?: e.calendarItemIdentifier
        // An alert is so long before it starts; a whole day's is told by the day, and comes up at nine.
        val before =
            e.alarms
                .orEmpty()
                .filterIsInstance<EKAlarm>()
                .filter { it.absoluteDate == null }
                .map { (-it.relativeOffset / 60).toInt() }
                .mapNotNull { m -> if (e.allDay) maxOf(0, (m + 1439).floorDiv(1440)) * 1440 else m.takeIf { it >= 0 } }
                .distinct()
                .sorted()
        val me = e.attendees.orEmpty().filterIsInstance<EKParticipant>().firstOrNull { it.isCurrentUser() }
        return Event(
            uid = if (e.isDetached) "$own-$from" else own,
            title = e.title?.trim().orEmpty().ifEmpty { "(No title)" },
            start = from,
            end = to,
            allDay = e.allDay,
            place = e.location?.trim().orEmpty(),
            notes = e.notes?.trim().orEmpty(),
            freq = again.freq,
            interval = again.interval,
            until = again.until,
            count = again.count,
            days = again.days,
            week = again.week,
            reminder = before.firstOrNull() ?: -1,
            also = before.drop(1),
            book = book,
            zone = e.timeZone?.name?.takeIf { !e.allDay && it != zone.id && '/' in it }.orEmpty(),
            free = !e.allDay && e.availability == EKEventAvailabilityFree,
            answer =
                when (me?.participantStatus) {
                    EKParticipantStatus.EKParticipantStatusAccepted -> "yes"
                    EKParticipantStatus.EKParticipantStatusTentative -> "maybe"
                    EKParticipantStatus.EKParticipantStatusDeclined -> "no"
                    else -> ""
                },
            link = e.URL?.absoluteString?.takeIf { it.startsWith("http", true) }.orEmpty(),
            organizer = e.organizer?.name.orEmpty(),
            updated = nowMillis(),
        )
    }

    /** The diary entry phone-calendar row [row] is a copy of: KuePhone knows a copy by the number of its long name. */
    fun uidOf(context: Context, row: Long): String? =
        copies(context).entries.firstOrNull { Calendars.number(it.value.id) == row }?.key

    /** Nothing on an iPhone asks to change an entry of another calendar here. */
    fun event(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") row: Long): Event? = null
}
