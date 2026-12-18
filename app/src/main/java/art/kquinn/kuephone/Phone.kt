package art.kquinn.kuephone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** KuePhone's own settings (v29, 18 December 2026: a new name shows at once, on websites and shortcuts too; v28, 16 December 2026: the order of the card's rows, the apps already dealt with; v27, 16 December 2026: the order of the folder list; v26, 13 December 2026: saved weather places; v25, 12 December 2026: the four readings in the card's health square; v24, 12 December 2026: home page choice, pinch in opens the page overview; v23: player strip off once; v22: whole-app sorting switches, on to start; v21: card 7-day drop-down; v20: search bar above the dock and no room at the sides, once; v19: search bar back at the top to start; most used first in the card; search bar at the foot; inactive calendars left out), kept on the phone and in Android's own backup ("phone.xml"). */
object Phone {
    private var prefs: SharedPreferences? = null

    /** Apps across the home screen: 3 to 8. */
    var columns by mutableIntStateOf(5)
        private set
    /** Icon size, 0 to 6; 3 is normal. */
    var iconStep by mutableIntStateOf(4)
        private set
    /** Room between rows of icons: 0 tight, 1 normal, 2 roomy. */
    var rowGap by mutableIntStateOf(1)
        private set
    /** Names under the icons on the home screen. */
    var labels by mutableStateOf(true)
        private set
    /** Behind the home screen: 0 the wallpaper as it is, 1 the wallpaper a little darker, 2 the Kue dark blue. */
    var background by mutableIntStateOf(0)
        private set
    /** The keyboard comes up as soon as All apps opens. */
    var keyboardFirst by mutableStateOf(false)
        private set
    /** A newly put-on app gets an icon on the home screen, as well as being in All apps and its folder. */
    var newAppsHome by mutableStateOf(true)
        private set
    /** A new app asks where it should be filed (Kevin, 10 December 2026: "give the category and have the user accept it"). */
    var askNewApps by mutableStateOf(true)
        private set
    /**
     * Whole-app rules, each on to start and each one switch for every app (Kevin, 12 December 2026: "Default setting as on
     * but again can be turned off. I'd like that for all rules. Apply for all or not as default which can be reversed in
     * settings"). [autoFile]: every app is in the folder it fits, new ones too, no question. [lookUp]: apps nothing else
     * places are looked up on the Play Store, and apps in Misc move to the folder found.
     */
    var autoFile by mutableStateOf(true)
        private set
    var lookUp by mutableStateOf(true)
        private set
    /** The folder Kevin chose for an app, by package: every sort after keeps it there. */
    var filedAs by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** Counts on the icons of apps with notifications. */
    var dots by mutableStateOf(true)
        private set
    /** 0 a number, 1 just a dot. */
    var dotStyle by mutableIntStateOf(0)
        private set
    /** Apps kept out of All apps (still on the phone, and findable by search). */
    var hidden by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Apps that ask for a fingerprint or the screen lock before opening. */
    var locked by mutableStateOf<Set<String>>(emptySet())
        private set
    /** The home screen can't be changed by accident: no dragging, no removing. */
    var layoutLocked by mutableStateOf(false)
        private set
    /** The chosen icon pack's app, or null for the apps' own icons. */
    var iconPack by mutableStateOf<String?>(null)
        private set
    /** Index into [IconLook.SHAPES]. */
    var iconShape by mutableIntStateOf(1)
        private set
    /** The dock: 0 dark strip, 1 clear, 2 in the wallpaper's own colour. */
    /** The dock's look: 0 Kue dark strip, 1 clear, 2 the wallpaper's colour, 3 a lighter band edge to edge. */
    var dockStyle by mutableIntStateOf(3)
        private set
    /** All apps: 0 A to Z, 1 in the same kinds as the folders. */
    var drawerMode by mutableIntStateOf(0)
        private set
    /** The order of the list of folders when an app is put in one (its place in FolderSort.WAYS; 0: A to Z). */
    var folderSort by mutableIntStateOf(0)
        private set
    /** A row of the most used apps at the top of All apps. */
    var frequentRow by mutableStateOf(true)
        private set
    /** Contacts found by the search box (needs the contacts yes). */
    var contactsSearch by mutableStateOf(true)
        private set
    /** A playing-now strip above the dock with play, pause and skip. */
    var mediaStrip by mutableStateOf(true)
        private set
    /** The page Home goes to and the house marks (the first to start; set in the page overview). */
    var homePage by mutableStateOf(0)
        private set
    /** Themes: 0 dark (the Kue dark blue, to start), 1 light, 2 the same as the phone. */
    var theme by mutableStateOf(0)
        private set
    /** Whether the phone itself is set to light (read each time KuePhone comes back and when the phone changes it). */
    var phoneLight by mutableStateOf(false)
    /** Whether KuePhone is drawn light now. */
    val light: Boolean get() = theme == 1 || (theme == 2 && phoneLight)
    fun chooseTheme(n: Int) { theme = n.coerceIn(0, 2); save { putInt("theme", theme) } }
    fun chooseHomePage(n: Int) { homePage = n.coerceAtLeast(0); save { putInt("homePage", homePage) } }
    // ---- From Kevin's Microsoft Launcher settings (screenshots, 10 December 2026) ---------------------------------

