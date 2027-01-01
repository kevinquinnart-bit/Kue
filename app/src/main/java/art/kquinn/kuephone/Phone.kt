// v2027.1.1.1
package art.kquinn.kuephone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** KuePhone's own settings, kept on the phone and in Android's own backup ("phone.xml"). */
object Phone {
    private var prefs: SharedPreferences? = null

    /** Apps across the home screen: 3 to 8. */
    var columns by mutableIntStateOf(5)
        private set

    /** Icon size, 0 to 6; 3 is normal. */
    var iconStep by mutableIntStateOf(4)
        private set

    /** The size chosen for them; [iconStep] is smaller while there are too many rows or columns for it. */
    var iconAsked = 4
        private set

    /** Room between rows of icons: 0 tight, 1 normal, 2 roomy. */
    var rowGap by mutableIntStateOf(1)
        private set

    /** Names under the icons on the home screen. */
    var labels by mutableStateOf(true)
        private set

    /** Behind the home screen: 0 the wallpaper as it is, 1 the wallpaper a little darker, 2 the Kue dark blue. */
    var background by mutableIntStateOf(2)
        private set

    /** The keyboard comes up as soon as All apps opens. */
    var keyboardFirst by mutableStateOf(false)
        private set

    /** A newly put-on app gets an icon on the home screen, as well as being in All apps and its folder. */
    var newAppsHome by mutableStateOf(true)
        private set

    /** A new app asks where it should be filed. */
    var askNewApps by mutableStateOf(true)
        private set

    /**
     * Whole-app rules, each on to start and each one switch for every app. [autoFile]: every app is in the folder it
     * fits, new ones too, no question. [lookUp]: apps nothing else places are looked up on the Play Store, and apps in
     * Misc move to the folder found.
     */
    var autoFile by mutableStateOf(true)
        private set

    var lookUp by mutableStateOf(true)
        private set

    /** The folder. */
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

    /** The page Home goes to and the house marks (the first to start; set in the page overview). */
    var homePage by mutableStateOf(0)
        private set

    /** Themes: 0 dark (the Kue dark blue, to start), 1 light, 2 the same as the phone. */
    var theme by mutableStateOf(0)
        private set

    /** Whether the phone itself is set to light (read each time KuePhone comes back and when the phone changes it). */
    var phoneLight by mutableStateOf(false)
    /** Whether KuePhone is drawn light now. */
    val light: Boolean
        get() = theme == 1 || (theme == 2 && phoneLight)

    fun chooseTheme(n: Int) {
        theme = n.coerceIn(0, 2)
        save { putInt("theme", theme) }
    }

    fun chooseHomePage(n: Int) {
        homePage = n.coerceAtLeast(0)
        save { putInt("homePage", homePage) }
    }

    // More of how the home screen looks and works

    /** Rows on each home page: 0 as many as fit, or 4 to 12. */
    var rows by mutableIntStateOf(10)
        private set

    /** Size of the names under icons: 0 small, 1 medium, 2 large. */
    var labelSize by mutableIntStateOf(1)
        private set

    /** Room at the sides of the home screen, as switched in Settings; [sideDp] is how much there really is. */
    var padding by mutableStateOf(false)
        private set

    /** The same once a box has been pulled wider or narrower by its outside edge (-1 until then). */
    private var sides by mutableFloatStateOf(-1f)
    /**
     * The room at each side of a page, in dp. Every box, the search bar and the dock start from it, so they keep one
     * line down each side.
     */
    val sideDp: Float
        get() = if (sides >= 0f) sides else if (padding) 10f else 0f

    const val SIDE_MOST = 24f

    fun pullSides(dp: Float) {
        sides = dp.coerceIn(0f, SIDE_MOST)
    }

    /** Let go of: kept, to the whole dp, and none at all when next to none. */
    fun keepSides() {
        if (sides < 0f) return
        sides = if (sides < 1.5f) 0f else Math.round(sides).toFloat()
        save { putInt("sides", sides.toInt()) }
    }

    /** A folder's shape: an index into [IconLook.SHAPES] (1 to 5). */
    var folderShape by mutableIntStateOf(1)
        private set

    /** Folders drawn in the same shape as the app icons, rather than their own shape. */
    var folderLikeIcons by mutableStateOf(false)
        private set

    /** Open folders over the whole screen rather than as a sheet. */
    var folderFull by mutableStateOf(true)
        private set

    /** Inside a folder, swipe sideways between pages of apps. */
    var folderPages by mutableStateOf(false)
        private set

    /**
     * Dock: apps across (4 to 7), rows (1 or 2), names, and icons the size of the home screen's (or a little smaller).
     */
    var dockColumns by mutableIntStateOf(5)
        private set

    var dockRows by mutableIntStateOf(2)
        private set

    var dockNames by mutableStateOf(true)
        private set

    /** With two dock rows: the second shows after a swipe up on the dock. */
    var dockExpand by mutableStateOf(true)
        private set

    /**
     * The Kue card: where its weather is for ("" the phone's location, else "name|latitude|longitude"), the steps goal,
     * and which extras it shows.
     */
    var weatherPlace by mutableStateOf("")
        private set

    var stepGoal by mutableIntStateOf(10_000)
        private set

    var cardSteps by mutableStateOf(true)
        private set

    /** The readings in the card's health square (Health keys); four to start, as the watch shows. */
    var cardHealth by mutableStateOf(listOf("steps", "sleep", "heart", "calories"))
        private set

    /** The alarm clock beside the time, with the next alarm in it. */
    var clockAlarm by mutableStateOf(true)
        private set

    var cardBattery by mutableStateOf(false)
        private set

    var cardCountdown by mutableStateOf(true)
        private set

