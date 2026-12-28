// v2026.12.28
package art.kquinn.kuemoney

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** A FragmentActivity (still a ComponentActivity), as the phone's fingerprint and face check needs one. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Lock.init(this)
        Lock.applyHide(this)
        Money.init(this)
        Books.init(this)
        JointSync.init(this)
        Reminders.schedule(applicationContext)
        PriceWatch.schedule(applicationContext)
        if (savedInstanceState == null) take(intent)
        // Words on screen can be held to select and copy.
        setContent { SelectionContainer { Ui.App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    /** A price notice opens Deals; a link shared from a browser or shop's app opens the price watch. */
    private fun take(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra("tab")?.let { Ui.tab = it }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val link = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"') ?: return
            Ui.tab = "deals"
            Ui.shared = link
        }
    }

    override fun onStart() {
        super.onStart()
        Lock.back()
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // The joint budget: the partner's changes fetched each time KueMoney comes back.
        if (JointSync.on) lifecycleScope.launch(Dispatchers.IO) { JointSync.sync(applicationContext) }
    }

    /** A page outside KueMoney opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /** Leaving KueMoney: a downloaded update goes on in a while, and the lock clock starts. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        Lock.leaving()
        Updates.left(applicationContext)
    }
}
