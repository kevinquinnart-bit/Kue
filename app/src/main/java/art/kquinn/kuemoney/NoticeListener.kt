// v2026.12.24
package art.kquinn.kuemoney

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.time.Instant
import java.time.ZoneId

/**
 * Hears every notification once the person allows it (Settings › Notification access), and keeps only those with a £
 * sum in them ("You spent £12.40 at Tesco"). Those from an app the person chose become spending; those from an app not
 * asked about yet wait for a yes or no (Spending page); everything else is ignored and nothing is kept of it. Nothing
 * leaves the phone.
 */
class NoticeListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName == packageName) return
        val extras = n.notification?.extras ?: return
        if ((n.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val body =
            (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
                ?.toString() ?: ""
        val day0 = Instant.ofEpochMilli(n.postTime).atZone(ZoneId.systemDefault()).toLocalDate()
        Notices.card(title, body, day0)?.let { c ->
            runCatching {
                Report.init(applicationContext)
                Books.init(applicationContext)
                Books.cardAlert(n.packageName, day0, c)
            }
                .onFailure { Report.note("card alert not kept: " + it.javaClass.simpleName) }
            return
        }
        val got = Notices.read(title, body) ?: return
        runCatching {
            Report.init(applicationContext)
            Books.init(applicationContext)
            val day = Instant.ofEpochMilli(n.postTime).atZone(ZoneId.systemDefault()).toLocalDate()
            val key = n.packageName + "|" + n.postTime + "|" + got.pence
            Books.notice(n.packageName, appName(this, n.packageName), day, got, key)
        }
            .onFailure { Report.note("notice not kept: " + it.javaClass.simpleName) }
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
    }
}
