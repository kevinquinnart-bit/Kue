// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationCompat

/** On an iPhone the App Store brings new versions, so there is nothing to look for, fetch or offer. */
object Updates {
    /** A newer version, which here never comes this way. */
    class Latest(val code: Int, val name: String, val url: String, val news: String = "")

    var doing by mutableStateOf("")
    var offer by mutableStateOf<Latest?>(null)
    var putOff = 0
    const val readyCode = 0
    const val lastChecked = 0L

    fun check(): Latest = Latest(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, "")

    fun isNewer(it: Latest, than: Int): Boolean = it.code > than

    fun checkAndFetch(context: Context) {}

    fun installIfReady(context: Context) {}

    fun mayInstall(context: Context): Boolean = true

    fun openInstallPermission(context: Context): Boolean = true

    fun mayReopen(context: Context): Boolean = true

    fun openReopenPermission(context: Context): Boolean = true

    fun readyFor(code: Int): Boolean = false

    fun dropOffer() {}

    fun downloadNow(context: Context, progress: (Int) -> Unit) {}

    fun installNow(context: Context) {}

    suspend fun updateByHand(context: Context, say: (String) -> Unit): String = "The App Store brings new versions."
}

@Composable internal fun UpdateOffer(modifier: Modifier = Modifier) {}

/** An iPhone puts the app's own icon on every notice, and a tap opens the app. */
fun NotificationCompat.Builder.kueLook(context: Context): NotificationCompat.Builder = this

/** One row of a panel: its kind, its words, a detail at the end, and what a tap does. */
data class PanelRow(val kind: String, val text: String, val detail: String = "", val action: String = "")

/** The word an intent from another Kue app carries when it asks for a page. */
object KuePanelProvider {
    const val OPEN = "art.kquinn.kue.OPEN"
}

/** Opening again after an update is Android's to do, so there is no leave to ask for it here. */
object Reopen {
    fun mayAsk(context: Context): Boolean = false

    fun catchUp(context: Context) {}

    fun onStart(context: Context) {}

    fun afterUpdate(context: Context) {}
}
