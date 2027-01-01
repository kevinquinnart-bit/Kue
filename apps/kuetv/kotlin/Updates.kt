// v2027.01.01
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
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

    fun checkAndFetch(context: Context, byHand: Boolean = false) {}

    fun installIfReady(context: Context) {}

    fun left(context: Context) {}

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

/** Nor is there anything an update could cut off. */
object KueUpdate {
    @Composable fun Typing(text: String) {}

    fun opens(page: Intent) {}

    fun opened() {}

    fun quiet(context: Context): Boolean = false
}

/** Putting an update on while a TV is off is Android's to do. */
object Prepared {
    const val LABEL = "Update while the TV is in standby"

    fun suits(context: Context): Boolean = false

    fun say(context: Context) {}

    fun listen(context: Context) {}

    fun onStart(context: Context) {}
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
