// v2026.12.31
package art.kquinn.kuediary

// KueDiary's own calendar on the phone, so KuePhone's card and every calendar app show the diary, with no Google
// account.

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.ui.graphics.toArgb
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * A calendar of KueDiary's own, kept only on this phone (Android's "local" kind, no account), holding a copy of the
 * diary. KueDiary is the one that writes it: after each change the copy is made again from the diary, so it is never
 * out of step. The reminders in it are only for a phone where KueDiary's own notices are off ([Notices]), or each would
 * come twice. Needs the yes to the calendar.
 */
object PhoneCalendar {
    private const val ACCOUNT = "KueDiary"
    private const val TYPE = CalendarContract.ACCOUNT_TYPE_LOCAL

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    /** [uri] as KueDiary's own calendar writes it (so Android lets it make and change its calendar). */
    private fun own(uri: Uri): Uri =
        uri.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, TYPE)
            .build()

    /** KueDiary's calendar's number on the phone, made the first time. */
    fun calendarId(context: Context): Long? = runCatching {
        val cr = context.contentResolver
        cr.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                CalendarContract.Calendars.ACCOUNT_NAME +
                    " = ? AND " +
                    CalendarContract.Calendars.ACCOUNT_TYPE +
                    " = ?",
                arrayOf(ACCOUNT, TYPE),
                null,
            )
            ?.use { c -> if (c.moveToFirst()) return@runCatching c.getLong(0) }
        val v =
            ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, TYPE)
                put(CalendarContract.Calendars.NAME, "KueDiary")
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "KueDiary")
                put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF38B6F2.toInt())
                put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
                put(CalendarContract.Calendars.OWNER_ACCOUNT, ACCOUNT)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
            }
        cr.insert(own(CalendarContract.Calendars.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull()
    }
        .onFailure { Report.note("phone calendar: " + it.message) }
        .getOrNull()

    /** Makes KueDiary's calendar hold exactly [events]. Call off the main thread. */
    @Synchronized
    fun mirror(context: Context, events: List<Event>) {
        if (!allowed(context)) return
        val id = calendarId(context) ?: return
        val cr = context.contentResolver
        runCatching {
            cr.delete(
                own(CalendarContract.Events.CONTENT_URI),
                CalendarContract.Events.CALENDAR_ID + " = ?",
                arrayOf(id.toString()),
            )
            val remind = !Notices.allowed(context)
            for (e in events) {
                // What is done is off everyone's list.
                if (e.task && !e.repeats && e.start in e.done) continue
                val reminders = if (remind) e.reminders else emptyList()
                val v =
                    ContentValues().apply {
                        put(CalendarContract.Events.CALENDAR_ID, id)
                        put(CalendarContract.Events.TITLE, e.title)
                        put(CalendarContract.Events.EVENT_LOCATION, e.place)
                        put(
                            CalendarContract.Events.DESCRIPTION,
                            if (e.sealed && e.start > System.currentTimeMillis()) "" else e.notes,
                        )
                        put(CalendarContract.Events.DTSTART, e.start)
                        put(CalendarContract.Events.ALL_DAY, if (e.allDay) 1 else 0)
                        put(
                            CalendarContract.Events.EVENT_TIMEZONE,
                            if (e.allDay) "UTC" else e.zone.ifEmpty { TimeZone.getDefault().id },
                        )
                        put(CalendarContract.Events.EVENT_COLOR, Shelf.colour(e).toArgb())
                        put(
                            CalendarContract.Events.AVAILABILITY,
                            if (e.free) CalendarContract.Events.AVAILABILITY_FREE
                            else CalendarContract.Events.AVAILABILITY_BUSY,
                        )
                        put(CalendarContract.Events.SYNC_DATA1, e.uid)
                        put(CalendarContract.Events.UID_2445, e.uid)
                        put(CalendarContract.Events.HAS_ALARM, if (reminders.isNotEmpty()) 1 else 0)
                        val rule = Ics.rule(e)
                        if (rule != null) {
                            // A repeating event is kept by its length, not its end.
                            put(CalendarContract.Events.RRULE, rule)
                            put(
                                CalendarContract.Events.DURATION,
                                if (e.allDay) "P" + maxOf(1L, e.length / 86_400_000L) + "D"
                                else "P" + (e.length / 1000L) + "S",
                            )
                            if (e.skips.isNotEmpty())
                                put(
                                    CalendarContract.Events.EXDATE,
                                    e.skips.sorted().joinToString(",") { exdate(it, e.allDay) },
                                )
                        } else
                            put(
                                CalendarContract.Events.DTEND,
                                maxOf(e.end, e.start + if (e.allDay) 86_400_000L else 0L),
                            )
                    }
                val made =
                    cr.insert(own(CalendarContract.Events.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull() ?: continue
                for (m in reminders)
                    cr.insert(
                        own(CalendarContract.Reminders.CONTENT_URI),
                        ContentValues().apply {
                            put(CalendarContract.Reminders.EVENT_ID, made)
                            put(
                                CalendarContract.Reminders.MINUTES,
                                // A whole day's come up at nine, not at midnight.
                                if (e.allDay) ((m + 1439) / 1440 * 1440 - 540).coerceAtLeast(0) else m,
                            )
                            put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                        },
                    )
            }
        }
            .onFailure { Report.note("phone calendar copy: " + it.message) }
    }

    /** Another calendar on the phone (Google, Samsung, Outlook…) that can be brought in. */
    data class Other(val id: Long, val account: String, val name: String, val count: Int)


    /** Every calendar on the phone but KueDiary's own, with how many entries each holds. Call off the main thread. */
    fun others(context: Context): List<Other> = runCatching {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED)
            return emptyList()
        val cr = context.contentResolver
        val counts = HashMap<Long, Int>()
        cr.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.CALENDAR_ID),
                CalendarContract.Events.DELETED + " = 0",
                null,
                null,
            )
            ?.use { c ->
                while (c.moveToNext()) counts[c.getLong(0)] = (counts[c.getLong(0)] ?: 0) + 1
            }
        val out = ArrayList<Other>()
        cr.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_TYPE,
                ),
                null,
                null,
                null,
            )
            ?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == ACCOUNT && c.getString(3) == TYPE) continue
                    out +=
                        Other(
                            c.getLong(0),
                            c.getString(1).orEmpty(),
                            c.getString(2).orEmpty(),
                            counts[c.getLong(0)] ?: 0,
                        )
                }
            }
        out.sortedWith(compareBy({ it.count == 0 }, { it.account }, { it.name }))
    }
        .getOrDefault(emptyList())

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
        row: Long? = null,
        /** The diary they go in. */
        book: String = "",
    ): List<Event> = runCatching {
        val cr = context.contentResolver
        val zone = ZoneId.systemDefault()
        val reminders = HashMap<Long, List<Int>>()
        cr.query(
                CalendarContract.Reminders.CONTENT_URI,
                arrayOf(CalendarContract.Reminders.EVENT_ID, CalendarContract.Reminders.MINUTES),
                null,
                null,
                null,
            )
            ?.use { c ->
                while (c.moveToNext()) {
                    val e = c.getLong(0)
                    val m = c.getInt(1)
                    if (m >= 0) reminders[e] = (reminders[e].orEmpty() + m).distinct().sorted()
                }
            }
        val cols =
            arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.DURATION,
                CalendarContract.Events.ALL_DAY,
                CalendarContract.Events.EVENT_LOCATION,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.RRULE,
                CalendarContract.Events.EXDATE,
                CalendarContract.Events.UID_2445,
                CalendarContract.Events.ORIGINAL_ID,
                CalendarContract.Events.ORIGINAL_INSTANCE_TIME,
                CalendarContract.Events.STATUS,
                CalendarContract.Events.ORGANIZER,
                CalendarContract.Events.LAST_DATE,
                CalendarContract.Events.EVENT_TIMEZONE,
                CalendarContract.Events.AVAILABILITY,
                CalendarContract.Events.SELF_ATTENDEE_STATUS,
            )
        val byId = HashMap<Long, Event>()
        val changedTimes = ArrayList<Pair<Long, Long>>()
        // [row]: just that one entry.
        val where =
            CalendarContract.Events.CALENDAR_ID +
                " = ? AND " +
                CalendarContract.Events.DELETED +
                " = 0" +
                if (row != null) " AND " + CalendarContract.Events._ID + " = ?" else ""
        val args = if (row != null) arrayOf(id.toString(), row.toString()) else arrayOf(id.toString())
        cr.query(CalendarContract.Events.CONTENT_URI, cols, where, args, null)?.use { c ->
            while (c.moveToNext()) {
                val rowId = c.getLong(0)
                val start = c.getLong(2)
                val allDay = c.getInt(5) == 1
                val rule = c.getString(8)
                val dur = c.getString(4)?.let { Ics.duration(it) }
                val end =
                    if (!c.isNull(3) && c.getLong(3) > 0) c.getLong(3)
                    else start + (dur ?: if (allDay) 86_400_000L else 3_600_000L)
                val last = if (c.isNull(15)) end else c.getLong(15)
                if (since > 0 && rule == null && last < since) continue
                val original = if (c.isNull(11)) null else c.getLong(11)
                if (original != null && !c.isNull(12)) changedTimes += original to c.getLong(12)
                // A single time of a repeat that was cancelled: only its skip matters.
                if (original != null && c.getInt(13) == CalendarContract.Events.STATUS_CANCELED) continue
                val rep = Ics.repeat(rule, zone)
                byId[rowId] =
                    Event(
                        uid =
                            c.getString(10)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { if (original != null) "$it-$start" else it } ?: "phone-$id-$rowId",
                        title = c.getString(1)?.trim().orEmpty().ifEmpty { "(No title)" },
                        start = start,
                        end = maxOf(end, start),
                        allDay = allDay,
                        place = c.getString(6)?.trim().orEmpty(),
                        notes = c.getString(7)?.trim().orEmpty(),
                        freq = rep.freq,
                        interval = rep.interval,
                        until = rep.until,
                        count = rep.count,
                        days = rep.days,
                        week = rep.week,
                        skips =
                            c.getString(9)?.let {
                                Ics.exdates(it, fallback = if (allDay) ZoneOffset.UTC else zone).toSet()
                            } ?: emptySet(),
                        reminder = reminders[rowId]?.firstOrNull() ?: -1,
                        also = reminders[rowId].orEmpty().drop(1),
                        book = book,
                        zone =
                            c.getString(16)
                                ?.takeIf { !allDay && it != zone.id && it != "UTC" && '/' in it }
                                .orEmpty(),
                        free = !allDay && c.getInt(17) == CalendarContract.Events.AVAILABILITY_FREE,
                        answer =
                            when (c.getInt(18)) {
                                CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> "yes"
                                CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> "maybe"
                                CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> "no"
                                else -> ""
                            },
                        organizer = c.getString(14)?.takeIf { it.isNotBlank() && "@group.calendar" !in it }.orEmpty(),
                        updated = System.currentTimeMillis(),
                    )
            }
        }
        // The repeat skips each time that was changed or cancelled on its own.
        for ((parent, at) in changedTimes) byId[parent]?.let { byId[parent] = it.copy(skips = it.skips + at) }
        byId.values.toList()
    }
        .onFailure { Report.note("reading phone calendar $id: " + it.message) }
        .getOrDefault(emptyList())

    /** The diary entry phone-calendar row [row] is a copy of, when it is in KueDiary's own calendar. */
    fun uidOf(context: Context, row: Long): String? = runCatching {
        if (!allowed(context)) return null
        val id = calendarId(context) ?: return null
        context.contentResolver
            .query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.SYNC_DATA1),
                CalendarContract.Events._ID + " = ? AND " + CalendarContract.Events.CALENDAR_ID + " = ?",
                arrayOf(row.toString(), id.toString()),
                null,
            )
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }
        .getOrNull()

    /** Phone-calendar row [row] (any calendar) as an entry, for filling in the add page. */
    fun event(context: Context, row: Long): Event? = runCatching {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED)
            return null
        val cal =
            context.contentResolver
                .query(
                    CalendarContract.Events.CONTENT_URI,
                    arrayOf(CalendarContract.Events.CALENDAR_ID),
                    CalendarContract.Events._ID + " = ?",
                    arrayOf(row.toString()),
                    null,
                )
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: return null
        read(context, cal, 0L, row).firstOrNull()
    }
        .getOrNull()

    private fun exdate(ms: Long, allDay: Boolean): String {
        val f = SimpleDateFormat(if (allDay) "yyyyMMdd" else "yyyyMMdd'T'HHmmss'Z'", Locale.UK)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(ms))
    }
}