    /** The hours' rain and wind shown (else behind the "Rain and wind" tab). */
    var cardHourDetail by mutableStateOf(false)
        private set

    /** How the Kue card's rows are sorted ([CardRows]); the most used first to start. */
    var cardOrder by mutableIntStateOf(CardRows.MOST_USED)
        private set

    /** Folders in the card's first row and single apps in the second, instead of shared out. */
    var cardFoldersAbove by mutableStateOf(false)
        private set

    /**
     * Every app KuePhone has already put in its place, by key, so one put on while KuePhone wasn't running is still
     * found and dealt with. Null until the first time.
     */
    var knownApps: Set<String>? = null
        private set

    /** The "Most used" folder first in the card's apps, filled by KuePhone itself. */
    var mostUsedFolder by mutableStateOf(true)
        private set

    /** The phone's signs at the top of an earlier version's dashboard; and, under it, the countdown. */
    var cardStatus by mutableStateOf(true)
        private set

    /** Calendars (Android's numbers) switched off for KuePhone's calendar parts. */
    var hiddenCalendars by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Calendars switched on in KuePhone although the phone has them hidden or not syncing (otherwise left out). */
    var shownCalendars by mutableStateOf<Set<String>>(emptySet())
        private set

    /** The home search bar at the foot of the first page, just above the page dots, when chosen. */
    var searchAtBottom by mutableStateOf(true)
        private set

    /** Apps and folders in the Kue card, in swipeable rows; how many rows (1 to 6) and how big (0 to 2). */
    var cardApps by mutableStateOf(false)
        private set

    var cardAppRows by mutableIntStateOf(2)
        private set

    /** Room around and between widgets: 0 none, 1 a little, 2 more. */
    var widgetGap by mutableIntStateOf(1)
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

    /**
     * All apps, menus and sheets: how solid their background is (0 to 7) and whether what is behind them is blurred.
     */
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

    /** Whether the page left of the home screen is there: never on the Simple home screen. */
    val feedShown: Boolean
        get() = feedOn && !SimpleLayout.on

    var feedCards by mutableStateOf<List<String>>(Feed.ALL)
        private set

    var feedHidden by mutableStateOf<Set<String>>(emptySet())
        private set

    var notes by mutableStateOf<List<String>>(emptyList())
        private set

    /** To do items: the words, with "1|" in front when done. */
    var todos by mutableStateOf<List<String>>(emptyList())
        private set

    /**
     * Search: which engine (index into [Search.ENGINES]), a search bar on the home screen, web suggestions, the browser
     * web searches open in (null: the phone's choice), and recent searches.
     */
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

    /** A new wallpaper every day: a famous painting (see [Daily]). */
    var dailyWallpaper by mutableStateOf(false)
        private set

    /** What the daily pictures are of: a place in [Daily.KINDS]. */
    var dailyKind by mutableIntStateOf(0)
        private set

    /** The museum's number of the daily picture last set; empty for none. */
    var dailyPicture by mutableStateOf("")
        private set

    /**
     * Notification dots switched off for these packages; the dots' colour, by number ([Paint]); and the words of
     * notifications kept out of hold menus.
     */
    var noDots by mutableStateOf<Set<String>>(emptySet())
        private set

    var dotColour by mutableLongStateOf(0xFFFFD23F)
        private set

    /** The dots' colours that were kept by their place among these. */
    private val DOT_COLOURS = listOf(0xFFFFD23F, 0xFF5CCEFF, 0xFFE24B4A, 0xFFFFFFFF)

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
    val dockMax: Int
        get() = dockColumns * dockRows

    /** The dock's icons, in hundredths of those on the pages. */
    var dockIconPct by mutableIntStateOf(100)
        private set

    val DOCK_ICONS = 60..160

    /** The icons in an open folder, in hundredths of how big they come: there is more room for them than on a page. */
    var folderIconPct by mutableIntStateOf(100)
        private set

    val FOLDER_ICONS = 60..200

    val folderIconDp: Int
        get() = (maxOf(iconDp, 56) * folderIconPct / 100f).roundToInt()

    /** Those icons as they are being pinched bigger or smaller; [keep] once they are let go. */
    fun sizeFolderIcons(pct: Int, keep: Boolean = true) {
        folderIconPct = pct.coerceIn(FOLDER_ICONS)
        if (keep) save { putInt("folderIconPct", folderIconPct) }
    }

    val dockIconDp: Int
        get() = (iconDp * dockIconPct / 100f).roundToInt()

    /** The dock's icons as they are being pulled bigger or smaller; [keep] once they are let go. */
    fun sizeDockIcons(pct: Int, keep: Boolean = true) {
        dockIconPct = pct.coerceIn(DOCK_ICONS)
        if (keep) save { putInt("dockIconPct", dockIconPct) }
    }

    val drawerIconDp: Int
        get() = if (drawerIconStep < 0) iconDp else intArrayOf(34, 40, 46, 52, 58, 64, 70)[drawerIconStep]

    /** The background strength for [opacity]. */
    val panelAlpha: Float
        get() = floatArrayOf(0.55f, 0.62f, 0.7f, 0.78f, 0.86f, 0.92f, 0.97f, 1f)[opacity]

    /** The gap between boxes, in dp: the same beside them as over and under them, on the dashboard and off it. */
    val widgetGapDp: Int
        get() = if (boxGap >= 0) boxGap else intArrayOf(0, 6, 10)[widgetGap]

    /** That gap once it has been chosen on the page (-1 until then: [widgetGap]'s). */
    var boxGap by mutableIntStateOf(-1)
        private set

    val gapUnderDp: Int
        get() = widgetGapDp

    fun chooseBoxGap(n: Int) {
        boxGap = n.coerceIn(-1, 24)
        save { putInt("boxGap", boxGap) }
    }

