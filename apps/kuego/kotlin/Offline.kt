// v2026.12.30
package art.kquinn.kuego

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kue.base.Swift
import kue.base.java

/**
 * London's map kept on the phone, for use with no signal: the dark map from zoomed-out down to street level (the map
 * draws closer in from the same pieces). Downloads only on Wi-Fi; one whole-app switch, on to start.
 */
object Offline {
    /** How far the download has got, 0 to 1; below 0 before anything is known. */
    var progress by mutableFloatStateOf(-1f)
        private set

    var bytes by mutableLongStateOf(0L)
        private set

    /** What is happening, in a few words. */
    var state by mutableStateOf("")
        private set

    var done by mutableStateOf(false)
        private set

    private fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** As KueGo opens. */
    fun opened(context: Context) = keepUp(context)

    /** Starts or carries on the download when the switch is on and the phone is on Wi-Fi. */
    fun keepUp(context: Context) {
        if (!Go.offline) {
            Swift.ask("map.keep", MapStyle.DARK_URL, false)
            state = "Off"
            return
        }
        val wifi = onWifi(context)
        Swift.hear("map.kept") { said ->
            val (got, all, size) = said.map { it.toString().toLongOrNull() ?: 0L }
            bytes = size
            if (all > 0) progress = got.toFloat() / all
            done = said[3] == "done"
            state = if (done) "Saved" else if (wifi) "Saving" else "Waits for Wi-Fi"
        }
        Swift.hear("map.trouble") { said ->
            Report.note("offline map: " + said[0])
            if (said[1] == "full") state = "Too big to save"
        }
        Swift.ask("map.keep", MapStyle.DARK_URL, wifi)
        if (!wifi && !done) state = "Waits for Wi-Fi"
    }

    /** Takes the kept map off the phone. */
    fun remove(@Suppress("UNUSED_PARAMETER") context: Context, after: () -> Unit) {
        Swift.hear("map.gone") { said ->
            (said.firstOrNull() as? String)?.let { Report.note("offline map delete: $it") }
            progress = -1f
            bytes = 0
            done = false
            state = "Off"
            after()
        }
        Swift.ask("map.forget")
    }

    /** "64 MB". */
    fun size(b: Long): String = if (b < 1_000_000) (b / 1000).toString() + " KB" else (b / 1_000_000).toString() + " MB"
}
