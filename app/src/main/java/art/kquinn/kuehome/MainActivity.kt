package art.kquinn.kuehome

// v0.1 (12 December 2026): the first KueHome.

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
        Lights.init(this)
        Times.schedule(applicationContext)
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
    }

    override fun onStart() {
        super.onStart()
        Lights.inFront = true
        // Connected as KueHome opens, so the first tap answers at once (Settings switch, on to start).
        if (Lights.connectOnOpen) Ble.connectAll(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KueHome: the lights are let go (Settings switch, on to start) and a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Lights.inFront = false
        Ble.stopFinding(applicationContext)
        if (Lights.letGoOnLeave) Ble.letGoAll()
        Updates.installIfReady(applicationContext)
    }
}