    /** Rows on each home page: 0 as many as fit, or 4 to 12. */
    var rows by mutableIntStateOf(10)
        private set
    /** Size of the names under icons: 0 small, 1 medium, 2 large. */
    var labelSize by mutableIntStateOf(1)
        private set
    /** Room at the sides of the home screen. */
    var padding by mutableStateOf(false)
        private set
    /** A folder's shape: an index into [IconLook.SHAPES] (1 to 5). */
    var folderShape by mutableIntStateOf(1)
        private set
    /** Open folders over the whole screen rather than as a sheet. */
    /** Folders drawn in the same shape as the app icons, rather than their own shape. */
    var folderLikeIcons by mutableStateOf(false)
        private set
    var folderFull by mutableStateOf(true)
        private set
    /** Inside a folder, swipe sideways between pages of apps. */
    var folderPages by mutableStateOf(false)
        private set
    /** Dock: apps across (4 to 7), rows (1 or 2), names, and icons the size of the home screen's (or a little smaller). */
    var dockColumns by mutableIntStateOf(5)
        private set
    var dockRows by mutableIntStateOf(2)
        private set
    var dockNames by mutableStateOf(false)
        private set
    /** With two dock rows: the second shows after a swipe up on the dock (Microsoft Launcher's "Swipe up to expand dock"). */
    var dockExpand by mutableStateOf(true)
        private set
    /** The Kue card: where its weather is for ("" the phone's location, else "name|latitude|longitude"), the steps
     * goal, and which extras it shows. */
    var weatherPlace by mutableStateOf("")
        private set
    var stepGoal by mutableIntStateOf(10_000)
        private set
    var cardSteps by mutableStateOf(true)
        private set
    /** The readings in the card's health square (Health keys); four to start, as Kevin's watch shows. */
    var cardHealth by mutableStateOf(listOf("steps", "sleep", "heart", "calories"))
        private set
    var cardAlarm by mutableStateOf(true)
        private set
    var cardBattery by mutableStateOf(false)
        private set
    var cardMusic by mutableStateOf(true)
        private set
    var cardCountdown by mutableStateOf(true)
        private set
    var cardHours by mutableStateOf(true)
        private set
    /** A camera button on the Kue card. */
    var cardCamera by mutableStateOf(true)
        private set
    /** The hours' chance of rain and wind shown (else behind the "Rain and wind" tab). */
    var cardHourDetail by mutableStateOf(false)
        private set
    /** The Kue card's 7-day drop-down open (Kevin, 11 December 2026: "dropdown should be daily not hourly"). */
    var cardDays by mutableStateOf(false)
        private set
    /** Apps in a row of the Kue card before the next row starts (each row swipes sideways). */
    var cardPerRow by mutableIntStateOf(8)
        private set
    /** How the Kue card's rows are sorted ([CardRows]); the most used first to start (Kevin, 16 December 2026). */
    var cardOrder by mutableIntStateOf(CardRows.MOST_USED)
        private set
    /** Folders in the card's first row and single apps in the second, instead of shared out. */
    var cardFoldersAbove by mutableStateOf(false)
        private set
    /** Every app KuePhone has already put in its place, by key, so one put on while KuePhone wasn't running is still
     * found and dealt with. Null until the first time. */
    var knownApps: Set<String>? = null
        private set
    /** The "Most used" folder first in the card's apps (Kevin, 16 December 2026), filled by KuePhone itself. */
    var mostUsedFolder by mutableStateOf(true)
        private set
    /** The phone's status line at the top of the Kue card (off: the battery as a ring beside the time). */
    var cardStatus by mutableStateOf(true)
        private set
    /** Calendars (Android's numbers) switched off for KuePhone's calendar parts. */
    var hiddenCalendars by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Calendars switched on in KuePhone although the phone has them hidden or not syncing (otherwise left out). */
    var shownCalendars by mutableStateOf<Set<String>>(emptySet())
        private set
    /** The home search bar at the foot of the first page, just above the page dots, when chosen (Kevin, 11 December 2026: tried it, then "Put the search bar back to the top"). */
    var searchAtBottom by mutableStateOf(true)
        private set
    /** Apps and folders in the Kue card, in swipeable rows; how many rows (1 to 6) and how big (0 to 2). */
    var cardApps by mutableStateOf(false)
        private set
    var cardAppRows by mutableIntStateOf(2)
        private set
    var cardAppSize by mutableIntStateOf(1)
        private set
    var cardEvents by mutableStateOf(true)
        private set
    /** Room around and between widgets: 0 none, 1 a little, 2 more (Kevin, 10 December 2026: "adjust padding"). */
    var widgetGap by mutableIntStateOf(1)
        private set
    var dockIconSame by mutableStateOf(true)
        private set
    /** Pages turn up and down instead of left and right. */
    var verticalPages by mutableStateOf(false)
        private set
    var pageDots by mutableStateOf(true)
        private set
    var statusBar by mutableStateOf(true)
        private set
    var rotation by mutableStateOf(false)
        private set
    /** All apps, menus and sheets: how solid their background is (0 to 7) and whether what is behind them is blurred. */
    var opacity by mutableIntStateOf(5)
        private set
    var blur by mutableStateOf(false)
        private set
    /** All apps: 0 grid, 1 list. Icon size there: -1 the same as the home screen, or 0 to 6. */
    var drawerLayout by mutableIntStateOf(0)
        private set
    var drawerIconStep by mutableIntStateOf(-1)
        private set
    /** The feed page to the left of the home screen, and its cards in order (the ones switched on). */
    var feedOn by mutableStateOf(true)
        private set
    var feedCards by mutableStateOf<List<String>>(Feed.ALL)
        private set
    var feedHidden by mutableStateOf<Set<String>>(emptySet())
        private set
    var notes by mutableStateOf<List<String>>(emptyList())
        private set
    /** To do items: the words, with "1|" in front when done. */
    var todos by mutableStateOf<List<String>>(emptyList())
        private set
    /** Search: which engine (index into [Search.ENGINES]), a search bar on the home screen, web suggestions, the browser
     * web searches open in (null: the phone's choice), and recent searches. */
    var searchEngine by mutableIntStateOf(0)
        private set
    var homeSearchBar by mutableStateOf(false)
        private set
    var suggestions by mutableStateOf(true)
        private set
    var searchBrowser by mutableStateOf<String?>(null)
        private set
    var recentSearches by mutableStateOf<List<String>>(emptyList())
        private set
    /** A new wallpaper every day: Bing's picture of the day. */
    var dailyWallpaper by mutableStateOf(false)
        private set
    /** Notification dots switched off for these packages; the dots' colour (an index into [DOT_COLOURS]); and the
     * words of notifications kept out of hold menus (blueprint: "privacy controls for hiding sensitive content"). */
    var noDots by mutableStateOf<Set<String>>(emptySet())
        private set
    var dotColour by mutableIntStateOf(0)
        private set
    var hideWords by mutableStateOf(false)
        private set
    /** Reduce motion: apps open and pages turn without sliding. Buzz: the small buzz when an icon is held. */
    var reduceMotion by mutableStateOf(false)
        private set
    var buzz by mutableStateOf(true)
        private set
    /** Profiles (see [Profiles]): all of them, the one showing, why it was switched to, and the timed one last seen. */
    var profiles by mutableStateOf<List<Profiles.Profile>>(emptyList())
        private set
    var activeProfile by mutableStateOf("")
        private set
    var profileWhy by mutableStateOf("")
        private set
    var profileDue by mutableStateOf("-")
        private set
    /** Countdowns on the feed: "yyyy-MM-dd|name". */
    var countdowns by mutableStateOf<List<String>>(emptyList())
        private set

