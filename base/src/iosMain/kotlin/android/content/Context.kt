// v2026.12.31
package android.content

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.PersistableBundle
import androidx.activity.result.ActivityResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.Class
import java.util.Locale
import java.util.concurrent.Executor
import kue.base.Doors
import kue.base.Permissions
import kue.base.Phone
import kue.base.Prefs
import kue.base.Res
import kue.base.Services
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

open class ActivityNotFoundException(message: String? = null) : RuntimeException(message)

/** The app's surroundings: its folders, its settings and the way to the rest of the phone. */
abstract class Context {
    open val applicationContext: Context
        get() = Phone.app

    val packageName: String
        get() = Phone.id

    val packageManager: PackageManager
        get() = PackageManager

    open val contentResolver: ContentResolver
        get() = ContentResolver.phone

    val applicationInfo: ApplicationInfo
        get() = ApplicationInfo()

    val filesDir: File
        get() = folder(NSApplicationSupportDirectory, "files")

    /** What is in here stays out of the iPhone's own backup. */
    val noBackupFilesDir: File
        get() = folder(NSApplicationSupportDirectory, "no_backup").also { if (!apart) apart = keepOut(it) }

    val dataDir: File
        get() = folder(NSApplicationSupportDirectory, "")

    val cacheDir: File
        get() = folder(NSCachesDirectory, "cache")

    val codeCacheDir: File
        get() = folder(NSCachesDirectory, "code")

    val externalCacheDir: File?
        get() = folder(NSCachesDirectory, "external")

    fun getExternalFilesDir(kind: String?): File? = folder(NSDocumentDirectory, kind ?: "")

    fun getDir(name: String, mode: Int): File = folder(NSApplicationSupportDirectory, "app_$name")

    fun getFileStreamPath(name: String): File = File(filesDir, name)

    fun getDatabasePath(name: String): File = File(folder(NSApplicationSupportDirectory, "databases"), name)

    fun openFileInput(name: String): FileInputStream = FileInputStream(File(filesDir, name))

    fun openFileOutput(name: String, mode: Int): FileOutputStream =
        FileOutputStream(File(filesDir, name), mode and MODE_APPEND != 0)

    fun deleteFile(name: String): Boolean = File(filesDir, name).delete()

    val resources: Resources
        get() = Resources

    val assets: AssetManager
        get() = AssetManager

    val mainExecutor: Executor
        get() = Executor { Phone.onMain { it.run() } }

    val mainLooper: Looper
        get() = Looper.getMainLooper()

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = Prefs.of(name)

    fun deleteSharedPreferences(name: String): Boolean = Prefs.drop(name)

    fun <T : Any> getSystemService(kind: Class<T>): T = Services.get(kind)

    fun getSystemService(name: String): Any? = Services.named(name)

    fun getString(id: Int, vararg args: Any?): String =
        Res.string(id).let { if (args.isEmpty()) it else kue.base.formatText(Locale.getDefault(), it, args) }

    fun getText(id: Int): CharSequence = Res.string(id)

    open fun startActivity(intent: Intent) = Doors.open(this, intent)

    open fun startActivity(intent: Intent, options: Bundle?) = startActivity(intent)

    fun startService(intent: Intent): ComponentName? = Doors.service(this, intent)

    fun startForegroundService(intent: Intent): ComponentName? = Doors.service(this, intent)

    fun stopService(intent: Intent): Boolean = Doors.stop(intent)

    fun sendBroadcast(intent: Intent) = Doors.broadcast(this, intent)

    fun sendBroadcast(intent: Intent, permission: String?) = Doors.broadcast(this, intent)

    fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? = Doors.listen(receiver, filter)

    fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? =
        Doors.listen(receiver, filter)

    fun unregisterReceiver(receiver: BroadcastReceiver) = Doors.hush(receiver)

    fun checkSelfPermission(name: String): Int =
        if (Permissions.has(name)) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED

    fun checkCallingOrSelfPermission(name: String): Int = checkSelfPermission(name)

    fun grantUriPermission(to: String, uri: Uri, flags: Int) {}

    val theme: Any?
        get() = null

    fun getColor(id: Int): Int = 0xFFFFFFFF.toInt()

