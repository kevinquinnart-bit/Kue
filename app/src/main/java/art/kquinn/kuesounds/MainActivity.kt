// v2026.12.31
package art.kquinn.kuesounds

import android.Manifest
import android.accounts.AccountManager
import android.app.NotificationManager
import android.app.SearchManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.DefaultMediaNotificationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** What the sign-in screen shows under its button: empty, or why the last try failed. */
    private var signInProblem by mutableStateOf("")
    private var signingIn by mutableStateOf(false)
    private var signedIn by mutableStateOf(false)

    private val googlePage =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            signingIn = false
            when (val r = Google.finish(this, result.data)) {
                is Google.Start.Ready -> afterSignIn()
                is Google.Start.Failed -> signInProblem = r.message
                is Google.Start.ShowGoogle -> signInProblem = "Sign-in didn't finish. Try again."
            }
        }

    /** What to do once the person has allowed KueSounds to edit the music files. */
    private var afterEditAllowed: (() -> Unit)? = null

    private val editPage =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            when (val r = Google.finishEdit(this, result.data)) {
                is Google.Start.Ready -> afterEditAllowed?.invoke()
                is Google.Start.Failed -> Fixer.permissionProblem = r.message
                is Google.Start.ShowGoogle -> Fixer.permissionProblem = "Permission wasn't given. Try again."
            }
            afterEditAllowed = null
        }

    // Reading YouTube playlists to bring them in.
    private var afterYouTube: (() -> Unit)? = null

    private val youtubePage =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            when (val r = Google.finishYouTube(this, result.data)) {
                is Google.Start.Ready -> afterYouTube?.invoke()
                is Google.Start.Failed -> YouTubeLists.problem = r.message
                is Google.Start.ShowGoogle -> YouTubeLists.problem = "Permission wasn't given. Try again."
            }
            afterYouTube = null
        }

    /** Asks Google for permission to read the person's YouTube playlists, then does [then]. */
    private fun askYouTube(then: () -> Unit) {
        YouTubeLists.problem = ""
        afterYouTube = then
        lifecycleScope.launch {
            when (val r = Google.startYouTube(this@MainActivity)) {
                is Google.Start.Ready -> {
                    afterYouTube = null
                    then()
                }
                is Google.Start.ShowGoogle ->
                    youtubePage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is Google.Start.Failed -> {
                    afterYouTube = null
                    YouTubeLists.problem = r.message
                }
            }
        }
    }

    private val noticesPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { readNotices() }

    // Adding another Google account: the phone's own account chooser, then Google's permission page for reading that
    // account's Drive.
    private var adding = ""
    private var addingFor = "books"

    private val otherPage =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            when (val r = Google.finishOther(this, adding, result.data)) {
                is Google.Start.Ready -> afterOther()
                is Google.Start.Failed -> Google.otherProblem = r.message
                is Google.Start.ShowGoogle -> Google.otherProblem = "Permission wasn't given. Try again."
            }
        }

    private val pickAccount =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val name = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME).orEmpty()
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
                is Google.Start.ShowGoogle ->
                    otherPage.launch(IntentSenderRequest.Builder(s.intent.intentSender).build())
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
        lifecycleScope.launch(Dispatchers.IO) {
            if ("music" in Google.partsOf(who)) Scanner.scan()
            if ("books" in Google.partsOf(who)) runCatching { Books.findInDrive() }
            if ("podcasts" in Google.partsOf(who)) runCatching { Podcasts.fromDrive() }
        }
    }

    /** Whether the player's notice is in the pull-down as KueSounds is left playing, for the report. */
    private fun playerNoticeWords(): String = runCatching {
        val up =
            getSystemService(NotificationManager::class.java).activeNotifications.any {
                it.id == DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
            }
        if (up) ", player in the pull-down" else ", player NOT in the pull-down"
    }
        .getOrDefault("")

    /** Whether notices are allowed: on Android 13 and later only once the person says yes. */
    private fun readNotices() {
        Fixer.noticesOn = NotificationManagerCompat.from(this).areNotificationsEnabled()
        PlayerNotice.check(this)
    }

    /** Asks Google for permission to edit the music files, then does [then]. */
    private fun askEdit(then: () -> Unit) {
        Fixer.permissionProblem = ""
        afterEditAllowed = then
        lifecycleScope.launch {
            when (val r = Google.startEdit(this@MainActivity)) {
                is Google.Start.Ready -> {
                    afterEditAllowed = null
                    then()
                }
                is Google.Start.ShowGoogle ->
                    editPage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                is Google.Start.Failed -> {
                    afterEditAllowed = null
                    Fixer.permissionProblem = r.message
                }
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
        Beat.init(this)
        Phones.init(this)
        Listens.init(this)
        Books.init(this)
        Audible.init(this)
        Stats.init(this)
        Relax.init(this)
        Story.init(this)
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
        SpotifyLists.init(this)
        // Put back after Android closed it to save memory: a book isn't started again.
        if (savedInstanceState == null || intent?.action != BookShelfProvider.LISTEN) takeShared(intent)
        // Asked once on first open, the same in every Kue app, so the "KueSounds … is on" update notice can show.
        // Shares "asked" with the other asks.
        run {
            val prefs = getSharedPreferences("notices", MODE_PRIVATE)
            if (
                Build.VERSION.SDK_INT >= 33 &&
                    !prefs.getBoolean("asked", false) &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked", true).apply()
                noticesPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        Playing.connect(this)
        // The player in the pull-down while music plays. Android 13 and later show it only once notifications are
        // allowed, so that is asked for the first time music plays; the report says if they are off.
        lifecycleScope.launch {
            snapshotFlow { Playing.isPlaying }
                .collect { on ->
                    if (!on) return@collect
                    PlayerNotice.check(this@MainActivity)
                    val allowed = NotificationManagerCompat.from(this@MainActivity).areNotificationsEnabled()
                    if (allowed) return@collect
                    val prefs = getSharedPreferences("notices", MODE_PRIVATE)
                    if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("askedForPlayer", false)) {
                        prefs.edit().putBoolean("askedForPlayer", true).putBoolean("asked", true).apply()
                        noticesPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else
                        Scanner.note(
                            "music playing, but notifications are off for KueSounds, so the player isn't in the pull-down"
                        )
                }
        }
        Fixer.askPermission = ::askEdit
        YouTubeLists.askPermission = ::askYouTube
        Google.askAgain = { address ->
            addingFor = ""
            signInOther(address, "")
        }
        Google.askAdd = { part ->
            addingFor = part
            runCatching {
                pickAccount.launch(
                    AccountManager.newChooseAccountIntent(
                        null,
                        null,
                        arrayOf("com.google"),
                        null,
                        null,
                        null,
                        null,
                    )
                )
            }
                .onFailure { Google.otherProblem = "The phone's account chooser didn't open: " + (it.message ?: "") }
        }
        // Settings › Notifications › Turn on: Android's question the first time; after that (Android won't
        // ask twice), the phone's own notification settings for KueSounds.
        Fixer.askNotices = {
            val prefs = getSharedPreferences("notices", MODE_PRIVATE)
            val granted =
                Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                noticesPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                runCatching {
                    startActivity(
                        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    )
                }
            }
        }
        signedIn = Google.signedIn
        // Unfinished: song details or album lookups still to do, or (on Wi-Fi) singles still to look for. Also (on
        // Wi-Fi) the once-only steps for a library kept by an older version, which only run in a look at the library.
        val wifi = PlayPrefs.mayUseData(this)
        val unfinished = Scanner.data.tracks.any { !it.tagged || !it.checked || (wifi && !it.singleChecked) }
        if (
            signedIn &&
                Net.online(this) &&
                (Scanner.data.tracks.isEmpty() ||
                    unfinished ||
                    Scanner.coversMissing() ||
                    (wifi &&
                        (Scanner.data.version < 26 ||
                            (Scanner.data.version < 35 && PlayPrefs.discogsToken.isNotBlank()))) ||
                    System.currentTimeMillis() - Scanner.data.scannedAt > 6 * 60 * 60 * 1000L)
        ) {
            Scanner.scan()
        } else if (signedIn && PlayPrefs.mayUseData(this) && PlayPrefs.autoFix && Google.canEdit && !Fixer.running) {
            // Files left to fix when the phone went off Wi-Fi (fixing waits for Wi-Fi): carried on now it is back.
            Fixer.queueAll(Library.albums(Scanner.data.tracks))
            if (Fixer.hasWork) runCatching { WorkService.start(this) }
        }
        // Albums the cover search hasn't asked about yet: it starts now rather than at the next six-hourly look. Worked
        // out away from the screen, as sorting the albums takes a second or two, and not from the album list on screen,
        // which isn't built yet at this point.
        if (signedIn && wifi && !Scanner.running)
            lifecycleScope.launch {
                val waiting =
                    withContext(Dispatchers.Default) { runCatching { Scanner.coversToFind() }.getOrDefault(false) }
                if (waiting && !Scanner.running && Net.online(this@MainActivity)) {
                    Scanner.note("covers: albums waiting to be looked for, so the look starts now")
                    Scanner.scan()
                }
            }
        // A look at the music ends with one at the books; with none under way, the books are looked at now.
        if (signedIn && !Scanner.running && Net.online(this))
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { Books.lookIfDue() }.onFailure { Scanner.note("books: the look stopped: " + it.message) }
            }
        // The daily backup to the Drive, a minute after opening, out of the way of everything else.
        if (signedIn)
            Thread(
                    {
                        Thread.sleep(60_000)
                        runBlocking { Backup.ifDue() }
                    },
                    "kuesounds-backup",
                )
                .start()
        Ui.textGrabOn = PlayPrefs.textGrab
        setContent {
            Ui.Grab {
                Ui.App(
                    // Google can take a sign-in back (a changed password, access removed): then it's asked for again.
                    signedIn = signedIn && !Scanner.signedOut,
                    signingIn = signingIn,
                    signInProblem = signInProblem,
                    onSignIn = ::signIn,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    /** A link shared to KueSounds (YouTube, YouTube Music or Spotify's Share button). */
    private fun takeShared(intent: Intent?) {
        // Back from signing in to OneDrive. Back from saying yes on Spotify's page.
        intent
            ?.data
            ?.takeIf { SpotifyLists.isReturn(it) }
            ?.let { back ->
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { SpotifyLists.finish(back) }
                        .onFailure { SpotifyLists.problem = "Spotify's sign-in didn't finish: " + (it.message ?: "") }
                }
                return
            }
        if (Odr.isReturn(intent?.data)) {
            val back = intent!!.data!!
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { Odr.finish(back) }
                    .onFailure { Odr.problem = "OneDrive sign-in didn't finish: " + (it.message ?: "") }
            }
            return
        }
        // A picture or a link shared while Fix it by hand is open becomes that song's cover.
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            @Suppress("DEPRECATION") val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return
            if (FixByHandUi.isOpen) FixByHandUi.sharedPicture = uri
            else
                Toast.makeText(
                        this,
                        "Open Choose the cover or Edit first, then share the picture to KueSounds.",
                        Toast.LENGTH_LONG,
                    )
                    .show()
            return
        }
        if (intent?.action == Intent.ACTION_SEND && FixByHandUi.isOpen) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                FixByHandUi.sharedLink = it
                return
            }
        }
        // Voice: "Hey Google, play One by U2 on KueSounds", or the Say what to play shortcut.
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            val title = intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE).orEmpty()
            val artist = intent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST).orEmpty()
            val query = intent.getStringExtra(SearchManager.QUERY).orEmpty()
            val said = if (title.isNotBlank() && artist.isNotBlank()) "$title by $artist" else query
            Scanner.note("voice from Google: \"" + said + "\"")
            Voice.playWhenReady(this, said) { Ui.voiceSaid = it }
            return
        }
        if (intent?.action == "art.kquinn.kuesounds.VOICE") {
            Ui.askVoice = true
            return
        }
        // The player's notice tapped: Now Playing, full size.
        if (intent?.action == CarLibrary.OPEN_PLAYER) {
            Ui.openPlayer = true
            return
        }
        if (intent?.action == KueWidgets.OPEN_RELAX) {
            Ui.openRelax = intent.getStringExtra("part").orEmpty()
            return
        }
        // Listen pressed in KueBooks. Come back to from the list of recent apps, it isn't pressed again.
        if (intent?.action == BookShelfProvider.LISTEN) {
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0)
                Ui.listenTo = intent.getStringExtra(BookShelfProvider.BOOK)
            return
        }
        // A book opened with KueSounds from Files, the browser's downloads or an email.
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == "content") {
            val b = runCatching { Books.addFromPhone(intent.data!!) }.getOrNull()
            if (b != null) {
                Ui.openBook = b.id
                return
            }
        }
        val text =
            when (intent?.action) {
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                Intent.ACTION_VIEW -> intent.dataString
                else -> null
            } ?: return
        Ui.sharedLink = text
    }

    override fun onResume() {
        // Back from signing in to Dropbox: the account is kept.
        if (Dbx.waiting)
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { Dbx.finish() }
                    .onFailure { Dbx.problem = "Dropbox sign-in didn't finish: " + (it.message ?: "") }
            }
        super.onResume()
        // Once: let KueSounds keep finding and fixing music with the phone locked.
        if (Scanner.running || Fixer.running) KueApp.askOnce(this)
        requestedOrientation =
            if (PlayPrefs.portraitLock) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        readNotices()
        if (signedIn) Sync.later(1000)
        Updates.opened()
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
    }

    /** A page outside KueSounds opened from here: whoever is using it is expected back, so an update waits longer. */
    @Deprecated("Still what opens every page")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    /**
     * Leaving KueSounds (Home or another app): a downloaded update goes on in a while, unless music is playing then.
     */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations)
            Scanner.note(
                "KueSounds left" +
                    if (Playing.isPlaying) ", playing (music, podcast, book, radio or sounds)" + playerNoticeWords()
                    else ", nothing playing"
            )
        if (!isChangingConfigurations) Updates.left(applicationContext)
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
                is Google.Start.ShowGoogle ->
                    googlePage.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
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
            // hours of looking up aren't done all over again.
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