    /** How many the dock holds. */
    val dockMax: Int get() = dockColumns * dockRows
    /** Icon sizes for the dock and All apps. */
    val dockIconDp: Int get() = if (dockIconSame) iconDp else (iconDp * 0.85f).toInt()
    val drawerIconDp: Int get() = if (drawerIconStep < 0) iconDp else intArrayOf(34, 40, 46, 52, 58, 64, 70)[drawerIconStep]
    /** The background strength for [opacity]. */
    val panelAlpha: Float get() = floatArrayOf(0.55f, 0.62f, 0.7f, 0.78f, 0.86f, 0.92f, 0.97f, 1f)[opacity]
    /** Notification dot colours: Kue yellow, Kue blue, red, white. */
    val DOT_COLOURS = listOf(0xFFFFD23FL, 0xFF5CCEFFL, 0xFFE24B4AL, 0xFFFFFFFFL)
    val DOT_NAMES = listOf("Kue yellow", "Kue blue", "Red", "White")
    /** The room around widgets for [widgetGap], in dp. */
    val widgetGapDp: Int get() = intArrayOf(0, 4, 8)[widgetGap]
    /** The size of names under icons, in sp. */
    val labelSp: Int get() = intArrayOf(10, 12, 14)[labelSize]

    /** The wallpaper's main colour, read when KuePhone comes back (0 when not known). */
    var wallColour by mutableStateOf(0L)

