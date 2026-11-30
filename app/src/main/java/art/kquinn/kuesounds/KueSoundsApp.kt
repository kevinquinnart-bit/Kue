package art.kquinn.kuesounds

import android.app.Application
import android.os.Build

/**
 * KueSounds starting. Casting is made ready here, as Google's cast kit asks, in the main part of the app only
 * (Kevin, 30 November 2026: "cast, add in").
 */
class KueSoundsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val main = Build.VERSION.SDK_INT < Build.VERSION_CODES.P || getProcessName() == packageName
        if (main) runCatching { androidx.media3.cast.Cast.getSingletonInstance(this).initialize() }
    }
}
