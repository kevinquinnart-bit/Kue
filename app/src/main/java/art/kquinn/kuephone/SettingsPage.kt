// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.surface
import java.util.Locale
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "No account needed"),
            KueSettings.Place("app", "KuePhone", null, "Make KuePhone your home screen"),
            KueSettings.Place("app", "KuePhone", "Layout", "Apps across"),
            KueSettings.Place("app", "KuePhone", "Layout", "Icon size"),
            KueSettings.Place("app", "KuePhone", "Layout", "App names"),
            KueSettings.Place("app", "KuePhone", "Home screen", "Background"),
            KueSettings.Place("app", "KuePhone", "Home screen", "Search bar"),
            KueSettings.Place("app", "KuePhone", "Layout", "Rows on a page"),
            KueSettings.Place("app", "KuePhone", "Calendars", "Calendars"),
            KueSettings.Place("app", "KuePhone", "Feed", "Feed page"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", "Wallpaper", "Wallpaper"),
            KueSettings.Place("look", "Look and feel", null, "Screensaver"),
            KueSettings.Place("app", "KuePhone", null, "Voice"),
            KueSettings.Place("app", "KuePhone", null, "SOS"),
            KueSettings.Place("app", "KuePhone", null, "SIM card"),
            KueSettings.Place("app", "KuePhone", "Home screen", "Widgets"),
            KueSettings.Place("app", "KuePhone", "Gestures", "Swipe down"),
            KueSettings.Place("app", "KuePhone", "Gestures", "Swipe up"),
            KueSettings.Place("app", "KuePhone", "Gestures", "Double tap"),
            KueSettings.Place("app", "KuePhone", "Gestures", "Lock the screen"),
            KueSettings.Place("look", "Look and feel", null, "Icon pack"),
            KueSettings.Place("look", "Look and feel", null, "Icon shape"),
            KueSettings.Place("app", "KuePhone", "Dock", "Dock"),
            KueSettings.Place("app", "KuePhone", "Layout", "Row spacing"),
            KueSettings.Place("app", "KuePhone", "Layout", "Lock the layout"),
            KueSettings.Place("app", "KuePhone", "Layout", "Sort my apps into folders"),
            KueSettings.Place("app", "KuePhone", "All apps", "Most used row"),
            KueSettings.Place("app", "KuePhone", "All apps", "Contacts in search"),
            KueSettings.Place("app", "KuePhone", "All apps", "Order"),
            KueSettings.Place("notices", "Notifications", null, "Dot style"),
            KueSettings.Place("backup", "Backup and sync", null, "Save a backup file"),
            KueSettings.Place("app", "KuePhone", "Gestures", "Keyboard with All apps"),
            KueSettings.Place("app", "KuePhone", "All apps", "New apps on the home screen"),
            KueSettings.Place("app", "KuePhone", "All apps", "Hidden apps"),
            KueSettings.Place("app", "KuePhone", "All apps", "Every app in a folder"),
            KueSettings.Place("app", "KuePhone", "Dashboard", "Sort the rows"),
            KueSettings.Place("notices", "Notifications", null, "Notification dots"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Update notice"),
            KueSettings.Place("notices", "Notifications", null, "Notification dots"),
            KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
            KueSettings.Place("privacy", "Privacy and storage", null, "What leaves this phone"),
            KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueSounds"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
            KueSettings.Place("kue", "Your Kue apps", null, "KuePhotos"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
            KueSettings.Place("help", "Help and about", "Problem report", "Copy problem report"),
        )

    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        // Opened at a group when asked (the home screen menu's Look and feel).
        var open by rememberSaveable {
            mutableStateOf(Nav.settingsAt?.also { Nav.settingsAt = null } ?: if (Nav.isHome) "" else "app")
        }
        val toggle = { id: String -> open = if (open == id) "" else id }
        var sections by rememberSaveable { mutableStateOf("") }
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app.
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by rememberSaveable { mutableStateOf("") }
        var searching by rememberSaveable { mutableStateOf(false) }
        var dotsAllowed by rememberSaveable { mutableStateOf(Dots.allowed(context)) }
        var accessOn by rememberSaveable { mutableStateOf(KueAccess.enabled(context)) }
        // Coming back from the phone's own settings pages: read again what was allowed there.
        LaunchedEffect(Nav.resumes) {
            dotsAllowed = Dots.allowed(context)
            accessOn = KueAccess.enabled(context)
        }
        BackHandler(enabled = searching) {
            searching = false
            query = ""
        }
        BackHandler(enabled = !searching && Nav.sheet == null, onBack = onBack)
        Column(Modifier.fillMaxSize()) {
            Title("Settings", onBack) {
                KueSettings.SearchButton(searching, look) {
                    searching = !searching
                    if (!searching) query = ""
                }
            }
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (searching)
                    KueSettings.Search(query, places, look, { query = it }, focus = true) { p ->
                        query = ""
                        searching = false
                        open = p.group
                        if (p.section != null && !sectionOpen(p.group + "|" + p.section))
                            flip(p.group + "|" + p.section)
                    }

                // The home screen style first of all, one choice.
                if (!searching) {
                    Box(Modifier.fillMaxWidth().surface(look).padding(horizontal = 14.dp, vertical = 2.dp)) {
                        KueSettings.Choices("Home screen style", IPhoneLayout.STYLES, IPhoneLayout.style(), look) {
                            IPhoneLayout.chooseStyle(context, it)
                        }
                    }
                }

                // 1. Account
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    "No account needed",
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    KueSettings.Note("KuePhone needs no sign-in. Your home screen stays on this phone.", look)
                }

                // 2. KuePhone itself
                val summary =
                    (if (Nav.isHome) "Your home screen" else "Not your home screen yet") +
                        " · " +
                        (Store.grid?.cols ?: Phone.columns) +
                        " across"
                KueSettings.Group(KueSettings.Icons.APP, "KuePhone", summary, open == "app", look, { toggle("app") }) {
                    if (!Nav.isHome) Button("Make KuePhone your home screen", main = true) { Host.chooseHome() }
                    KueSettings.Go("Set up again", "", look) { Setup.start() }
                    if (SimpleLayout.on)
                        KueSettings.Go("Start Simple afresh", "", look) {
                            Nav.settings = false
                            SimpleLayout.again(context)
                        }
                    KueSettings.Go("Phone settings", "", look) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                    // In the order they are on the screen. Wallpaper, themes and icons are in Look and feel;
                    // notification dots in Notifications.
                    if (!BuildConfig.STORE)
                        KueSettings.Go("Calls and messages", if (Phone.dialler) "Dialler on" else "", look) {
                            Nav.sheet = Sheet.CallsTexts
                        }
                    KueSettings.Go("Voice", Voice.now(), look) { Nav.sheet = Sheet.Voice }
                    KueSettings.Go("SOS", Sos.now(), look) { Nav.sheet = Sheet.Sos }
                    KueSettings.Go("SIM card", "", look) { Nav.sheet = Sheet.Sim }
                    KueSettings.Section(
                        "Home screen",
                        sectionOpen("app|Home screen"),
                        look,
                        { flip("app|Home screen") },
                    ) {
                        KueSettings.Choices(
                            "Search bar",
                            listOf("Off", "Top", "Bottom"),
                            if (!Phone.homeSearchBar) 0 else if (Phone.searchAtBottom) 2 else 1,
                            look,
                        ) {
                            Phone.chooseHomeSearchBar(it > 0)
                            if (it > 0) Phone.chooseSearchAtBottom(it == 2)
                        }
                        KueSettings.Choices(
                            "Background",
                            listOf("Wallpaper", "Darker", "Kue dark"),
                            Phone.background,
                            look,
                        ) {
                            Phone.chooseBackground(it)
                        }
                        KueSettings.Choices(
                            "Pages swipe",
                            listOf("Sideways", "Up and down"),
                            if (Phone.verticalPages) 1 else 0,
                            look,
                        ) {
                            Phone.chooseVerticalPages(it == 1)
                        }
                        KueSettings.Toggle("Keep to one page", "", Phone.onePage, look) { Phone.chooseOnePage(it) }
                        KueSettings.Toggle("Page dots", "", Phone.pageDots, look) { Phone.choosePageDots(it) }
                        KueSettings.Toggle("Status bar", "", Phone.statusBar, look) {
                            Phone.chooseStatusBar(it)
                            Host.applyWindow()
                        }
                        KueSettings.Toggle("Turn with the phone", "", Phone.rotation, look) {
                            Phone.chooseRotation(it)
                            Host.applyWindow()
                        }
                        KueSettings.Go("Add a widget", "", look) { Nav.sheet = Sheet.WidgetPicker }
                    }
                    KueSettings.Section(
                        "Layout",
                        sectionOpen("app|Layout"),
                        look,
                        { flip("app|Layout") },
                        note = Store.grid?.let { it.cols.toString() + " × " + it.rows } ?: "",
                    ) {
                        // Changed with the home screen in view.
                        KueSettings.Go("Rows and sizes", "See it change", look) {
                            Nav.settings = false
                            Nav.sheet = Sheet.Arrange()
                        }
                        KueSettings.Choices("Row spacing", listOf("Tight", "Normal", "Roomy"), Phone.rowGap, look) {
                            Phone.chooseRowGap(it)
                        }
                        KueSettings.Go("Gap between boxes", "See it change", look) { Gaps.open() }
                        KueSettings.Toggle("Space at the sides", "", Phone.sideDp > 0f, look) {
                            Phone.choosePadding(it)
                        }
                        KueSettings.Toggle("Lock the layout", "", Phone.layoutLocked, look) {
                            Phone.chooseLayoutLocked(it)
                        }
                        KueSettings.Go("Sort my apps into folders", "", look) { Nav.sheet = Sheet.SortAsk }
                    }
                    KueSettings.Section(
                        "Dashboard",
                        sectionOpen("app|Dashboard"),
                        look,
                        { flip("app|Dashboard") },
                        note =
                            if (!Store.layout.hasCard()) "Not on your home screen"
                            else Phone.weatherPlace.substringBefore('|').ifEmpty { "Phone's location" },
                    ) {
                        if (Dashboard.gone)
                            KueSettings.Do(Dashboard.putsBack, look, PhoneIcons.UNDO) { Dashboard.putBack() }
                        KueSettings.Go("Panels", Store.layout.panels.size.toString() + " on", look) {
                            Nav.sheet = Sheet.CardPanels()
                        }
                        KueSettings.Go(
                            "Weather for",
                            Phone.weatherPlace.substringBefore('|').ifEmpty { "Where I am" },
                            look,
                        ) {
                            Nav.sheet = Sheet.WeatherPlace
                        }
                        KueSettings.Choices(
                            "Steps goal",
                            listOf("5,000", "7,500", "10,000", "12,500", "15,000"),
                            listOf(5000, 7500, 10000, 12500, 15000).indexOf(Phone.stepGoal).coerceAtLeast(0),
                            look,
                        ) {
                            Phone.chooseStepGoal(listOf(5000, 7500, 10000, 12500, 15000)[it])
                        }
                        KueSettings.Toggle("Apps in the dashboard", "", Phone.cardApps, look) { on ->
                            Phone.chooseCardApps(on)
                            if (on) KueCard.fillPending = true
                            else
                                Store.update { l ->
                                    l.copy(cardItems = emptyList(), cardSplit = -1)
                                        .sizeWidget(KueCard.ID, KueCard.FULL_DP, 100)
                                }
                        }
                        if (Phone.cardApps) {
                            KueSettings.Stepper("Rows of apps", Phone.cardAppRows, 1, 2, look) {
                                Phone.chooseCardAppRows(it)
                            }
                            // Five across like the dock, at the dock's size.
                            KueSettings.Toggle("Most used folder", "", Phone.mostUsedFolder, look) {
                                Phone.chooseMostUsedFolder(it)
                            }
                            // Most used first to start.
                            KueSettings.Choices("Sort the rows", CardRows.NAMES, Phone.cardOrder, look) {
                                Phone.chooseCardOrder(it)
                            }
                            if (Phone.cardAppRows > 1 && Phone.cardOrder != CardRows.OWN) {
                                KueSettings.Toggle("Folders above, apps below", "", Phone.cardFoldersAbove, look) {
                                    Phone.chooseCardFoldersAbove(it)
                                }
                            }
                        }
                        KueSettings.Toggle("Status line", "When the phone's own bar is off", Phone.cardStatus, look) {
                            Phone.chooseCard("status", it)
                        }
                        if (KueCard.SHOW_CAMERA)
                            KueSettings.Toggle("Camera button", "", Phone.cardCamera, look) {
                                Phone.chooseCard("camera", it)
                            }
                        // Where today's steps came from, so the watch's sharing can be checked here.
                        if (KueCard.SHOW_STEPS && KueCard.on("health")) {
                            val fromState =
                                produceState<List<String>?>(null, Nav.resumes) {
                                    value = Health.sources(context)
                                }
                            val from = fromState.value
                            KueSettings.Fact(
                                "Steps from",
                                if (from.isNullOrEmpty()) "This phone" else from.joinToString(", "),
                                look,
                            )
                        }
                        KueSettings.Toggle("Next alarm", "", Phone.cardAlarm, look) { Phone.chooseCard("alarm", it) }
                        KueSettings.Toggle("First countdown", "", Phone.cardCountdown, look) {
                            Phone.chooseCard("countdown", it)
                        }
                        KueSettings.Toggle("Battery", "", Phone.cardBattery, look) { Phone.chooseCard("battery", it) }
                    }
                    // Which calendars the dashboard reads: every active one Android holds, from every account on the
                    // phone.
                    KueSettings.Section("Calendars", sectionOpen("app|Calendars"), look, { flip("app|Calendars") }) {
                        Feed.CalendarChoices(look)
                    }
                    KueSettings.Section(
                        "Dock",
                        sectionOpen("app|Dock"),
                        look,
                        { flip("app|Dock") },
                        note = Phone.dockColumns.toString() + " × " + Phone.dockRows,
                    ) {
                        KueSettings.Choices(
                            "Look",
                            listOf("Kue dark", "Clear", "Wallpaper colour", "Lighter band"),
                            Phone.dockStyle,
                            look,
                        ) {
                            Phone.chooseDockStyle(it)
                        }
                        KueSettings.Choices("Apps across", listOf("4", "5"), Phone.dockColumns - 4, look) {
                            Phone.chooseDockColumns(it + 4)
                        }
                        KueSettings.Choices("Rows", listOf("1", "2"), Phone.dockRows - 1, look) {
                            Phone.chooseDockRows(it + 1)
                        }
                        if (Phone.dockRows == 2)
                            KueSettings.Toggle("Swipe up to show the second row", "", Phone.dockExpand, look) {
                                Phone.chooseDockExpand(it)
                            }
                        KueSettings.Toggle("Names in the dock", "", Phone.dockNames, look) { Phone.chooseDockNames(it) }
                        KueSettings.Toggle("Same size as the home screen", "", Phone.dockIconSame, look) {
                            Phone.chooseDockIconSame(it)
                        }
                    }
                    KueSettings.Section(
                        "Folders",
                        sectionOpen("app|Folders"),
                        look,
                        { flip("app|Folders") },
                        note = IconLook.SHAPES[Phone.folderShape],
                    ) {
                        KueSettings.Choices("Shape", IconLook.SHAPES.drop(1), Phone.folderShape - 1, look) {
                            Phone.chooseFolderShape(it + 1)
                        }
                        KueSettings.Toggle("Same shape as the app icons", "", Phone.folderLikeIcons, look) {
                            Phone.chooseFolderLikeIcons(it)
                        }
                        // One look for every folder at once (each folder can still be changed on its own: hold it).
                        val looks =
                            (Store.layout.home + Store.layout.dock)
                                .filterIsInstance<FolderItem>()
                                .map { it.look }
                                .distinct()
                        KueSettings.Choices(
                            "Every folder shows",
                            listOf("Four apps", "Nine apps", "First big", "Group picture"),
                            looks.singleOrNull() ?: -1,
                            look,
                        ) { n ->
                            Store.update { l ->
                                l.copy(
                                    home = l.home.map { (it as? FolderItem)?.copy(look = n) ?: it },
                                    dock = l.dock.map { (it as? FolderItem)?.copy(look = n) ?: it },
                                )
                            }
                        }
                        KueSettings.Toggle("Open full screen", "", Phone.folderFull, look) {
                            Phone.chooseFolderFull(it)
                        }
                        KueSettings.Toggle("Pages in big folders", "", Phone.folderPages, look) {
                            Phone.chooseFolderPages(it)
                        }
                        KueSettings.Note("Hold a folder to change just that one.", look)
                    }
                    val hidden = Phone.hidden.mapNotNull { Apps.byKey[it] }
                    KueSettings.Section(
                        "All apps",
                        sectionOpen("app|All apps"),
                        look,
                        { flip("app|All apps") },
                        note = if (hidden.isEmpty()) "" else hidden.size.toString() + " hidden",
                    ) {
                        if (SimpleLayout.on) KueSettings.Fact("New apps", "In All apps only", look)
                        else {
                            KueSettings.Toggle("New apps on the home screen", "", Phone.newAppsHome, look) {
                                Phone.chooseNewAppsHome(it)
                            }
                            // Whole-app rules, on to start.
                            KueSettings.Toggle("Every app in a folder", "", Phone.autoFile, look) {
                                Phone.chooseAutoFile(it)
                                if (it) Host.fileAll()
                            }
                            if (!Phone.autoFile)
                                KueSettings.Toggle("Ask where new apps go", "", Phone.askNewApps, look) {
                                    Phone.chooseAskNewApps(it)
                                }
                        }
                        KueSettings.Toggle("Look up apps it can't place", "Checks the Play Store", Phone.lookUp, look) {
                            Phone.chooseLookUp(it)
                        }
                        KueSettings.Choices("Order", listOf("A to Z", "By kind"), Phone.drawerMode, look) {
                            Phone.chooseDrawerMode(it)
                        }
                        KueSettings.Choices("Layout", listOf("Grid", "List"), Phone.drawerLayout, look) {
                            Phone.chooseDrawerLayout(it)
                        }
                        KueSettings.Toggle("Same icon size as the home screen", "", Phone.drawerIconStep < 0, look) {
                            Phone.chooseDrawerIconStep(if (it) -1 else Phone.iconStep)
                        }
                        if (Phone.drawerIconStep >= 0)
                            KueSettings.Scale("Icon size in All apps", 7, Phone.drawerIconStep, look) {
                                Phone.chooseDrawerIconStep(it)
                            }
                        KueSettings.Go("Hidden apps", if (hidden.isEmpty()) "None" else hidden.size.toString(), look) {
                            Nav.sheet = Sheet.HiddenApps
                        }
                        KueSettings.Toggle("Most used row", "", Phone.frequentRow, look) { Phone.chooseFrequentRow(it) }
                        KueSettings.Toggle("Contacts in search", "", Phone.contactsSearch, look) {
                            Phone.chooseContactsSearch(it)
                            if (it && !Contacts.allowed(context)) Host.askContacts()
                        }
                        val lockedApps = Phone.locked.mapNotNull { Apps.byKey[it] }
                        if (lockedApps.isNotEmpty())
                            KueSettings.Fact("Locked apps", lockedApps.joinToString(", ") { it.label }, look)
                    }
                    KueSettings.Section(
                        "Search",
                        sectionOpen("app|Search"),
                        look,
                        { flip("app|Search") },
                        note = Search.ENGINES[Phone.searchEngine].first,
                    ) {
                        KueSettings.Choices(
                            "Search engine",
                            Search.ENGINES.map { it.first },
                            Phone.searchEngine,
                            look,
                        ) {
                            Phone.chooseSearchEngine(it)
                        }
                        KueSettings.Toggle("Suggestions as you type", "From DuckDuckGo", Phone.suggestions, look) {
                            Phone.chooseSuggestions(it)
                        }
                        KueSettings.Go(
                            "Search browser",
                            Phone.searchBrowser?.let { p -> Apps.all.firstOrNull { it.pkg == p }?.label ?: p }
                                ?: "The phone's own",
                            look,
                        ) {
                            Nav.sheet = Sheet.SearchBrowser
                        }
                        KueSettings.Go("Clear recent searches", "", look) {
                            Phone.clearSearches()
                            Ui.say("Recent searches cleared")
                        }
                    }
                    KueSettings.Section(
                        "Feed",
                        sectionOpen("app|Feed"),
                        look,
                        { flip("app|Feed") },
                        note = if (Phone.feedShown) "On" else "Off",
                    ) {
                        if (SimpleLayout.on) KueSettings.Fact("Feed page", "Off in Simple", look)
                        else
                            KueSettings.Toggle("Feed page", "Left of your home screen", Phone.feedOn, look) {
                                Phone.chooseFeedOn(it)
                            }
                        KueSettings.Go("Cards and their order", "", look) { Nav.sheet = Sheet.FeedEdit }
                    }
                    KueSettings.Section("Gestures", sectionOpen("app|Gestures"), look, { flip("app|Gestures") }) {
                        for ((g, words) in Actions.GESTURES) {
                            KueSettings.Go(words, Actions.describe(g), look) { Nav.sheet = Sheet.Gesture(g) }
                        }
                        if (!accessOn) {
                            KueSettings.Note(
                                "Lock, recent apps, screenshot and power menu need Accessibility. If Android says restricted: KuePhone's App info, three dots, Allow restricted settings.",
                                look,
                            )
                            Button("Open Accessibility") { Actions.openAccessibility(context) }
                        } else KueSettings.Fact("Accessibility", "On", look)
                        KueSettings.Toggle("Keyboard with All apps", "", Phone.keyboardFirst, look) {
                            Phone.chooseKeyboardFirst(it)
                        }
                    }
                    KueSettings.Section(
                        "Profiles",
                        sectionOpen("app|Profiles"),
                        look,
                        { flip("app|Profiles") },
                        note = if (Phone.profiles.size > 1) Phone.activeProfile else "",
                    ) {
                        if (Phone.profileWhy.isNotEmpty())
                            KueSettings.Note("Switched to " + Phone.activeProfile + ": " + Phone.profileWhy, look)
                        KueSettings.Go("Home screens for work, weekends…", Phone.activeProfile, look) {
                            Nav.sheet = Sheet.ProfilePick
                        }
                    }
                }

                // 3. Look and feel
                KueSettings.Group(
                    KueSettings.Icons.LOOK,
                    "Look and feel",
                    "Text size " +
                        (KueSettings.textStep + 1) +
                        " of 5" +
                        if (KueSettings.contrast) " · stronger contrast" else "",
                    open == "look",
                    look,
                    { toggle("look") },
                ) {
                    // Themes: dark, light, or the same as the phone.
                    KueSettings.Choices("Theme", listOf("Dark", "Light", "Same as the phone"), Phone.theme, look) {
                        Phone.chooseTheme(it)
                        Host.applyWindow()
                    }
                    KueSettings.Go("Icons", IconLook.SHAPES[Phone.iconShape], look) { Nav.sheet = Sheet.IconPacks }
                    KueSettings.Go("Screensaver", "Large clock while charging", look) { Nav.sheet = Sheet.Screensaver }
                    KueSettings.Section(
                        "Wallpaper",
                        sectionOpen("look|Wallpaper"),
                        look,
                        { flip("look|Wallpaper") },
                        note = if (Phone.dailyWallpaper) "Daily picture" else "",
                    ) {
                        KueSettings.Toggle(
                            "New wallpaper every day",
                            "Bing's picture of the day",
                            Phone.dailyWallpaper,
                            look,
                        ) {
                            Phone.chooseDailyWallpaper(it)
                            if (it) Host.wallpaperNow()
                        }
                        KueSettings.Go("Set today's picture now", "", look) { Host.wallpaperNow() }
                        KueSettings.Go("Choose a wallpaper", "", look) {
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(
                                            Intent(Intent.ACTION_SET_WALLPAPER),
                                            "Wallpaper",
                                        )
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                    KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    KueSettings.Toggle("Stronger contrast", "", KueSettings.contrast, look) {
                        KueSettings.chooseContrast(it)
                    }
                    KueSettings.Scale("Solid menus", 8, Phone.opacity, look) { Phone.chooseOpacity(it) }
                    KueSettings.Toggle(
                        "Blur behind",
                        if (Build.VERSION.SDK_INT >= 31) "" else "Needs Android 12 or newer.",
                        Phone.blur,
                        look,
                    ) {
                        Phone.chooseBlur(it)
                    }
                    KueSettings.Toggle("Reduce motion", "", Phone.reduceMotion, look) { Phone.chooseReduceMotion(it) }
                    KueSettings.Toggle("Buzz when holding", "", Phone.buzz, look) { Phone.chooseBuzz(it) }
                }

                // 4. Notifications
                val allowed =
                    Build.VERSION.SDK_INT < 33 ||
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                KueSettings.Group(
                    KueSettings.Icons.NOTICES,
                    "Notifications",
                    "Update notice: " +
                        (if (allowed) "on" else "off") +
                        " · dots: " +
                        (if (Phone.dots && dotsAllowed) "on" else "off"),
                    open == "notices",
                    look,
                    { toggle("notices") },
                ) {
                    KueSettings.Toggle("Update notice", "", allowed, look) { Host.askNotices() }
                    DotsSetting(dotsAllowed)
                }

                // 5. Backup and sync
                KueSettings.Group(
                    KueSettings.Icons.BACKUP,
                    "Backup and sync",
                    "Kept by Android's own backup",
                    open == "backup",
                    look,
                    { toggle("backup") },
                ) {
                    KueSettings.Note(
                        "Your layout and settings come back by themselves on a new phone. Widgets need adding again.",
                        look,
                    )
                    KueSettings.Go("Save a backup file", "", look) { Host.backup() }
                    KueSettings.Go("Restore from a backup file", "", look) { Host.restore() }
                    // A backup kept on the phone each day by itself, the last seven.
                    var edits by remember { mutableIntStateOf(0) }
                    var editing by remember { mutableStateOf(false) }
                    val kept = remember(Nav.resumes, open, edits) { Backups.list(context) }
                    // How many and how big, then each with its size and Restore; Edit backups to take some away.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.GroupLabel(
                            "Kept each day",
                            look,
                            Modifier.padding(start = 4.dp, top = 12.dp, bottom = 12.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        if (kept.isNotEmpty())
                            Button(if (editing) "Done" else "Edit backups", main = false) { editing = !editing }
                    }
                    if (kept.isEmpty())
                        KueSettings.Note("The first one is kept the next time you come back to the home screen.", look)
                    else
                        Words(
                            kept.size.toString() +
                                (if (kept.size == 1) " backup" else " backups") +
                                " · " +
                                String.format(Locale.UK, "%.2f MB", kept.sumOf { it.length() } / 1_000_000.0),
                            13,
                            K.Soft,
                        )
                    for (f in kept) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words(Backups.day(f), 15)
                            Words(Backups.size(f), 12, K.Soft)
                        }
                        if (editing)
                            Button("Delete", main = false, icon = PhoneIcons.CLEAR) { if (Backups.delete(f)) edits++ }
                        else Button("Restore") { Host.restoreKept(f) }
                    }
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "No server, no tracking",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "No KuePhone server, ads or tracking. It goes online for the weather (with your rough location or chosen place), web search suggestions, wallpapers, app look-ups and updates. What you say to Voice goes to the phone's own speech service, which is Google's on most phones.",
                        look,
                    )
                    PrivacyCentre(dotsAllowed, accessOn)
                    Button("Device permissions") { KueSettings.openPermissions(context) }
                }

                // 7. Your Kue apps
                KueSettings.Group(
                    KueSettings.Icons.KUE,
                    "Your Kue apps",
                    KueSettings.appsLine(LocalContext.current),
                    open == "kue",
                    look,
                    { toggle("kue") },
                ) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(
                    KueSettings.Icons.HELP,
                    "Help and about",
                    "Version " + BuildConfig.VERSION_NAME,
                    open == "help",
                    look,
                    { toggle("help") },
                ) {
                    KueSettings.Section(
                        "Version and updates",
                        sectionOpen("help|Version and updates"),
                        look,
                        { flip("help|Version and updates") },
                    ) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        if (!BuildConfig.STORE)
                            Button("Check for updates") {
                                scope.launch {
                                    Ui.say(Updates.updateByHand(context) { Updates.doing = it })
                                    Updates.doing = ""
                                }
                            }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note("Updates go on by themselves when you open an app.", look)
                            if (!Updates.mayReopen(context))
                                Button("Open again by itself after updating") { Updates.openReopenPermission(context) }
                        }
                    }
                    KueSettings.Section(
                        "Start again",
                        sectionOpen("help|Start again"),
                        look,
                        { flip("help|Start again") },
                    ) {
                        Button("Switch to another home screen") { Host.switchLauncher() }
                        Button("Reset KuePhone", icon = PhoneIcons.UNDO) { Nav.sheet = Sheet.ResetAsk }
                    }
                    KueSettings.Section("Tips", sectionOpen("help|Tips"), look, { flip("help|Tips") }) {
                        KueSettings.Note(
                            "Pinch in on the home screen for the page overview: choose the home page, add or take away a page, add widgets.",
                            look,
                        )
                        KueSettings.Note(
                            "Hold an app or folder for its menu; hold and move it to drag it anywhere, into a folder or the dashboard.",
                            look,
                        )
                        KueSettings.Note(
                            "Swipe up for all your apps; swipe down to search. Every gesture can be changed in Gestures.",
                            look,
                        )
                        KueSettings.Note(
                            "Hold an empty place on the home screen for widgets, wallpaper, pages and settings.",
                            look,
                        )
                    }
                    KueSettings.Section(
                        "Problem report",
                        sectionOpen("help|Problem report"),
                        look,
                        { flip("help|Problem report") },
                    ) {
                        Button("Copy problem report") {
                            val clip = context.getSystemService(ClipboardManager::class.java)
                            clip?.setPrimaryClip(ClipData.newPlainText("KuePhone report", Report.text(context)))
                            Ui.say("Report copied. Paste it where you want to send it.")
                        }
                    }
                }
            }
        }
    }

    /**
     * Privacy Centre: every permission KuePhone can use, what it is for, and whether it is on, with the way to change
     * it; hidden and locked apps; the notification words.
     */
    @Composable
    private fun PrivacyCentre(dotsAllowed: Boolean, accessOn: Boolean) {
        val context = LocalContext.current
        val look = K.look
        val calendar =
            remember(Nav.resumes) {
                context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            }
        val notices =
            remember(Nav.resumes) {
                Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
            }
        val usage = remember(Nav.resumes) { Feed.usageAllowed(context) }
        val contacts = remember(Nav.resumes) { Contacts.allowed(context) }
        val reopen = remember(Nav.resumes) { Updates.mayReopen(context) }
        val install = remember(Nav.resumes) { Updates.mayInstall(context) }
        val appPage = {
            runCatching {
                context.startActivity(
                    Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + context.packageName),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Unit
        }
        KueSettings.GroupLabel("What KuePhone may use", look, Modifier.padding(top = 12.dp, bottom = 8.dp))
        // A switch each, as everywhere else; tapping one opens Android's own question or page for it.
        @Composable
        fun row(name: String, why: String, on: Boolean, fix: () -> Unit) =
            KueSettings.Toggle(name, why, on, look) { fix() }
        row("Contacts", "People in search", contacts) { if (contacts) appPage() else Host.askContacts() }
        row("Calendar", "Your diary on the feed and in search", calendar) {
            if (calendar) appPage() else Host.askCalendar()
        }
        val mic =
            remember(Nav.resumes) {
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            }
        row("Microphone", "Calling and texting by voice", mic) {
            if (mic) appPage() else Host.ask(Manifest.permission.RECORD_AUDIO)
        }
        row("Notification access", "Dots, reading messages out, and the Now playing panel", dotsAllowed) {
            Dots.ask(context)
        }
        row("Notifications", "When a new KuePhone is on", notices) { Host.askNotices() }
        row("Usage access", "Screen time on the feed", usage) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        row("Accessibility", "Lock, recent apps and screenshot gestures", accessOn) {
            Actions.openAccessibility(context)
        }
        row("Display over other apps", "Opens again after an update", reopen) { Updates.openReopenPermission(context) }
        row("Install updates", "Updates go on by themselves", install) { Updates.openInstallPermission(context) }
        KueSettings.Note("Hiding an app doesn't protect it. To need your fingerprint, hold the app and tap Lock.", look)
        val lockedApps = Phone.locked.mapNotNull { Apps.byKey[it]?.label }
        KueSettings.Go("Hidden apps", if (Phone.hidden.isEmpty()) "None" else Phone.hidden.size.toString(), look) {
            Nav.sheet = Sheet.HiddenApps
        }
        KueSettings.Fact("Locked apps", if (lockedApps.isEmpty()) "none" else lockedApps.joinToString(", "), look)
        KueSettings.Toggle("Hide notification words", "Says there is one, not what it says", Phone.hideWords, look) {
            Phone.chooseHideWords(it)
        }
    }

    @Composable
    private fun DotsSetting(allowed: Boolean) {
        val context = LocalContext.current
        KueSettings.Toggle("Notification dots", "", Phone.dots, K.look) { Phone.chooseDots(it) }
        KueSettings.Choices("Dot style", listOf("Number", "Dot"), Phone.dotStyle, K.look) { Phone.chooseDotStyle(it) }
        KueSettings.Choices("Dot colour", Phone.DOT_NAMES, Phone.dotColour, K.look) { Phone.chooseDotColour(it) }
        KueSettings.Go(
            "Dots off for",
            if (Phone.noDots.isEmpty()) "No apps" else Phone.noDots.size.toString() + " apps",
            K.look,
        ) {
            Nav.sheet = Sheet.NoDots
        }
        KueSettings.Toggle("Hide notification words", "Says there is one, not what it says", Phone.hideWords, K.look) {
            Phone.chooseHideWords(it)
        }
        if (Phone.dots && !allowed) {
            Button("Allow notification access for the dots", main = true) { Dots.ask(context) }
            KueSettings.Note(
                "If Android says restricted: KuePhone's App info, three dots, Allow restricted settings.",
                K.look,
            )
        }
    }
}
