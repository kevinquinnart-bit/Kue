// v2026.12.24
package art.kquinn.kuecar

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
        Reminders.schedule(applicationContext)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KueCar: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.installIfReady(applicationContext)
    }
}
