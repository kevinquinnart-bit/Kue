// v2026.12.25
package android.provider

import android.net.Uri

/** The words other apps fill in a new calendar entry with. */
object CalendarContract {
    const val AUTHORITY = "com.android.calendar"
    const val ACCOUNT_TYPE_LOCAL = "LOCAL"
    const val EXTRA_EVENT_BEGIN_TIME = "beginTime"
    const val EXTRA_EVENT_END_TIME = "endTime"
    const val EXTRA_EVENT_ALL_DAY = "allDay"
    val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY")

    object Calendars {
        const val _ID = "_id"
        const val ACCOUNT_NAME = "account_name"
        const val ACCOUNT_TYPE = "account_type"
        const val CALENDAR_DISPLAY_NAME = "calendar_displayName"
        const val CALENDAR_COLOR = "calendar_color"
        const val VISIBLE = "visible"
        const val SYNC_EVENTS = "sync_events"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/calendars")
    }

    object Instances {
        const val EVENT_ID = "event_id"
        const val TITLE = "title"
        const val BEGIN = "begin"
        const val END = "end"
        const val ALL_DAY = "allDay"
        const val EVENT_LOCATION = "eventLocation"
        const val CALENDAR_ID = "calendar_id"
        const val DESCRIPTION = "description"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/instances/when")
    }

    object Events {
        const val TITLE = "title"
        const val EVENT_LOCATION = "eventLocation"
        const val DESCRIPTION = "description"
        const val RRULE = "rrule"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/events")
    }
}
