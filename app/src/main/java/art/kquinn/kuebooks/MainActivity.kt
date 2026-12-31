// v2026.12.31
package art.kquinn.kuebooks

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Report.init(this)
        KueSettings.init(this)
        Google.init(this)
        Shelf.init(this)
        WordBook.init(this)
        Libraries.init(this)
        // Opened again later from the phone's recent apps, what was shared then isn't shared anew.
        if (savedInstanceState == null || intent?.action != Intent.ACTION_SEND) handOver(intent)
        KuePanels.opened(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handOver(intent)
        KuePanels.opened(intent)
    }

    /**
     * "Open with KueBooks" from another app (Files, Gmail, a browser download): added to the shelf and opened. A book
     * shared from Kindle or Audible: its name shown on the Add books page, to be added there.
     */
    private fun handOver(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            fun words(name: String) = intent.getCharSequenceExtra(name)?.toString().orEmpty().take(MOST_SHARED)
            val told = Amazon.told(words(Intent.EXTRA_TEXT), words(Intent.EXTRA_SUBJECT))
            if (told != null) Amazon.shared = told else Shelf.told = "That isn't a Kindle or Audible book."
            return
        }
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        lifecycleScope.launch {
            val ids = Shelf.addFiles(listOf(uri))
            if (ids.isNotEmpty()) Ui.opening = ids.first() else Shelf.told = "That isn't a book KueBooks reads."
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Before Android 16 Back comes as a key. The page of a book, touched last, would take the first one only to let
        // go of the focus, and nothing would be seen to happen.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
            return true
        }
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        val turn = if (volume) Ui.onVolume else Ui.onKeys
        val by =
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_DPAD_LEFT -> -1
                KeyEvent.KEYCODE_SPACE -> if (event.isShiftPressed) -1 else 1
                else -> 0
            }
        if (by == 0 || turn == null || (volume && Voice.speaking && !Voice.paused)) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) turn(by)
        return true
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
        BookWidget.refresh(applicationContext)
        Updates.left(applicationContext)
    }

    private companion object {
        /** The most letters read of what is shared. */
        const val MOST_SHARED = 2_000
    }
}
