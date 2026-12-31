// v2026.12.31
package android.content.pm

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import kue.base.Phone

class ApplicationInfo(val packageName: String = Phone.id) {

    val nativeLibraryDir: String?
        get() = null

    val dataDir: String
        get() = Phone.app.dataDir.path

    val sourceDir: String
        get() = ""

    var flags: Int = 0
    var category: Int = -1

    companion object {
        const val FLAG_DEBUGGABLE = 2
        const val FLAG_SYSTEM = 1
    }
}

class PackageInfo {
    var packageName: String = Phone.id
    var versionName: String? = Phone.version
    var versionCode: Int = Phone.build
    var longVersionCode: Long = Phone.build.toLong()
    var firstInstallTime: Long = 0
    var lastUpdateTime: Long = 0
}

class ServiceInfo {
    companion object {
        const val FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1
        const val FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK = 2
        const val FOREGROUND_SERVICE_TYPE_LOCATION = 8
        const val FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE = 16
    }
}

/** The app that answers a question put to every app, of which an iPhone tells nothing. */
class ResolveInfo {
    val activityInfo = ActivityInfo()
}

/** The other apps on the phone, as far as an iPhone says: whether one that has an address of its own is there. */
object PackageManager {
    const val PERMISSION_GRANTED = 0
    const val PERMISSION_DENIED = -1
    const val SIGNATURE_MATCH = 0
    const val GET_SIGNATURES = 64
    const val GET_SIGNING_CERTIFICATES = 0x08000000
    const val GET_META_DATA = 128
    const val MATCH_DEFAULT_ONLY = 0x00010000
    const val MATCH_ALL = 0x00020000
    const val FEATURE_CAMERA_FLASH = "android.hardware.camera.flash"
    const val FEATURE_CAMERA_ANY = "android.hardware.camera.any"
    const val FEATURE_PICTURE_IN_PICTURE = "android.software.picture_in_picture"
    const val FEATURE_LEANBACK = "android.software.leanback"

    open class NameNotFoundException(name: String? = null) : Exception(name)

    /** Other makers' apps by the name Android has for them, and the address each answers to on an iPhone. */
    val known = HashMap<String, String>()

    /** The names of other apps the phone has told of, by their addresses. */
    val labels = HashMap<String, String>()

    /** A Kue app's own address: art.kquinn.kuecar answers to kuecar:// */
    fun getLaunchIntentForPackage(pkg: String): Intent? {
        if (pkg == Phone.id) return Intent(Intent.ACTION_MAIN).setPackage(pkg)
        val door = known[pkg] ?: if (pkg.startsWith("art.kquinn.")) pkg.removePrefix("art.kquinn.") + "://" else null
        return if (door != null && Phone.canOpen(door)) Intent(Intent.ACTION_VIEW, Uri.parse(door)) else null
    }

    fun getLeanbackLaunchIntentForPackage(pkg: String): Intent? = null

    fun getPackageInfo(pkg: String, flags: Int): PackageInfo =
        if (pkg == Phone.id) PackageInfo() else throw NameNotFoundException(pkg)

    fun getApplicationInfo(pkg: String, flags: Int): ApplicationInfo =
        if (pkg == Phone.id || pkg in labels) ApplicationInfo(pkg) else throw NameNotFoundException(pkg)

    fun getApplicationLabel(info: ApplicationInfo): CharSequence = labels[info.packageName] ?: Phone.name

    fun hasSystemFeature(name: String): Boolean = name == FEATURE_CAMERA_FLASH || name == FEATURE_CAMERA_ANY

    fun resolveActivity(intent: Intent, flags: Int): ResolveInfo? = if (intent.data != null) ResolveInfo() else null

    fun queryIntentActivities(intent: Intent, flags: Int): List<ResolveInfo> = emptyList()

    fun checkPermission(permission: String, pkg: String): Int = PERMISSION_DENIED

    fun checkSignatures(a: String, b: String): Int = SIGNATURE_MATCH

    fun canRequestPackageInstalls(): Boolean = false

    fun setComponentEnabledSetting(of: ComponentName, state: Int, flags: Int) {}

    const val COMPONENT_ENABLED_STATE_ENABLED = 1
    const val COMPONENT_ENABLED_STATE_DISABLED = 2
    const val DONT_KILL_APP = 1
}
