// v2026.12.31
package kue.base

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Vibrator
import android.os.VibratorManager
import android.telephony.TelephonyManager
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import java.lang.Class
import kotlin.reflect.KClass

/** The phone's services an app asks for by kind or by name. */
object Services {
    /** How each is made, the first time it is asked for. The parts an app uses beyond these add their own. */
    val makers =
        hashMapOf<KClass<*>, () -> Any>(
            NotificationManager::class to { NotificationManager() },
            ClipboardManager::class to { ClipboardManager() },
            AlarmManager::class to { AlarmManager() },
            ConnectivityManager::class to { ConnectivityManager() },
            PowerManager::class to { PowerManager() },
            Vibrator::class to { Vibrator() },
            VibratorManager::class to { VibratorManager() },
            BatteryManager::class to { BatteryManager() },
            KeyguardManager::class to { KeyguardManager() },
            TelephonyManager::class to { TelephonyManager() },
            ActivityManager::class to { ActivityManager() },
            AudioManager::class to { AudioManager() },
            WifiManager::class to { WifiManager() },
            NsdManager::class to { NsdManager() },
        )
    val names =
        hashMapOf<String, KClass<*>>(
            Context.NOTIFICATION_SERVICE to NotificationManager::class,
            Context.CLIPBOARD_SERVICE to ClipboardManager::class,
            Context.ALARM_SERVICE to AlarmManager::class,
            Context.CONNECTIVITY_SERVICE to ConnectivityManager::class,
            Context.POWER_SERVICE to PowerManager::class,
            Context.VIBRATOR_SERVICE to Vibrator::class,
            Context.BATTERY_SERVICE to BatteryManager::class,
            Context.ACTIVITY_SERVICE to ActivityManager::class,
            Context.AUDIO_SERVICE to AudioManager::class,
            Context.WIFI_SERVICE to WifiManager::class,
        )
    /** The kinds of service that go on with the app out of sight, and how each is told to begin and to end. */
    val stays = HashMap<Int, (Boolean) -> Unit>()
    private val made = HashMap<KClass<*>, Any>()

    private fun one(kind: KClass<*>): Any =
        synchronized(made) {
            made.getOrPut(kind) {
                makers[kind]?.invoke() ?: throw IllegalStateException("an iPhone has no " + kind.simpleName)
            }
        }

    @Suppress("UNCHECKED_CAST") fun <T : Any> get(kind: Class<T>): T = one(kind.kotlin) as T

    fun named(name: String): Any? = names[name]?.let { one(it) }
}

/**
 * The app's own receivers, services and workers, and how to make each: an iPhone app can't make one by its name alone.
 */
object Kinds {
    val receivers = HashMap<KClass<*>, () -> BroadcastReceiver>()
    val services = HashMap<KClass<*>, () -> Service>()
    val workers = HashMap<KClass<*>, (Context, WorkerParameters) -> ListenableWorker>()
}
