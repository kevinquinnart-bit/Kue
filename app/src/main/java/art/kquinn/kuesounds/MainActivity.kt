package art.kquinn.kuesounds

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** What the sign-in screen shows under its button: empty, or why the last try failed. */
    private var signInProblem by mutableStateOf("")
    private var signingIn by mutableStateOf(false)
    private var signedIn by mutableStateOf(false)

    private val googlePage = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        signingIn = false
        when (val r = Google.finish(this, result.data)) {
            is Google.Start.Ready -> afterSignIn()
            is Google.Start.Failed -> signInProblem = r.message
            is Google.Start.ShowGoogle -> signInProblem = "Sign-in didn't finish. Try again."
        }
    }

    /** What to do once the person has allowed KueSounds to edit the music files. */
    private var afterEditAllowed: (() -> Unit)? = null

    private val editPage = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        when (val r = Google.finishEdit(this, result.data)) {
            is Google.Start.Ready -> afterEditAllowed?.invoke()
            is Google.Start.Failed -> Fixer.permissionProblem = r.message
            is Google.Start.ShowGoogle -> Fixer.permissionProblem = "Permission wasn't given. Try again."
        }
        afterEditAllowed = null
    }

    private val noticesPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { readNotices() }

    // Adding another Google account (Kevin, 7 December 2026: books are in a different Google account): the phone's
    // own account chooser, then Google's permission page for reading that account's Drive.
    private var adding = ""
    private var addingFor = "books"

    private val otherPage = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        when (val r = Google.finishOther(this, adding, result.data)) {
            is Google.Start.Ready -> afterOther()
            is Google.Start.Failed -> Google.otherProblem = r.message
            is Google.Start.ShowGoogle -> Google.otherProblem = "Permission wasn't given. Try again."
        }
    }

    private val pickAccount = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME).orEmpty()
        if (name.isEmpty()) return@registerForActivityResult
        signInOther(name, addingFor)
    }

    /** Signs in to another Google account (new, or again); Google's own page opens when it wants a yes. */
    private fun signInOther(name: String, part: String) {
        adding = name
        Google.otherProblem = ""
        lifecycleScope.launch {
            when (val s = Google.startOther(this@MainActivity, name, part)) {
                is Google.Start.Ready -> afterOther()
                is Google.Start.ShowGoogle -> otherPage.launch(IntentSenderRequest.Builder(s.intent.intentSender).build())
                is Google.Start.Failed -> Google.otherProblem = s.message
            }
        }
    }

    /** An account added: ticking what it's for comes next, in Settings › Account › Other Google accounts. */
    private fun afterOther() {
        Google.otherProblem = ""
        Google.changes++
        Scanner.note("account signed in: $adding")
        // What it is ticked for is looked through again straight away.
        val who = adding
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if ("music" in Google.partsOf(who)) Scanner.scan()
            if ("books" in Google.partsOf(who)) runCatching { Books.findInDrive() }
            if ("podcasts" in Google.partsOf(who)) runCatching { Podcasts.fromDrive() }
        }
    }

    /** Whether the player's notice is in the pull-down as KueSounds is left playing, for the report. */
    private fun playerNoticeWords(): String = runCatching {
        val up = getSystemService(android.app.NotificationManager::class.java).activeNotifications
            .any { it.id == androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID }
        if (up) ", player in the pull-down" else ", player NOT in the pull-down"
    }.getOrDefault("")

    /** Whether notices are allowed: on Android 13 and later only once the person says yes. */
    private fun readNotices() {
        Fixer.noticesOn = androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()
        PlayerNotice.check(this)
    }

    /** Asks Google for permission to edit the music files, then does [then]. */
    private fun askEdit(then: () -> Unit) {
        Fixer.permissionProblem = ""
        afterEditAllowed = then
        lifecycleScope.launch {
            when (val r = Google.startEdit(this@MainActivity)) {
                is Google.Start.Ready -> { afterEditAllowed = null; then() }
                is Google.Start.ShowGoogle -> editPage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is Google.Start.Failed -> { afterEditAllowed = null; Fixer.permissionProblem = r.message }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Google.init(this)
        Dav.init(this)
        Dbx.init(this)
        Odr.init(this)
        Sources.init(this)
        KueSettings.init(this)
        Scanner.init(this)
        CrashLog.install(this)
        Offline.init(this)
        Sync.init(this)
        Podcasts.init(this)
        Sound.init(this)
        Views.init(this)
        Lyrics.init(this)
        PlayPrefs.init(this)
        Smart.init(this)
        Books.init(this)
        Stats.init(this)
        Relax.init(this)
        Alarm.init(this)
        Meditate.init(this)
        // Sync, backup and downloads every so often, even with KueSounds closed; the alarm set again after a restore.
        runCatching { KeepUp.schedule(this) }
        runCatching { Alarm.schedule(this) }
        SoundMatch.init(this)
        AiSort.init(this)
        Listen.init(this)
        Backup.init(this)
        SpotifyLink.init(this)
        takeShared(intent)
        // Asked once on first open, the same in every Kue app, so the "KueSounds … is on" update notice can show
        // (Kevin, 10 December 2026: "Have them perform all the same way"). Shares "asked" with the other asks.
        run {
            val prefs = getSharedPreferences("notices", MODE_PRIVATE)
            if (android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked", true).apply()
                noticesPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        Playing.connect(this)
        // The player in the pull-down while music plays (Kevin, 30 November 2026: "we need a notification ... to say
        // playing"). Android 13 and later show it only once notifications are allowed, and KueSounds only asked from
        // Settings. Now asked the first time music plays; the report says if they are off.
        lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow { Playing.isPlaying }.collect { on ->
                if (!on) return@collect
                PlayerNotice.check(this@MainActivity)
                val allowed = androidx.core.app.NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()
                if (allowed) return@collect
                val prefs = getSharedPreferences("notices", MODE_PRIVATE)
                if (android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedForPlayer", false)) {
                    prefs.edit().putBoolean("askedForPlayer", true).putBoolean("asked", true).apply()
                    noticesPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else Scanner.note("music playing, but notifications are off for KueSounds, so the player isn't in the pull-down")
            }
        }
        Fixer.askPermission = ::askEdit
        Google.askAgain = { address -> addingFor = ""; signInOther(address, "") }
        Google.askAdd = { part ->
            addingFor = part
            runCatching {
                pickAccount.launch(android.accounts.AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null))
            }.onFailure { Google.otherProblem = "The phone's account chooser didn't open: " + (it.message ?: "") }
        }
        // Settings › Notifications › Turn on: Android's question the first time; after that (Android won't
        // ask twice), the phone's own notification settings for KueSounds.
        Fixer.askNotices = {
            val prefs = getSharedPreferences("notices", MODE_PRIVATE)
            val granted = android.os.Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                noticesPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                runCatching {
                    startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName),
                    )
                }
            }
        }
        signedIn = Google.signedIn
        // Unfinished: song details or album lookups still to do, or (on Wi-Fi) singles still to look for. Also (on Wi-Fi)
        // the once-only step of 0.1.234, hand choices put back and singles of their own asked again, which only runs in a
        // look at the library (Kevin's report, 4 December 2026, 13:45: 0.1.234 opened and nothing looked).
        val wifi = PlayPrefs.mayUseData(this)
        val unfinished = Scanner.data.tracks.any { !it.tagged || !it.checked || (wifi && !it.singleChecked) }
        if (signedIn && Net.online(this) && (Scanner.data.tracks.isEmpty() || unfinished || Scanner.coversMissing() || (wifi && (Scanner.data.version < 26 || (Scanner.data.version < 35 && PlayPrefs.discogsToken.isNotBlank()))) || System.currentTimeMillis() - Scanner.data.scannedAt > 6 * 60 * 60 * 1000L)) {
            Scanner.scan()
        } else if (signedIn && PlayPrefs.mayUseData(this) && PlayPrefs.autoFix && Google.canEdit && !Fixer.running) {
            // Files left to fix when the phone went off Wi-Fi (fixing waits for Wi-Fi): carried on now it is back.
            Fixer.queueAll(Library.albums(Scanner.data.tracks))
            if (Fixer.hasWork) runCatching { WorkService.start(this) }
        }
        // Albums the cover search hasn't asked about yet: it starts now rather than at the next six-hourly look. Worked
        // out away from the screen, as sorting the albums takes a second or two; asked of the album list on screen in
        // 0.1.232, which isn't built yet at this point, so it never started (Kevin's report, 4 December 2026, 11:39).
        if (signedIn && wifi && !Scanner.running) lifecycleScope.launch {
            val waiting = withContext(Dispatchers.Default) { runCatching { Scanner.coversToFind() }.getOrDefault(false) }
            if (waiting && !Scanner.running && Net.online(this@MainActivity)) {
                Scanner.note("covers: albums waiting to be looked for, so the look starts now")
                Scanner.scan()
            }
        }
        // The daily backup to the Drive, a minute after opening, out of the way of everything else.
        if (signedIn) Thread({
            Thread.sleep(60_000)
            kotlinx.coroutines.runBlocking { Backup.ifDue() }
        }, "kuesounds-backup").start()
        Ui.textGrabOn = PlayPrefs.textGrab
        setContent {
            Ui.Grab { Ui.App(
                // Google can take a sign-in back (a changed password, access removed): then it's asked for again.
                signedIn = signedIn && !Scanner.signedOut,
                signingIn = signingIn,
                signInProblem = signInProblem,
                onSignIn = ::signIn,
            ) }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    /** A link shared to KueSounds (YouTube, YouTube Music or Spotify's Share button). */
    private fun takeShared(intent: android.content.Intent?) {
        // Back from signing in to OneDrive.
        if (Odr.isReturn(intent?.data)) {
            val back = intent!!.data!!
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { Odr.finish(back) }.onFailure { Odr.problem = "OneDrive sign-in didn't finish: " + (it.message ?: "") } }
            return
        }
        // A picture or a link shared while Fix it by hand is open becomes that song's cover (Kevin, 27 November 2026).
        if (intent?.action == android.content.Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            @Suppress("DEPRECATION") val uri = intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM) ?: return
            if (FixByHandUi.isOpen) FixByHandUi.sharedPicture = uri
            else android.widget.Toast.makeText(this, "Open Choose the cover or Edit first, then share the picture to KueSounds.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (intent?.action == android.content.Intent.ACTION_SEND && FixByHandUi.isOpen) {
            intent.getStringExtra(android.content.Intent.EXTRA_TEXT)?.let { FixByHandUi.sharedLink = it; return }
        }
        // Voice (30 November 2026): "Hey Google, play One by U2 on KueSounds", or the Say what to play shortcut.
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val title = intent.getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE).orEmpty()
            val artist = intent.getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_ARTIST).orEmpty()
            val query = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
            val said = if (title.isNotBlank() && artist.isNotBlank()) "$title by $artist" else query
            Scanner.note("voice from Google: \"" + said + "\"")
            Voice.playWhenReady(this, said) { Ui.voiceSaid = it }
            return
        }
        if (intent?.action == "art.kquinn.kuesounds.VOICE") { Ui.askVoice = true; return }
        // The player's notice tapped: Now Playing, full size.
        if (intent?.action == CarLibrary.OPEN_PLAYER) { Ui.openPlayer = true; return }
        if (intent?.action == KueWidgets.OPEN_RELAX) { Ui.openRelax = intent.getStringExtra("part").orEmpty(); return }
        // A book opened with KueSounds from Files, the browser's downloads or an email (30 November 2026).
        if (intent?.action == android.content.Intent.ACTION_VIEW && intent.data?.scheme == "content") {
            val b = runCatching { Books.addFromPhone(intent.data!!) }.getOrNull()
            if (b != null) { Ui.openBook = b.id; return }
        }
        val text = when (intent?.action) {
            android.content.Intent.ACTION_SEND -> intent.getStringExtra(android.content.Intent.EXTRA_TEXT)
            android.content.Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        Ui.sharedLink = text
    }

    override fun onResume() {
        // Back from signing in to Dropbox: the account is kept.
        if (Dbx.waiting) lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { Dbx.finish() }.onFailure { Dbx.problem = "Dropbox sign-in didn't finish: " + (it.message ?: "") } }
        super.onResume()
        // Kept upright when chosen in Settings (CloudPlayer's "portrait lock").
        // Once: let KueSounds keep finding and fixing music with the phone locked.
        if (Scanner.running || Fixer.running) KueApp.askOnce(this)
        requestedOrientation = if (PlayPrefs.portraitLock) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        readNotices()
        if (signedIn) Sync.later(1000)
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** Leaving KueSounds (Home or another app): a downloaded update goes on now, unless music is playing. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Scanner.note("KueSounds left" + if (Playing.isPlaying) ", playing (music, podcast, book, radio or sounds)" + playerNoticeWords() else ", nothing playing")
        if (!isChangingConfigurations) Updates.installIfReady(applicationContext)
    }

    private fun signIn() {
        if (signingIn) return
        signingIn = true
        signInProblem = ""
        lifecycleScope.launch {
            when (val r = Google.start(this@MainActivity)) {
                is Google.Start.Ready -> {
                    signingIn = false
                    afterSignIn()
                }
                is Google.Start.ShowGoogle -> googlePage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is Google.Start.Failed -> {
                    signingIn = false
                    signInProblem = r.message
                }
            }
        }
    }

    private fun afterSignIn() {
        signedIn = true
        Scanner.signedOut = false
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { runCatching { Google.keepEmail(Drive.whoAmI()) } }
            // Nothing on this phone yet (new, reinstalled or wiped): the backup in the Drive is brought back first, so
            // hours of looking up aren't done all over again (Kevin, 1 December 2026).
            if (Scanner.data.tracks.isEmpty()) {
                val back = withContext(Dispatchers.IO) { runCatching { Backup.restore() }.getOrDefault(false) }
                if (back) {
                    Scanner.note("signed in on an empty phone: the Drive backup brought back")
                    Backup.restart(this@MainActivity)
                    return@launch
                }
            }
            Scanner.scan()
        }
    }
}