    companion object {
        const val MODE_PRIVATE = 0
        const val MODE_APPEND = 0x8000
        const val RECEIVER_EXPORTED = 2
        const val RECEIVER_NOT_EXPORTED = 4
        const val BIND_AUTO_CREATE = 1
        const val CAMERA_SERVICE = "camera"
        const val SENSOR_SERVICE = "sensor"
        const val LOCATION_SERVICE = "location"
        const val NOTIFICATION_SERVICE = "notification"
        const val CONNECTIVITY_SERVICE = "connectivity"
        const val ACTIVITY_SERVICE = "activity"
        const val AUDIO_SERVICE = "audio"
        const val POWER_SERVICE = "power"
        const val VIBRATOR_SERVICE = "vibrator"
        const val CLIPBOARD_SERVICE = "clipboard"
        const val ALARM_SERVICE = "alarm"
        const val WIFI_SERVICE = "wifi"
        const val UI_MODE_SERVICE = "uimode"
        const val INPUT_METHOD_SERVICE = "input_method"
        const val WINDOW_SERVICE = "window"
        const val BLUETOOTH_SERVICE = "bluetooth"
        const val STORAGE_SERVICE = "storage"
        const val BATTERY_SERVICE = "batterymanager"
        const val TELEPHONY_SERVICE = "phone"
        const val DOWNLOAD_SERVICE = "download"

        private var apart = false

        private fun keepOut(of: File): Boolean =
            NSURL.fileURLWithPath(of.path).setResourceValue(true, NSURLIsExcludedFromBackupKey, null)

        private fun folder(which: ULong, name: String): File {
            val base = NSSearchPathForDirectoriesInDomains(which, NSUserDomainMask, true).first() as String
            return (if (name.isEmpty()) File(base) else File(base, name)).also { if (!it.exists()) it.mkdirs() }
        }
    }
}

/** A context that passes everything on to another. */
open class ContextWrapper(val baseContext: Context) : Context() {
    override val contentResolver: ContentResolver
        get() = baseContext.contentResolver
}

class ComponentName(val packageName: String, val className: String) {
    constructor(context: Context, kind: Class<*>) : this(context.packageName, kind.name)

    val shortClassName: String
        get() = className.removePrefix(packageName)

    fun flattenToString(): String = "$packageName/$className"

    override fun equals(other: Any?): Boolean =
        other is ComponentName && other.packageName == packageName && other.className == className

    override fun hashCode(): Int = packageName.hashCode() * 31 + className.hashCode()

    override fun toString(): String = flattenToString()
}

/** Something told what happened. */
abstract class BroadcastReceiver {
    abstract fun onReceive(context: Context, intent: Intent)

    var resultCode: Int = -1

    val isOrderedBroadcast: Boolean
        get() = false

    fun goAsync(): PendingResult = PendingResult()

    fun abortBroadcast() {}

    class PendingResult {
        fun finish() {}
    }
}

class IntentFilter() {
    constructor(action: String) : this() {
        addAction(action)
    }

    internal val actions = ArrayList<String>()
    var priority: Int = 0

    fun addAction(action: String) {
        actions += action
    }

    fun addDataScheme(scheme: String) {}

    fun addCategory(category: String) {}
}

interface SharedPreferences {
    fun getString(key: String, other: String?): String?

    fun getStringSet(key: String, other: Set<String>?): Set<String>?

    fun getInt(key: String, other: Int): Int

    fun getLong(key: String, other: Long): Long

    fun getFloat(key: String, other: Float): Float

    fun getBoolean(key: String, other: Boolean): Boolean

    operator fun contains(key: String): Boolean

    val all: Map<String, *>

    fun edit(): Editor

    fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)

    fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?)
    }

    interface Editor {
        fun putString(key: String, value: String?): Editor

        fun putStringSet(key: String, value: Set<String>?): Editor

        fun putInt(key: String, value: Int): Editor

        fun putLong(key: String, value: Long): Editor

        fun putFloat(key: String, value: Float): Editor

        fun putBoolean(key: String, value: Boolean): Editor

        fun remove(key: String): Editor

        fun clear(): Editor

        fun apply()

        fun commit(): Boolean
    }
}

/** What is on the clipboard. */
class ClipData(val description: ClipDescription, first: Item) {
    constructor(label: CharSequence?, kinds: Array<String>, first: Item) : this(ClipDescription(label, kinds), first)

    private val items = arrayListOf(first)

    val itemCount: Int
        get() = items.size

    fun getItemAt(index: Int): Item = items[index]

    fun addItem(item: Item) {
        items += item
    }

    class Item(val text: CharSequence?, val uri: Uri? = null) {
        constructor(uri: Uri) : this(null, uri)

