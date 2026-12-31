// v2026.12.31
package android.os

import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.Class
import java.lang.Runnable
import java.lang.Runtime
import java.lang.Thread
import java.util.Locale
import java.util.UUID
import kue.base.Phone
import kue.base.synchronized
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.Foundation.lowPowerModeEnabled
import platform.UIKit.UIDevice
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

object Build {
    const val MANUFACTURER = "Apple"
    const val BRAND = "Apple"
    val MODEL: String
        get() = UIDevice.currentDevice.model

    val DEVICE: String
        get() = MODEL

    val PRODUCT: String
        get() = MODEL

    val SUPPORTED_ABIS = arrayOf("arm64-v8a")
    const val FINGERPRINT = "apple"
    const val DISPLAY = "iOS"

    object VERSION {
        const val SDK_INT = 36
        val RELEASE: String
            get() = UIDevice.currentDevice.systemVersion

        const val CODENAME = "REL"
    }

    object VERSION_CODES {
        const val LOLLIPOP = 21
        const val M = 23
        const val N = 24
        const val N_MR1 = 25
        const val O = 26
        const val O_MR1 = 27
        const val P = 28
        const val Q = 29
        const val R = 30
        const val S = 31
        const val S_V2 = 32
        const val TIRAMISU = 33
        const val UPSIDE_DOWN_CAKE = 34
        const val VANILLA_ICE_CREAM = 35
        const val BAKLAVA = 36
    }
}

interface Parcelable

/** Named values handed from one part of an app to another. */
open class Bundle() : Parcelable {
    constructor(from: Bundle) : this() {
        all.putAll(from.all)
    }

    internal val all = LinkedHashMap<String, Any?>()

    val size: Int
        get() = all.size

    val isEmpty: Boolean
        get() = all.isEmpty()

    fun keySet(): Set<String> = all.keys

    fun containsKey(name: String): Boolean = name in all

    fun remove(name: String) {
        all.remove(name)
    }

    fun clear() = all.clear()

    fun putAll(from: Bundle) = all.putAll(from.all)

    fun get(name: String): Any? = all[name]

    fun putString(name: String, value: String?) = put(name, value)

    fun putCharSequence(name: String, value: CharSequence?) = put(name, value)

    fun putInt(name: String, value: Int) = put(name, value)

    fun putLong(name: String, value: Long) = put(name, value)

    fun putFloat(name: String, value: Float) = put(name, value)

    fun putDouble(name: String, value: Double) = put(name, value)

    fun putBoolean(name: String, value: Boolean) = put(name, value)

    fun putBundle(name: String, value: Bundle?) = put(name, value)

    fun putStringArray(name: String, value: Array<String>?) = put(name, value)

    fun putIntArray(name: String, value: IntArray?) = put(name, value)

    fun putLongArray(name: String, value: LongArray?) = put(name, value)

    fun putFloatArray(name: String, value: FloatArray?) = put(name, value)

    fun putByteArray(name: String, value: ByteArray?) = put(name, value)

    fun putStringArrayList(name: String, value: ArrayList<String>?) = put(name, value)

    fun putParcelable(name: String, value: Parcelable?) = put(name, value)

    fun putParcelableArrayList(name: String, value: ArrayList<out Parcelable>?) = put(name, value)

    private fun put(name: String, value: Any?) {
        all[name] = value
    }

    fun getString(name: String): String? = all[name] as? String

    fun getString(name: String, other: String): String = all[name] as? String ?: other

    fun getCharSequence(name: String): CharSequence? = all[name] as? CharSequence

    fun getInt(name: String): Int = getInt(name, 0)

    fun getInt(name: String, other: Int): Int = (all[name] as? Number)?.toInt() ?: other

    fun getLong(name: String): Long = getLong(name, 0)

    fun getLong(name: String, other: Long): Long = (all[name] as? Number)?.toLong() ?: other

    fun getFloat(name: String): Float = getFloat(name, 0f)

    fun getFloat(name: String, other: Float): Float = (all[name] as? Number)?.toFloat() ?: other

    fun getDouble(name: String, other: Double = 0.0): Double = (all[name] as? Number)?.toDouble() ?: other

    fun getBoolean(name: String): Boolean = getBoolean(name, false)

    fun getBoolean(name: String, other: Boolean): Boolean = all[name] as? Boolean ?: other

    fun getBundle(name: String): Bundle? = all[name] as? Bundle

