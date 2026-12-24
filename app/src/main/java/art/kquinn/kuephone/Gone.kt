// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserManager
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Uninstalled apps cleared off the home screen, the dock and out of folders. Android says when an app is going, but not
 * to an app that is closed or updating itself. So what is on the home screen is checked against what is on the phone
 * each time the apps are read.
 */
object Gone {
    /**
     * The apps on [layout] that aren't among [onPhone]. Websites and shortcuts aren't apps, so they are never counted.
     */
    fun missing(layout: Layout, onPhone: Set<String>): Set<String> =
        layout.keys().filter { !Pins.isPin(it) && '/' in it && it !in onPhone }.toSet()

    /**
     * Clears every app that has really gone. One only being updated, or on a memory card that is out, keeps its place.
     */
    suspend fun clear(context: Context) {
        if (!Apps.loaded || Apps.all.isEmpty()) return
        val first = missing(Store.layout, Apps.byKey.keys).filter { gone(context, it) }
        if (first.isEmpty()) return
        // Asked again in a moment: an app is off the phone for an instant while it is being updated.
        delay(1500)
        val left = first.filter { gone(context, it) }.toSet()
        if (left.isEmpty()) return
        Store.update { l -> l.prune(l.keys() - left) }
        // Put on again later, it is a new app again.
        Phone.knownApps?.let { Phone.knowApps(it - left) }
        Report.note(
            "cleared " +
                left.size +
                " no longer on the phone: " +
                left.take(10).joinToString(", ") { it.substringBefore('/') }
        )
    }

    /** Whether the app [key] can't be opened on this phone any more. */
    private suspend fun gone(context: Context, key: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                    val pkg = key.substringBefore('/')
                    val um = context.getSystemService(UserManager::class.java)
                    val serial = key.substringAfter('@', "").toLongOrNull()
                    // Its work profile has gone, and it with it; one only switched off keeps its apps.
                    val user =
                        if (serial == null) Process.myUserHandle()
                        else um.getUserForSerialNumber(serial) ?: return@runCatching true
                    if (serial != null && !um.isUserRunning(user)) return@runCatching false
                    val there =
                        context.getSystemService(LauncherApps::class.java).getActivityList(pkg, user).any {
                            Apps.keyOf(it.componentName, serial ?: 0L, serial == null) == key
                        }
                    !there && !(serial == null && onCardThatIsOut(context, pkg))
                }
                .getOrDefault(false)
        }

    private fun onCardThatIsOut(context: Context, pkg: String): Boolean = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
        info.flags and ApplicationInfo.FLAG_INSTALLED != 0 &&
            info.storageUuid != StorageManager.UUID_DEFAULT &&
            runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isFailure
    }
        .getOrDefault(false)
}
