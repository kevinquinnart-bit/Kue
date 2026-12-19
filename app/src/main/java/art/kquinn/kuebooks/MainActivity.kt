package art.kquinn.kuebooks

// v0.2 (19 December 2026): opens the book tapped on KueBooks' panel on KuePhone's home screen.
// v0.1 (13 December 2026): the first KueBooks.

import android.content.Intent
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
        Google.init(this)
        Shelf.init(this)
        handOver(intent)
        KuePanels.opened(intent)
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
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
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KueBooks: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.installIfReady(applicationContext)
    }
}
