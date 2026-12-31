// v2026.12.31.2
package art.kquinn.kuemoney

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.core.content.IntentCompat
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
        // Whatever was sent out last time isn't left lying about unlocked.
        java.io.File(cacheDir, "share").deleteRecursively()
        Books.init(this)
        JointSync.init(this)
        Starling.init(this)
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

    /**
     * A price notice opens Deals; a statement shared from a bank's app is read; a link shared from a browser or shop's
     * app opens the price watch.
     */
    private fun take(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra("tab")?.let { Ui.tab = it }
        val files = files(intent)
        if (files.isNotEmpty()) {
            val from = referrer?.takeIf { it.scheme == "android-app" }?.host
            Ui.tab = "spending"
            Ui.whose = from?.let { Banks.forApp(it, Books.area) }?.takeIf { !it.isWallet }?.name ?: ""
            Ui.statements = files
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val link = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"') ?: return
            Ui.tab = "deals"
            Ui.shared = link
        }
    }

    private fun files(intent: Intent): List<Uri> =
        when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data).filter { it.scheme == "content" }
            Intent.ACTION_SEND ->
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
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
        Starling.look(this)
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
