// v2026.12.31
package art.kquinn.kuehome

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
        KueSettings.init(this)
        Lights.init(this)
        Moods.init(this)
        Times.schedule(applicationContext)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onStart() {
        super.onStart()
        Lights.inFront = true
        // Connected as KueHome opens, so the first tap answers at once (Settings switch, on to start).
        if (Lights.connectOnOpen) Ble.connectAll(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueHome opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /**
     * Leaving KueHome: the lights are let go (Settings switch, on to start) and a downloaded update goes on in a while.
     */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Lights.inFront = false
        Ble.stopFinding(applicationContext)
        if (Lights.letGoOnLeave) Ble.letGoAll()
        Updates.left(applicationContext)
    }
}