    @Suppress("UNCHECKED_CAST") fun getStringArray(name: String): Array<String>? = all[name] as? Array<String>

    fun getIntArray(name: String): IntArray? = all[name] as? IntArray

    fun getLongArray(name: String): LongArray? = all[name] as? LongArray

    fun getFloatArray(name: String): FloatArray? = all[name] as? FloatArray

    fun getByteArray(name: String): ByteArray? = all[name] as? ByteArray

    @Suppress("UNCHECKED_CAST")
    fun getStringArrayList(name: String): ArrayList<String>? = all[name] as? ArrayList<String>

    fun getParcelable(name: String): Parcelable? = all[name] as? Parcelable

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getParcelable(name: String, kind: Class<T>): T? =
        all[name]?.let { if (kind.isInstance(it)) it as T else null }

    @Suppress("UNCHECKED_CAST")
    fun <T : Parcelable> getParcelableArrayList(name: String): ArrayList<T>? = all[name] as? ArrayList<T>

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getParcelableArrayList(name: String, kind: Class<T>): ArrayList<T>? = all[name] as? ArrayList<T>

    override fun toString(): String = "Bundle$all"

    companion object {
        val EMPTY = Bundle()
    }
}

class PersistableBundle(size: Int = 4) : Bundle()

/** The line of work the screen is drawn on. */
class Looper private constructor(internal val main: Boolean) {
    val thread: Thread
        get() = Thread.currentThread()

    val isCurrentThread: Boolean
        get() = main && NSThread.isMainThread

    fun quit() {}

    fun quitSafely() {}

    companion object {
        private val one = Looper(true)

        fun getMainLooper(): Looper = one

        fun myLooper(): Looper? = if (NSThread.isMainThread) one else null
    }
}

class Message {
    var what = 0
    var arg1 = 0
    var arg2 = 0
    var obj: Any? = null
}

/** Work put on the screen's own line, now or later. */
open class Handler(looper: Looper? = null) {
    private class Job(val run: Runnable, val token: Any?) {
        var off = false
    }

    private val waiting = ArrayList<Job>()

    open fun handleMessage(message: Message) {}

    fun post(run: Runnable): Boolean = postDelayed(run, 0)

    fun postDelayed(run: Runnable, millis: Long): Boolean = postDelayed(run, null, millis)

    fun postDelayed(run: Runnable, token: Any?, millis: Long): Boolean {
        val job = Job(run, token)
        synchronized(waiting) { waiting += job }
        val go = {
            synchronized(waiting) { waiting.remove(job) }
            if (!job.off) run.run()
        }
        if (millis <= 0) dispatch_async(dispatch_get_main_queue(), go)
        else dispatch_after(dispatch_time(DISPATCH_TIME_NOW, millis * 1_000_000), dispatch_get_main_queue(), go)
        return true
    }

    fun postAtTime(run: Runnable, at: Long): Boolean = postDelayed(run, at - SystemClock.uptimeMillis())

    fun postAtFrontOfQueue(run: Runnable): Boolean = post(run)

    private fun drop(which: (Job) -> Boolean) =
        synchronized(waiting) {
            waiting.filter(which).forEach { it.off = true }
            waiting.removeAll(which)
            Unit
        }

    fun removeCallbacks(run: Runnable) = drop { it.run === run }

    fun removeCallbacksAndMessages(token: Any?) = drop { token == null || it.token === token }

    fun hasCallbacks(run: Runnable): Boolean = synchronized(waiting) { waiting.any { it.run === run } }

    fun obtainMessage(what: Int, obj: Any? = null): Message =
        Message().also {
            it.what = what
            it.obj = obj
        }

    fun sendMessage(message: Message): Boolean = post(Runnable { handleMessage(message) })

    fun sendEmptyMessage(what: Int): Boolean = sendMessage(obtainMessage(what))

    fun sendEmptyMessageDelayed(what: Int, millis: Long): Boolean =
        postDelayed(Runnable { handleMessage(obtainMessage(what)) }, what, millis)

    fun removeMessages(what: Int) = drop { it.token == what }

    val looper: Looper
        get() = Looper.getMainLooper()
}

class HandlerThread(name: String, priority: Int = 0) : Thread(name) {
    val looper: Looper
        get() = Looper.getMainLooper()

    fun quitSafely(): Boolean = true

    fun quit(): Boolean = true
}

