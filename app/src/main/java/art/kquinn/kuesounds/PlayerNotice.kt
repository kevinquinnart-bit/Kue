// v2026.12.24
package art.kquinn.kuesounds

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.media3.session.DefaultMediaNotificationProvider

/**
 * The player in the pull-down. KueSounds puts it there whenever something plays, but Android hides it when
 * notifications are off for KueSounds, or when the player's own kind of notification has been switched off. This says
 * which, so the player screen can say so and open the right switch.
 */
object PlayerNotice {
    /** Media3's own name for the player's kind of notification ("Now playing" in the phone's settings). */
    private const val CHANNEL = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID

    /**
     * "" when the player can show; "off" when notifications are off for KueSounds; "player" when just the player's are.
     */
    var problem by mutableStateOf("")

    fun blocked(c: Context): String {
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return "off"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = runCatching {
                c.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)
            }
                .getOrNull()
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return "player"
        }
        return ""
    }

    fun check(c: Context) {
        problem = blocked(c)
    }

    /** For the report. */
    fun words(c: Context): String =
        when (blocked(c)) {
            "off" -> "hidden: notifications are off for KueSounds"
            "player" -> "hidden: the \"Now playing\" notifications are turned off for KueSounds"
            else -> "allowed"
        }

    /** Opens the switch that is off: Android's question if it hasn't been asked, otherwise the phone's settings. */
    fun fix(c: Context) {
        if (problem == "player" && Build.VERSION.SDK_INT >= 26) {
            runCatching {
                c.startActivity(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        } else Fixer.askNotices()
    }
}
