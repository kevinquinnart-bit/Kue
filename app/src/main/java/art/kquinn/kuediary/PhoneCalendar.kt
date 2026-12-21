package art.kquinn.kuediary

// v0.1 (21 December 2026): KueDiary's own calendar on the phone, so KuePhone's card and every calendar app show the diary,
// with no Google account.

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import java.util.TimeZone

/**
 * A calendar of KueDiary's own, kept only on this phone (Android's "local" kind, no account), holding a copy of the diary.
 * KueDiary is the one that writes it: after each change the copy is made again from the diary, so it is never out of step.
 * Android's own reminders come from it. Needs the yes to the calendar.
 */
object PhoneCalendar {
    private const val ACCOUNT = "KueDiary"
    private const val TYPE = CalendarContract.ACCOUNT_TYPE_LOCAL

    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    /** [uri] as KueDiary's own calendar writes it (so Android lets it make and change its calendar). */
    private fun own(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, TYPE)
        .build()

    /** KueDiary's calendar's number on the phone, made the first time. */
    fun calendarId(context: Context): Long? = runCatching {
        val cr = context.contentResolver
        cr.query(
            CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
            CalendarContract.Calendars.ACCOUNT_NAME + " = ? AND " + CalendarContract.Calendars.ACCOUNT_TYPE + " = ?", arrayOf(ACCOUNT, TYPE), null,
        )?.use { c -> if (c.moveToFirst()) return@runCatching c.getLong(0) }
        val v = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, TYPE)
            put(CalendarContract.Calendars.NAME, "KueDiary")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "KueDiary")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF00ACC1.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
        }
        cr.insert(own(CalendarContract.Calendars.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull()
    }.onFailure { Report.note("phone calendar: " + it.message) }.getOrNull()

    /** Makes KueDiary's calendar hold exactly [events]. Call off the main thread. */
    @Synchronized
    fun mirror(context: Context, events: List<Event>) {
        if (!allowed(context)) return
        val id = calendarId(context) ?: return
        val cr = context.contentResolver
        runCatching {
            cr.delete(own(CalendarContract.Events.CONTENT_URI), CalendarContract.Events.CALENDAR_ID + " = ?", arrayOf(id.toString()))
            for (e in events) {
                val v = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, id)
                    put(CalendarContract.Events.TITLE, e.title)
                    put(CalendarContract.Events.EVENT_LOCATION, e.place)
                    put(CalendarContract.Events.DESCRIPTION, e.notes)
                    put(CalendarContract.Events.DTSTART, e.start)
                    put(CalendarContract.Events.ALL_DAY, if (e.allDay) 1 else 0)
                    put(CalendarContract.Events.EVENT_TIMEZONE, if (e.allDay) "UTC" else TimeZone.getDefault().id)
                    put(CalendarContract.Events.SYNC_DATA1, e.uid)
                    put(CalendarContract.Events.UID_2445, e.uid)
                    put(CalendarContract.Events.HAS_ALARM, if (e.reminder >= 0) 1 else 0)
                    val rule = Ics.rule(e)
                    if (rule != null) {
                        // A repeating event is kept by its length, not its end.
                        put(CalendarContract.Events.RRULE, rule)
                        put(CalendarContract.Events.DURATION, if (e.allDay) "P" + maxOf(1L, e.length / 86_400_000L) + "D" else "P" + (e.length / 1000L) + "S")
                        if (e.skips.isNotEmpty()) put(CalendarContract.Events.EXDATE, e.skips.sorted().joinToString(",") { exdate(it, e.allDay) })
                    } else put(CalendarContract.Events.DTEND, maxOf(e.end, e.start + if (e.allDay) 86_400_000L else 0L))
                }
                val made = cr.insert(own(CalendarContract.Events.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull() ?: continue
                if (e.reminder >= 0) cr.insert(
                    own(CalendarContract.Reminders.CONTENT_URI),
                    ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, made)
                        put(CalendarContract.Reminders.MINUTES, e.reminder)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    },
                )
            }
        }.onFailure { Report.note("phone calendar copy: " + it.message) }
    }

    private fun exdate(ms: Long, allDay: Boolean): String {
        val f = java.text.SimpleDateFormat(if (allDay) "yyyyMMdd" else "yyyyMMdd'T'HHmmss'Z'", java.util.Locale.UK)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(java.util.Date(ms))
    }
}