    /** What each gesture does: an [Actions] number, and the app it opens when that is the action. */
    var gestures by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var gestureApps by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /** The names the person has given apps, websites and shortcuts, by key. */
    var renames by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    private var openedKeys: Set<String> = emptySet()
    private var uses: Map<String, Int> = emptyMap()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("phone", Context.MODE_PRIVATE)
        prefs = p
        // Up to 12 by 12, as in Microsoft Launcher (Kevin, 10 December 2026: "really able to be pushed to the limits").
        columns = p.getInt("columns", 5).coerceIn(3, 12)
        // 0.1.1 and 0.1.2 had five sizes (0 to 4); now seven, with one smaller and one larger.
        // Defaults from Kevin's Microsoft Launcher (10 December 2026): one size above the middle.
        iconStep = when {
            p.contains("iconSize7") -> p.getInt("iconSize7", 4).coerceIn(0, 6)
            p.contains("iconStep") -> p.getInt("iconStep", 2).coerceIn(0, 4) + 1
            else -> 4
        }
        rowGap = p.getInt("rowGap", 1).coerceIn(0, 2)
        labels = p.getBoolean("labels", true)
        background = p.getInt("background", 0).coerceIn(0, 2)
        keyboardFirst = p.getBoolean("keyboardFirst", false)
        newAppsHome = p.getBoolean("newAppsHome", true)
        askNewApps = p.getBoolean("askNewApps", true)
        autoFile = p.getBoolean("autoFile", true)
        lookUp = p.getBoolean("lookUp", true)
        filedAs = runCatching {
            val o = JSONObject(p.getString("filedAs", null) ?: "{}")
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
        Categories.chosen = filedAs
        dots = p.getBoolean("dots", true)
        dotStyle = p.getInt("dotStyle", 0).coerceIn(0, 1)
        hidden = p.getStringSet("hidden", emptySet())!!.toSet()
        locked = p.getStringSet("locked", emptySet())!!.toSet()
        layoutLocked = p.getBoolean("layoutLocked", false)
        iconPack = p.getString("iconPack", null)
        iconShape = p.getInt("iconShape", 1).coerceIn(0, IconLook.SHAPES.size - 1)
        dockStyle = p.getInt("dockStyle", 3).coerceIn(0, 3)
        // Kevin's screenshot, 10 December 2026: the dock and the line above it in a "different shade". Put on once.
        if (!p.getBoolean("dockBand", false)) {
            if (dockStyle == 1) dockStyle = 3
            p.edit().putBoolean("dockBand", true).putInt("dockStyle", dockStyle).apply()
        }
        drawerMode = p.getInt("drawerMode", 0).coerceIn(0, 1)
        folderSort = p.getInt("folderSort", 0).coerceIn(0, 3)
        frequentRow = p.getBoolean("frequentRow", true)
        contactsSearch = p.getBoolean("contactsSearch", true)
        mediaStrip = p.getBoolean("mediaStrip", true)
        rows = p.getInt("rows", 10).let { if (it == 0) 0 else it.coerceIn(4, 12) }
        // Kevin's screenshot, 10 December 2026: "10 rows". Put on once for a phone already set up with the old 8.
        if (!p.getBoolean("rows10", false)) {
            if (rows == 8) rows = 10
            p.edit().putBoolean("rows10", true).putInt("rows", rows).apply()
        }
        labelSize = p.getInt("labelSize", 1).coerceIn(0, 2)
        padding = p.getBoolean("padding", false)
        // Edge to edge (Kevin, 11 December 2026: "Losing borders is about maximising screen space ... abandoning the
        // restrictive outside borders"). Once: the room at the sides goes; Settings can put it back.
        if (!p.getBoolean("edges1", false)) {
            padding = false
            p.edit().putBoolean("edges1", true).putBoolean("padding", false).apply()
        }
        folderShape = p.getInt("folderShape", 1).coerceIn(1, IconLook.SHAPES.size - 1)
        folderLikeIcons = p.getBoolean("folderLikeIcons", false)
        folderFull = p.getBoolean("folderFull", true)
        folderPages = p.getBoolean("folderPages", false)
        // At most 5 across (Kevin, 10 December 2026: seven were "too squashed, 5 max").
        dockColumns = p.getInt("dockColumns", 5).coerceIn(4, 5)
        dockRows = p.getInt("dockRows", 2).coerceIn(1, 2)
        dockExpand = p.getBoolean("dockExpand", true)
        widgetGap = p.getInt("widgetGap", 1).coerceIn(0, 2)
        weatherPlace = p.getString("weatherPlace", "") ?: ""
        weatherPlaces = (p.getString("weatherPlaces", null) ?: "").split('\n').filter { it.split('|').size == 3 }
        // A place picked before places could be saved becomes the first saved one.
        if (weatherPlace.isNotEmpty() && weatherPlace !in weatherPlaces) weatherPlaces = weatherPlaces + weatherPlace
        stepGoal = p.getInt("stepGoal", 10_000).coerceIn(1000, 50_000)
        cardSteps = p.getBoolean("cardSteps", true)
        cardHealth = (p.getString("cardHealth", null) ?: "steps,sleep,heart,calories").split(',').filter { Health.kind(it) != null }
        cardAlarm = p.getBoolean("cardAlarm", true)
        cardBattery = p.getBoolean("cardBattery", false)
        cardMusic = p.getBoolean("cardMusic", true)
        cardCountdown = p.getBoolean("cardCountdown", true)
        cardHours = p.getBoolean("cardHours", true)
        cardCamera = p.getBoolean("cardCamera", true)
        cardHourDetail = p.getBoolean("cardHourDetail", false)
        cardDays = p.getBoolean("cardDays", false)
        cardPerRow = p.getInt("cardPerRow", 8).coerceIn(4, 12)
        cardOrder = p.getInt("cardOrder", CardRows.MOST_USED).coerceIn(0, CardRows.OWN)
        cardFoldersAbove = p.getBoolean("cardFoldersAbove", false)
        knownApps = p.getStringSet("knownApps", null)?.toSet()
        mostUsedFolder = p.getBoolean("mostUsedFolder", true)
        cardStatus = p.getBoolean("cardStatus", true)
        hiddenCalendars = p.getStringSet("hiddenCalendars", emptySet())!!.toSet()
        shownCalendars = p.getStringSet("shownCalendars", emptySet())!!.toSet()
        searchAtBottom = p.getBoolean("searchAtBottom", true)
        // Kevin, 12 December 2026 14:01: the player strip above the dock removed. Once; the Settings switch stays.
        if (!p.getBoolean("strip1", false)) {
            mediaStrip = false
            p.edit().putBoolean("strip1", true).putBoolean("mediaStrip", false).apply()
        }
        // Kevin, 11 December 2026 23:18: "Put the search bar down above bottom nav". Once; the Settings toggle stays.
        if (!p.getBoolean("searchFoot2", false)) {
            searchAtBottom = true
            p.edit().putBoolean("searchFoot2", true).putBoolean("searchAtBottom", true).apply()
        }
        cardApps = p.getBoolean("cardApps", false)
        // At most 2 rows, no scrolling up and down (Kevin, 10 December 2026: "max 2 rows, no scroll").
        cardAppRows = p.getInt("cardAppRows", 2).coerceIn(1, 2)
        cardAppSize = p.getInt("cardAppSize", 1).coerceIn(0, 2)
        cardEvents = p.getBoolean("cardEvents", true)
        dockNames = p.getBoolean("dockNames", false)
        dockIconSame = p.getBoolean("dockIconSame", true)
        verticalPages = p.getBoolean("verticalPages", false)
        pageDots = p.getBoolean("pageDots", true)
        statusBar = p.getBoolean("statusBar", true)
        rotation = p.getBoolean("rotation", false)
        opacity = p.getInt("opacity", 5).coerceIn(0, 7)
        blur = p.getBoolean("blur", false)
        drawerLayout = p.getInt("drawerLayout", 0).coerceIn(0, 1)
        drawerIconStep = p.getInt("drawerIconStep", -1).coerceIn(-1, 6)
        feedOn = p.getBoolean("feedOn", true)
        feedCards = (p.getString("feedCards", null)?.split(",")?.filter { it in Feed.ALL } ?: Feed.ALL).let { saved -> saved + Feed.ALL.filter { it !in saved } }
        feedHidden = p.getStringSet("feedHidden", emptySet())!!.toSet()
        notes = readList(p.getString("notes", "[]"))
        todos = readList(p.getString("todos", "[]"))
        searchEngine = p.getInt("searchEngine", 0).coerceIn(0, Search.ENGINES.size - 1)
        homeSearchBar = p.getBoolean("homeSearchBar", false)
        suggestions = p.getBoolean("suggestions", true)
        searchBrowser = p.getString("searchBrowser", null)
        recentSearches = readList(p.getString("recentSearches", "[]"))
        dailyWallpaper = p.getBoolean("dailyWallpaper", false)
        noDots = p.getStringSet("noDots", emptySet())!!.toSet()
        dotColour = p.getInt("dotColour", 0).coerceIn(0, DOT_COLOURS.size - 1)
        hideWords = p.getBoolean("hideWords", false)
        reduceMotion = p.getBoolean("reduceMotion", false)
        buzz = p.getBoolean("buzz", true)
        profiles = Profiles.fromJson(p.getString("profiles", "[]"))
        activeProfile = p.getString("activeProfile", "") ?: ""
        profileWhy = p.getString("profileWhy", "") ?: ""
        profileDue = p.getString("profileDue", "-") ?: "-"
        countdowns = readList(p.getString("countdowns", "[]"))
        openedKeys = p.getStringSet("opened", emptySet())!!.toSet()
        recentOpened = readList(p.getString("recentOpened", "[]"))
        renames = readMap(p.getString("renames", "{}")) { o, k -> o.getString(k) }
        uses = readMap(p.getString("uses", "{}")) { o, k -> o.getInt(k) }
        gestureApps = readMap(p.getString("gestureApps", "{}")) { o, k -> o.getString(k) }
        // 0.1.1 had one swipe-down choice: 0 notifications, 1 search.
        // Swipe down searches, as on Kevin's Microsoft Launcher; 0.1.1's choice of notifications is kept.
        val oldDown = if (p.contains("swipeDown") && p.getInt("swipeDown", 0) == 0) Actions.NOTIFICATIONS else Actions.SEARCH
        gestures = mapOf(
            "up" to Actions.ALL_APPS, "down" to oldDown, "double" to Actions.LOCK, "home" to Actions.NOTHING,
            "two_up" to Actions.NOTHING, "two_down" to Actions.HIDDEN_APPS, "dtap_up" to Actions.NOTHING, "dtap_down" to Actions.NOTHING,
            "pinch_in" to Actions.OVERVIEW, "pinch_out" to Actions.RECENTS,
        ) + readMap(p.getString("gestures", "{}")) { o, k -> o.getInt(k) }
        // Pinch in opens the page overview, as in Microsoft Launcher (Kevin, 12 December 2026: his screenshots). Once,
        // only where it was still the old "Edit the home screen".
        if (!p.getBoolean("overview1", false)) {
            if (gestures["pinch_in"] == Actions.HOME_MENU) gestures = gestures + ("pinch_in" to Actions.OVERVIEW)
            p.edit().putBoolean("overview1", true).putString("gestures", mapJson(gestures)).apply()
        }
        homePage = p.getInt("homePage", 0)
        theme = p.getInt("theme", 0)
    }

