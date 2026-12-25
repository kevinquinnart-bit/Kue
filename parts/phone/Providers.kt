// v2026.12.25
package android.provider

import android.content.Context
import android.net.Uri

object AlarmClock {
    const val ACTION_SET_ALARM = "android.intent.action.SET_ALARM"
    const val ACTION_SET_TIMER = "android.intent.action.SET_TIMER"
    const val ACTION_SHOW_ALARMS = "android.intent.action.SHOW_ALARMS"
    const val EXTRA_HOUR = "android.intent.extra.alarm.HOUR"
    const val EXTRA_MINUTES = "android.intent.extra.alarm.MINUTES"
    const val EXTRA_LENGTH = "android.intent.extra.alarm.LENGTH"
    const val EXTRA_SKIP_UI = "android.intent.extra.alarm.SKIP_UI"
    const val EXTRA_MESSAGE = "android.intent.extra.alarm.MESSAGE"
}

object Telephony {
    object Sms {
        fun getDefaultSmsPackage(context: Context): String = "com.apple.MobileSMS"
    }
}

object ContactsContract {
    object Contacts {
        const val _ID = "_id"
        val CONTENT_URI: Uri = Uri.parse("contacts://")
    }
}
