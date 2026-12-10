package art.kquinn.kuephone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** KuePhone's own settings (v3, 10 December 2026), kept on the phone and in Android's own backup ("phone.xml"). */
object Phone {
    private var prefs: SharedPreferences? = null

    /** Apps across the home screen: 3 to 8. */
    var columns by mutableIntStateOf(5)
        private set
    /** Icon size, 0 to 6; 3 is normal. */
    var iconStep by mutableIntStateOf(3)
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
    /** A newly put-on app is put on the home screen as well as in All apps. */
    var newAppsHome by mutableStateOf(false)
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
    var iconShape by mutableIntStateOf(0)
        private set
    /** The dock: 0 dark strip, 1 clear, 2 in the wallpaper's own colour. */
    var dockStyle by mutableIntStateOf(0)
        private set
    /** All apps: 0 A to Z, 1 in the same kinds as the folders. */
    var drawerMode by mutableIntStateOf(0)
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
    /** The wallpaper's main colour, read when KuePhone comes back (0 when not known). */
    var wallColour by mutableStateOf(0L)

    /** What each gesture does: an [Actions] number, and the app it opens when that is the action. */
    var gestures by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var gestureApps by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    private var renames: Map<String, String> = emptyMap()
    private var openedKeys: Set<String> = emptySet()
    private var uses: Map<String, Int> = emptyMap()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("phone", Context.MODE_PRIVATE)
        prefs = p
        columns = p.getInt("columns", 5).coerceIn(3, 8)
        // 0.1.1 and 0.1.2 had five sizes (0 to 4); now seven, with one smaller and one larger.
        iconStep = if (p.contains("iconSize7")) p.getInt("iconSize7", 3).coerceIn(0, 6) else p.getInt("iconStep", 2).coerceIn(0, 4) + 1
        rowGap = p.getInt("rowGap", 1).coerceIn(0, 2)
        labels = p.getBoolean("labels", true)
        background = p.getInt("background", 0).coerceIn(0, 2)
        keyboardFirst = p.getBoolean("keyboardFirst", false)
        newAppsHome = p.getBoolean("newAppsHome", false)
        dots = p.getBoolean("dots", true)
        dotStyle = p.getInt("dotStyle", 0).coerceIn(0, 1)
        hidden = p.getStringSet("hidden", emptySet())!!.toSet()
        locked = p.getStringSet("locked", emptySet())!!.toSet()
        layoutLocked = p.getBoolean("layoutLocked", false)
        iconPack = p.getString("iconPack", null)
        iconShape = p.getInt("iconShape", 0).coerceIn(0, IconLook.SHAPES.size - 1)
        dockStyle = p.getInt("dockStyle", 0).coerceIn(0, 2)
        drawerMode = p.getInt("drawerMode", 0).coerceIn(0, 1)
        frequentRow = p.getBoolean("frequentRow", true)
        contactsSearch = p.getBoolean("contactsSearch", true)
        mediaStrip = p.getBoolean("mediaStrip", true)
        openedKeys = p.getStringSet("opened", emptySet())!!.toSet()
        renames = readMap(p.getString("renames", "{}")) { o, k -> o.getString(k) }
        uses = readMap(p.getString("uses", "{}")) { o, k -> o.getInt(k) }
        gestureApps = readMap(p.getString("gestureApps", "{}")) { o, k -> o.getString(k) }
        // 0.1.1 had one swipe-down choice: 0 notifications, 1 search.
        val oldDown = if (p.getInt("swipeDown", 0) == 1) Actions.SEARCH else Actions.NOTIFICATIONS
        gestures = mapOf(
            "up" to Actions.ALL_APPS, "down" to oldDown, "double" to Actions.LOCK, "home" to Actions.NOTHING,
        ) + readMap(p.getString("gestures", "{}")) { o, k -> o.getInt(k) }
    }

    private fun <T> readMap(text: String?, get: (JSONObject, String) -> T): Map<String, T> = runCatching {
        val o = JSONObject(text ?: "{}")
        o.keys().asSequence().associateWith { get(o, it) }
    }.getOrDefault(emptyMap())

    private fun mapJson(m: Map<String, Any>): String = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }.toString()

    private fun save(edit: SharedPreferences.Editor.() -> Unit) { prefs?.edit()?.apply(edit)?.apply() }

    fun chooseColumns(n: Int) { columns = n.coerceIn(3, 8); save { putInt("columns", columns) } }
    fun chooseIconStep(n: Int) { iconStep = n.coerceIn(0, 6); save { putInt("iconSize7", iconStep) }; Apps.redrawIcons() }
    fun chooseRowGap(n: Int) { rowGap = n.coerceIn(0, 2); save { putInt("rowGap", rowGap) } }
    fun chooseLabels(on: Boolean) { labels = on; save { putBoolean("labels", on) } }
    fun chooseBackground(n: Int) { background = n.coerceIn(0, 2); save { putInt("background", background) } }
    fun chooseKeyboardFirst(on: Boolean) { keyboardFirst = on; save { putBoolean("keyboardFirst", on) } }
    fun chooseNewAppsHome(on: Boolean) { newAppsHome = on; save { putBoolean("newAppsHome", on) } }
    fun chooseDots(on: Boolean) { dots = on; save { putBoolean("dots", on) } }
    fun chooseDotStyle(n: Int) { dotStyle = n.coerceIn(0, 1); save { putInt("dotStyle", dotStyle) } }
    fun chooseLayoutLocked(on: Boolean) { layoutLocked = on; save { putBoolean("layoutLocked", on) } }
    fun chooseDockStyle(n: Int) { dockStyle = n.coerceIn(0, 2); save { putInt("dockStyle", dockStyle) } }
    fun chooseDrawerMode(n: Int) { drawerMode = n.coerceIn(0, 1); save { putInt("drawerMode", drawerMode) } }
    fun chooseFrequentRow(on: Boolean) { frequentRow = on; save { putBoolean("frequentRow", on) } }
    fun chooseContactsSearch(on: Boolean) { contactsSearch = on; save { putBoolean("contactsSearch", on) } }
    fun chooseMediaStrip(on: Boolean) { mediaStrip = on; save { putBoolean("mediaStrip", on) } }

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
        uses = uses + (key to (uses[key] ?: 0) + 1)
        val first = key !in openedKeys
        if (first) openedKeys = openedKeys + key
        save {
            putString("uses", mapJson(uses))
            if (first) putStringSet("opened", openedKeys)
        }
    }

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

    fun update(change: (Layout) -> Layout) {
        val next = change(layout)
        if (next == layout) return
        layout = next
        prefs?.edit()?.putString("layout", next.toJson())?.apply()
    }

    private var seq = 0

    /** A new folder's own id, never the same twice. */
    @Synchronized
    fun newId(): String = "f" + System.currentTimeMillis().toString(36) + "-" + (seq++) + "-" + (0..999).random()
}