    /** The diary panel as lines of words, in place of the week across. */
    var diaryList by mutableStateOf(false)
        private set

    fun chooseDiaryList(on: Boolean) {
        diaryList = on
        save { putBoolean("diaryList", on) }
    }

    /** Search, Camera and Settings as one search bar with signs at its end, not three named buttons. */
    var searchBar by mutableStateOf(true)
        private set

    fun chooseSearchBar(on: Boolean) {
        searchBar = on
        save { putBoolean("searchBar", on) }
    }

    /** The size of names under icons, in sp. */
    val labelSp: Int
        get() = intArrayOf(10, 12, 14)[labelSize]

    /** The wallpaper's main colour, read when KuePhone comes back (0 when not known). */
    var wallColour by mutableStateOf(0L)

    /** What each gesture does: an [Actions] number, and the app it opens when that is the action. */
    var gestures by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    var gestureApps by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /**
     * The rows whose names had two lines when last drawn: "d0" the dock's first, "c1" the dashboard's second, "p2" the
     * third page.
     */
    var twoLined by mutableStateOf<Set<String>>(emptySet())
        private set

    fun keepTwoLined(row: String, two: Boolean) {
        if ((row in twoLined) == two) return
        twoLined = if (two) twoLined + row else twoLined - row
        save { putStringSet("twoLined", twoLined) }
    }

