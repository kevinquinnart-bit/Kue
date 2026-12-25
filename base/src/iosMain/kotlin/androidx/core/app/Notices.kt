// v2026.12.25
package androidx.core.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import java.lang.Class
import kue.base.Notices

class NotificationCompat private constructor() {
    open class Style {
        internal open fun put(on: Notification) {}
    }

    class BigTextStyle : Style() {
        private var text: String? = null
        private var title: String? = null

        fun bigText(to: CharSequence?): BigTextStyle = apply { text = to?.toString() }

        fun setBigContentTitle(to: CharSequence?): BigTextStyle = apply { title = to?.toString() }

        fun setSummaryText(to: CharSequence?): BigTextStyle = this

        override fun put(on: Notification) {
            text?.let { on.text = it }
            title?.let { on.title = it }
        }
    }

    class InboxStyle : Style() {
        private val lines = ArrayList<String>()

        fun addLine(line: CharSequence?): InboxStyle = apply { lines += line.toString() }

        fun setSummaryText(to: CharSequence?): InboxStyle = this

        fun setBigContentTitle(to: CharSequence?): InboxStyle = this

        override fun put(on: Notification) {
            if (lines.isNotEmpty()) on.text = lines.joinToString("\n")
        }
    }

    class BigPictureStyle : Style() {
        private var picture: Bitmap? = null

        fun bigPicture(to: Bitmap?): BigPictureStyle = apply { picture = to }

        fun bigLargeIcon(to: Bitmap?): BigPictureStyle = this

        override fun put(on: Notification) {
            on.picture = picture
        }
    }

    class Action(val icon: Int, val title: CharSequence, val actionIntent: PendingIntent?) {
        class Builder(private val icon: Int, private val title: CharSequence, private val then: PendingIntent?) {
            fun build(): Action = Action(icon, title, then)
        }
    }

    open class Builder(val context: Context, private val channel: String) {
        private val n = Notification()
        private val actions = ArrayList<Notification.Action>()
        private var style: Style? = null
        private var urgent = 0

        fun setSmallIcon(id: Int): Builder = this

        fun setLargeIcon(picture: Bitmap?): Builder = this

        fun setColor(to: Int): Builder = this

        fun setColorized(on: Boolean): Builder = this

        fun setContentTitle(to: CharSequence?): Builder = apply { n.title = to?.toString() ?: "" }

        fun setContentText(to: CharSequence?): Builder = apply { n.text = to?.toString() ?: "" }

        fun setSubText(to: CharSequence?): Builder = apply { n.subText = to?.toString() }

        fun setContentInfo(to: CharSequence?): Builder = this

        fun setTicker(to: CharSequence?): Builder = this

        fun setNumber(to: Int): Builder = apply { n.number = to }

        fun setContentIntent(to: PendingIntent?): Builder = apply { n.contentIntent = to }

        fun setDeleteIntent(to: PendingIntent?): Builder = apply { n.deleteIntent = to }

        fun setFullScreenIntent(to: PendingIntent?, high: Boolean): Builder = this

        fun setAutoCancel(on: Boolean): Builder = this

        fun setOngoing(on: Boolean): Builder = apply { n.ongoing = on }

        fun setOnlyAlertOnce(on: Boolean): Builder = apply { n.onlyOnce = on }

        fun setPriority(to: Int): Builder = apply { urgent = to }

        fun setCategory(to: String?): Builder = apply { n.category = to }

        fun setVisibility(to: Int): Builder = this

        fun setPublicVersion(to: Notification?): Builder = this

        fun setShowWhen(on: Boolean): Builder = this

        fun setWhen(to: Long): Builder = apply { n.`when` = to }

        fun setUsesChronometer(on: Boolean): Builder = this

        fun setTimeoutAfter(millis: Long): Builder = apply { n.goesAfter = millis }

        fun setProgress(most: Int, now: Int, unknown: Boolean): Builder = this

        fun setSilent(on: Boolean): Builder = apply { n.silent = on }

