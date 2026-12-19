package art.kquinn.kuephone

import android.Manifest
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** KuePhone's one screen, the home screen (v24, 19 December 2026: the card back to page 1 once, from where its Search panel sent it; v23, 17 December 2026: an uninstalled app never leaves its place behind; v22, 16 December 2026: a new app gets its own icon and goes in its folder, every app in a folder; v21, 12 December 2026: picking quick-dial contacts; v20, 12 December 2026: a fresh crash shown on screen first; v19, 12 December 2026: Health Connect asked for every reading in the health square; v18, 12 December 2026: Health Connect asked for steps; v17: new apps go straight into their folder (switch, on to start); v16: apps left in Misc looked up on the Play Store; v15: new apps asked where they go once KuePhone is back in front; v14: the Kue card put back once; one phone folder, Misc sorted, new apps asked where they go), and everything that needs Android's own pages. */
class MainActivity : ComponentActivity() {
    /** A widget waiting on Android's yes (bind) or its own set-up page (configure): its number, or -1. */
    private var pendingWidget = -1
    /** The app whose pop-up widget is being set up, or null for a home screen widget. */
    private var pendingFor: String? = null

    private val askHome = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        Nav.isHome = isDefaultHome(this)
        Report.note("home screen chosen: " + Nav.isHome)
        // Android's own question didn't make it so (some phones only offer their settings page): open that page.
        if (!Nav.isHome) openHomeSettings()
    }

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pendingWidget
        if (id < 0) return@registerForActivityResult
        if (r.resultCode == RESULT_OK) {
            val info = Widgets.info(id)
            if (info != null) configure(id, info) else { Widgets.delete(id); pendingWidget = -1 }
        } else {
            Report.note("widget not allowed")
            Widgets.delete(id)
            pendingWidget = -1
        }
    }

    private val askContacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        Report.note("contacts yes: $yes")
        if (!yes) Ui.say("Contacts stay out of search. You can allow them later in Settings › KuePhone › All apps.")
    }

    // Quick dial: a contact picked goes on the card's quick-dial panel (up to six); then, once, the yes to ring straight
    // away rather than opening the dialer.
    private val askCall = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes -> Report.note("call yes: $yes") }
    private val pickContact = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri == null) return@registerForActivityResult
        val id = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.ContactsContract.Contacts._ID), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull() ?: return@registerForActivityResult
        Store.update { it.copy(dial = (it.dial + id).distinct().take(6)) }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) askCall.launch(Manifest.permission.CALL_PHONE)
    }

    private val askNotices = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        Report.note("notices yes: $yes")
    }

    /**
     * Android 13 and later show no notice until the app is allowed to. Asked once, the first time KuePhone is at the
     * front, so the "KuePhone … is on" update notice can show (as KuePhotos asks once on first open).
     */
    private fun askNoticesOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("notices", MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private val askOne = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        Report.note("permission yes: $yes")
        Nav.resumes++
    }

    private val askSteps = registerForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) { got ->
        Report.note("health connect steps yes: " + (Steps.PERMISSION in got))
        Nav.resumes++
    }

    private val askCalendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        Report.note("calendar yes: $yes")
        Nav.resumes++
        if (!yes) Ui.say("The calendar stays off the feed. You can allow it later from the feed.")
    }

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val o = Backups.json()
        val ok = runCatching { contentResolver.openOutputStream(uri)?.use { it.write(o.toString(2).toByteArray()) } }.isSuccess
        Ui.say(if (ok) "Backup saved" else "The backup couldn't be saved there")
        Report.note("backup saved: $ok")
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val o = text?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (o == null || !Backups.restore(this, o)) { Ui.say("That isn't a KuePhone backup file"); return@registerForActivityResult }
        reload()
        Ui.say("Backup restored. Undo sort in the home screen menu puts back what was there.")
        Report.note("backup restored")
    }

    private val appsChanged = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            val own = user == Process.myUserHandle()
            val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(user)
            val gone = { k: String -> k.startsWith("$packageName/") && (if (own) !k.contains('@') else k.endsWith("@$serial")) }
            Apps.drop(gone)
            Store.update { l -> l.prune(l.keys().filterNot(gone).toSet()) }
            // Put on again later, it is a new app again.
            Phone.knownApps?.let { known -> Phone.knowApps(known.filterNot(gone).toSet()) }
            Report.note("uninstalled: $packageName")
            reload()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            reload { settleApps(packageName) }
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            // An update can rename the app's opening screen: its old one comes off the home screen.
            reload {
                if (user == Process.myUserHandle()) Store.update { l ->
                    l.prune(l.keys().filterNot { k -> k.startsWith("$packageName/") && !k.contains('@') && k !in Apps.byKey }.toSet())
                }
                // Its new opening screen goes back in the app's folder.
                settleApps()
            }
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWidget = savedInstanceState?.getInt("pendingWidget", -1) ?: -1
        pendingFor = savedInstanceState?.getString("pendingFor")
        // The wallpaper shows through, with light writing in the status and navigation bars.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Report.init(this)
        CrashLog.install(this)
        KueSettings.init(this)
        Phone.init(this)
        Pins.init(this)
        Store.init(this)
        // Once (Kevin, 10 December 2026: "include the app icons within the weather box"): with a Kue card on a home page,
        // its apps go into the card's rows and the card runs the page's full length.
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("cardApps1", false)) {
                if (Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page >= 0 }) { Phone.chooseCardApps(true); KueCard.fillPending = true }
                p.edit().putBoolean("cardApps1", true).apply()
            }
        }
        // Once: 0.1.28 sent the card to a new fourth page when Resize made it taller than page 1 (now it can't), and filled
        // it from there with nothing. Back to page 1 with page 1's apps in it, and four rows of apps (Kevin: "room for 4 rows").
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("cardBack1", false)) {
                if (Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page >= 0 }) KueCard.homePending = true
                Phone.chooseCardAppRows(4)
                p.edit().putBoolean("cardBack1", true).apply()
            }
        }
        // Once (Kevin, 19 December 2026: "Search bar now on home"): switching the card's Search panel off made the first page
        // keep a row for the search bar, so the full-page card went to page 2 and left page 1 empty. Back to page 1.
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("cardBack3", false)) {
                val card = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }
                if (Phone.cardApps && card != null && card.page > 0 && Store.layout.pageIsEmpty(0)) {
                    KueCard.homePending = true
                    Report.note("Kue card back from page " + (card.page + 1) + " to page 1")
                }
                p.edit().putBoolean("cardBack3", true).apply()
            }
        }
        // Once (Kevin, 11 December 2026: "The home page is still gone. Fix", after the card was taken off by mistake): the
        // Kue card back on page 1 with page 1's apps and folders in its rows, as it was.
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("cardBack2", false)) {
                if (Store.layout.widgets.none { it.widgetId == KueCard.ID }) {
                    if (!Phone.cardApps) Phone.chooseCardApps(true)
                    Store.update { it.addWidget(WidgetSlot(KueCard.ID, KueCard.FULL_DP, 100, 0)) }
                    KueCard.homePending = true
                    Report.note("Kue card put back on page 1 with that page's apps in it")
                }
                p.edit().putBoolean("cardBack2", true).apply()
            }
        }
        // Once (Kevin, 10 December 2026: dock "too squashed, 5 max", "remove gap"): the dock 5 across, its empty places closed.
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("dock5", false)) {
                Phone.chooseDockColumns(5)
                Store.update { it.copy(dock = it.dock.filter { d -> d !is Gap }) }
                p.edit().putBoolean("dock5", true).apply()
            }
        }
        // Once: the starter folder in the dock was called "Folder"; it holds the phone's dialer, so it is named for that
        // and its picture says so (Kevin, 10 December 2026: "can't find phone dialer or contacts").
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("folderName1", false)) {
                val dialer = runCatching { getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage }.getOrNull()
                if (dialer != null) {
                    val f = (Store.layout.dock + Store.layout.home).filterIsInstance<FolderItem>().firstOrNull { f -> f.name.trim().equals("Folder", true) && f.apps.any { it.startsWith("$dialer/") } }
                    if (f != null) Store.update { it.renameFolder(f.id, "Phone & Contacts") }
                }
                p.edit().putBoolean("folderName1", true).apply()
            }
        }
        // Once: every widget already on fits itself to what it draws (new ones do so when put on).
        getSharedPreferences("kuecard", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("fitAll1", false)) {
                Widgets.fitPending += Store.layout.widgets.filter { it.widgetId != KueCard.ID && it.page != Layout.DOCK_PAGE }.map { it.widgetId }
                p.edit().putBoolean("fitAll1", true).apply()
            }
        }
        // A Kue card at an earlier full size (320, 270) is brought to today's, which has room for the hours.
        Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID && (it.heightDp == 320 || it.heightDp == 270) }?.let { c ->
            Store.update { it.sizeWidget(KueCard.ID, KueCard.FULL_DP, c.widthPct) }
        }
        Widgets.init(this)
        Host.addWidget = ::addWidget
        Host.chooseHome = ::chooseHome
        Host.askContacts = { askContacts.launch(Manifest.permission.READ_CONTACTS) }
        Host.pickContact = { runCatching { pickContact.launch(null) }.onFailure { Ui.say("No contacts app found") } }
        Host.backup = { saveBackup.launch("KuePhone backup " + SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.UK).format(Date()) + ".json") }
        Host.restore = { openBackup.launch(arrayOf("application/json", "text/plain", "*/*")) }
        Host.sortApps = { sortApps() }
        Host.fileAll = { lifecycleScope.launch { settling.withLock { fileUnfiled(Apps.facts(), say = true) }; if (Phone.lookUp) StoreLookup.sortMisc(this@MainActivity, say = false) } }
        Host.clearGone = { lifecycleScope.launch { Gone.clear(this@MainActivity) } }
        Host.settleApps = { lifecycleScope.launch { settleApps() } }
        Host.askCalendar = { askCalendar.launch(Manifest.permission.READ_CALENDAR) }
        Host.ask = { p -> runCatching { askOne.launch(p) } }
        Host.askSteps = { runCatching { askSteps.launch(Health.permissions) }.onFailure { Steps.open(this) } }
        Host.applyWindow = ::applyWindow
        Host.wallpaperNow = {
            Ui.say("Setting today's picture")
            lifecycleScope.launch {
                val done = withContext(Dispatchers.IO) { Daily.run(applicationContext, now = true) }
                Ui.say(if (done) "Today's picture is your wallpaper" else "Couldn't get today's picture. Check the internet and try again.")
            }
        }
        Host.reset = ::resetAll
        Host.switchLauncher = ::openHomeSettings
        Host.restoreKept = { file ->
            val o = runCatching { JSONObject(file.readText()) }.getOrNull()
            if (o != null && Backups.restore(this, o)) {
                reload()
                Ui.say("Backup from " + Backups.day(file) + " restored. Undo sort in the home screen menu puts back what was there.")
                Report.note("kept backup restored: " + file.name)
            } else Ui.say("That backup couldn't be read")
        }
        // Settings › Notifications › Update notice: Android's question the first time; after that (Android won't ask
        // twice), the phone's own notification settings for KuePhone (as KueSounds does).
        Host.askNotices = {
            val prefs = getSharedPreferences("notices", MODE_PRIVATE)
            val granted = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }
        }
        Guard.asker = ::unlock
        runCatching { getSystemService(LauncherApps::class.java).registerCallback(appsChanged, Handler(Looper.getMainLooper())) }
        lifecycleScope.launch {
            StoreLookup.restore(this@MainActivity)
            Apps.load(this@MainActivity)
            // Any app taken off while KuePhone wasn't running goes from the home screen too.
            launch { Gone.clear(this@MainActivity) }
            starterLayout()
            tidyFolders()
            settleApps()
            // Apps the sort leaves in Misc looked up on the Play Store, then moved into their folders (Kevin, 11 December
            // 2026: "do a thorough job"). Each app is looked up once; later starts only ask about new ones.
            if (Phone.lookUp) StoreLookup.sortMisc(this@MainActivity, say = true)
            // KuePhone 0.1.2 sorts every app into folders once by itself (Kevin, 9 December 2026). Undo sort puts it back.
            if (!Phone.sortedOnce()) {
                Phone.markSortedOnce()
                sortApps()
            }
        }
        // Straight after a crash, what went wrong is shown first, so it can be screenshotted (Kevin, 12 December 2026:
        // "KuePhone keeps stopping", and its own report can't be opened while it does).
        setContent { val crash = CrashLog.recent; if (crash != null) CrashScreen(crash) else Ui.App() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pendingWidget", pendingWidget)
        outState.putString("pendingFor", pendingFor)
    }

    override fun onDestroy() {
        runCatching { getSystemService(LauncherApps::class.java).unregisterCallback(appsChanged) }
        if (Guard.asker != null) Guard.asker = null
        super.onDestroy()
    }

    /** Home pressed while KuePhone is showing: close whatever is open, or do the Home button gesture. */
    override fun onNewIntent(intent: Intent) {
        val alreadyHome = hasWindowFocus() && !Nav.anythingOpen
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            Nav.home()
            if (alreadyHome) Actions.run(this, "home")
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { Widgets.host.startListening() }.onFailure { Report.note("widgets couldn't start: " + it.message) }
        if (Dots.allowed(this)) Media.start(this)
    }

    override fun onResume() {
        super.onResume()
        Nav.isHome = isDefaultHome(this)
        Phone.phoneLight = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_NO
        applyWindow()
        Nav.resumes++
        // New apps put on while KuePhone was behind: asked now, after the Home press that brought it back (which closes
        // whatever was open) has been dealt with.
        Nav.askToFile()
        readWallpaperColour()
        applyWindow()
        // The daily wallpaper: Daily.run changes it at most once a day.
        if (Phone.dailyWallpaper) lifecycleScope.launch(Dispatchers.IO) { if (Daily.run(applicationContext)) withContext(Dispatchers.Main) { readWallpaperColour() } }
        // Every time KuePhone comes to the front, as in every Kue app (Kevin, 10 December 2026: "Like all the apps it
        // needs to auto find updates and install"). Off the main thread, so the home screen never waits on it.
        lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        // An app that came or went without Android saying so: the apps are read again.
        lifecycleScope.launch { if (Apps.stale(this@MainActivity)) reload { settleApps() } }
        askNoticesOnce()
        // Profiles: the timed one for now, if it changed. And one backup kept each day, out of sight.
        Profiles.start()
        Profiles.check()
        lifecycleScope.launch(Dispatchers.IO) { Backups.daily(applicationContext) }
    }

    /** Leaving the home screen (an app opened): widgets stop updating, and a downloaded update goes on. */
    override fun onStop() {
        super.onStop()
        runCatching { Widgets.host.stopListening() }
        if (!isChangingConfigurations) Updates.installIfReady(applicationContext)
    }

    private fun reload(then: suspend () -> Unit = {}) {
        lifecycleScope.launch {
            Apps.load(this@MainActivity)
            launch { Gone.clear(this@MainActivity) }
            then()
        }
    }

    /** So two looks for new apps never overlap. */
    private val settling = kotlinx.coroutines.sync.Mutex()

    /**
     * New apps put in their place (Kevin, 16 December 2026: "Newly installed app should install to phone page by default
     * with switch off settings. Also all newly installed apps should be put into their correct folder as well ... All apps
     * on the phone should be installed in one folder or another"): each gets its own icon on the home page and goes in its
     * folder, each its own switch in Settings. Every app already dealt with is remembered, so one put on while KuePhone
     * wasn't running is found at the next start. The first time, every app in no folder is filed, and the new ones not
     * opened yet get their icons.
     *
     * This is the first profile's home screen's work. While another profile shows, only [added], the app just put on, goes
     * on it, as before; the first profile catches up when it is back.
     */
    private suspend fun settleApps(added: String? = null): Unit = settling.withLock {
        if (!Apps.loaded || Apps.all.isEmpty()) return@withLock
        val first = Phone.profiles.isEmpty() || Phone.profiles.first().name == Phone.activeProfile
        val known = Phone.knownApps
        val plan = NewApps.plan(Apps.all.map { NewApps.App(it.key, it.pkg, it.otherProfile, Phone.isNew(it)) }, known, first, added)
        if (first && (known == null || plan.fresh.isNotEmpty())) Phone.knowApps(known.orEmpty() + Apps.all.map { it.key })
        if (plan.fresh.isEmpty() && !plan.everything) return@withLock
        val icons = if (!Phone.newAppsHome) emptyList() else plan.icons.filter { it !in Phone.hidden }.mapNotNull { Apps.byKey[it] }
        if (icons.isNotEmpty()) Store.update { l -> icons.fold(l) { acc, e -> KueCard.addNew(acc, e.key) } }
        for (e in icons) Report.note("new app " + e.pkg + ": " + KueCard.whereIs(e.key))
        if (Phone.autoFile) {
            val keys = plan.fresh.toSet()
            val sweep = plan.everything
            fileUnfiled(if (sweep) Apps.facts() else Apps.facts().filter { it.key in keys }, say = sweep)
            // One nothing here places is in Misc for now; its Play Store page is looked up and it moves to the right folder.
            // Filed first, so it has a folder even if the look-up can't finish.
            if (!sweep && Phone.lookUp && keys.any { Store.layout.folderOf(it)?.name?.trim().equals(Categories.MISC, true) }) StoreLookup.sortMisc(this@MainActivity, say = false)
            if (!sweep && icons.isNotEmpty()) Ui.say(
                if (icons.size == 1) icons[0].label + " is on your home screen" + (Store.layout.folderOf(icons[0].key)?.let { " and in " + it.name } ?: "")
                else icons.size.toString() + " new apps are on your home screen and in their folders",
            )
        } else if (Phone.askNewApps && !Phone.layoutLocked && known != null) {
            val ask = plan.icons.filter { it !in Phone.hidden }
            Nav.toFile = (Nav.toFile + ask).distinct()
            if (ask.isNotEmpty() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) Nav.askToFile()
        }
    }

    /** Each of [facts] in no folder goes into the one it fits; nothing already on the home screen moves. */
    private fun fileUnfiled(facts: List<Categories.Facts>, say: Boolean) {
        val moves = Categories.unfiled(Store.layout, facts)
        if (moves.isNotEmpty()) Store.update { Categories.refile(it, moves, KueCard.holdsApps(it)) { Store.newId() } }
        Report.note("filed " + moves.size + " apps that were in no folder" + (if (moves.isEmpty()) "" else ": " + moves.take(40).joinToString(", ") { (k, kind) -> (Apps.byKey[k]?.label ?: k) + " in " + kind }))
        if (say) Ui.say(if (moves.isEmpty()) "Every app is in a folder" else moves.size.toString() + (if (moves.size == 1) " app" else " apps") + " put into folders. Every app is in one now.")
    }

    /** The status bar shown or hidden (a swipe down from the top brings it back for a moment), and turning with the phone. */
    private fun applyWindow() {
        runCatching {
            val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            if (Phone.statusBar) c.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            else {
                c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            }
            // Dark status bar icons on the light theme.
            c.isAppearanceLightStatusBars = Phone.light
            c.isAppearanceLightNavigationBars = Phone.light
            requestedOrientation = if (Phone.rotation) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }.onFailure { Report.note("window: " + it.message) }
    }

    /** Reset KuePhone: every widget, setting and the layout go, then it starts as the first time (apps sorted into folders). */
    private fun resetAll() {
        val l = Store.layout
        (l.widgets.map { it.widgetId } + l.shutters.values).forEach { Widgets.delete(it) }
        Phone.restore(this, JSONObject())
        Store.update { Layout() }
        Nav.home()
        applyWindow()
        starterLayout()
        Phone.markSortedOnce()
        sortApps()
        Report.note("reset")
        Ui.say("KuePhone is back to how it started")
    }

    /** The wallpaper's main colour, for a dock or folder set to "wallpaper colour". */
    private fun readWallpaperColour() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
        lifecycleScope.launch {
            val c = withContext(Dispatchers.IO) {
                runCatching { WallpaperManager.getInstance(this@MainActivity).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb() }.getOrNull()
            }
            Phone.wallColour = c?.toLong()?.and(0xFFFFFFFFL) ?: 0L
        }
    }

    /**
     * Once each, with the apps read (Kevin, 10 December 2026): "Combine all the phone apps into one" (the phone folders
     * made one; an app in it that sorts elsewhere, such as Chrome, goes to its own folder, but never the phone's own
     * calls or texts app); and the sort "missed a lot" (each app in Misc that the sort now places goes to that folder).
     * Every move is in the report.
     */
    private fun tidyFolders() {
        val p = getSharedPreferences("kuecard", MODE_PRIVATE)
        if (!Apps.loaded || Apps.all.isEmpty()) return
        val facts = Apps.facts().associateBy { it.key }
        val card = Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page >= 0 }
        fun name(k: String) = Apps.byKey[k]?.label ?: k
        if (!p.getBoolean("phoneOne1", false)) {
            val keep = setOfNotNull(
                runCatching { getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage }.getOrNull(),
                runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull(),
            )
            val merged = Categories.mergePhone(Store.layout)
            val phone = Categories.folderNamed(merged, Categories.PHONE)
            val out = phone?.apps.orEmpty().mapNotNull { k ->
                val f = facts[k] ?: return@mapNotNull null
                val kind = Categories.folderOf(f)
                if (f.pkg in keep || kind == Categories.PHONE || kind == Categories.MISC) null else k to kind
            }
            Store.update { Categories.refile(Categories.mergePhone(it), out, card) { Store.newId() } }
            Report.note(
                "phone folders made one: " + (Categories.folderNamed(Store.layout, Categories.PHONE)?.apps?.joinToString(", ") { name(it) } ?: "none found") +
                    (if (out.isEmpty()) "" else "; moved out: " + out.joinToString(", ") { (k, kind) -> name(k) + " to " + kind }),
            )
            p.edit().putBoolean("phoneOne1", true).apply()
        }
        if (!p.getBoolean("miscOut1", false)) {
            val misc = (Store.layout.dock + Store.layout.home).filterIsInstance<FolderItem>().filter { it.name.trim().equals(Categories.MISC, true) }
            val moves = misc.flatMap { it.apps }.distinct().mapNotNull { k -> facts[k]?.let { f -> Categories.folderOf(f).takeIf { it != Categories.MISC }?.let { k to it } } }
            if (moves.isNotEmpty()) Store.update { Categories.refile(it, moves, card) { Store.newId() } }
            Report.note("misc: moved " + moves.size + (if (moves.isEmpty()) "" else " (" + moves.joinToString(", ") { (k, kind) -> name(k) + " to " + kind } + ")"))
            if (moves.isNotEmpty()) Ui.say(moves.size.toString() + " apps moved out of Misc into their folders")
            p.edit().putBoolean("miscOut1", true).apply()
        }
    }

    /**
     * Every app sorted into folders by kind (News, Sport, AI...). The dock and widgets stay; the home screen as it was is
     * kept for Undo sort.
     */
    private fun sortApps() {
        if (!Apps.loaded || Apps.all.isEmpty()) { Ui.say("Still reading your apps. Try again in a moment."); return }
        val before = Store.layout
        val pinsOnHome = before.keys().filter { Pins.isPin(it) }
        Phone.keepBeforeSort(before.toJson())
        Store.update { Categories.layoutFrom(it, Apps.facts(), pinsOnHome) { Store.newId() } }
        val folders = Store.layout.home.count { it is FolderItem }
        Report.note("sorted " + Apps.all.size + " apps into $folders folders")
        Ui.say("Your apps are sorted into $folders folders. Hold an empty spot, then Undo sort, to put it back.")
        Nav.home()
    }

    /**
     * The first time KuePhone opens: the dock gets the phone's own calls, texts, web, camera and contacts apps, and
     * the Kue apps on the phone go in a Kue folder, so the home screen isn't empty. Everything else is in All apps.
     */
    private fun starterLayout() {
        if (Phone.started() || !Apps.loaded || Apps.all.isEmpty()) return
        Phone.markStarted()
        if (Store.layout.home.isNotEmpty() || Store.layout.dock.isNotEmpty()) return
        val wants = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI),
        )
        val dock = wants.mapNotNull { Apps.forIntent(this, it)?.key }.distinct().take(Layout.DOCK_MAX).map { AppItem(it) }
        val kue = Apps.all.filter { it.pkg.startsWith("art.kquinn.") && !it.otherProfile && it.key !in dock.map { d -> d.key } }.map { it.key }
        val home = when {
            kue.size >= 2 -> listOf<Item>(FolderItem(Store.newId(), "Kue", kue))
            kue.size == 1 -> listOf<Item>(AppItem(kue[0]))
            else -> emptyList()
        }
        Store.update { it.copy(dock = dock, home = home) }
        Report.note("starter layout: dock " + dock.size + ", Kue apps " + kue.size)
    }

    /** A locked app: the phone's own fingerprint or screen lock question, then [then] if it was passed. */
    private fun unlock(title: String, then: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) { then(); return }
        val b = BiometricPrompt.Builder(this).setTitle(title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            b.setDeviceCredentialAllowed(true)
        } else {
            b.setNegativeButton("Cancel", mainExecutor) { _, _ -> }
        }
        runCatching {
            b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = then()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    Report.note("unlock: $errorCode $errString")
                }
            })
        }.onFailure {
            Report.note("unlock couldn't ask: " + it.message)
            Ui.say("This phone has no fingerprint or screen lock set, so locked apps open as normal")
            then()
        }
    }

    // ---- Choosing KuePhone as the home screen -------------------------------------------------------------------

    private fun chooseHome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(android.app.role.RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                if (runCatching { askHome.launch(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME)) }.isSuccess) return
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        val pages = listOf(Intent(android.provider.Settings.ACTION_HOME_SETTINGS), Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        for (p in pages) if (runCatching { startActivity(p) }.isSuccess) {
            Ui.say("Pick KuePhone as the home app")
            return
        }
    }

    // ---- Putting a widget on ------------------------------------------------------------------------------------

    /**
     * Asks Android for a number for the widget, then its app's yes, then its own set-up page, then puts it on the
     * home screen (or, with [forKey], makes it that app's pop-up widget).
     */
    private fun addWidget(info: AppWidgetProviderInfo, forKey: String?) {
        val id = runCatching { Widgets.host.allocateAppWidgetId() }.getOrElse {
            Report.note("widget number refused: " + it.message)
            Ui.say("Android didn't give the widget a place. Try again.")
            return
        }
        pendingWidget = id
        pendingFor = forKey
        val allowed = runCatching { Widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (allowed) { configure(id, info); return }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        runCatching { bindWidget.launch(ask) }.onFailure {
            Report.note("widget yes couldn't be asked: " + it.message)
            Widgets.delete(id)
            pendingWidget = -1
        }
    }

    private fun configure(id: Int, info: AppWidgetProviderInfo) {
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional) {
            pendingWidget = id
            val started = runCatching { Widgets.host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null) }
            if (started.isSuccess) return
            Report.note("widget set-up page couldn't open: " + started.exceptionOrNull()?.message)
        }
        place(id, info)
    }

    private fun place(id: Int, info: AppWidgetProviderInfo) {
        pendingWidget = -1
        val forKey = pendingFor
        pendingFor = null
        if (forKey != null && forKey != Feed.KEY) {
            // An app's pop-up widget: the old one (if any) goes.
            Store.layout.shutters[forKey]?.let { Widgets.delete(it) }
            Store.update { it.shutter(forKey, id) }
            Ui.say("Swipe up on " + Apps.labelOf(forKey) + " to see its widget")
            Report.note("pop-up widget on " + forKey + ": " + info.provider.flattenToShortString())
            Nav.sheet = Sheet.Shutter(forKey, id)
            return
        }
        if (forKey == Feed.KEY) {
            // A widget on the feed page.
            Store.update { it.addWidget(WidgetSlot(id, Widgets.startHeight(this, info), 100, Layout.FEED_PAGE)) }
            Report.note("feed widget on: " + info.provider.flattenToShortString())
            Widgets.fitPending += id
            Nav.sheet = null
            Nav.goToPage = -1
            return
        }
        // On the page showing, where there is room (else the next page with room, or a new page).
        Store.update { it.addWidget(WidgetSlot(id, Widgets.startHeight(this, info), 100, Nav.page)) }
        Widgets.fitPending += id
        Report.note("widget on: " + info.provider.flattenToShortString())
        Nav.home()
    }

    @Deprecated("Widget set-up pages answer through the old way: AppWidgetHost only offers that.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CONFIGURE) return
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidget)?.takeIf { it >= 0 } ?: pendingWidget
        if (id < 0) return
        val info = Widgets.info(id)
        if (resultCode == RESULT_OK && info != null) place(id, info)
        else {
            Report.note("widget set-up cancelled")
            Widgets.delete(id)
            pendingWidget = -1
            pendingFor = null
        }
    }

    companion object {
        private const val CONFIGURE = 4712
    }
}

/** The last crash, plain: what went wrong, a way to copy it, and a way past it. No boxes. */
@androidx.compose.runtime.Composable
private fun CrashScreen(text: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().background(K.Page).systemBarsPadding().padding(16.dp)) {
        Text("KuePhone stopped. Screenshot this and send it to Claude.", color = K.Accent, fontSize = 17.sp, fontFamily = K.Poppins)
        Row {
            Text(
                "Copy", color = K.Accent, fontSize = 16.sp, fontFamily = K.Poppins,
                modifier = Modifier.clickable {
                    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("KuePhone crash", text))
                }.padding(16.dp),
            )
            Text("Carry on", color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins, modifier = Modifier.clickable { CrashLog.recent = null }.padding(16.dp))
        }
        Text(text, color = K.Ink, fontSize = 11.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}
