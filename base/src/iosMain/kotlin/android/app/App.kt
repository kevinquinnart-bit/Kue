// v2026.12.31
package android.app

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.IBinder
import android.os.Parcelable
import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window
import androidx.activity.result.ActivityResult
import java.lang.Runnable
import java.lang.System
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import kue.base.Services

open class Application : Context() {
    open fun onCreate() {}

    open fun onTerminate() {}

    open fun onLowMemory() {}

    open fun onTrimMemory(level: Int) {}

    open fun onConfigurationChanged(now: Configuration) {}

    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?)

        fun onActivityStarted(activity: Activity)

        fun onActivityResumed(activity: Activity)

        fun onActivityPaused(activity: Activity)

        fun onActivityStopped(activity: Activity)

        fun onActivitySaveInstanceState(activity: Activity, outState: Bundle)

        fun onActivityDestroyed(activity: Activity)
    }

    internal val told = ArrayList<ActivityLifecycleCallbacks>()

    fun registerActivityLifecycleCallbacks(to: ActivityLifecycleCallbacks) {
        told += to
    }

    fun unregisterActivityLifecycleCallbacks(to: ActivityLifecycleCallbacks) {
        told -= to
    }
}

/** The app's one page of the phone. */
open class Activity : Context() {
    fun hasWindowFocus(): Boolean = true

    var intent: Intent = Intent(Intent.ACTION_MAIN)

    fun setIntent(to: Intent) {
        intent = to
    }

    val window: Window = Window()
    var title: CharSequence = ""
    var requestedOrientation: Int = -1

    val isChangingConfigurations: Boolean
        get() = false

    fun requestPermissions(names: Array<String>, code: Int) =
        Permissions.ask(names.toList()) { said ->
            val all = said.keys.toTypedArray()
            onRequestPermissionsResult(
                code,
                all,
                IntArray(all.size) {
                    if (said[all[it]] == true) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                },
            )
        }

    open fun onRequestPermissionsResult(code: Int, names: Array<String>, said: IntArray) {}

    var isFinishing: Boolean = false
        private set

    val isDestroyed: Boolean
        get() = isFinishing

    val isInPictureInPictureMode: Boolean
        get() = false

    fun enterPictureInPictureMode(how: PictureInPictureParams): Boolean = false

    open fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {}

    open fun dispatchKeyEvent(event: KeyEvent): Boolean = false

    val application: Application
        get() = Phone.app

    protected open fun onCreate(savedInstanceState: Bundle?) {}

    protected open fun onStart() {}

    protected open fun onResume() {}

    protected open fun onPause() {}

    protected open fun onStop() {}

    protected open fun onDestroy() {}

    protected open fun onRestart() {}

    protected open fun onNewIntent(intent: Intent) {}

    protected open fun onUserLeaveHint() {}

    protected open fun onSaveInstanceState(outState: Bundle) {}

    protected open fun onActivityResult(asked: Int, result: Int, data: Intent?) {}

    open fun onWindowFocusChanged(has: Boolean) {}

    open fun onConfigurationChanged(now: Configuration) {}

    open fun onBackPressed() {}

    internal fun make() = onCreate(null)

    internal fun start() = onStart()

    internal fun resume() = onResume()

    internal fun pause() = onPause()

    internal fun stop() = onStop()

    internal fun hand(more: Intent) = onNewIntent(more)

    fun runOnUiThread(run: Runnable) = Phone.onMain { run.run() }

    /** An iPhone app isn't closed from inside: it goes to its first page and waits. */
    fun finish() {}

    fun finishAffinity() {}

    fun finishAndRemoveTask() {}

    fun moveTaskToBack(any: Boolean): Boolean = false

    fun recreate() {}

    fun setResult(result: Int) {}

    fun setResult(result: Int, data: Intent?) {}

    fun getPreferences(mode: Int) = getSharedPreferences("activity", mode)

    fun startActivityForResult(intent: Intent, asked: Int) = startActivity(intent)

    /** On Android every page opened goes through here, and an app may listen; what they hear for isn't needed here. */
    open fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) = startActivity(intent)

    fun overridePendingTransition(a: Int, b: Int) {}

    fun setShowWhenLocked(on: Boolean) {}

    fun setTurnScreenOn(on: Boolean) {}

    fun shouldShowRequestPermissionRationale(name: String): Boolean = kue.base.Permissions.refused(name)

    companion object {
        const val RESULT_OK = -1
        const val RESULT_CANCELED = 0
        const val RESULT_FIRST_USER = 1
    }
}

/**
 * Work an app does out of sight. An iPhone runs it only while the app is open, unless it is of a kind the phone lets go
 * on (Services.stays), such as following where it is.
 */
abstract class Service : Context() {
    private var kind = 0

    open fun onCreate() {}

    open fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int = START_NOT_STICKY

    open fun onDestroy() {}

    open fun onTimeout(id: Int) {}

    open fun onTimeout(id: Int, kind: Int) {}

    abstract fun onBind(intent: Intent?): IBinder?

    fun startForeground(id: Int, notice: Notification) {}

    fun startForeground(id: Int, notice: Notification, kind: Int) {
        if (this.kind == kind) return
        this.kind = kind
        Services.stays[kind]?.invoke(true)
    }

    fun stopForeground(how: Int) = settle()

    fun stopForeground(remove: Boolean) = settle()

