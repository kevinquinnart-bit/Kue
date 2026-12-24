// v2026.12.24
package art.kquinn.kuesounds

import android.app.Application
import android.os.Build
import androidx.media3.cast.Cast

/** KueSounds starting. Casting is made ready here, as Google's cast kit asks, in the main part of the app only. */
class KueSoundsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val main = Build.VERSION.SDK_INT < Build.VERSION_CODES.P || getProcessName() == packageName
        if (main) runCatching { Cast.getSingletonInstance(this).initialize() }
    }
}