        val intent: Intent?
            get() = null

        fun coerceToText(context: Context): CharSequence = text ?: uri?.toString() ?: ""
    }

    companion object {
        fun newPlainText(label: CharSequence?, text: CharSequence): ClipData =
            ClipData(ClipDescription(label, arrayOf("text/plain")), Item(text))

        fun newUri(resolver: ContentResolver?, label: CharSequence?, uri: Uri): ClipData =
            ClipData(ClipDescription(label, arrayOf("text/uri-list")), Item(uri))

        fun newRawUri(label: CharSequence?, uri: Uri): ClipData = newUri(null, label, uri)
    }
}

class ClipDescription(val label: CharSequence?, private val kinds: Array<String>) {
    var extras: PersistableBundle? = null

    fun hasMimeType(kind: String): Boolean = kinds.any {
        it == kind || kind.endsWith("/*") && it.startsWith(kind.dropLast(1))
    }

    companion object {
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        const val MIMETYPE_TEXT_PLAIN = "text/plain"
    }
}

class ClipboardManager internal constructor() {
    private val board
        get() = platform.UIKit.UIPasteboard.generalPasteboard

    fun setPrimaryClip(clip: ClipData) {
        val item = clip.getItemAt(0)
        val text = item.text?.toString() ?: item.uri.toString()
        // A secret goes from the clipboard by itself after two minutes, and not to the person's other devices.
        if (clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
            board.setItems(
                listOf(mapOf<Any?, Any?>("public.utf8-plain-text" to text)),
                mapOf<Any?, Any?>(
                    platform.UIKit.UIPasteboardOptionLocalOnly to true,
                    platform.UIKit.UIPasteboardOptionExpirationDate to
                        platform.Foundation.NSDate(platform.Foundation.NSDate().timeIntervalSinceReferenceDate + 120),
                ),
            )
        else board.string = text
    }

    val primaryClip: ClipData?
        get() = board.string?.let { ClipData.newPlainText(null, it) }

    val primaryClipDescription: ClipDescription?
        get() = if (board.hasStrings) ClipDescription(null, arrayOf("text/plain")) else null

    fun hasPrimaryClip(): Boolean = board.hasStrings

    fun clearPrimaryClip() {
        board.setItems(emptyList<Any>())
    }
}

/** Named values for a row. */
class ContentValues(size: Int = 8) {
    internal val all = LinkedHashMap<String, Any?>()

    fun put(name: String, value: String?) = keep(name, value)

    fun put(name: String, value: Int?) = keep(name, value)

    fun put(name: String, value: Long?) = keep(name, value)

    fun put(name: String, value: Double?) = keep(name, value)

    fun put(name: String, value: Float?) = keep(name, value)

    fun put(name: String, value: Boolean?) = keep(name, value)

    fun put(name: String, value: ByteArray?) = keep(name, value)

    private fun keep(name: String, value: Any?) {
        all[name] = value
    }

    fun putNull(name: String) = keep(name, null)

    fun get(name: String): Any? = all[name]

    fun getAsString(name: String): String? = all[name]?.toString()

    fun getAsLong(name: String): Long? = (all[name] as? Number)?.toLong()

    fun getAsInteger(name: String): Int? = (all[name] as? Number)?.toInt()

    fun containsKey(name: String): Boolean = name in all

    fun remove(name: String) {
        all.remove(name)
    }

    fun clear() = all.clear()

    fun size(): Int = all.size

    fun keySet(): Set<String> = all.keys
}

object ContentUris {
    fun withAppendedId(uri: Uri, id: Long): Uri = Uri.withAppendedPath(uri, id.toString())

    fun parseId(uri: Uri): Long = uri.lastPathSegment?.toLongOrNull() ?: -1

    fun appendId(to: Uri.Builder, id: Long): Uri.Builder = to.appendPath(id.toString())
}

class IntentSender(
    /** For a page that has an answer of its own to hand back. */
    val ask: (((ActivityResult) -> Unit) -> Unit)? = null,
    internal val run: () -> Unit,
)

interface DialogInterface {
    fun dismiss()

    fun cancel()

    fun interface OnClickListener {
        fun onClick(dialog: DialogInterface, which: Int)
    }

    fun interface OnDismissListener {
        fun onDismiss(dialog: DialogInterface)
    }

    fun interface OnCancelListener {
        fun onCancel(dialog: DialogInterface)
    }
}
