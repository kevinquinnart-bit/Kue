// v2026.12.31
package art.kquinn.kuego

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Go.init(this)
        MyTrips.init(this)
        KeptStops.init(this)
        Bells.set(this)
        if (savedInstanceState == null) take(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /** A map link from another app (a filling station in KueCar): directions to it. */
    private fun take(intent: Intent?) {
        intent?.getStringExtra(KuePanelProvider.OPEN)?.let { Ui.asked = it }
        val link = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        if (link.scheme != "geo") return
        Go.asked = Link.place(link.encodedSchemeSpecificPart.orEmpty())
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // No signal later: London's map (on Wi-Fi) and the rail line maps kept on the phone, when the switch is on.
        if (Go.offline) {
            // After the page has come up, as it is the map engine that starts.
            lifecycleScope.launch {
                delay(SETTLE)
                // Not once it has been left: that would hold up the phone for a page nobody sees.
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) Offline.opened(applicationContext)
            }
            lifecycleScope.launch(Dispatchers.IO) { runCatching { Lines.keepRail(applicationContext) } }
        }
    }

    /** A page outside KueGo opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueGo: a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.left(applicationContext)
    }

    private companion object {
        /** How long the page has to come up before the map kept on the phone is seen to. */
        const val SETTLE = 2_000L
    }
}
