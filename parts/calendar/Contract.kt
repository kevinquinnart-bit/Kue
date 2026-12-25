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

    object Events {
        const val TITLE = "title"
        const val EVENT_LOCATION = "eventLocation"
        const val DESCRIPTION = "description"
        const val RRULE = "rrule"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/events")
    }
}
