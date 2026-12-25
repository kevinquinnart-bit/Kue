// v2026.12.25
package android.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import androidx.core.app.NotificationCompat
import kue.base.Notices

/** A notice, as it will show. */
class Notification : Parcelable {
    var channelId: String = ""
    var title: String = ""
    var text: String = ""
    var subText: String? = null
    var contentIntent: PendingIntent? = null
    var deleteIntent: PendingIntent? = null
    var actions: List<Action> = emptyList()
    var picture: Bitmap? = null
    var number: Int = 0
    var silent: Boolean = false
    var ongoing: Boolean = false
    var onlyOnce: Boolean = false
    var group: String? = null
    var goesAfter: Long = 0
    var extras: Bundle = Bundle()
    var flags: Int = 0
    var category: String? = null

    /** The time it stands for, when that isn't now. */
    var `when`: Long = 0

    class Action(val title: CharSequence, val actionIntent: PendingIntent?)

    class Builder(context: Context, channel: String) : NotificationCompat.Builder(context, channel)

    companion object {
        const val EXTRA_TITLE = "android.title"
        const val EXTRA_TEXT = "android.text"
        const val EXTRA_BIG_TEXT = "android.bigText"
        const val EXTRA_SUB_TEXT = "android.subText"
        const val FLAG_ONGOING_EVENT = 2
        const val FLAG_GROUP_SUMMARY = 0x200
        const val VISIBILITY_PUBLIC = 1
        const val VISIBILITY_PRIVATE = 0
        const val CATEGORY_ALARM = "alarm"
    }
}

class NotificationChannel(val id: String, var name: CharSequence, var importance: Int) {
    var description: String? = null
    var group: String? = null
    var lockscreenVisibility: Int = 1
    var vibrationPattern: LongArray? = null
    var sound: Uri? = null
        private set

    internal var quiet = false

    fun setShowBadge(on: Boolean) {}

    fun enableVibration(on: Boolean) {}

    fun enableLights(on: Boolean) {}

    fun setBypassDnd(on: Boolean) {}

    fun setSound(uri: Uri?, how: Any?) {
        sound = uri
        quiet = uri == null
    }
}

class NotificationChannelGroup(val id: String, val name: CharSequence)

/** Puts notices up and takes them down. */
class NotificationManager internal constructor() {
    fun notify(id: Int, notice: Notification) = Notices.show(null, id, notice)

    fun notify(tag: String?, id: Int, notice: Notification) = Notices.show(tag, id, notice)

    fun cancel(id: Int) = Notices.hide(null, id)

    fun cancel(tag: String?, id: Int) = Notices.hide(tag, id)

    fun cancelAll() = Notices.hideAll()

    fun areNotificationsEnabled(): Boolean = Notices.allowed

    fun createNotificationChannel(channel: NotificationChannel) = Notices.keep(channel)

    fun createNotificationChannels(channels: List<NotificationChannel>) = channels.forEach { Notices.keep(it) }

    fun createNotificationChannelGroup(group: NotificationChannelGroup) {}

    fun deleteNotificationChannel(id: String) = Notices.drop(id)

    fun getNotificationChannel(id: String): NotificationChannel? = Notices.channel(id)

    val notificationChannels: List<NotificationChannel>
        get() = Notices.channels()

    val activeNotifications: Array<StatusBarNotification>
        get() = Notices.showing()

    val importance: Int
        get() = if (Notices.allowed) IMPORTANCE_DEFAULT else IMPORTANCE_NONE

    val currentInterruptionFilter: Int
        get() = INTERRUPTION_FILTER_ALL

    fun canUseFullScreenIntent(): Boolean = false

    companion object {
        const val IMPORTANCE_NONE = 0
        const val IMPORTANCE_MIN = 1
        const val IMPORTANCE_LOW = 2
        const val IMPORTANCE_DEFAULT = 3
        const val IMPORTANCE_HIGH = 4
        const val INTERRUPTION_FILTER_ALL = 1
    }
}

class StatusBarNotification(val id: Int, val tag: String?, val notification: Notification)
