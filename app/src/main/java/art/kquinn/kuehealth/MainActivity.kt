package art.kquinn.kuehealth

// v0.2 (18 December 2026): what Kevin has added, and its reminders.
// v0.1 (13 December 2026): the first KueHealth.

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Health.init(this)
        Health.loadGoals()
        Mine.init(this)
        Nudges.schedule(applicationContext)
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // Read Health Connect again each time KueHealth comes to the front.
        lifecycleScope.launch { Health.refresh(this@MainActivity) }
    }

    /** Leaving KueHealth: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.installIfReady(applicationContext)
    }
}
