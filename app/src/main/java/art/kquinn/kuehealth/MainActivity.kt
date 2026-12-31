// v2026.12.31
package art.kquinn.kuehealth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.solid += HealthIcons.STEPS
        KueSettings.init(this)
        Health.init(this)
        Health.loadGoals()
        Mine.init(this)
        Emergency.show(this)
        Past.init(this)
        WatchKeep.load(this)
        WatchKeep.schedule(applicationContext)
        Nudges.schedule(applicationContext)
        if (savedInstanceState == null) asked(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    /** KueHealth already open, and KuePhone's card asks for a reading. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        asked(intent)
    }

    /**
     * The reading KuePhone's card was tapped on ("steps", "distance", "sleep", "heart", "calories", "oxygen"), or
     * "watch" from its settings.
     */
    private fun asked(intent: Intent?) {
        val key = intent?.getStringExtra(Ui.SHOW) ?: return
        intent.removeExtra(Ui.SHOW)
        Ui.asked = key
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // Read Health Connect again each time KueHealth comes to the front.
        lifecycleScope.launch {
            Health.refresh(this@MainActivity)
            // Then the watch itself, unless it was read a moment ago, and once more with what it said.
            if (
                WatchKeep.on &&
                    System.currentTimeMillis() - WatchKeep.last > 2 * 60_000L &&
                    WatchKeep.sync(this@MainActivity, quiet = true)
            )
                Health.refresh(this@MainActivity)
        }
    }

    /** A page outside KueHealth opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueHealth: a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.left(applicationContext)
    }
}
