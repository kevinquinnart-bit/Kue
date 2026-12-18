package art.kquinn.kuephone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app (v35, 18 December 2026: how dragging in the card's rows works; v33, 16 December 2026: the order of the card's rows, every app in a folder; v32, 14 December 2026: the Kue card's note says what it shows now; v31, 13 December 2026: where today's steps came from; v30, 13 December 2026: the card's "What's playing" switch gone with its line; v29, 12 December 2026: the card's panels each a switch; v28, 12 December 2026: the health square's four readings; v27, 12 December 2026: Themes, Phone settings, backups with sizes and Edit, Tips; v26, 12 December 2026: card apps-in-a-row and app-size switches gone (five across at the dock's size); v25: steps and camera switches hidden while they are out of the card; v24: "Hour by hour" gone, the card shows the 5 day outlook; v23: whole-app sorting switches; v22: hour by hour now four hours; v21: card status line only with the phone's bar off; v20: most used first in the card). */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places = listOf(
        KueSettings.Place("account", "Account", null, "No account needed"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Make KuePhone your home screen"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Apps across"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Icon size"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Names under icons"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Background"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Widgets"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Swipe down"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Swipe up"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Double tap"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Lock the screen"),
        KueSettings.Place("app", "KuePhone", "Icons", "Icon pack"),
        KueSettings.Place("app", "KuePhone", "Icons", "Icon shape"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Dock"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Room between rows"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Lock the layout"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Playing now strip"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Sort my apps into folders"),
        KueSettings.Place("app", "KuePhone", "All apps", "Most used row"),
        KueSettings.Place("app", "KuePhone", "All apps", "Contacts in search"),
        KueSettings.Place("app", "KuePhone", "All apps", "Order"),
        KueSettings.Place("app", "KuePhone", "Notification dots", "Dot style"),
        KueSettings.Place("backup", "Backup and sync", null, "Save a backup file"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Keyboard with All apps"),
        KueSettings.Place("app", "KuePhone", "All apps", "New apps on the home screen"),
        KueSettings.Place("app", "KuePhone", "All apps", "Hidden apps"),
        KueSettings.Place("app", "KuePhone", "All apps", "Every app in a folder"),
        KueSettings.Place("app", "KuePhone", "Kue card", "Sort the rows"),
        KueSettings.Place("app", "KuePhone", "Notification dots", "Notification dots"),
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
        KueSettings.Place("help", "Help and about", "Report for Claude", "Copy report for Claude"),
    )

    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        var open by rememberSaveable { mutableStateOf("app") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        var sections by rememberSaveable { mutableStateOf("\napp|Home screen") }
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app.
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by rememberSaveable { mutableStateOf("") }
        var searching by rememberSaveable { mutableStateOf(false) }
        var dotsAllowed by rememberSaveable { mutableStateOf(Dots.allowed(context)) }
        var accessOn by rememberSaveable { mutableStateOf(KueAccess.enabled(context)) }
        // Coming back from the phone's own settings pages: read again what was allowed there.
        LaunchedEffect(Nav.resumes) { dotsAllowed = Dots.allowed(context); accessOn = KueAccess.enabled(context) }
        BackHandler(enabled = searching) { searching = false; query = "" }
        BackHandler(enabled = !searching && Nav.sheet == null, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Settings", onBack) { KueSettings.SearchButton(searching, look) { searching = !searching; if (!searching) query = "" } }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (searching) KueSettings.Search(query, places, look, { query = it }, focus = true) { p ->
                    query = ""
                    searching = false
                    open = p.group
                    if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
                }

                // 1. Account
                KueSettings.Group(KueSettings.Icons.ACCOUNT, "Account", "No account needed", open == "account", look, { toggle("account") }) {
                    KueSettings.Note("KuePhone needs no sign-in. Your home screen stays on this phone.", look)
                }

                // 2. KuePhone itself
                val summary = (if (Nav.isHome) "Your home screen" else "Not your home screen yet") + " · " + Phone.columns + " across"
                KueSettings.Group(KueSettings.Icons.APP, "KuePhone", summary, open == "app", look, { toggle("app") }) {
                    // The phone's own settings, first, as in Microsoft Launcher's list ("System settings").
                    Button("Phone settings", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.GEAR) {
                        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    KueSettings.Section("Profiles", sectionOpen("app|Profiles"), look, { flip("app|Profiles") }, note = if (Phone.profiles.size > 1) Phone.activeProfile else "") {
                        KueSettings.Note("Each profile is its own home screen (Home, Work, Weekend, Bedtime…). Switch by hand, or let one switch in by itself at set times.", look)
                        if (Phone.profiles.size > 1) KueSettings.Fact("Showing", Phone.activeProfile, look)
                        if (Phone.profileWhy.isNotEmpty()) KueSettings.Note("Switched to " + Phone.activeProfile + ": " + Phone.profileWhy, look)
                        Button("Profiles", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.HOME_ADD) { Nav.sheet = Sheet.ProfilePick }
                    }
                    KueSettings.Section("Home screen", sectionOpen("app|Home screen"), look, { flip("app|Home screen") }, note = if (Nav.isHome) "" else "Not chosen yet") {
                        if (Nav.isHome) KueSettings.Fact("Home screen", "KuePhone", look)
                        else Button("Make KuePhone your home screen", main = true, modifier = Modifier.fillMaxWidth(), onClick = { Host.chooseHome() })
                        KueSettings.Stepper("Apps across", Phone.columns, 3, 12, look) { Phone.chooseColumns(it) }
                        KueSettings.Scale("Icon size", 7, Phone.iconStep, look) { Phone.chooseIconStep(it) }
                        KueSettings.Choices("Room between rows", listOf("Tight", "Normal", "Roomy"), Phone.rowGap, look) { Phone.chooseRowGap(it) }
                        KueSettings.Stepper("Rows on a page", Phone.rows, 4, 12, look, zeroWord = "Fit") { Phone.chooseRows(it) }
                        KueSettings.Note("Up to 12 rows by 12 across. The rows always share the whole page, and icons shrink to fit their space.", look)
                        KueSettings.Choices("Size of names", listOf("Small", "Medium", "Large"), Phone.labelSize, look) { Phone.chooseLabelSize(it) }
                        KueSettings.Choices("Room around widgets", listOf("None", "A little", "More"), Phone.widgetGap, look) { Phone.chooseWidgetGap(it) }
                        KueSettings.Note("To make a widget only as tall as what it shows: hold it, let go, then Fit to content.", look)
                        KueSettings.Toggle("Room at the sides", "A little space between the icons and the edges of the screen.", Phone.padding, look) { Phone.choosePadding(it) }
                        KueSettings.Toggle("Search bar", "A search bar on your first page.", Phone.homeSearchBar, look) { Phone.chooseHomeSearchBar(it) }
                        if (Phone.homeSearchBar) KueSettings.Toggle("Search bar at the bottom", "At the foot of the page, just above the page dots. Off: at the top.", Phone.searchAtBottom, look) { Phone.chooseSearchAtBottom(it) }
                        KueSettings.Toggle("Pages go up and down", "Swipe up and down between pages instead of sideways.", Phone.verticalPages, look) { Phone.chooseVerticalPages(it) }
                        KueSettings.Toggle("Page dots", "Dots above the dock showing which page you're on.", Phone.pageDots, look) { Phone.choosePageDots(it) }
                        KueSettings.Toggle("Status bar", "Off: the time and battery bar at the top hides; swipe down from the top to see it.", Phone.statusBar, look) { Phone.chooseStatusBar(it); Host.applyWindow() }
                        KueSettings.Toggle("Turn with the phone", "The home screen turns sideways when the phone does.", Phone.rotation, look) { Phone.chooseRotation(it); Host.applyWindow() }
                        KueSettings.Note("Fewer rows or smaller icons fit more on each page. Pages: hold an empty spot, then Add page or Remove page.", look)
                        KueSettings.Toggle("Names under icons", "Off: icons only, for a cleaner look.", Phone.labels, look) { Phone.chooseLabels(it) }
                        KueSettings.Choices("Background", listOf("Wallpaper", "Darker", "Kue dark"), Phone.background, look) { Phone.chooseBackground(it) }
                        KueSettings.Toggle("Lock the layout", "Nothing can be moved or removed by accident until you unlock it.", Phone.layoutLocked, look) { Phone.chooseLayoutLocked(it) }
                        KueSettings.Toggle("Playing now strip", "What is playing, with play, pause and skip, above the dock. Needs notification access.", Phone.mediaStrip, look) { Phone.chooseMediaStrip(it) }
                        Button("Add a widget", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.WIDGET) { Nav.sheet = Sheet.WidgetPicker }
                        Button("Sort my apps into folders", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.SORT_FOLDERS) { Nav.sheet = Sheet.SortAsk }
                        KueSettings.Note("Or hold an empty spot on the home screen.", look)
                    }
                    KueSettings.Section("Dock", sectionOpen("app|Dock"), look, { flip("app|Dock") }, note = Phone.dockColumns.toString() + " × " + Phone.dockRows) {
                        KueSettings.Choices("Look", listOf("Kue dark", "Clear", "Wallpaper colour", "Lighter band"), Phone.dockStyle, look) { Phone.chooseDockStyle(it) }
                        KueSettings.Choices("Apps across", listOf("4", "5"), Phone.dockColumns - 4, look) { Phone.chooseDockColumns(it + 4) }
                        KueSettings.Choices("Rows", listOf("1", "2"), Phone.dockRows - 1, look) { Phone.chooseDockRows(it + 1) }
                        if (Phone.dockRows == 2) KueSettings.Toggle("Swipe up to show the second row", "Off: both rows always show.", Phone.dockExpand, look) { Phone.chooseDockExpand(it) }
                        KueSettings.Toggle("Names in the dock", "Show each app's name under its icon in the dock.", Phone.dockNames, look) { Phone.chooseDockNames(it) }
                        KueSettings.Toggle("Same size as the home screen", "Off: dock icons a little smaller.", Phone.dockIconSame, look) { Phone.chooseDockIconSame(it) }
                    }
                    KueSettings.Section("Folders", sectionOpen("app|Folders"), look, { flip("app|Folders") }, note = IconLook.SHAPES[Phone.folderShape]) {
                        KueSettings.Choices("Shape", IconLook.SHAPES.drop(1), Phone.folderShape - 1, look) { Phone.chooseFolderShape(it + 1) }
                        KueSettings.Toggle("Same shape as the app icons", "Folders take the shape chosen for app icons in Look.", Phone.folderLikeIcons, look) { Phone.chooseFolderLikeIcons(it) }
                        // One look for every folder at once (each folder can still be changed on its own: hold it).
                        val looks = (Store.layout.home + Store.layout.dock).filterIsInstance<FolderItem>().map { it.look }.distinct()
                        KueSettings.Choices("Every folder shows", listOf("Four apps", "Nine apps", "First big", "Group picture"), looks.singleOrNull() ?: -1, look) { n ->
                            Store.update { l -> l.copy(home = l.home.map { (it as? FolderItem)?.copy(look = n) ?: it }, dock = l.dock.map { (it as? FolderItem)?.copy(look = n) ?: it }) }
                        }
                        KueSettings.Toggle("Open full screen", "An open folder fills the screen.", Phone.folderFull, look) { Phone.chooseFolderFull(it) }
                        KueSettings.Toggle("Pages in big folders", "Swipe sideways through a big folder's apps, a page at a time.", Phone.folderPages, look) { Phone.chooseFolderPages(it) }
                        KueSettings.Note("Hold a folder to rename it, change its colour or its look.", look)
                    }
                    KueSettings.Section("Kue card", sectionOpen("app|Kue card"), look, { flip("app|Kue card") }, note = Phone.weatherPlace.substringBefore('|').ifEmpty { "Phone's location" }) {
                        KueSettings.Note("KuePhone's own card: the time and health, the diary with the weather, and your apps. Switch its panels on and off here. Add it: hold an empty spot, Widgets, Kue card.", look)
                        Sheets.LinkRow(
                            "Weather for: " + Phone.weatherPlace.substringBefore('|').ifEmpty { "where the phone is" },
                            picture = { KueSettings.Icon(KueSettings.Icons.WEB, 22.dp, K.KueBlue) },
                        ) { Nav.sheet = Sheet.WeatherPlace }
                        KueSettings.Choices("Steps goal", listOf("5,000", "7,500", "10,000", "12,500", "15,000"), listOf(5000, 7500, 10000, 12500, 15000).indexOf(Phone.stepGoal).coerceAtLeast(0), look) {
                            Phone.chooseStepGoal(listOf(5000, 7500, 10000, 12500, 15000)[it])
                        }
                        KueSettings.Toggle("Apps in the card", "Your apps and folders in rows inside the card, each row swiping sideways; the card runs the full page.", Phone.cardApps, look) { on ->
                            Phone.chooseCardApps(on)
                            if (on) KueCard.fillPending = true
                            else Store.update { l -> l.copy(cardItems = emptyList(), cardSplit = -1).sizeWidget(KueCard.ID, KueCard.FULL_DP, 100) }
                        }
                        if (Phone.cardApps) {
                            KueSettings.Stepper("Rows of apps", Phone.cardAppRows, 1, 2, look) { Phone.chooseCardAppRows(it) }
                            // Five across like the dock, at the dock's size (12 December 2026): the card's own count and size switches
                            // are gone.
                            KueSettings.Toggle("Most used folder", "First in the card: the 12 apps you open most, kept up to date by itself.", Phone.mostUsedFolder, look) { Phone.chooseMostUsedFolder(it) }
                            // Kevin, 16 December 2026: "Perhaps add a few auto sort row selections", most used first to start.
                            KueSettings.Choices("Sort the rows", CardRows.NAMES, Phone.cardOrder, look) { Phone.chooseCardOrder(it) }
                            if (Phone.cardAppRows > 1 && Phone.cardOrder != CardRows.OWN) {
                                KueSettings.Toggle("Folders above, apps below", "Folders in the first row and single apps in the second. Off: shared over both.", Phone.cardFoldersAbove, look) { Phone.chooseCardFoldersAbove(it) }
                            }
                            KueSettings.Note("Each row takes as many as you like; swipe it sideways. Drag one along and the others move to make room, in either row; let go on the middle of a folder and the app goes in it. The rows then keep your own order.", look)
                        }
                        // Which calendars the card reads: every active one Android holds, from every account on the phone.
                        Feed.CalendarChoices(look)
                        KueSettings.Toggle("Status line", "The phone's status at the top of the card, shown when the phone's own status bar is off. Off: the battery as a ring beside the time.", Phone.cardStatus, look) { Phone.chooseCard("status", it) }
                        if (KueCard.SHOW_CAMERA) KueSettings.Toggle("Camera button", "Opens the camera from the card.", Phone.cardCamera, look) { Phone.chooseCard("camera", it) }
                        // The card's panels, each its own switch, kept with this home screen (so each profile has its own).
                        KueSettings.Toggle("Time", "The time, date and next alarm, above the diary.", KueCard.on("time"), look) { on -> Store.update { it.withPanel("time", on) } }
                        if (KueCard.SHOW_STEPS) KueSettings.Toggle("Health square", "Four readings beside the time, from Health Connect: the phone's own and, once its app shares with Health Connect, your watch's.", KueCard.on("health"), look) { on -> Store.update { it.withPanel("health", on) } }
                        // Where today's steps came from, so the watch's sharing can be checked here (13 December 2026).
                        if (KueCard.SHOW_STEPS && KueCard.on("health")) {
                            val fromState = androidx.compose.runtime.produceState<List<String>?>(null, Nav.resumes) { value = Health.sources(context) }
                            val from = fromState.value
                            Words(
                                when {
                                    from == null -> "Steps today: Health Connect not allowed yet, so the phone counts them itself."
                                    from.isEmpty() -> "Steps today: nothing in Health Connect yet, so the phone counts them itself. Your watch's app needs Health Connect sharing on."
                                    else -> "Steps today come from: " + from.joinToString(", ")
                                },
                                13, K.Soft,
                            )
                        }
                        if (KueCard.SHOW_STEPS && KueCard.on("health")) for (k in Health.ALL) {
                            KueSettings.Toggle("  " + k.name, "", k.key in Phone.cardHealth, look) { on -> Phone.chooseHealth(k.key, on); if (on) Host.askSteps() }
                        }
                        KueSettings.Toggle("Weather and diary", "The five-day weather at the top; today's and the next appointments under the date. Search, the camera and Settings sit under them.", KueCard.on("diary"), look) { on -> Store.update { it.withPanel("diary", on) } }
                        KueSettings.Toggle("Quick dial panel", "Up to six people to ring with one tap. Your starred contacts until you add some; hold one to take it off.", KueCard.on("dial"), look) { on -> Store.update { it.withPanel("dial", on) } }
                        KueSettings.Toggle("Next alarm", "", Phone.cardAlarm, look) { Phone.chooseCard("alarm", it) }
                        KueSettings.Toggle("First countdown", "From the feed's countdowns.", Phone.cardCountdown, look) { Phone.chooseCard("countdown", it) }
                        KueSettings.Toggle("Battery", "", Phone.cardBattery, look) { Phone.chooseCard("battery", it) }
                    }
                    KueSettings.Section("Feed", sectionOpen("app|Feed"), look, { flip("app|Feed") }, note = if (Phone.feedOn) "On" else "Off") {
                        KueSettings.Toggle("Feed page", "A page to the left of your home screen with your calendar, to do, notes, widgets and screen time.", Phone.feedOn, look) { Phone.chooseFeedOn(it) }
                        Button("Choose and order the cards", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.EDIT) { Nav.sheet = Sheet.FeedEdit }
                    }
                    KueSettings.Section("Search", sectionOpen("app|Search"), look, { flip("app|Search") }, note = Search.ENGINES[Phone.searchEngine].first) {
                        KueSettings.Choices("Search engine", Search.ENGINES.map { it.first }, Phone.searchEngine, look) { Phone.chooseSearchEngine(it) }
                        KueSettings.Toggle("Suggestions as you type", "Web suggestions under the search box (from DuckDuckGo, which keeps no record of who asked).", Phone.suggestions, look) { Phone.chooseSuggestions(it) }
                        Sheets.LinkRow(
                            "Search browser: " + (Phone.searchBrowser?.let { p -> Apps.all.firstOrNull { it.pkg == p }?.label ?: p } ?: "the phone's own choice"),
                            picture = { KueSettings.Icon(KueSettings.Icons.WEB, 22.dp, K.KueBlue) },
                        ) { Nav.sheet = Sheet.SearchBrowser }
                        Button("Clear recent searches", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.BIN) { Phone.clearSearches(); Ui.say("Recent searches cleared") }
                    }
                    KueSettings.Section("Wallpaper", sectionOpen("app|Wallpaper"), look, { flip("app|Wallpaper") }, note = if (Phone.dailyWallpaper) "Daily picture" else "") {
                        KueSettings.Toggle("New wallpaper every day", "Bing's picture of the day, set each morning.", Phone.dailyWallpaper, look) {
                            Phone.chooseDailyWallpaper(it)
                            if (it) Host.wallpaperNow()
                        }
                        Button("Set today's picture now", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.WALLPAPER) { Host.wallpaperNow() }
                    }
                    // Themes, as in Microsoft Launcher (Kevin, 12 December 2026): dark, light, or the same as the phone.
                    KueSettings.Section("Themes", sectionOpen("app|Themes"), look, { flip("app|Themes") }, note = listOf("Dark", "Light", "Same as the phone")[Phone.theme]) {
                        KueSettings.Choices("Theme", listOf("Dark", "Light", "Same as the phone"), Phone.theme, look) { Phone.chooseTheme(it); Host.applyWindow() }
                    }
                    KueSettings.Section("Icons", sectionOpen("app|Icons"), look, { flip("app|Icons") }, note = IconLook.SHAPES[Phone.iconShape]) {
                        KueSettings.Fact("Shape", IconLook.SHAPES[Phone.iconShape], look)
                        KueSettings.Fact("Icon pack", Phone.iconPack?.let { p -> Apps.all.firstOrNull { it.pkg == p }?.label ?: p } ?: "The apps' own", look)
                        Button("Change icons", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.PALETTE) { Nav.sheet = Sheet.IconPacks }
                    }
                    KueSettings.Section("Gestures", sectionOpen("app|Gestures"), look, { flip("app|Gestures") }) {
                        for ((g, words) in Actions.GESTURES) {
                            Sheets.LinkRow(words + ": " + Actions.describe(g), picture = { KueSettings.Icon(PhoneIcons.GESTURE, 22.dp, K.KueBlue) }) { Nav.sheet = Sheet.Gesture(g) }
                        }
                        if (!accessOn) {
                            KueSettings.Note("Lock the screen, recent apps, screenshot and power menu need KuePhone switched on in the phone's Accessibility settings. If Android says it is a restricted setting: open KuePhone's App info, tap the three dots, then Allow restricted settings.", look)
                            Button("Open Accessibility", modifier = Modifier.fillMaxWidth()) { Actions.openAccessibility(context) }
                        } else KueSettings.Fact("Accessibility", "On", look)
                        KueSettings.Toggle("Keyboard with All apps", "The keyboard comes up as soon as All apps opens.", Phone.keyboardFirst, look) { Phone.chooseKeyboardFirst(it) }
                    }
                    val hidden = Phone.hidden.mapNotNull { Apps.byKey[it] }
                    KueSettings.Section("All apps", sectionOpen("app|All apps"), look, { flip("app|All apps") }, note = if (hidden.isEmpty()) "" else hidden.size.toString() + " hidden") {
                        KueSettings.Toggle("New apps on the home screen", "A new app gets its own icon on the home screen, as well as being in its folder.", Phone.newAppsHome, look) { Phone.chooseNewAppsHome(it) }
                        // Whole-app rules, on to start (Kevin, 12 December 2026).
                        KueSettings.Toggle("Every app in a folder", "Each app goes in the folder it fits, new ones too. Hold an app to see or change its folder.", Phone.autoFile, look) { Phone.chooseAutoFile(it); if (it) Host.fileAll() }
                        if (!Phone.autoFile) KueSettings.Toggle("Ask where new apps go", "Each new app asks which folder.", Phone.askNewApps, look) { Phone.chooseAskNewApps(it) }
                        KueSettings.Toggle("Look up apps it can't place", "Checks the Play Store for what an app is, then moves it out of Misc.", Phone.lookUp, look) { Phone.chooseLookUp(it) }
                        KueSettings.Choices("Order", listOf("A to Z", "By kind"), Phone.drawerMode, look) { Phone.chooseDrawerMode(it) }
                        KueSettings.Choices("Layout", listOf("Grid", "List"), Phone.drawerLayout, look) { Phone.chooseDrawerLayout(it) }
                        KueSettings.Toggle("Same icon size as the home screen", "Off: choose a size for All apps on its own.", Phone.drawerIconStep < 0, look) {
                            Phone.chooseDrawerIconStep(if (it) -1 else Phone.iconStep)
                        }
                        if (Phone.drawerIconStep >= 0) KueSettings.Scale("Icon size in All apps", 7, Phone.drawerIconStep, look) { Phone.chooseDrawerIconStep(it) }
                        Button("Choose hidden apps", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.HIDE) { Nav.sheet = Sheet.HiddenApps }
                        KueSettings.Toggle("Most used row", "Your most used apps in a row at the top of All apps.", Phone.frequentRow, look) { Phone.chooseFrequentRow(it) }
                        KueSettings.Toggle("Contacts in search", "Search finds people too, with Call and Text. Asks for the contacts yes.", Phone.contactsSearch, look) {
                            Phone.chooseContactsSearch(it)
                            if (it && !Contacts.allowed(context)) Host.askContacts()
                        }
                        val lockedApps = Phone.locked.mapNotNull { Apps.byKey[it] }
                        if (lockedApps.isNotEmpty()) KueSettings.Note("Locked apps: " + lockedApps.joinToString(", ") { it.label } + ". Hold one and tap Unlock to change it.", look)
                        if (hidden.isEmpty()) KueSettings.Note("No hidden apps. Hold an app in All apps and tap Hide.", look)
                        for (a in hidden) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(a.key, 36.dp)
                                Spacer(Modifier.width(12.dp))
                                Words(a.label, 15, modifier = Modifier.weight(1f))
                                Button("Show") { Phone.hide(a.key, false) }
                            }
                        }
                    }
                    KueSettings.Section("Notification dots", sectionOpen("app|Notification dots"), look, { flip("app|Notification dots") }, note = if (Phone.dots && !dotsAllowed) "Not allowed yet" else "") {
                        DotsSetting(dotsAllowed)
                    }
                }

                // 3. Look and feel
                KueSettings.Group(
                    KueSettings.Icons.LOOK, "Look and feel",
                    "Text size " + (KueSettings.textStep + 1) + " of 5" + if (KueSettings.contrast) " · stronger contrast" else "",
                    open == "look", look, { toggle("look") },
                ) {
                    KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    KueSettings.Toggle("Stronger contrast", "Grey writing drawn nearly white, easier to read.", KueSettings.contrast, look) { KueSettings.chooseContrast(it) }
                    KueSettings.Scale("How solid menus and All apps are", 8, Phone.opacity, look) { Phone.chooseOpacity(it) }
                    KueSettings.Toggle(
                        "Blur behind",
                        if (android.os.Build.VERSION.SDK_INT >= 31) "Blur the home screen behind All apps, menus and settings." else "Needs Android 12 or newer.",
                        Phone.blur, look,
                    ) { Phone.chooseBlur(it) }
                    KueSettings.Toggle("Reduce motion", "Apps open and pages turn without sliding or growing.", Phone.reduceMotion, look) { Phone.chooseReduceMotion(it) }
                    KueSettings.Toggle("Buzz when holding", "A small buzz when you hold an icon or widget.", Phone.buzz, look) { Phone.chooseBuzz(it) }
                }

                // 4. Notifications
                val allowed = android.os.Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                KueSettings.Group(KueSettings.Icons.NOTICES, "Notifications", "Update notice: " + (if (allowed) "on" else "off") + " · dots: " + (if (Phone.dots && dotsAllowed) "on" else "off"), open == "notices", look, { toggle("notices") }) {
                    KueSettings.Toggle("Update notice", "Says when a new KuePhone is on, including updates that went on by themselves.", allowed, look) { Host.askNotices() }
                    DotsSetting(dotsAllowed)
                }

                // 5. Backup and sync
                KueSettings.Group(KueSettings.Icons.BACKUP, "Backup and sync", "Kept by Android's own backup", open == "backup", look, { toggle("backup") }) {
                    KueSettings.Note("Android's own backup keeps your home screen layout and these settings, and brings them back on a new phone. Widgets are added again there: Android doesn't carry them over.", look)
                    Button("Save a backup file", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.BACKUP) { Host.backup() }
                    Button("Restore from a backup file", modifier = Modifier.fillMaxWidth()) { Host.restore() }
                    KueSettings.Note("The file holds your folders, dock, settings, profiles and shortcuts. Keep it on your Google Drive or computer.", look)
                    // A backup kept on the phone each day by itself, the last seven.
                    var edits by remember { mutableIntStateOf(0) }
                    var editing by remember { mutableStateOf(false) }
                    val kept = remember(Nav.resumes, open, edits) { Backups.list(context) }
                    // How many and how big, then each with its size and Restore; Edit backups to take some away (as in
                    // Microsoft Launcher's Back up and restore).
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.GroupLabel("Kept on this phone each day", look)
                        Spacer(Modifier.weight(1f))
                        if (kept.isNotEmpty()) Button(if (editing) "Done" else "Edit backups", main = false) { editing = !editing }
                    }
                    if (kept.isEmpty()) KueSettings.Note("The first one is kept the next time you come back to the home screen.", look)
                    else Words(kept.size.toString() + (if (kept.size == 1) " backup" else " backups") + " · " + String.format(java.util.Locale.UK, "%.2f MB", kept.sumOf { it.length() } / 1_000_000.0), 14, K.Soft)
                    for (f in kept) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words(Backups.day(f), 15)
                            Words(Backups.size(f), 12, K.Soft)
                        }
                        if (editing) Button("Delete", main = false, icon = PhoneIcons.CLEAR) { if (Backups.delete(f)) edits++ }
                        else Button("Restore") { Host.restoreKept(f) }
                    }
                }

                // 6. Privacy and storage
                KueSettings.Group(KueSettings.Icons.PRIVACY, "Privacy and storage", "Nothing leaves this phone", open == "privacy", look, { toggle("privacy") }) {
                    KueSettings.Note("There is no KuePhone server, no ads and no tracking. KuePhone only asks GitHub whether a newer KuePhone is out. Notification dots count notifications on this phone and keep nothing.", look)
                    PrivacyCentre(dotsAllowed, accessOn)
                    Button("Device permissions", modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
                }

                // 7. Your Kue apps
                KueSettings.Group(KueSettings.Icons.KUE, "Your Kue apps", KueSettings.appsLine(androidx.compose.ui.platform.LocalContext.current), open == "kue", look, { toggle("kue") }) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(KueSettings.Icons.HELP, "Help and about", "Version " + BuildConfig.VERSION_NAME, open == "help", look, { toggle("help") }) {
                    KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look, { flip("help|Version and updates") }) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        if (!BuildConfig.STORE) Button("Check for updates", modifier = Modifier.fillMaxWidth()) {
                            scope.launch { Ui.say(Updates.updateByHand(context) { Updates.doing = it }); Updates.doing = "" }
                        }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note("New versions are found each time KuePhone comes to the front, downloaded out of sight and put on when you open an app. A notice says when it's on.", look)
                            if (!Updates.mayReopen(context)) Button("Open again by itself after updating", modifier = Modifier.fillMaxWidth()) { Updates.openReopenPermission(context) }
                        }
                    }
                    KueSettings.Section("Start again", sectionOpen("help|Start again"), look, { flip("help|Start again") }) {
                        Button("Switch to another home screen", modifier = Modifier.fillMaxWidth()) { Host.switchLauncher() }
                        Button("Reset KuePhone", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.UNDO) { Nav.sheet = Sheet.ResetAsk }
                    }
                    // Tips (Microsoft Launcher's "Help and feedback").
                    KueSettings.Section("Tips", sectionOpen("help|Tips"), look, { flip("help|Tips") }) {
                        KueSettings.Note("Pinch in on the home screen for the page overview: choose the home page, add or take away a page, add widgets.", look)
                        KueSettings.Note("Hold an app or folder for its menu; hold and move it to drag it anywhere, into a folder or the Kue card.", look)
                        KueSettings.Note("Swipe up for all your apps; swipe down to search. Every gesture can be changed in Gestures.", look)
                        KueSettings.Note("Hold an empty place on the home screen for widgets, wallpaper, pages and settings.", look)
                    }
                    KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                        Button("Copy report for Claude", modifier = Modifier.fillMaxWidth()) {
                            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            clip?.setPrimaryClip(android.content.ClipData.newPlainText("KuePhone report", Report.text(context)))
                            Ui.say("Report copied. Paste it into the chat.")
                        }
                    }
                }
            }
        }
    }

    /** Notification dots: on or off, and the phone's own yes they need. */
    /**
     * Privacy Centre (Kevin's launcher blueprint, 10 December 2026): every permission KuePhone can use, what it is for,
     * and whether it is on, with the way to change it; hidden and locked apps; the notification words.
     */
    @Composable
    private fun PrivacyCentre(dotsAllowed: Boolean, accessOn: Boolean) {
        val context = LocalContext.current
        val look = K.look
        val calendar = remember(Nav.resumes) { context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        val notices = remember(Nav.resumes) {
            android.os.Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val usage = remember(Nav.resumes) { Feed.usageAllowed(context) }
        val contacts = remember(Nav.resumes) { Contacts.allowed(context) }
        val reopen = remember(Nav.resumes) { Updates.mayReopen(context) }
        val install = remember(Nav.resumes) { Updates.mayInstall(context) }
        val appPage = {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            Unit
        }
        KueSettings.GroupLabel("Privacy Centre", look)
        KueSettings.Note("What KuePhone may use, what for, and whether it is on. Nothing here is sent anywhere.", look)
        @Composable
        fun row(name: String, why: String, on: Boolean, fix: () -> Unit) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(name + ": " + if (on) "on" else "off", 15, if (on) K.Ink else K.Soft)
                    Words(why, 12, K.Soft)
                }
                Button(if (on) "Change" else "Turn on") { fix() }
            }
        }
        row("Contacts", "Search finds people, with Call and Text.", contacts) { if (contacts) appPage() else Host.askContacts() }
        row("Calendar", "Your next week's events on the feed, and in search.", calendar) { if (calendar) appPage() else Host.askCalendar() }
        row("Notification access", "Dots on icons, notifications in hold menus, the playing-now strip.", dotsAllowed) { Dots.ask(context) }
        row("Notifications", "The notice when a new KuePhone is on.", notices) { Host.askNotices() }
        row("Usage access", "Screen time on the feed.", usage) {
            runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        row("Accessibility", "Lock screen, recent apps, screenshot and power menu gestures.", accessOn) { Actions.openAccessibility(context) }
        row("Display over other apps", "KuePhone opening again by itself after an update.", reopen) { Updates.openReopenPermission(context) }
        row("Install updates", "New KuePhone versions going on by themselves.", install) { Updates.openInstallPermission(context) }
        KueSettings.Note("Hiding an app keeps it off your screens only: it doesn't protect the app. Lock an app (hold it, then Lock) to need your fingerprint or screen lock to open it.", look)
        val lockedApps = Phone.locked.mapNotNull { Apps.byKey[it]?.label }
        KueSettings.Fact("Hidden apps", Phone.hidden.size.toString(), look)
        KueSettings.Fact("Locked apps", if (lockedApps.isEmpty()) "none" else lockedApps.joinToString(", "), look)
        Button("Choose hidden apps", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.HIDE) { Nav.sheet = Sheet.HiddenApps }
        KueSettings.Toggle("Hide notification words", "Hold menus show that there is a notification, not what it says.", Phone.hideWords, look) { Phone.chooseHideWords(it) }
    }

    @Composable
    private fun DotsSetting(allowed: Boolean) {
        val context = LocalContext.current
        KueSettings.Toggle("Notification dots", "A count on the icon of each app with notifications. Hold an app to read and open them.", Phone.dots, K.look) { Phone.chooseDots(it) }
        KueSettings.Choices("Dot style", listOf("Number", "Dot"), Phone.dotStyle, K.look) { Phone.chooseDotStyle(it) }
        KueSettings.Choices("Dot colour", Phone.DOT_NAMES, Phone.dotColour, K.look) { Phone.chooseDotColour(it) }
        Sheets.LinkRow(
            "Dots off for: " + if (Phone.noDots.isEmpty()) "no apps" else Phone.noDots.size.toString() + " apps",
            picture = { KueSettings.Icon(KueSettings.Icons.DOT, 22.dp, K.KueBlue) },
        ) { Nav.sheet = Sheet.NoDots }
        KueSettings.Toggle("Hide notification words", "Hold menus show that there is a notification, not what it says.", Phone.hideWords, K.look) { Phone.chooseHideWords(it) }
        if (Phone.dots && !allowed) {
            Button("Allow notification access for the dots", main = true, modifier = Modifier.fillMaxWidth()) { Dots.ask(context) }
            KueSettings.Note("On the page that opens, switch KuePhone on. If Android says it is a restricted setting: open KuePhone's App info, tap the three dots, then Allow restricted settings.", K.look)
        }
    }
}
