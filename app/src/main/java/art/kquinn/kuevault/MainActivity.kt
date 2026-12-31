// v2026.12.31
package art.kquinn.kuevault

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /**
     * The section a Google account is being connected for (if any), and the account, while the phone's and Google's
     * pages are open.
     */
    private var addingFor: Section? = null
    private var addingEmail: String? = null

    private val accountChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val email = Google.picked(result.data)
            if (email == null) {
                addingFor = null
                return@registerForActivityResult
            }
            addingEmail = email
            ask(email)
        }

    private val googlePage =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val email = addingEmail ?: return@registerForActivityResult
            when (val r = Google.finish(this, email, result.data)) {
                is Google.Start.Ready -> accepted(email, r.token)
                is Google.Start.Failed -> {
                    Work.problem = r.message
                    Report.note("sign-in failed: " + r.message)
                }
                is Google.Start.ShowGoogle -> Work.problem = "Sign-in didn't finish. Try again."
            }
        }

    /** The section files are being picked for. */
    private var pickingFor: Section = Section.DOCUMENTS

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val section = pickingFor
            if (uris.isNotEmpty()) lifecycleScope.launch { Work.upload(this@MainActivity, section, uris) }
        }

    /** Asks Google for KueVault's one permission on [email]: straight away when it was given before. */
    private fun ask(email: String) {
        lifecycleScope.launch {
            when (val r = Google.start(this@MainActivity, email)) {
                is Google.Start.Ready -> accepted(email, r.token)
                is Google.Start.ShowGoogle ->
                    googlePage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is Google.Start.Failed -> {
                    Work.problem = r.message
                    Report.note("sign-in failed: " + r.message)
                }
            }
        }
    }

    /** Google said yes: the account is a place (or back in use), with its space read, and the section lives there. */
    private fun accepted(email: String, token: String) {
        val section = addingFor
        val again = Vault.place(Place.google(email).id) != null
        addingFor = null
        addingEmail = null
        val place = Vault.connect(Vault.place(Place.google(email).id) ?: Place.google(email))
        Work.signInAgain.remove(place.id)
        if (section != null) Vault.setHome(section, place.id)
        lifecycleScope.launch {
            val about = withContext(Dispatchers.IO) { runCatching { Drive.about(token) }.getOrNull() }
            about?.let { Vault.keepQuota(place.id, it.second) }
            Work.told =
                email +
                    (if (again) " is signed in again." else " connected.") +
                    (section?.let { " " + it.title + " lives there now." } ?: "")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        KueSettings.init(this)
        Vault.init(this)
        Library.init(this)
        Things.init(this)
        Keeps.init(this)
        Sealer.init(this)
        Mail.init(this)
        // Android 13 and later: allow notices once, so the "KueVault is on" notice after an update can show, as in
        // KueSounds. Asked once only; warranty reminders still ask for themselves.
        if (
            Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !getSharedPreferences("notices", MODE_PRIVATE).getBoolean("asked", false)
        ) {
            getSharedPreferences("notices", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        Reminders.start(this)
        Incoming.take(intent)
        // Words on screen can be held to select and copy.
        setContent {
            SelectionContainer {
                Ui.App(
                    Asks(
                        addGoogle = { section ->
                            addingFor = section
                            runCatching { accountChooser.launch(Google.chooser()) }
                                .onFailure {
                                    Work.problem = "This phone has no list of Google accounts to choose from."
                                }
                        },
                        signInAgain = { email ->
                            addingFor = null
                            addingEmail = email
                            ask(email)
                        },
                        pickFiles = { section ->
                            pickingFor = section
                            filePicker.launch(arrayOf("*/*"))
                        },
                    )
                )
            }
        }
    }

    /** Something shared with KueVault while it was already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Incoming.take(intent)
    }

    override fun onResume() {
        super.onResume()
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueVault opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /**
     * Leaving KueVault: a downloaded update goes on in a while, if nothing is being moved then and no mail is being
     * brought out.
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Updates.left(applicationContext)
    }
}
