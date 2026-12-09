package art.kquinn.kuephone

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** KuePhone's own settings, kept on the phone and in Android's own backup ("phone.xml"). */
object Phone {
    private var prefs: SharedPreferences? = null

    /** Apps across the home screen: 4, 5 or 6. */
    var columns by mutableIntStateOf(5)
        private set
    /** Icon size, 0 to 4; 2 is normal. */
    var iconStep by mutableIntStateOf(2)
        private set
    /** Names under the icons on the home screen. */
    var labels by mutableStateOf(true)
        private set
    /** Behind the home screen: 0 the wallpaper as it is, 1 the wallpaper a little darker, 2 the Kue dark blue. */
    var background by mutableIntStateOf(0)
        private set
    /** Swipe down on the home screen: 0 pulls the notifications down, 1 opens app search. */
    var swipeDown by mutableIntStateOf(0)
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
    /** Apps kept out of All apps (still on the phone, and findable by search). */
    var hidden by mutableStateOf<Set<String>>(emptySet())
        private set
    private var renames: Map<String, String> = emptyMap()
    private var openedKeys: Set<String> = emptySet()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("phone", Context.MODE_PRIVATE)
        prefs = p
        columns = p.getInt("columns", 5).coerceIn(4, 6)
        iconStep = p.getInt("iconStep", 2).coerceIn(0, 4)
        labels = p.getBoolean("labels", true)
        background = p.getInt("background", 0).coerceIn(0, 2)
        swipeDown = p.getInt("swipeDown", 0).coerceIn(0, 1)
        keyboardFirst = p.getBoolean("keyboardFirst", false)
        newAppsHome = p.getBoolean("newAppsHome", false)
        dots = p.getBoolean("dots", true)
        hidden = p.getStringSet("hidden", emptySet())!!.toSet()
        openedKeys = p.getStringSet("opened", emptySet())!!.toSet()
        renames = runCatching {
            val o = org.json.JSONObject(p.getString("renames", "{}")!!)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
    }

    private fun save(edit: SharedPreferences.Editor.() -> Unit) { prefs?.edit()?.apply(edit)?.apply() }

    fun chooseColumns(n: Int) { columns = n.coerceIn(4, 6); save { putInt("columns", columns) } }
    fun chooseIconStep(n: Int) { iconStep = n.coerceIn(0, 4); save { putInt("iconStep", iconStep) } }
    fun chooseLabels(on: Boolean) { labels = on; save { putBoolean("labels", on) } }
    fun chooseBackground(n: Int) { background = n.coerceIn(0, 2); save { putInt("background", background) } }
    fun chooseSwipeDown(n: Int) { swipeDown = n.coerceIn(0, 1); save { putInt("swipeDown", swipeDown) } }
    fun chooseKeyboardFirst(on: Boolean) { keyboardFirst = on; save { putBoolean("keyboardFirst", on) } }
    fun chooseNewAppsHome(on: Boolean) { newAppsHome = on; save { putBoolean("newAppsHome", on) } }
    fun chooseDots(on: Boolean) { dots = on; save { putBoolean("dots", on) } }

    fun hide(key: String, on: Boolean) {
        hidden = if (on) hidden + key else hidden - key
        save { putStringSet("hidden", hidden) }
    }

    /** The icon size in dp for [iconStep]. */
    val iconDp: Int get() = intArrayOf(40, 46, 52, 58, 64)[iconStep]

    /** The name the person gave an app, if they renamed it. */
    fun renamed(key: String): String? = renames[key]

    fun rename(key: String, name: String?) {
        renames = if (name.isNullOrBlank()) renames - key else renames + (key to name.trim())
        val o = org.json.JSONObject()
        renames.forEach { (k, v) -> o.put(k, v) }
        save { putString("renames", o.toString()) }
    }

    /** An app opened at least once is no longer marked new. */
    fun opened(key: String) {
        if (key in openedKeys) return
        openedKeys = openedKeys + key
        save { putStringSet("opened", openedKeys) }
    }

    /** Put on in the last 3 days and not opened yet: shown with a small "new" mark in All apps. */
    fun isNew(entry: AppEntry): Boolean =
        entry.key !in openedKeys && System.currentTimeMillis() - entry.installedAt < 3L * 24 * 60 * 60 * 1000

    /** Whether the first-open starter layout has been made. */
    fun started(): Boolean = prefs?.getBoolean("started", false) == true
    fun markStarted() = save { putBoolean("started", true) }

    /** Whether the person has put the "make KuePhone your home screen" line away for now. */
    var homeBannerAway by mutableStateOf(false)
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

    /** A new folder's own id. */
    fun newId(): String = "f" + System.currentTimeMillis().toString(36) + (0..999).random()
}
