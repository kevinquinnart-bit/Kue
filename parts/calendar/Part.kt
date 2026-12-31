// v2026.12.31
package kue.parts

import android.content.Intent
import android.provider.CalendarContract
import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import kue.base.nowMillis
import platform.EventKit.EKAuthorizationStatusAuthorized
import platform.EventKit.EKAuthorizationStatusDenied
import platform.EventKit.EKAuthorizationStatusRestricted
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKit.EKRecurrenceDayOfWeek
import platform.EventKit.EKRecurrenceFrequency
import platform.EventKit.EKRecurrenceRule
import platform.EventKitUI.EKEventEditViewAction
import platform.EventKitUI.EKEventEditViewController
import platform.EventKitUI.EKEventEditViewDelegateProtocol
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.darwin.NSObject

/** The iPhone's calendars. */
object Calendars {
    const val DAY = 86_400_000L
    val store by lazy { EKEventStore() }
    private var held: Any? = null

    private fun state() = EKEventStore.authorizationStatusForEntityType(EKEntityType.EKEntityTypeEvent)

    val allowed: Boolean
        get() = state() == EKAuthorizationStatusAuthorized

    val refused: Boolean
        get() = state().let { it == EKAuthorizationStatusDenied || it == EKAuthorizationStatusRestricted }

    fun ask(done: (Boolean) -> Unit) {
        val said: (Boolean, NSError?) -> Unit = { yes, why ->
            Phone.onMain {
                if (!yes) Log.w("Calendars", "No calendar: ${why?.localizedDescription}, ${state()}")
                if (yes) store.reset()
                done(yes)
            }
        }
        if (store.respondsToSelector(NSSelectorFromString("requestFullAccessToEventsWithCompletion:")))
            store.requestFullAccessToEventsWithCompletion { yes, why -> said(yes, why) }
        else store.requestAccessToEntityType(EKEntityType.EKEntityTypeEvent) { yes, why -> said(yes, why) }
    }

