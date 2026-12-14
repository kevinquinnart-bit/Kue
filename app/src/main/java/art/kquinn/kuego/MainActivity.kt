package art.kquinn.kuego

// v0.1 (13 December 2026): the first KueGo.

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
        Go.init(this)
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // No signal later: London's map (on Wi-Fi) and the rail line maps kept on the phone, when the switch is on.
        if (Go.offline) {
            Offline.keepUp(this)
            lifecycleScope.launch(Dispatchers.IO) { runCatching { Lines.keepRail(applicationContext) } }
        }
    }

    /** Leaving KueGo: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.installIfReady(applicationContext)
    }
}
