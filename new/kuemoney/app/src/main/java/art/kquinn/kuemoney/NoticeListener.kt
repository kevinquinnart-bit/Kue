// v2026.12.30.2
package art.kquinn.kuemoney

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * Hears every notification once the person allows it (Settings › Notification access), and keeps only those that tell
 * of money moving ("You spent £12.40 at Tesco"). A listed bank's go in the spending by themselves; those of an app that
 * isn't a listed bank's wait for a yes or no; everything else is ignored and nothing is kept of it. Nothing leaves the
 * phone.
 */
class NoticeListener : NotificationListenerService() {
    /** Allowed, or back after a restart: what came meanwhile and is still showing is read too. */
    override fun onListenerConnected() {
        val showing = runCatching { activeNotifications }.getOrNull() ?: return
        for (n in showing.sortedBy { it.postTime }) hear(n)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) hear(sbn)
    }

    private fun hear(n: StatusBarNotification) {
        if (n.packageName == packageName) return
        val notice = n.notification ?: return
        if ((notice.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        runCatching {
            Report.init(applicationContext)
            Books.init(applicationContext)
            Starling.init(applicationContext)
            val heard = Heard(applicationContext)
            for ((i, told) in told(notice).withIndex()) {
                val (title, body) = told
                if (!heard.first(n.packageName, n.postTime, notice.`when`, i, title, body)) continue
                if (body == hiddenWords) {
                    Books.heardHidden(n.packageName, n.postTime)
                    continue
                }
                Books.hear(n.packageName, appName(this, n.packageName), n.postTime + i, title, body)
            }
        }
            .onFailure { Report.note("notice not kept: " + it.javaClass.simpleName) }
    }

    /** What Android puts in place of a notification's words when it takes a number in them for a security code. */
    private val hiddenWords by lazy {
        val id = Resources.getSystem().getIdentifier("redacted_notification_message", "string", "android")
        if (id == 0) "Sensitive notification content hidden" else getString(id)
    }

    /** A notification's title and words; one that lists several payments, a line each, is as many. */
    private fun told(n: Notification): List<Pair<String, String>> {
        val extras = n.extras ?: return emptyList()
        fun words(key: String) = extras.getCharSequence(key)?.toString()?.trim().orEmpty()
        val title = words(Notification.EXTRA_TITLE)
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
        if (lines.size > 1) return lines.map { title to it }
        val body = words(Notification.EXTRA_BIG_TEXT).ifEmpty { words(Notification.EXTRA_TEXT) }
        return listOf(title to body.ifEmpty { lines.firstOrNull().orEmpty() })
    }

    /** The notifications read already, as numbers that say nothing of what was in them, so none counts twice. */
    private class Heard(context: Context) {
        private val prefs = context.getSharedPreferences("heard", Context.MODE_PRIVATE)

        /**
         * Whether this one hasn't been read yet. [posted]: when it was put up. [made]: when its app made it, which
         * stays the same when an app puts the same one up again.
         */
        fun first(app: String, posted: Long, made: Long, line: Int, title: String, body: String): Boolean {
            val marks =
                listOf(posted, made)
                    .filter { it > 0 }
                    .map { listOf(app, it, line, title, body).hashCode().toString() }
                    .distinct()
            val before = prefs.getString("marks", "").orEmpty().split(' ').filter { it.isNotEmpty() }
            if (marks.any { it in before }) return false
            prefs.edit().putString("marks", (before + marks).takeLast(600).joinToString(" ")).apply()
            return true
        }
    }

    companion object {
        fun appName(context: Context, pkg: String): String = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }
            .getOrDefault(pkg)

        fun allowed(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        /** Android's page for notification access, on KueMoney where Android allows going straight to it. */
        fun openSettings(context: Context) {
            val direct =
                if (Build.VERSION.SDK_INT >= 30)
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(
                            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            ComponentName(context, NoticeListener::class.java).flattenToString(),
                        )
                else null
            val all = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            for (i in listOfNotNull(direct, all)) {
                if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            }
        }

        /**
         * The app's own Android page, where "Allow restricted settings" is (an app put on from a download, Android 13
         * on).
         */
        fun openAppInfo(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + context.packageName),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        /** Android's page for notifications, where "Enhanced notifications" is. */
        fun openAllNotices(context: Context) {
            for (action in listOf("android.settings.NOTIFICATION_SETTINGS", Settings.ACTION_SETTINGS)) {
                val open = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(open) }.isSuccess) return
            }
        }

        /** Android's page for another app's own notifications, where they can be off. */
        fun openNotices(context: Context, app: String) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, app)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