    private fun <T> readMap(text: String?, get: (JSONObject, String) -> T): Map<String, T> = runCatching {
        val o = JSONObject(text ?: "{}")
        o.keys().asSequence().associateWith { get(o, it) }
    }.getOrDefault(emptyMap())

    private fun readList(text: String?): List<String> = runCatching {
        val a = org.json.JSONArray(text ?: "[]")
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    private fun listJson(l: List<String>): String = org.json.JSONArray(l).toString()

    private fun mapJson(m: Map<String, Any>): String = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }.toString()

    private fun save(edit: SharedPreferences.Editor.() -> Unit) { prefs?.edit()?.apply(edit)?.apply() }

    fun chooseColumns(n: Int) { columns = n.coerceIn(3, 12); save { putInt("columns", columns) } }
    fun chooseIconStep(n: Int) { iconStep = n.coerceIn(0, 6); save { putInt("iconSize7", iconStep) }; Apps.redrawIcons() }
    fun chooseRowGap(n: Int) { rowGap = n.coerceIn(0, 2); save { putInt("rowGap", rowGap) } }
    fun chooseLabels(on: Boolean) { labels = on; save { putBoolean("labels", on) } }
    fun chooseBackground(n: Int) { background = n.coerceIn(0, 2); save { putInt("background", background) } }
    fun chooseKeyboardFirst(on: Boolean) { keyboardFirst = on; save { putBoolean("keyboardFirst", on) } }
    fun chooseNewAppsHome(on: Boolean) { newAppsHome = on; save { putBoolean("newAppsHome", on) } }
    fun chooseAskNewApps(on: Boolean) { askNewApps = on; save { putBoolean("askNewApps", on) } }
    fun chooseAutoFile(on: Boolean) { autoFile = on; save { putBoolean("autoFile", on) } }
    fun chooseLookUp(on: Boolean) { lookUp = on; save { putBoolean("lookUp", on) } }
    /** Keeps [folder] as the folder for the app [pkg] from now on. */
    fun fileAs(pkg: String, folder: String) {
        filedAs = filedAs + (pkg to folder)
        Categories.chosen = filedAs
        save { putString("filedAs", JSONObject(filedAs).toString()) }
    }
    fun chooseDots(on: Boolean) { dots = on; save { putBoolean("dots", on) } }
    fun chooseDotStyle(n: Int) { dotStyle = n.coerceIn(0, 1); save { putInt("dotStyle", dotStyle) } }
    fun chooseLayoutLocked(on: Boolean) { layoutLocked = on; save { putBoolean("layoutLocked", on) } }
    fun chooseDockStyle(n: Int) { dockStyle = n.coerceIn(0, 3); save { putInt("dockStyle", dockStyle) } }
    fun chooseFolderSort(n: Int) { folderSort = n.coerceIn(0, 3); save { putInt("folderSort", folderSort) } }
    fun chooseDrawerMode(n: Int) { drawerMode = n.coerceIn(0, 1); save { putInt("drawerMode", drawerMode) } }
    fun chooseFrequentRow(on: Boolean) { frequentRow = on; save { putBoolean("frequentRow", on) } }
    fun chooseContactsSearch(on: Boolean) { contactsSearch = on; save { putBoolean("contactsSearch", on) } }
    fun chooseMediaStrip(on: Boolean) { mediaStrip = on; save { putBoolean("mediaStrip", on) } }

