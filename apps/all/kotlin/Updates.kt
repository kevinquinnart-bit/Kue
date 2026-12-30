// v2026.12.30
package art.kquinn.kueapp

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
    var doing by mutableStateOf("")

    fun opened() {}

    fun left(context: Context) {}

    fun checkAndFetch(context: Context) {}

    fun installIfReady(context: Context) {}

    fun mayInstall(context: Context): Boolean = true

    fun openInstallPermission(context: Context): Boolean = true

    fun mayReopen(context: Context): Boolean = true

    fun openReopenPermission(context: Context): Boolean = true

    suspend fun updateByHand(context: Context, say: (String) -> Unit): String = "The App Store brings new versions."
}

/** Nor is there anything an update could cut off. */
object KueUpdate {
    @Composable fun Typing(text: String) {}

    fun opens(page: Intent) {}
}

@Composable internal fun UpdateOffer(modifier: Modifier = Modifier) {}

@Composable internal fun UpdateSwitch(look: KueSettings.Look) {}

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
}
