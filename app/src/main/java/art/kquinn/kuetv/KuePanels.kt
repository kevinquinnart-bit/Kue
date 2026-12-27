// v2026.12.27
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What KueTV shows on KuePhone's home screen (see [KuePanelProvider]): "Watching", the films and episodes left part way
 * through (tap one to carry on), then Live TV, the Guide and Movies, each opening KueTV there.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("watching" to "Watching")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "watching") return emptyList()
        val carry = Positions.watching(context, 3)
        return buildList {
            if (carry.isEmpty()) add(PanelRow("line", "Nothing part way through", "", "open:"))
            for (w in carry) add(
                PanelRow(
                    "line",
                    w.name,
                    ((w.lengthMs - w.positionMs) / 60_000).coerceAtLeast(1).toString() + " min left",
                    "open:carry:" + w.url,
                )
            )
            add(PanelRow("button", "Live TV", "", "open:section:Live TV"))
            add(PanelRow("button", "Guide", "", "open:section:TV Guide"))
            add(PanelRow("button", "Movies", "", "open:section:Movies"))
        }
    }

    /** KueTV's panel has nothing done without opening it. */
    fun act(context: Context, action: String): String? = null

    /** A film or episode to carry on with, sent from KuePhone's panel, waiting for the main screen. */
    var carry by mutableStateOf<String?>(null)

    /** Whether [intent] asks for a part of KueTV. To be asked before [opened], which takes the asking out of it. */
    fun asks(intent: Intent?): Boolean = intent?.hasExtra(KuePanelProvider.OPEN) == true

    /** Opened from KuePhone's panel: the part of KueTV asked for, or carrying on with a film. */
    fun opened(intent: Intent?) {
        val where = intent?.getStringExtra(KuePanelProvider.OPEN) ?: return
        intent.removeExtra(KuePanelProvider.OPEN)
        when {
            where.startsWith("section:") -> SpareKeys.asked = where.removePrefix("section:")
            where.startsWith("carry:") -> {
                SpareKeys.asked = "Home"
                carry = where.removePrefix("carry:")
            }
        }
    }
}