    fun chooseRows(n: Int) { rows = if (n == 0) 0 else n.coerceIn(4, 12); save { putInt("rows", rows) } }
    fun chooseLabelSize(n: Int) { labelSize = n.coerceIn(0, 2); save { putInt("labelSize", labelSize) } }
    fun choosePadding(on: Boolean) { padding = on; save { putBoolean("padding", on) } }
    fun chooseFolderLikeIcons(on: Boolean) { folderLikeIcons = on; save { putBoolean("folderLikeIcons", on) } }
    fun chooseFolderShape(n: Int) { folderShape = n.coerceIn(1, IconLook.SHAPES.size - 1); save { putInt("folderShape", folderShape) } }
    fun chooseFolderFull(on: Boolean) { folderFull = on; save { putBoolean("folderFull", on) } }
    fun chooseFolderPages(on: Boolean) { folderPages = on; save { putBoolean("folderPages", on) } }
    fun chooseDockColumns(n: Int) { dockColumns = n.coerceIn(4, 5); save { putInt("dockColumns", dockColumns) } }
    fun chooseDockRows(n: Int) { dockRows = n.coerceIn(1, 2); save { putInt("dockRows", dockRows) } }
    fun chooseDockNames(on: Boolean) { dockNames = on; save { putBoolean("dockNames", on) } }
    fun chooseDockExpand(on: Boolean) { dockExpand = on; save { putBoolean("dockExpand", on) } }
    fun chooseWidgetGap(n: Int) { widgetGap = n.coerceIn(0, 2); save { putInt("widgetGap", widgetGap) } }
    fun chooseWeatherPlace(p: String) { weatherPlace = p; save { putString("weatherPlace", p) } }

