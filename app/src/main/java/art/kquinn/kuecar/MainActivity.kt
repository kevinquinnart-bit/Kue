// v2026.12.31
package art.kquinn.kuecar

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
        Garage.init(this)
        Fuel.init(this)
        Kit.init(this)
        Reminders.schedule(applicationContext)
        if (savedInstanceState == null) take(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /** A tap on one of KueCar's panels on KuePhone's home screen says which page to open. */
    private fun take(intent: Intent?) {
        intent?.getStringExtra(KuePanelProvider.OPEN)?.let { Ui.asked = it }
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueCar opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueCar: a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.left(applicationContext)
    }
}
