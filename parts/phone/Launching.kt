// v2026.12.25
package android.content.pm

import android.content.ComponentName
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.UserHandle

/** One thing an app offers from its icon. An iPhone keeps those to itself. */
class ShortcutInfo internal constructor(val id: String, val `package`: String, val shortLabel: CharSequence?) {
    val longLabel: CharSequence? = shortLabel
    val userHandle = UserHandle()
}

class LauncherApps {
    abstract class Callback {
        open fun onPackageRemoved(packageName: String, user: UserHandle) {}

        open fun onPackageAdded(packageName: String, user: UserHandle) {}

        open fun onPackageChanged(packageName: String, user: UserHandle) {}

        open fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {}

        open fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {}
    }

    fun registerCallback(to: Callback, on: Handler) {}

    fun unregisterCallback(to: Callback) {}

    fun startAppDetailsActivity(what: ComponentName, user: UserHandle, from: Rect?, how: Bundle?) {}
}