    /** Saved weather places ("name|latitude|longitude"), swiped through on the card after where the phone is (Kevin, 13
     * December 2026, 00:32). */
    var weatherPlaces by mutableStateOf(listOf<String>())
        private set
    fun chooseWeatherPlaces(list: List<String>) { weatherPlaces = list.distinct(); save { putString("weatherPlaces", weatherPlaces.joinToString("\n")) } }
    fun chooseStepGoal(n: Int) { stepGoal = n.coerceIn(1000, 50_000); save { putInt("stepGoal", stepGoal) } }
    fun chooseCalendarShown(id: Long, on: Boolean) {
        hiddenCalendars = if (on) hiddenCalendars - id.toString() else hiddenCalendars + id.toString()
        shownCalendars = if (on) shownCalendars + id.toString() else shownCalendars - id.toString()
        save { putStringSet("hiddenCalendars", hiddenCalendars); putStringSet("shownCalendars", shownCalendars) }
    }
    fun chooseSearchAtBottom(on: Boolean) { searchAtBottom = on; save { putBoolean("searchAtBottom", on) } }
    fun chooseCardPerRow(n: Int) { cardPerRow = n.coerceIn(4, 12); save { putInt("cardPerRow", cardPerRow) } }
    fun chooseCardOrder(n: Int) { cardOrder = n.coerceIn(0, CardRows.OWN); save { putInt("cardOrder", cardOrder) } }
    fun chooseCardFoldersAbove(on: Boolean) { cardFoldersAbove = on; save { putBoolean("cardFoldersAbove", on) } }
    fun knowApps(keys: Set<String>) { knownApps = keys; save { putStringSet("knownApps", keys) } }
    /** Picks or drops one reading in the health square; it holds four, so a fifth is refused with a short line. */
    fun chooseHealth(key: String, on: Boolean) {
        if (on && key !in cardHealth && cardHealth.size >= 4) { Ui.say("The square holds four: switch one off first"); return }
        cardHealth = if (on) (cardHealth + key).distinct() else cardHealth - key
        save { putString("cardHealth", cardHealth.joinToString(",")) }
    }
    fun chooseCardApps(on: Boolean) { cardApps = on; save { putBoolean("cardApps", on) } }
    fun chooseCardAppRows(n: Int) { cardAppRows = n.coerceIn(1, 2); save { putInt("cardAppRows", cardAppRows) } }
    fun chooseCardAppSize(n: Int) { cardAppSize = n.coerceIn(0, 2); save { putInt("cardAppSize", cardAppSize) } }
    fun chooseCard(which: String, on: Boolean) {
        when (which) {
            "steps" -> cardSteps = on
            "alarm" -> cardAlarm = on
            "battery" -> cardBattery = on
            "music" -> cardMusic = on
            "countdown" -> cardCountdown = on
            "hours" -> cardHours = on
            "camera" -> cardCamera = on
            "hourDetail" -> cardHourDetail = on
            "days" -> cardDays = on
            "status" -> cardStatus = on
            "events" -> cardEvents = on
        }
        save { putBoolean("card" + which.replaceFirstChar { it.uppercase() }, on) }
    }
    fun chooseDockIconSame(on: Boolean) { dockIconSame = on; save { putBoolean("dockIconSame", on) }; Apps.redrawIcons() }
    fun chooseVerticalPages(on: Boolean) { verticalPages = on; save { putBoolean("verticalPages", on) } }
    fun choosePageDots(on: Boolean) { pageDots = on; save { putBoolean("pageDots", on) } }
    fun chooseStatusBar(on: Boolean) { statusBar = on; save { putBoolean("statusBar", on) } }
    fun chooseRotation(on: Boolean) { rotation = on; save { putBoolean("rotation", on) } }
    fun chooseOpacity(n: Int) { opacity = n.coerceIn(0, 7); save { putInt("opacity", opacity) } }
    fun chooseBlur(on: Boolean) { blur = on; save { putBoolean("blur", on) } }
    fun chooseDrawerLayout(n: Int) { drawerLayout = n.coerceIn(0, 1); save { putInt("drawerLayout", drawerLayout) } }
    fun chooseDrawerIconStep(n: Int) { drawerIconStep = n.coerceIn(-1, 6); save { putInt("drawerIconStep", drawerIconStep) }; Apps.redrawIcons() }
    fun chooseFeedOn(on: Boolean) { feedOn = on; save { putBoolean("feedOn", on) } }
    fun chooseFeedCards(order: List<String>, hidden: Set<String>) {
        feedCards = order
        feedHidden = hidden
        save { putString("feedCards", order.joinToString(",")); putStringSet("feedHidden", hidden) }
    }
    fun chooseNotes(l: List<String>) { notes = l; save { putString("notes", listJson(l)) } }
    fun chooseTodos(l: List<String>) { todos = l; save { putString("todos", listJson(l)) } }
    fun chooseSearchEngine(n: Int) { searchEngine = n.coerceIn(0, Search.ENGINES.size - 1); save { putInt("searchEngine", searchEngine) } }
    fun chooseHomeSearchBar(on: Boolean) { homeSearchBar = on; save { putBoolean("homeSearchBar", on) } }
    fun chooseSuggestions(on: Boolean) { suggestions = on; save { putBoolean("suggestions", on) } }
    fun chooseSearchBrowser(pkg: String?) { searchBrowser = pkg; save { if (pkg == null) remove("searchBrowser") else putString("searchBrowser", pkg) } }
    fun searched(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        recentSearches = (listOf(t) + recentSearches.filter { !it.equals(t, true) }).take(12)
        save { putString("recentSearches", listJson(recentSearches)) }
    }
    fun clearSearches() { recentSearches = emptyList(); save { putString("recentSearches", "[]") } }
    fun chooseDailyWallpaper(on: Boolean) { dailyWallpaper = on; save { putBoolean("dailyWallpaper", on) } }
    fun chooseNoDots(pkg: String, off: Boolean) { noDots = if (off) noDots + pkg else noDots - pkg; save { putStringSet("noDots", noDots) } }
    fun chooseDotColour(n: Int) { dotColour = n.coerceIn(0, DOT_COLOURS.size - 1); save { putInt("dotColour", dotColour) } }
    fun chooseHideWords(on: Boolean) { hideWords = on; save { putBoolean("hideWords", on) } }
    fun chooseReduceMotion(on: Boolean) { reduceMotion = on; save { putBoolean("reduceMotion", on) } }
    fun chooseBuzz(on: Boolean) { buzz = on; save { putBoolean("buzz", on) } }
    fun chooseProfiles(list: List<Profiles.Profile>, active: String, why: String) {
        profiles = list
        activeProfile = active
        profileWhy = why
        save { putString("profiles", Profiles.toJson(list)); putString("activeProfile", active); putString("profileWhy", why) }
    }
    fun chooseProfileDue(name: String) { profileDue = name; save { putString("profileDue", name) } }
    fun chooseCountdowns(l: List<String>) { countdowns = l.sorted(); save { putString("countdowns", listJson(countdowns)) } }
    /** The day (yyyy-MM-dd) the daily wallpaper was last set. */
    fun wallpaperDay(): String = prefs?.getString("wallpaperDay", "") ?: ""
    fun markWallpaperDay(day: String) = save { putString("wallpaperDay", day) }

    /** Recently opened apps, newest first. */
    fun recent(): List<String> = recentOpened
    private var recentOpened: List<String> = emptyList()