    /** It goes on out of sight no longer. */
    internal fun settle() {
        Services.stays[kind]?.invoke(false)
        kind = 0
    }

    fun stopSelf() = Doors.stop(this)

    fun stopSelf(id: Int) = Doors.stop(this)

    companion object {
        const val START_STICKY = 1
        const val START_NOT_STICKY = 2
        const val START_REDELIVER_INTENT = 3
        const val STOP_FOREGROUND_REMOVE = 1
        const val STOP_FOREGROUND_DETACH = 2
    }
}

/** Something to do later, when a notice is tapped or an alarm goes off. */
class PendingIntent
internal constructor(
    internal val how: Kind,
    val code: Int,
    internal val intent: Intent,
    internal val context: Context,
) : Parcelable {
    val creatorPackage: String
        get() = context.packageName

    internal enum class Kind {
        ACTIVITY,
        BROADCAST,
        SERVICE,
    }

    fun send() = Doors.send(this)

    fun send(context: Context, code: Int, more: Intent?) = send()

    fun cancel() {}

    /** Set when what it opens has an answer to hand back. */
    var asks: (((ActivityResult) -> Unit) -> Unit)? = null

    val intentSender: IntentSender
        get() = IntentSender(asks) { send() }

    /** The same thing to do, whatever goes with it. */
    internal val key: String
        get() =
            how.name +
                "|" +
                code +
                "|" +
                (intent.kind?.name ?: "") +
                "|" +
                (intent.action ?: "") +
                "|" +
                (intent.data ?: "")

    override fun equals(other: Any?): Boolean = other is PendingIntent && other.key == key

    override fun hashCode(): Int = key.hashCode()

    companion object {
        const val FLAG_ONE_SHOT = 0x40000000
        const val FLAG_NO_CREATE = 0x20000000
        const val FLAG_CANCEL_CURRENT = 0x10000000
        const val FLAG_UPDATE_CURRENT = 0x08000000
        const val FLAG_IMMUTABLE = 0x04000000
        const val FLAG_MUTABLE = 0x02000000

        fun getActivity(context: Context, code: Int, intent: Intent, flags: Int): PendingIntent =
            PendingIntent(Kind.ACTIVITY, code, intent, context)

        fun getBroadcast(context: Context, code: Int, intent: Intent, flags: Int): PendingIntent =
            PendingIntent(Kind.BROADCAST, code, intent, context)

        fun getService(context: Context, code: Int, intent: Intent, flags: Int): PendingIntent =
            PendingIntent(Kind.SERVICE, code, intent, context)

        fun getForegroundService(context: Context, code: Int, intent: Intent, flags: Int): PendingIntent =
            getService(context, code, intent, flags)
    }
}

/** Alarms: work done at a time while the app is open. A time that passes with it closed is caught up when it opens. */
class AlarmManager internal constructor() {
    fun set(kind: Int, at: Long, then: PendingIntent) = kue.base.Alarms.set(real(kind, at), then)

    fun setExact(kind: Int, at: Long, then: PendingIntent) = set(kind, at, then)

    fun setWindow(kind: Int, at: Long, within: Long, then: PendingIntent) = set(kind, at, then)

    fun setAndAllowWhileIdle(kind: Int, at: Long, then: PendingIntent) = set(kind, at, then)

    fun setExactAndAllowWhileIdle(kind: Int, at: Long, then: PendingIntent) = set(kind, at, then)

    fun setAlarmClock(clock: AlarmClockInfo, then: PendingIntent) = set(RTC_WAKEUP, clock.triggerTime, then)

    fun setInexactRepeating(kind: Int, at: Long, every: Long, then: PendingIntent) =
        kue.base.Alarms.set(real(kind, at), then, every)

    fun setRepeating(kind: Int, at: Long, every: Long, then: PendingIntent) =
        kue.base.Alarms.set(real(kind, at), then, every)

    fun cancel(then: PendingIntent) = kue.base.Alarms.cancel(then)

    fun canScheduleExactAlarms(): Boolean = true

    val nextAlarmClock: AlarmClockInfo?
        get() = null

    private fun real(kind: Int, at: Long): Long =
        if (kind == RTC || kind == RTC_WAKEUP) at else at - SystemClock.elapsedRealtime() + System.currentTimeMillis()

    class AlarmClockInfo(val triggerTime: Long, val showIntent: PendingIntent?)

    companion object {
        const val ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        const val RTC_WAKEUP = 0
        const val RTC = 1
        const val ELAPSED_REALTIME_WAKEUP = 2
        const val ELAPSED_REALTIME = 3
        const val INTERVAL_DAY = 86_400_000L
        const val INTERVAL_HOUR = 3_600_000L
    }
}

class KeyguardManager internal constructor() {
    val isDeviceSecure: Boolean
        get() = Doors.passcode?.invoke() ?: true

    val isKeyguardLocked: Boolean
        get() = false

    /** Asks for the iPhone's own face, finger or passcode. Null when it has no passcode, or the app has no part that asks. */
    fun createConfirmDeviceCredentialIntent(title: CharSequence?, description: CharSequence?): Intent? =
        if (Doors.passcode?.invoke() == true) Intent(CONFIRM).putExtra(Intent.EXTRA_TITLE, title?.toString()) else null

    companion object {
        const val CONFIRM = "android.app.action.CONFIRM_DEVICE_CREDENTIAL"
    }
}
