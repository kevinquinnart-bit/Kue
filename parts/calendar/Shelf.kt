// v2026.12.25
package kue.parts

import android.content.ContentResolver
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import kue.base.Phone
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStoreChangedNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue

/** The iPhone's calendars and what is in them, laid out in the columns an Android app asks for. */
internal object CalendarShelf {
    fun open() {
        ContentResolver.shelves += ::answer
        NSNotificationCenter.defaultCenter.addObserverForName(
            EKEventStoreChangedNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ ->
            Phone.app.contentResolver.notifyChange(CalendarContract.CONTENT_URI, null)
        }
    }

    private fun answer(uri: Uri, columns: Array<String>?, args: Array<String>?): Cursor? {
        val at = uri.toString()
        return when {
            at.startsWith(CalendarContract.Calendars.CONTENT_URI.toString()) -> calendars(columns ?: return null)
            at.startsWith(Instances.CONTENT_URI.toString()) -> {
                val (from, to) = at.split('/').takeLast(2).map { it.toLongOrNull() ?: 0L }
                entries(columns ?: return null, from, to, args?.firstOrNull()?.trim('%'))
            }
            else -> null
        }
    }

    private fun calendars(columns: Array<String>): Cursor {
        val out = MatrixCursor(columns)
        if (!Calendars.allowed) return out
        for (c in Calendars.all().sortedBy { it.source?.title.orEmpty() }) out.addRow(
            Array(columns.size) {
                when (columns[it]) {
                    CalendarContract.Calendars._ID -> Calendars.number(c)
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME -> c.title
                    CalendarContract.Calendars.ACCOUNT_NAME -> c.source?.title.orEmpty()
                    CalendarContract.Calendars.ACCOUNT_TYPE -> CalendarContract.ACCOUNT_TYPE_LOCAL
                    CalendarContract.Calendars.VISIBLE,
                    CalendarContract.Calendars.SYNC_EVENTS -> 1
                    else -> null
                }
            }
        )
        return out
    }

    /** Everything from [from] to [to] with [words] in its name, the soonest first. */
    private fun entries(columns: Array<String>, from: Long, to: Long, words: String?): Cursor {
        val out = MatrixCursor(columns)
        val all = Calendars.between(from, to).filter { words == null || it.title.orEmpty().contains(words, true) }
        for ((e, times) in all.map { it to Calendars.times(it) }.sortedBy { it.second.first }) out.addRow(
            Array(columns.size) {
                when (columns[it]) {
                    Instances.EVENT_ID -> number(e)
                    Instances.TITLE -> e.title
                    Instances.BEGIN -> times.first
                    Instances.END -> times.second
                    Instances.ALL_DAY -> if (e.allDay) 1 else 0
                    Instances.EVENT_LOCATION -> e.location
                    Instances.DESCRIPTION -> e.notes
                    Instances.CALENDAR_ID -> e.calendar?.let { c -> Calendars.number(c) }
                    else -> null
                }
            }
        )
        return out
    }

    private fun number(e: EKEvent): Long =
        e.eventIdentifier.orEmpty().fold(7L) { n, c -> n * 31 + c.code } and Long.MAX_VALUE
}