    fun date(ms: Long): NSDate = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)

    fun ms(date: NSDate): Long = (date.timeIntervalSince1970 * 1000).toLong()

    /** Every calendar on the phone. */
    @Suppress("UNCHECKED_CAST")
    fun all(): List<EKCalendar> = store.calendarsForEntityType(EKEntityType.EKEntityTypeEvent) as List<EKCalendar>

    /** A calendar's own number: the iPhone knows it by a long word, which always gives the same number here. */
    fun number(of: EKCalendar): Long = number(of.calendarIdentifier)

    /** The number for one of the iPhone's long words, the same in every Kue app. */
    fun number(word: String): Long = word.fold(7L) { n, c -> n * 31 + c.code } and Long.MAX_VALUE

    /** Everything in [calendars] (all of them when null) from [from] to [to]: each time of a repeat on its own. */
    @Suppress("UNCHECKED_CAST")
    fun between(from: Long, to: Long, calendars: List<EKCalendar>? = null): List<EKEvent> {
        if (!allowed || calendars?.isEmpty() == true) return emptyList()
        val out = ArrayList<EKEvent>()
        // An iPhone looks through four years at a time at most.
        var at = from
        while (at < to) {
            val end = minOf(to, at + 1400 * DAY)
            val asked = store.predicateForEventsWithStartDate(date(at), date(end), calendars)
            out += store.eventsMatchingPredicate(asked) as List<EKEvent>
            at = end
        }
        return out
    }

    /** An event's start and end; for a whole day, midnight in world time on its first day and after its last. */
    fun times(e: EKEvent): Pair<Long, Long> {
        val from = ms(e.startDate ?: date(0))
        val to = ms(e.endDate ?: e.startDate ?: date(0))
        if (!e.allDay) return from to maxOf(from, to)
        val zone = ZoneId.systemDefault()
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
        return day(from) * DAY to maxOf(day(from), day(to - 1000)) * DAY + DAY
    }

    /** Midnight here on the day that starts at [utc] in world time. */
    fun local(utc: Long): Long =
        LocalDate.ofEpochDay(utc.floorDiv(DAY)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** How [e] comes round, in the words calendars pass to each other; null when it doesn't. */
    fun rule(e: EKEvent): String? {
        val r = e.recurrenceRules?.firstOrNull() as? EKRecurrenceRule ?: return null
        val often =
            when (r.frequency) {
                EKRecurrenceFrequency.EKRecurrenceFrequencyDaily -> "DAILY"
                EKRecurrenceFrequency.EKRecurrenceFrequencyWeekly -> "WEEKLY"
                EKRecurrenceFrequency.EKRecurrenceFrequencyMonthly -> "MONTHLY"
                else -> "YEARLY"
            }
        val until = r.recurrenceEnd?.endDate?.let { ";UNTIL=" + stamp(ms(it)) }.orEmpty()
        val count = r.recurrenceEnd?.occurrenceCount?.toInt()?.takeIf { it > 0 }?.let { ";COUNT=$it" }.orEmpty()
        // "Every Monday and Friday" is MO,FR; "the second Tuesday" is 2TU, or TU with a place of 2.
        val on =
            r.daysOfTheWeek.orEmpty().filterIsInstance<EKRecurrenceDayOfWeek>().joinToString(",") {
                (if (it.weekNumber != 0L) it.weekNumber.toString() else "") + DAYS[(it.dayOfTheWeek - 1).toInt().coerceIn(0, 6)]
            }
        val place = r.setPositions.orEmpty().filterIsInstance<Number>().joinToString(",") { it.toInt().toString() }
        return "FREQ=$often;INTERVAL=" +
            r.interval +
            (if (on.isEmpty()) "" else ";BYDAY=$on") +
            (if (place.isEmpty()) "" else ";BYSETPOS=$place") +
            count +
            if (count.isEmpty()) until else ""
    }

    private val DAYS = listOf("SU", "MO", "TU", "WE", "TH", "FR", "SA")

    private fun stamp(at: Long): String {
        val whole = Instant.ofEpochMilli(at).toString().substringBefore('.').removeSuffix("Z")
        return whole.filter { it != '-' && it != ':' } + "Z"
    }

    /** The iPhone's own page for a new entry, filled in. */
    fun page(title: String, place: String, notes: String, from: Long, to: Long, allDay: Boolean) = Phone.onMain {
        val event = EKEvent.eventWithEventStore(store)
        event.title = title
        event.location = place
        event.notes = notes
        event.allDay = allDay
        event.startDate = date(from)
        event.endDate = date(to)
        val page = EKEventEditViewController()
        page.eventStore = store
        page.event = event
        val told =
            object : NSObject(), EKEventEditViewDelegateProtocol {
                override fun eventEditViewController(
                    controller: EKEventEditViewController,
                    didCompleteWithAction: EKEventEditViewAction,
                ) {
                    held = null
                    controller.dismissViewControllerAnimated(true, null)
                }
            }
        held = told
        page.editViewDelegate = told
        Phone.present(page)
    }
}

fun calendar() {
    val way = Permissions.Way({ Calendars.allowed }, { Calendars.refused }, { Calendars.ask(it) })
    Permissions.ways["android.permission.READ_CALENDAR"] = way
    Permissions.ways["android.permission.WRITE_CALENDAR"] = way
    CalendarShelf.open()
    Doors.more += { i ->
        val mine = i.action == Intent.ACTION_INSERT && i.data == CalendarContract.Events.CONTENT_URI
        if (mine) {
            val from = i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, nowMillis())
            Calendars.page(
                i.getStringExtra(CalendarContract.Events.TITLE).orEmpty(),
                i.getStringExtra(CalendarContract.Events.EVENT_LOCATION).orEmpty(),
                i.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty(),
                from,
                i.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, from + 3_600_000),
                i.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false),
            )
        }
        mine
    }
}
