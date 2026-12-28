// v2026.12.28
package art.kquinn.kuebooks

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
        Google.init(this)
        Shelf.init(this)
        handOver(intent)
        KuePanels.opened(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handOver(intent)
        KuePanels.opened(intent)
    }

    /** "Open with KueBooks" from another app (Files, Gmail, a browser download): added to the shelf and opened. */
    private fun handOver(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        lifecycleScope.launch {
            val ids = Shelf.addFiles(listOf(uri))
            if (ids.isNotEmpty()) Ui.opening = ids.first() else Shelf.told = "That isn't a book KueBooks reads."
        }
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueBooks opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueBooks: a downloaded update goes on in a while. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.left(applicationContext)
    }
}