        fun setSound(to: Uri?): Builder = apply { if (to == null) n.silent = true }

        fun setVibrate(to: LongArray?): Builder = this

        fun setDefaults(to: Int): Builder = this

        fun setGroup(to: String?): Builder = apply { n.group = to }

        fun setGroupSummary(on: Boolean): Builder = apply {
            if (on) n.flags = n.flags or Notification.FLAG_GROUP_SUMMARY
        }

        fun setSortKey(to: String?): Builder = this

        fun setLocalOnly(on: Boolean): Builder = this

        fun setForegroundServiceBehavior(to: Int): Builder = this

        fun setExtras(to: Bundle?): Builder = apply { to?.let { n.extras = it } }

        fun addExtras(to: Bundle): Builder = apply { n.extras.putAll(to) }

        fun setChannelId(to: String): Builder = apply { n.channelId = to }

        fun setStyle(to: Style?): Builder = apply { style = to }

        fun addAction(icon: Int, title: CharSequence, then: PendingIntent?): Builder = apply {
            actions += Notification.Action(title, then)
        }

        fun addAction(action: Action): Builder = addAction(action.icon, action.title, action.actionIntent)

        fun build(): Notification {
            if (n.channelId.isEmpty()) n.channelId = channel
            style?.put(n)
            n.actions = actions
            return n
        }
    }

    companion object {
        const val PRIORITY_MIN = -2
        const val PRIORITY_LOW = -1
        const val PRIORITY_DEFAULT = 0
        const val PRIORITY_HIGH = 1
        const val PRIORITY_MAX = 2
        const val VISIBILITY_PUBLIC = 1
        const val VISIBILITY_PRIVATE = 0
        const val VISIBILITY_SECRET = -1
        const val CATEGORY_ALARM = "alarm"
        const val CATEGORY_REMINDER = "reminder"
        const val CATEGORY_EVENT = "event"
        const val CATEGORY_SERVICE = "service"
        const val CATEGORY_PROGRESS = "progress"
        const val CATEGORY_STATUS = "status"
        const val CATEGORY_TRANSPORT = "transport"
        const val DEFAULT_ALL = -1
        const val DEFAULT_SOUND = 1
        const val DEFAULT_VIBRATE = 2
        const val FOREGROUND_SERVICE_IMMEDIATE = 1
    }
}

class NotificationManagerCompat private constructor(private val manager: NotificationManager) {
    fun notify(id: Int, notice: Notification) = manager.notify(id, notice)

    fun notify(tag: String?, id: Int, notice: Notification) = manager.notify(tag, id, notice)

    fun cancel(id: Int) = manager.cancel(id)

    fun cancel(tag: String?, id: Int) = manager.cancel(tag, id)

    fun cancelAll() = manager.cancelAll()

    fun areNotificationsEnabled(): Boolean = Notices.allowed

    fun createNotificationChannel(channel: NotificationChannel) = manager.createNotificationChannel(channel)

    fun getNotificationChannel(id: String): NotificationChannel? = manager.getNotificationChannel(id)

    companion object {
        const val IMPORTANCE_NONE = 0
        const val IMPORTANCE_DEFAULT = 3

        fun from(context: Context): NotificationManagerCompat =
            NotificationManagerCompat(context.getSystemService(Class(NotificationManager::class)))

        fun getEnabledListenerPackages(context: Context): Set<String> = emptySet()
    }
}

object ServiceCompat {
    const val STOP_FOREGROUND_REMOVE = 1

    fun startForeground(service: Service, id: Int, notice: Notification, kind: Int) =
        service.startForeground(id, notice, kind)

    fun stopForeground(service: Service, how: Int) = service.stopForeground(how)
}

object ActivityCompat {
    fun requestPermissions(activity: Activity, names: Array<String>, code: Int) =
        kue.base.Permissions.ask(names.toList()) {}

    fun shouldShowRequestPermissionRationale(activity: Activity, name: String): Boolean =
        kue.base.Permissions.refused(name)
}