object SystemClock {
    fun uptimeMillis(): Long = (NSProcessInfo.processInfo.systemUptime * 1000).toLong()

    fun elapsedRealtime(): Long = uptimeMillis()

    fun elapsedRealtimeNanos(): Long = (NSProcessInfo.processInfo.systemUptime * 1e9).toLong()

    fun sleep(millis: Long) = Thread.sleep(millis)
}

object Process {
    const val THREAD_PRIORITY_BACKGROUND = 10
    const val THREAD_PRIORITY_AUDIO = -16
    const val THREAD_PRIORITY_URGENT_AUDIO = -19
    const val THREAD_PRIORITY_DEFAULT = 0

    fun myPid(): Int = platform.posix.getpid()

    fun myUid(): Int = 0

    fun setThreadPriority(to: Int) {}

    fun killProcess(id: Int) {}
}

open class Binder : IBinder {
    companion object {
        fun getCallingUid(): Int = 0
    }
}

interface IBinder

object Environment {
    const val MEDIA_MOUNTED = "mounted"
    const val DIRECTORY_DOWNLOADS = "Download"
    const val DIRECTORY_PICTURES = "Pictures"
    const val DIRECTORY_DCIM = "DCIM"
    const val DIRECTORY_MUSIC = "Music"
    const val DIRECTORY_MOVIES = "Movies"
    const val DIRECTORY_DOCUMENTS = "Documents"

    fun getExternalStorageState(): String = MEDIA_MOUNTED

    fun getExternalStorageDirectory(): File = Phone.app.getExternalFilesDir(null)!!

    fun getExternalStoragePublicDirectory(kind: String): File = Phone.app.getExternalFilesDir(kind)!!

    fun getDataDirectory(): File = Phone.app.filesDir

    fun isExternalStorageManager(): Boolean = false
}

class StatFs(path: String) {
    private val file = File(path)

    val availableBytes: Long
        get() = file.usableSpace

    val totalBytes: Long
        get() = file.totalSpace
}

class CancellationSignal {
    var isCanceled: Boolean = false
        private set

    private var told: OnCancelListener? = null

    fun cancel() {
        isCanceled = true
        told?.onCancel()
    }

    fun setOnCancelListener(to: OnCancelListener?) {
        told = to
    }

    fun interface OnCancelListener {
        fun onCancel()
    }
}

/** A file opened for reading or writing. */
class ParcelFileDescriptor private constructor(internal val file: File, private val mode: Int) : Closeable {
    val statSize: Long
        get() = file.length()

    private var inside: FileDescriptor? = null

    /** The file itself, opened the first time it is asked for. */
    val fileDescriptor: FileDescriptor
        get() =
            inside
                ?: FileDescriptor(platform.posix.open(file.path, platform.posix.O_RDONLY))
                    .also {
                        if (it.fd < 0) throw FileNotFoundException(file.path)
                        inside = it
                    }

    override fun close() {
        inside?.let { platform.posix.close(it.fd) }
        inside = null
    }

    class AutoCloseInputStream(of: ParcelFileDescriptor) : FileInputStream(of.file)

    class AutoCloseOutputStream(of: ParcelFileDescriptor) : FileOutputStream(of.file)

    companion object {
        const val MODE_READ_ONLY = 0x10000000
        const val MODE_WRITE_ONLY = 0x20000000
        const val MODE_READ_WRITE = 0x30000000
        const val MODE_CREATE = 0x08000000
        const val MODE_TRUNCATE = 0x04000000

        fun open(file: File, mode: Int): ParcelFileDescriptor = ParcelFileDescriptor(file, mode)
    }
}

/** The phone's buzz: a tap for a short one, and the iPhone's own buzz, felt in a pocket, for one of a tenth of a second or more. */
open class Vibrator internal constructor() {
    private var turn = 0

    fun hasVibrator(): Boolean = true

    fun vibrate(millis: Long) = vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE))

    fun vibrate(pattern: LongArray, again: Int) = vibrate(VibrationEffect.createWaveform(pattern, again))

    fun vibrate(how: VibrationEffect) = Phone.onMain {
        val mine = ++turn
        for ((at, long) in how.parts) {
            if (long < LONG) later(at, mine) { tap() }
            else for (n in 0..(long - 1) / BUZZ) later(at + n * BUZZ, mine) { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate) }
        }
    }

    fun cancel() {
        turn++
    }

    private fun later(wait: Long, mine: Int, does: () -> Unit) {
        if (wait <= 0) does() else Handler().postDelayed({ if (mine == turn) does() }, wait)
    }

    private fun tap() =
        UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()

    private companion object {
        const val LONG = 100L

        /** How long the iPhone's own buzz and the quiet after it take, in thousandths of a second. */
        const val BUZZ = 500L
    }
}