    /** The names the person has given apps, websites and shortcuts, by key. */
    var renames by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    private var openedKeys: Set<String> = emptySet()
    private var uses: Map<String, Int> = emptyMap()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("phone", Context.MODE_PRIVATE)
        prefs = p
        // Up to 12 by 12.
        columns = p.getInt("columns", 5).coerceIn(3, 12)
        // An earlier version had five sizes (0 to 4); there are seven, with one smaller and one larger. To start with:
        // one size above the middle.
        iconStep =
            when {
                p.contains("iconSize7") -> p.getInt("iconSize7", 4).coerceIn(0, 6)
                p.contains("iconStep") -> p.getInt("iconStep", 2).coerceIn(0, 4) + 1
                else -> 4
            }
        // All of them were smaller with this off, before the dock had a size of its own: a size less is nearest to it.
        if (!p.getBoolean("dockIconSame", true)) {
            iconStep = (iconStep - 1).coerceAtLeast(0)
            p.edit().remove("dockIconSame").putInt("iconSize7", iconStep).apply()
        }
        iconAsked = p.getInt("iconAsked", iconStep).coerceIn(iconStep, 6)
        rowGap = p.getInt("rowGap", 1).coerceIn(0, 2)
        labels = p.getBoolean("labels", true)
        background = p.getInt("background", 2).coerceIn(0, 2)
        keyboardFirst = p.getBoolean("keyboardFirst", false)
        newAppsHome = p.getBoolean("newAppsHome", true)
        askNewApps = p.getBoolean("askNewApps", true)
        autoFile = p.getBoolean("autoFile", true)
        lookUp = p.getBoolean("lookUp", true)
        filedAs =
            runCatching {
                    val o = JSONObject(p.getString("filedAs", null) ?: "{}")
                    o.keys().asSequence().associateWith { o.getString(it) }
                }
                .getOrDefault(emptyMap())
        Categories.chosen = filedAs
        dots = p.getBoolean("dots", true)
        dotStyle = p.getInt("dotStyle", 0).coerceIn(0, 1)
        hidden = p.getStringSet("hidden", emptySet())!!.toSet()
        locked = p.getStringSet("locked", emptySet())!!.toSet()
        layoutLocked = p.getBoolean("layoutLocked", false)
        iconPack = p.getString("iconPack", null)
        iconShape = p.getInt("iconShape", 1).coerceIn(0, IconLook.SHAPES.size - 1)
        dockStyle = p.getInt("dockStyle", 3).coerceIn(0, 3)
        // The dock and the line above it in a "different shade". Put on once.
        if (!p.getBoolean("dockBand", false)) {
            if (dockStyle == 1) dockStyle = 3
            p.edit().putBoolean("dockBand", true).putInt("dockStyle", dockStyle).apply()
        }
        drawerMode = p.getInt("drawerMode", 0).coerceIn(0, 1)
        folderSort = p.getInt("folderSort", 0).coerceIn(0, 3)
        frequentRow = p.getBoolean("frequentRow", true)
        contactsSearch = p.getBoolean("contactsSearch", true)
        rows = p.getInt("rows", 10).let { if (it == 0) 0 else it.coerceIn(4, 12) }
        // Once, for a phone set up by an earlier version: ten rows in place of eight.
        if (!p.getBoolean("rows10", false)) {
            if (rows == 8) rows = 10
            p.edit().putBoolean("rows10", true).putInt("rows", rows).apply()
        }
        labelSize = p.getInt("labelSize", 1).coerceIn(0, 2)
        padding = p.getBoolean("padding", false)
        // Once: edge to edge, with no room at the sides; Settings can put it back.
        if (!p.getBoolean("edges1", false)) {
            padding = false
            p.edit().putBoolean("edges1", true).putBoolean("padding", false).apply()
        }
        sides = p.getInt("sides", -1).coerceIn(-1, SIDE_MOST.toInt()).toFloat()
        // Once: the boxes at their widest. Pulled in by a side, they have the room back.
        if (!p.getBoolean("edges2", false)) {
            if (padding) sides = 0f
            p.edit().putBoolean("edges2", true).putInt("sides", sides.toInt()).apply()
        }
        folderShape = p.getInt("folderShape", 1).coerceIn(1, IconLook.SHAPES.size - 1)
        folderLikeIcons = p.getBoolean("folderLikeIcons", false)
        folderFull = p.getBoolean("folderFull", true)
        folderPages = p.getBoolean("folderPages", false)
        folderIconPct = p.getInt("folderIconPct", 100).coerceIn(FOLDER_ICONS)
        // At most 5 across.
        dockColumns = p.getInt("dockColumns", 5).coerceIn(4, 5)
        dockRows = p.getInt("dockRows", 2).coerceIn(1, 2)
        dockExpand = p.getBoolean("dockExpand", true)
        dockFolded = p.getBoolean("dockFolded", false)
        // A backup file writes a whole number without its point, so it comes back from one as an Int.
        dockAwayDp = (p.all["dockAwayDp"] as? Number)?.toFloat() ?: 0f
        widgetGap = p.getInt("widgetGap", 1).coerceIn(0, 2)
        boxGap = p.getInt("boxGap", -1).coerceIn(-1, 24)
        diaryList = p.getBoolean("diaryList", false)
        searchBar = p.getBoolean("searchBar", true)
        weatherPlace = p.getString("weatherPlace", "") ?: ""
        weatherPlaces = (p.getString("weatherPlaces", null) ?: "").split('\n').filter { it.split('|').size == 3 }
        // A place picked before places could be saved becomes the first saved one.
        if (weatherPlace.isNotEmpty() && weatherPlace !in weatherPlaces) weatherPlaces = weatherPlaces + weatherPlace
        stepGoal = p.getInt("stepGoal", 10_000).coerceIn(1000, 50_000)
        cardSteps = p.getBoolean("cardSteps", true)
        cardHealth =
            (p.getString("cardHealth", null) ?: "steps,sleep,heart,calories").split(',').filter {
                Health.kind(it) != null
            }
        clockAlarm = p.getBoolean("clockAlarm", true)
        cardBattery = p.getBoolean("cardBattery", false)
        cardCountdown = p.getBoolean("cardCountdown", true)
        cardHourDetail = p.getBoolean("cardHourDetail", false)
        cardOrder = p.getInt("cardOrder", CardRows.MOST_USED).coerceIn(0, CardRows.FOLDERS)
        cardFoldersAbove = p.getBoolean("cardFoldersAbove", false)
        knownApps = p.getStringSet("knownApps", null)?.toSet()
        mostUsedFolder = p.getBoolean("mostUsedFolder", true)
        cardStatus = p.getBoolean("cardStatus", true)
        hiddenCalendars = p.getStringSet("hiddenCalendars", emptySet())!!.toSet()
        shownCalendars = p.getStringSet("shownCalendars", emptySet())!!.toSet()
        searchAtBottom = p.getBoolean("searchAtBottom", true)
        // Once; the Settings toggle stays.
        if (!p.getBoolean("searchFoot2", false)) {
            searchAtBottom = true
            p.edit().putBoolean("searchFoot2", true).putBoolean("searchAtBottom", true).apply()
        }
        cardApps = p.getBoolean("cardApps", false)
        // At most 2 rows, no scrolling up and down.
        cardAppRows = p.getInt("cardAppRows", 2).coerceIn(1, 2)
        // Names in the dock, on phones set up before then too.
        aiApp = p.getString("aiApp", "").orEmpty()
        aiTalk = p.getBoolean("aiTalk", true)
        callBy = p.getString("callBy", "").orEmpty()
        checkCall = p.getBoolean("checkCall", true)
        callsStay = p.getBoolean("callsStay", true)
        dialBy = p.getString("dialBy", "").orEmpty()
        ways =
            readMap(p.getString("callWays", "{}")) { o, k -> o.getString(k) }
                .mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }
                .toMap()
        dockNames = p.getBoolean("dockNames", true)
        if (!p.contains("dockNamed")) {
            dockNames = true
            p.edit().putBoolean("dockNamed", true).putBoolean("dockNames", true).apply()
        }
        dockIconPct = p.getInt("dockIconPct", 100).coerceIn(DOCK_ICONS)
        verticalPages = p.getBoolean("verticalPages", false)
        pageDots = p.getBoolean("pageDots", true)
        diallerSet = if (p.contains("dialler")) p.getBoolean("dialler", false) else null
        textsCleared = p.getLong("textsCleared", 0L)
        textsSet = if (p.contains("texts")) p.getBoolean("texts", false) else null
        onePageSet = if (p.contains("onePage")) p.getBoolean("onePage", false) else null
        statusBar = p.getBoolean("statusBar", true)
        rotation = p.getBoolean("rotation", false)
        opacity = p.getInt("opacity", 5).coerceIn(0, 7)
        blur = p.getBoolean("blur", false)
        drawerLayout = p.getInt("drawerLayout", 0).coerceIn(0, 1)
        drawerIconStep = p.getInt("drawerIconStep", -1).coerceIn(-1, 6)
        feedOn = p.getBoolean("feedOn", true)
        feedCards =
            (p.getString("feedCards", null)?.split(",")?.filter { it in Feed.ALL } ?: Feed.ALL).let { saved ->
                saved + Feed.ALL.filter { it !in saved }
            }
        feedHidden = p.getStringSet("feedHidden", emptySet())!!.toSet()
        notes = readList(p.getString("notes", "[]"))
        todos = readList(p.getString("todos", "[]"))
        searchEngine = p.getInt("searchEngine", 0).coerceIn(0, Search.ENGINES.size - 1)
        homeSearchBar = p.getBoolean("homeSearchBar", false)
        suggestions = p.getBoolean("suggestions", true)
        searchBrowser = p.getString("searchBrowser", null)
        recentSearches = readList(p.getString("recentSearches", "[]"))
        dailyWallpaper = p.getBoolean("dailyWallpaper", false)
        dailyKind = p.getInt("dailyKind", 0).coerceIn(Daily.KINDS.indices)
        dailyPicture = p.getString("dailyPicture", "") ?: ""
        noDots = p.getStringSet("noDots", emptySet())!!.toSet()
        dotColour =
            p.getString("dotInk", null)?.toLongOrNull()
                ?: DOT_COLOURS[p.getInt("dotColour", 0).coerceIn(0, DOT_COLOURS.size - 1)]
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
        twoLined = p.getStringSet("twoLined", emptySet())?.toSet().orEmpty()
        uses = readMap(p.getString("uses", "{}")) { o, k -> o.getInt(k) }
        gestureApps = readMap(p.getString("gestureApps", "{}")) { o, k -> o.getString(k) }
        // An earlier version had one swipe-down choice: 0 notifications, 1 search. Swipe down searches, unless
        // notifications was chosen there.
        val oldDown =
            if (p.contains("swipeDown") && p.getInt("swipeDown", 0) == 0) Actions.NOTIFICATIONS else Actions.SEARCH
        gestures =
            mapOf(
                "up" to Actions.ALL_APPS,
                "down" to oldDown,
                "double" to Actions.LOCK,
                "home" to Actions.NOTHING,
                "two_up" to Actions.NOTHING,
                "two_down" to Actions.HIDDEN_APPS,
                "dtap_up" to Actions.NOTHING,
                "dtap_down" to Actions.NOTHING,
                "pinch_in" to Actions.OVERVIEW,
                "pinch_out" to Actions.RECENTS,
            ) + readMap(p.getString("gestures", "{}")) { o, k -> o.getInt(k) }
        // Once: pinch in opens the page overview, where it was still set to the home screen's menu.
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
    }
        .getOrDefault(emptyMap())

    private fun readList(text: String?): List<String> = runCatching {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).map { a.getString(it) }
    }
        .getOrDefault(emptyList())

    private fun listJson(l: List<String>): String = JSONArray(l).toString()

    private fun mapJson(m: Map<String, Any>): String =
        JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }.toString()

    private fun save(edit: SharedPreferences.Editor.() -> Unit) {
        prefs?.edit()?.apply(edit)?.apply()
    }

    fun chooseColumns(n: Int) {
        columns = n.coerceIn(3, 12)
        save { putInt("columns", columns) }
    }

    fun chooseIconStep(n: Int) {
        iconAsked = n.coerceIn(0, 6)
        save { putInt("iconAsked", iconAsked) }
        fitIconStep(iconAsked)
    }

    /** As big as there is room for: [n], for now, of the size asked for. */
    fun fitIconStep(n: Int) {
        iconStep = n.coerceIn(0, 6)
        save { putInt("iconSize7", iconStep) }
        Apps.redrawIcons()
    }

    fun chooseRowGap(n: Int) {
        rowGap = n.coerceIn(0, 2)
        save { putInt("rowGap", rowGap) }
    }

    fun chooseLabels(on: Boolean) {
        labels = on
        save { putBoolean("labels", on) }
    }

    fun chooseBackground(n: Int) {
        background = n.coerceIn(0, 2)
        save { putInt("background", background) }
    }

    fun chooseKeyboardFirst(on: Boolean) {
        keyboardFirst = on
        save { putBoolean("keyboardFirst", on) }
    }

    fun chooseNewAppsHome(on: Boolean) {
        newAppsHome = on
        save { putBoolean("newAppsHome", on) }
    }

    fun chooseAskNewApps(on: Boolean) {
        askNewApps = on
        save { putBoolean("askNewApps", on) }
    }

    fun chooseAutoFile(on: Boolean) {
        autoFile = on
        save { putBoolean("autoFile", on) }
    }

    fun chooseLookUp(on: Boolean) {
        lookUp = on
        save { putBoolean("lookUp", on) }
    }

    /** Keeps [folder] as the folder for the app [pkg] from now on. */
    fun fileAs(pkg: String, folder: String) {
        filedAs = filedAs + (pkg to folder)
        Categories.chosen = filedAs
        save { putString("filedAs", JSONObject(filedAs).toString()) }
    }

    fun chooseDots(on: Boolean) {
        dots = on
        save { putBoolean("dots", on) }
    }

    fun chooseDotStyle(n: Int) {
        dotStyle = n.coerceIn(0, 1)
        save { putInt("dotStyle", dotStyle) }
    }

    fun chooseLayoutLocked(on: Boolean) {
        layoutLocked = on
        save { putBoolean("layoutLocked", on) }
    }

    fun chooseDockStyle(n: Int) {
        dockStyle = n.coerceIn(0, 3)
        save { putInt("dockStyle", dockStyle) }
    }

    fun chooseFolderSort(n: Int) {
        folderSort = n.coerceIn(0, 3)
        save { putInt("folderSort", folderSort) }
    }

    fun chooseDrawerMode(n: Int) {
        drawerMode = n.coerceIn(0, 1)
        save { putInt("drawerMode", drawerMode) }
    }

    fun chooseFrequentRow(on: Boolean) {
        frequentRow = on
        save { putBoolean("frequentRow", on) }
    }

    fun chooseContactsSearch(on: Boolean) {
        contactsSearch = on
        save { putBoolean("contactsSearch", on) }
    }

    fun chooseRows(n: Int) {
        rows = if (n == 0) 0 else n.coerceIn(4, 12)
        save { putInt("rows", rows) }
    }

    fun chooseLabelSize(n: Int) {
        labelSize = n.coerceIn(0, 2)
        save { putInt("labelSize", labelSize) }
    }

    fun choosePadding(on: Boolean) {
        padding = on
        sides = -1f
        save {
            putBoolean("padding", on)
            remove("sides")
        }
    }

    fun chooseFolderLikeIcons(on: Boolean) {
        folderLikeIcons = on
        save { putBoolean("folderLikeIcons", on) }
    }

    fun chooseFolderShape(n: Int) {
        folderShape = n.coerceIn(1, IconLook.SHAPES.size - 1)
        save { putInt("folderShape", folderShape) }
    }

    fun chooseFolderFull(on: Boolean) {
        folderFull = on
        save { putBoolean("folderFull", on) }
    }

    fun chooseFolderPages(on: Boolean) {
        folderPages = on
        save { putBoolean("folderPages", on) }
    }

    fun chooseDockColumns(n: Int) {
        dockColumns = n.coerceIn(4, 5)
        save { putInt("dockColumns", dockColumns) }
    }

    fun chooseDockRows(n: Int) {
        dockRows = n.coerceIn(1, 2)
        save { putInt("dockRows", dockRows) }
    }

    /**
     * The AI the Ask AI button opens (its app's package; empty: not chosen yet), and whether it opens ready to be
     * spoken to.
     */
    var aiApp by mutableStateOf("")
        private set

    var aiTalk by mutableStateOf(true)
        private set

    /** What the Phone button opens, and what a tap on quick dial rings with: [Calls.PHONE], an app, or empty to ask. */
    var callBy by mutableStateOf("")
        private set

    var dialBy by mutableStateOf("")
        private set

    /** The people with a way of their own to be called, by contact: empty to ask, [Calls.PHONE], or an app. */
    var ways by mutableStateOf<Map<Long, String>>(emptyMap())
        private set

    fun chooseWay(person: Long, by: String) {
        ways = ways + (person to by)
        save { putString("callWays", mapJson(ways.mapKeys { it.key.toString() })) }
    }

    fun chooseCallBy(by: String) {
        callBy = by
        save { putString("callBy", by) }
    }

    /** A photo tapped asks "Call Mary?" before it rings. */
    var checkCall by mutableStateOf(true)
        private set

    fun chooseCheckCall(on: Boolean) {
        checkCall = on
        save { putBoolean("checkCall", on) }
    }

    /** A call by WhatsApp begun here stays on KuePhone's own page. */
    var callsStay by mutableStateOf(true)
        private set

    fun chooseCallsStay(on: Boolean) {
        callsStay = on
        save { putBoolean("callsStay", on) }
    }

    fun chooseDialBy(by: String) {
        dialBy = by
        save { putString("dialBy", by) }
    }

    fun chooseAi(pkg: String) {
        aiApp = pkg
        save { putString("aiApp", pkg) }
    }

    fun chooseAiTalk(on: Boolean) {
        aiTalk = on
        save { putBoolean("aiTalk", on) }
    }

    fun chooseDockNames(on: Boolean) {
        dockNames = on
        save { putBoolean("dockNames", on) }
    }

    /** The dock pulled down to its top line, and how tall (dp) what that put away was, so the page keeps its rows. */
    var dockFolded by mutableStateOf(false)
        private set

    var dockAwayDp by mutableStateOf(0f)
        private set

    fun foldDock(on: Boolean, away: Float = dockAwayDp) {
        dockFolded = on
        dockAwayDp = away
        save { putBoolean("dockFolded", on).putFloat("dockAwayDp", away) }
    }

    fun chooseDockExpand(on: Boolean) {
        dockExpand = on
        save { putBoolean("dockExpand", on) }
    }

    fun chooseWeatherPlace(p: String) {
        weatherPlace = p
        save { putString("weatherPlace", p) }
    }

    /** Saved weather places ("name|latitude|longitude"), swiped through on the card after where the phone is. */
    var weatherPlaces by mutableStateOf(listOf<String>())
        private set

    fun chooseWeatherPlaces(list: List<String>) {
        weatherPlaces = list.distinct()
        save { putString("weatherPlaces", weatherPlaces.joinToString("\n")) }
    }

    fun chooseStepGoal(n: Int) {
        stepGoal = n.coerceIn(1000, 50_000)
        save { putInt("stepGoal", stepGoal) }
    }

    fun chooseCalendarShown(id: Long, on: Boolean) {
        hiddenCalendars = if (on) hiddenCalendars - id.toString() else hiddenCalendars + id.toString()
        shownCalendars = if (on) shownCalendars + id.toString() else shownCalendars - id.toString()
        save {
            putStringSet("hiddenCalendars", hiddenCalendars)
            putStringSet("shownCalendars", shownCalendars)
        }
    }

    fun chooseSearchAtBottom(on: Boolean) {
        searchAtBottom = on
        save { putBoolean("searchAtBottom", on) }
    }

    fun chooseCardOrder(n: Int) {
        cardOrder = n.coerceIn(0, CardRows.FOLDERS)
        save { putInt("cardOrder", cardOrder) }
    }

    fun chooseCardFoldersAbove(on: Boolean) {
        cardFoldersAbove = on
        save { putBoolean("cardFoldersAbove", on) }
    }

    fun knowApps(keys: Set<String>) {
        knownApps = keys
        save { putStringSet("knownApps", keys) }
    }

    fun chooseCardApps(on: Boolean) {
        cardApps = on
        save { putBoolean("cardApps", on) }
    }

    fun chooseCardAppRows(n: Int) {
        cardAppRows = n.coerceIn(1, 2)
        save { putInt("cardAppRows", cardAppRows) }
    }

    fun chooseClockAlarm(on: Boolean) {
        clockAlarm = on
        save { putBoolean("clockAlarm", on) }
    }

    fun chooseVerticalPages(on: Boolean) {
        verticalPages = on
        save { putBoolean("verticalPages", on) }
    }

    /**
     * The home screen kept to one page: nothing makes a second without the person's yes. Null until it has been chosen:
     * on for the Simple home screen, off for the others.
     */
    private var onePageSet by mutableStateOf<Boolean?>(null)
    val onePage: Boolean
        get() = onePageSet ?: SimpleLayout.on

    fun chooseOnePage(on: Boolean?) {
        onePageSet = on
        save { if (on == null) remove("onePage") else putBoolean("onePage", on) }
    }

    /**
     * KuePhone's own dialler and messages behind the Phone and Messages buttons. Until chosen: the dialler is off and
     * the plain messages on for the Simple home screen, and the other way about for the rest.
     */
    private var diallerSet by mutableStateOf<Boolean?>(null)
    val dialler: Boolean
        get() = diallerSet ?: !SimpleLayout.on

    fun chooseDialler(on: Boolean) {
        diallerSet = on
        save { putBoolean("dialler", on) }
    }

    /** When a text was last cleared from here: the unread ones from before that are not offered to be read out. */
    var textsCleared = 0L
        private set

    fun clearedTexts(at: Long) {
        textsCleared = at
        save { putLong("textsCleared", at) }
    }

    private var textsSet by mutableStateOf<Boolean?>(null)
    val texts: Boolean
        get() = textsSet ?: SimpleLayout.on

    fun chooseTexts(on: Boolean) {
        textsSet = on
        save { putBoolean("texts", on) }
    }

    fun choosePageDots(on: Boolean) {
        pageDots = on
        save { putBoolean("pageDots", on) }
    }

    fun chooseStatusBar(on: Boolean) {
        statusBar = on
        save { putBoolean("statusBar", on) }
    }

    fun chooseRotation(on: Boolean) {
        rotation = on
        save { putBoolean("rotation", on) }
    }

    fun chooseOpacity(n: Int) {
        opacity = n.coerceIn(0, 7)
        save { putInt("opacity", opacity) }
    }

    fun chooseBlur(on: Boolean) {
        blur = on
        save { putBoolean("blur", on) }
    }

    fun chooseDrawerLayout(n: Int) {
        drawerLayout = n.coerceIn(0, 1)
        save { putInt("drawerLayout", drawerLayout) }
    }

    fun chooseDrawerIconStep(n: Int) {
        drawerIconStep = n.coerceIn(-1, 6)
        save { putInt("drawerIconStep", drawerIconStep) }
        Apps.redrawIcons()
    }

    fun chooseFeedOn(on: Boolean) {
        feedOn = on
        save { putBoolean("feedOn", on) }
    }

    fun chooseFeedCards(order: List<String>, hidden: Set<String>) {
        feedCards = order
        feedHidden = hidden
        save {
            putString("feedCards", order.joinToString(","))
            putStringSet("feedHidden", hidden)
        }
    }

    fun chooseNotes(l: List<String>) {
        notes = l
        save { putString("notes", listJson(l)) }
    }

    fun chooseTodos(l: List<String>) {
        todos = l
        save { putString("todos", listJson(l)) }
    }

    fun chooseSearchEngine(n: Int) {
        searchEngine = n.coerceIn(0, Search.ENGINES.size - 1)
        save { putInt("searchEngine", searchEngine) }
    }

    fun chooseHomeSearchBar(on: Boolean) {
        homeSearchBar = on
        save { putBoolean("homeSearchBar", on) }
    }

    fun chooseSuggestions(on: Boolean) {
        suggestions = on
        save { putBoolean("suggestions", on) }
    }

    fun chooseSearchBrowser(pkg: String?) {
        searchBrowser = pkg
        save { if (pkg == null) remove("searchBrowser") else putString("searchBrowser", pkg) }
    }

    fun searched(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        recentSearches = (listOf(t) + recentSearches.filter { !it.equals(t, true) }).take(12)
        save { putString("recentSearches", listJson(recentSearches)) }
    }

    fun clearSearches() {
        recentSearches = emptyList()
        save { putString("recentSearches", "[]") }
    }

    fun chooseDailyWallpaper(on: Boolean) {
        dailyWallpaper = on
        save { putBoolean("dailyWallpaper", on) }
    }

    fun chooseDailyKind(kind: Int) {
        dailyKind = kind
        save { putInt("dailyKind", kind) }
    }

    /** How many times another daily picture has been asked for; each moves every later day on by one too. */
    fun pictureStep(): Int = prefs?.getInt("pictureStep", 0) ?: 0

    fun movePictures() {
        val next = pictureStep() + 1
        save { putInt("pictureStep", next) }
    }

    fun chooseNoDots(pkg: String, off: Boolean) {
        noDots = if (off) noDots + pkg else noDots - pkg
        save { putStringSet("noDots", noDots) }
    }

    fun chooseDotColour(colour: Long) {
        dotColour = colour
        save { putString("dotInk", colour.toString()) }
    }

    fun chooseHideWords(on: Boolean) {
        hideWords = on
        save { putBoolean("hideWords", on) }
    }

    fun chooseReduceMotion(on: Boolean) {
        reduceMotion = on
        save { putBoolean("reduceMotion", on) }
    }

    fun chooseBuzz(on: Boolean) {
        buzz = on
        save { putBoolean("buzz", on) }
    }

    fun chooseProfiles(list: List<Profiles.Profile>, active: String, why: String) {
        profiles = list
        activeProfile = active
        profileWhy = why
        save {
            putString("profiles", Profiles.toJson(list))
            putString("activeProfile", active)
            putString("profileWhy", why)
        }
    }

    fun chooseProfileDue(name: String) {
        profileDue = name
        save { putString("profileDue", name) }
    }

    fun chooseCountdowns(l: List<String>) {
        countdowns = l.sorted()
        save { putString("countdowns", listJson(countdowns)) }
    }

    /** The day (yyyy-MM-dd) the daily wallpaper was last set. */
    fun wallpaperDay(): String = prefs?.getString("wallpaperDay", "") ?: ""

    fun markWallpaperDay(day: String, picture: String) {
        dailyPicture = picture
        save { putString("wallpaperDay", day).putString("dailyPicture", picture) }
    }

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
        save {
            putString("gestures", mapJson(gestures))
            putString("gestureApps", mapJson(gestureApps))
        }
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
    val iconDp: Int
        get() = intArrayOf(34, 40, 46, 52, 58, 64, 70)[iconStep]

    /** The room between rows in dp for [rowGap]. */
    val rowGapDp: Int
        get() = intArrayOf(4, 10, 18)[rowGap]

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

    fun chooseMostUsedFolder(on: Boolean) {
        mostUsedFolder = on
        save { putBoolean("mostUsedFolder", on) }
    }

    /** The apps opened most from KuePhone, the most first; hidden ones left out. Up to [n]. */
    fun mostUsed(n: Int): List<String> =
        Apps.all
            .filter { it.key !in hidden && usesOf(it.key) > 0 }
            .sortedByDescending { usesOf(it.key) }
            .take(n)
            .map { it.key }

    /** How many times KuePhone has opened [key]. */
    fun usesOf(key: String): Int = uses[key] ?: 0

    /** Put on in the last 3 days and not opened yet: shown with a small "new" mark in All apps. */
    fun isNew(entry: AppEntry): Boolean =
        entry.key !in openedKeys && System.currentTimeMillis() - entry.installedAt < 3L * 24 * 60 * 60 * 1000

    /** Whether the first-open starter layout has been made. */
    fun started(): Boolean = prefs?.getBoolean("started", false) == true

    fun markStarted() = save { putBoolean("started", true) }

    /** Whether the apps have been sorted into folders once by themselves. */
    fun sortedOnce(): Boolean = prefs?.getBoolean("sortedOnce", false) == true

    fun markSortedOnce() = save { putBoolean("sortedOnce", true) }

    /**
     * The home screen as it was before the last sort, or before a backup took its place ([beforeBackup]), so that can
     * be undone.
     */
    fun beforeSort(): String? = prefs?.getString("beforeSort", null)

    fun beforeBackup(): Boolean = prefs?.getBoolean("beforeBackup", false) == true

    fun keepBeforeSort(layout: String?, backup: Boolean = false) = save {
        if (layout == null) remove("beforeSort") else putString("beforeSort", layout)
        putBoolean("beforeBackup", backup)
    }

    /** Whether the person has put the "make KuePhone your home screen" line away for now. */
    var homeBannerAway by mutableStateOf(false)

    /** Every setting, for a backup file. */
    fun export(): JSONObject {
        val o = JSONObject()
        prefs?.all?.forEach { (k, v) ->
            when (v) {
                is Set<*> -> o.put(k, JSONArray(v.toList()))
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
                is JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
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

    /** The home screen as it was when the dashboard went from it, to put that back; null with one there. */
    var withDashboard by mutableStateOf<Layout?>(null)
        private set

    /** Where that is kept: each profile has its own home screen. */
    private fun lost(): String = "lost:" + Phone.activeProfile.ifEmpty { "Home" }

    private fun readLost() {
        withDashboard = if (layout.hasCard()) null else Layout.fromJson(prefs?.getString(lost(), null))
        Lost.read(prefs)
    }

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("layout", Context.MODE_PRIVATE)
        prefs = p
        layout = Layout.fromJson(p.getString("layout", null)) ?: Layout()
        readLost()
    }

    /**
     * The home grid as last drawn; every change is fitted to it (see Places.kt). Null until the home screen is drawn.
     */
    var grid by mutableStateOf<GridSize?>(null)

    /** How wide a page is for what is on it, in dp, as last drawn. */
    var wide by mutableFloatStateOf(344f)

    /** How much bigger than usual the phone's and KuePhone's own text size make the names, as last drawn. */
    var letters by mutableFloatStateOf(1f)

    fun update(change: (Layout) -> Layout) {
        val was = layout
        val next = fitted(change(was))
        if (next == was) return
        layout = next
        val e = prefs?.edit()?.putString("layout", next.toJson())
        if (was.losesDashboard(next)) {
            withDashboard = was
            e?.putString(lost(), was.toJson())
            // By what, for the report: nothing but a tap on it should.
            Report.note("the rows of apps went from the home screen: " + Report.by())
        } else if (next.hasCard() && withDashboard != null) {
            withDashboard = null
            e?.remove(lost())
        }
        e?.apply()
        Lost.changed(was, next)
    }

    /** Another home screen in place of this one: a profile's, a backup's, or a new one. */
    fun swap(to: Layout) {
        layout = fitted(to)
        prefs?.edit()?.putString("layout", layout.toJson())?.apply()
        readLost()
    }

    /** Starting afresh: no dashboard or folder from before to put back. */
    fun forget() {
        val p = prefs ?: return
        p.edit().also { e -> p.all.keys.filter { it.startsWith("lost:") }.forEach { e.remove(it) } }.apply()
        withDashboard = null
        Lost.forget()
    }

    private fun fitted(made: Layout): Layout {
        // By their names, so only once the apps have been read.
        val l = if (Apps.loaded) made.foldersInOrder(Apps::labelOf, Phone::usesOf) else made
        val g = grid ?: return l
        val first =
            if (KueCard.homePending && l.hasCard()) {
                KueCard.homePending = false
                l.cardHome(g)
            } else l
        return first.tidyBoxes().refit(g).asBoxes(g, wide, Health.picked()).evened().normalize(g).appsFit(g)
    }

    private var seq = 0

    /** A new folder's own id, never the same twice. */
    @Synchronized
    fun newId(): String = "f" + System.currentTimeMillis().toString(36) + "-" + (seq++) + "-" + (0..999).random()
}