    fun chooseIconPack(pkg: String?) {
        iconPack = pkg
        save { if (pkg == null) remove("iconPack") else putString("iconPack", pkg) }
        IconLook.reset()
        Apps.redrawIcons()
    }

    fun chooseIconShape(n: Int) {
        iconShape = n.coerceIn(0, IconLook.SHAPES.size - 1)
        save { putInt("iconShape", iconShape) }
        Apps.redrawIcons()
    }

    fun chooseGesture(name: String, action: Int, app: String? = null) {
        gestures = gestures + (name to action)
        gestureApps = if (app != null) gestureApps + (name to app) else gestureApps
        save { putString("gestures", mapJson(gestures)); putString("gestureApps", mapJson(gestureApps)) }
    }

    fun hide(key: String, on: Boolean) {
        hidden = if (on) hidden + key else hidden - key
        save { putStringSet("hidden", hidden) }
    }

    fun lock(key: String, on: Boolean) {
        locked = if (on) locked + key else locked - key
        save { putStringSet("locked", locked) }
    }

    /** The icon size in dp for [iconStep]. */
    val iconDp: Int get() = intArrayOf(34, 40, 46, 52, 58, 64, 70)[iconStep]

    /** The room between rows in dp for [rowGap]. */
    val rowGapDp: Int get() = intArrayOf(4, 10, 18)[rowGap]

    /** The name the person gave an app, if they renamed it. */
    fun renamed(key: String): String? = renames[key]

    fun rename(key: String, name: String?) {
        renames = if (name.isNullOrBlank()) renames - key else renames + (key to name.trim())
        save { putString("renames", mapJson(renames)) }
    }

    /** An app was opened: no longer marked new, and counted for "most used". */
    fun opened(key: String) {
        recentOpened = (listOf(key) + recentOpened.filter { it != key }).take(10)
        save { putString("recentOpened", listJson(recentOpened)) }
        uses = uses + (key to (uses[key] ?: 0) + 1)
        val first = key !in openedKeys
        if (first) openedKeys = openedKeys + key
        save {
            putString("uses", mapJson(uses))
            if (first) putStringSet("opened", openedKeys)
        }
    }

    fun chooseMostUsedFolder(on: Boolean) { mostUsedFolder = on; save { putBoolean("mostUsedFolder", on) } }

    /** The apps opened most from KuePhone, the most first; hidden ones left out. Up to [n]. */
    fun mostUsed(n: Int): List<String> =
        Apps.all.filter { it.key !in hidden && usesOf(it.key) > 0 }.sortedByDescending { usesOf(it.key) }.take(n).map { it.key }

    /** How many times KuePhone has opened [key]. */
    fun usesOf(key: String): Int = uses[key] ?: 0

    /** Put on in the last 3 days and not opened yet: shown with a small "new" mark in All apps. */
    fun isNew(entry: AppEntry): Boolean =
        entry.key !in openedKeys && System.currentTimeMillis() - entry.installedAt < 3L * 24 * 60 * 60 * 1000

    /** Whether the first-open starter layout has been made. */
    fun started(): Boolean = prefs?.getBoolean("started", false) == true
    fun markStarted() = save { putBoolean("started", true) }

    /** Whether the apps have been sorted into folders once by themselves (0.1.2 does it on first open). */
    fun sortedOnce(): Boolean = prefs?.getBoolean("sortedOnce", false) == true
    fun markSortedOnce() = save { putBoolean("sortedOnce", true) }

    /** The home screen as it was before the last sort, so the sort can be undone. */
    fun beforeSort(): String? = prefs?.getString("beforeSort", null)
    fun keepBeforeSort(layout: String?) = save { if (layout == null) remove("beforeSort") else putString("beforeSort", layout) }

    /** Whether the person has put the "make KuePhone your home screen" line away for now. */
    var homeBannerAway by mutableStateOf(false)

    /** Every setting, for a backup file. */
    fun export(): JSONObject {
        val o = JSONObject()
        prefs?.all?.forEach { (k, v) ->
            when (v) {
                is Set<*> -> o.put(k, org.json.JSONArray(v.toList()))
                null -> {}
                else -> o.put(k, v)
            }
        }
        return o
    }

    /** Puts back every setting from a backup file, then reads them again. */
    fun restore(context: Context, o: JSONObject) {
        val p = prefs ?: return
        val e = p.edit().clear()
        for (k in o.keys()) {
            when (val v = o.get(k)) {
                is org.json.JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Double -> e.putFloat(k, v.toFloat())
                is String -> e.putString(k, v)
            }
        }
        e.commit()
        init(context)
        IconLook.reset()
        Apps.redrawIcons()
    }
}

/** The home screen as laid out, kept as one saved line ("layout.xml") and changed only through [update]. */
object Store {
    var layout by mutableStateOf(Layout())
        private set
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("layout", Context.MODE_PRIVATE)
        prefs = p
        layout = Layout.fromJson(p.getString("layout", null)) ?: Layout()
    }

    /** The home grid as last drawn; every change is fitted to it (see Places.kt). Null until the home screen is drawn. */
    var grid by mutableStateOf<GridSize?>(null)

    fun update(change: (Layout) -> Layout) {
        val next = change(layout).let { n -> grid?.let { n.normalize(it) } ?: n }
        if (next == layout) return
        layout = next
        prefs?.edit()?.putString("layout", next.toJson())?.apply()
    }

    private var seq = 0

    /** A new folder's own id, never the same twice. */
    @Synchronized
    fun newId(): String = "f" + System.currentTimeMillis().toString(36) + "-" + (seq++) + "-" + (0..999).random()
}