class VibratorManager internal constructor() {
    val defaultVibrator: Vibrator = Vibrator()
}

/** When each buzz begins and how long it lasts, in thousandths of a second. */
class VibrationEffect private constructor(internal val parts: List<Pair<Long, Long>>) {
    companion object {
        const val DEFAULT_AMPLITUDE = -1
        const val EFFECT_CLICK = 0
        const val EFFECT_TICK = 2
        const val EFFECT_HEAVY_CLICK = 5

        fun createOneShot(millis: Long, strength: Int): VibrationEffect = VibrationEffect(listOf(0L to millis))

        /** Still, buzzing, still, buzzing, and so on. */
        fun createWaveform(times: LongArray, again: Int): VibrationEffect =
            createWaveform(times, IntArray(times.size) { if (it % 2 == 0) 0 else 255 }, again)

        fun createWaveform(times: LongArray, strengths: IntArray, again: Int): VibrationEffect {
            var at = 0L
            val parts = ArrayList<Pair<Long, Long>>()
            for ((i, long) in times.withIndex()) {
                if (strengths[i] != 0 && long > 0) parts += at to long
                at += long
            }
            return VibrationEffect(parts)
        }

        fun createPredefined(which: Int): VibrationEffect = VibrationEffect(listOf(0L to 20L))
    }
}

/** Keeping the phone awake: an iPhone app keeps only its own screen on. */
class PowerManager internal constructor() {
    fun newWakeLock(kind: Int, name: String): WakeLock = WakeLock()

    fun isIgnoringBatteryOptimizations(pkg: String): Boolean = true

    val isPowerSaveMode: Boolean
        get() = NSProcessInfo.processInfo.lowPowerModeEnabled

    val isInteractive: Boolean
        get() = true

    class WakeLock internal constructor() {
        var isHeld = false
            private set

        fun setReferenceCounted(on: Boolean) {}

        fun acquire() {
            isHeld = true
        }

        fun acquire(millis: Long) = acquire()

        fun release() {
            isHeld = false
        }
    }

    companion object {
        const val PARTIAL_WAKE_LOCK = 1
        const val SCREEN_BRIGHT_WAKE_LOCK = 10
    }
}

class BatteryManager internal constructor() {
    fun getIntProperty(which: Int): Int {
        UIDevice.currentDevice.batteryMonitoringEnabled = true
        return (UIDevice.currentDevice.batteryLevel * 100).toInt()
    }

    /** An iPhone doesn't say how long is left. */
    fun computeChargeTimeRemaining(): Long = -1

    companion object {
        const val BATTERY_PROPERTY_CAPACITY = 4
        const val EXTRA_LEVEL = "level"
        const val EXTRA_SCALE = "scale"
        const val EXTRA_STATUS = "status"
        const val BATTERY_STATUS_UNKNOWN = 1
        const val BATTERY_STATUS_CHARGING = 2
        const val BATTERY_STATUS_DISCHARGING = 3
        const val BATTERY_STATUS_FULL = 5
    }
}

object UserHandle

/** The languages the phone is set to, the first one first. */
class LocaleList internal constructor(private val all: List<Locale>) {
    operator fun get(i: Int): Locale = all[i]

    fun size(): Int = all.size

    fun isEmpty(): Boolean = all.isEmpty()

    companion object {
        fun getDefault(): LocaleList = LocaleList(listOf(Locale.getDefault()))
    }
}

object StrictMode {
    fun setVmPolicy(to: Any?) {}
}

object Debug {
    fun isDebuggerConnected(): Boolean = false

    /** An iPhone keeps one count for everything an app holds. */
    fun getNativeHeapAllocatedSize(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
}

class SystemProperties

class RemoteException(message: String? = null) : Exception(message)

class ParcelUuid(val uuid: UUID) {
    override fun equals(other: Any?): Boolean = other is ParcelUuid && other.uuid == uuid

    override fun hashCode(): Int = uuid.hashCode()

    override fun toString(): String = uuid.toString()
}
