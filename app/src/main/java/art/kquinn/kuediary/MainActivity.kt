package art.kquinn.kuediary

// v0.1 (21 December 2026): the first KueDiary. Opens invites shared or opened from mail (Gmail, Outlook, an iPhone's) and
// calendar files, and opens at "add" or a day from KueDiary's panel on KuePhone's home screen.

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Diary.init(this)
        handle(intent)
        // Words on screen can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue apps until
        // completion then they can be disabled").
        setContent { androidx.compose.foundation.text.selection.SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** An invite or calendar file opened or shared here, or a place asked for from KuePhone's panel. */
    private fun handle(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(KuePanelProvider.OPEN)?.let { where ->
            intent.removeExtra(KuePanelProvider.OPEN)
            if (where.isNotEmpty()) Diary.asked = where
            return
        }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            else -> null
        }
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        if (uri == null && shared.isNullOrBlank()) return
        lifecycleScope.launch {
            val text = shared?.takeIf { "BEGIN:VCALENDAR" in it } ?: withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri!!)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            }
            if (text == null) { Diary.told = "That file couldn't be opened"; return@launch }
            val read = runCatching { Ics.read(text) }.getOrNull()
            if (read == null || read.events.isEmpty()) { Diary.told = "There's no calendar entry in that"; return@launch }
            Report.note("invite opened: " + read.events.size + (if (read.cancels) " (cancel)" else ""))
            Diary.invite = read
        }
        setIntent(Intent(this, MainActivity::class.java))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KueDiary: a downloaded update goes on now. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Updates.installIfReady(applicationContext)
    }
}
