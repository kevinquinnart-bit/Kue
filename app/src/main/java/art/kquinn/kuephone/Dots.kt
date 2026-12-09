package art.kquinn.kuephone

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat

/**
 * Counts each app's notifications for the dots on its icon (and later, missed calls and texts shown large). Android
 * runs it only once the person has allowed KuePhone "notification access". Nothing is kept or sent anywhere: only
 * how many each app has right now.
 */
class Dots : NotificationListenerService() {
    override fun onListenerConnected() { connected = true; refresh() }
    override fun onListenerDisconnected() { connected = false; counts = emptyMap() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        counts = list
            .filter { !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .groupingBy { it.packageName }
            .eachCount()
    }

    companion object {
        /** How many notifications each app (by package) has now. */
        var counts by mutableStateOf<Map<String, Int>>(emptyMap())
            private set
        var connected by mutableStateOf(false)
            private set

        fun allowed(context: Context): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        /** Opens the phone's page where KuePhone's notification access is switched on. */
        fun ask(context: Context) {
            val own = ComponentName(context, Dots::class.java)
            val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, own.flattenToString())
            } else null
            val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            for (i in listOfNotNull(detail, general)) {
                if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
            }
        }
    }
}
