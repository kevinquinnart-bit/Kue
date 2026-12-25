// v2026.12.25
package art.kquinn.kuephone

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What a home screen gesture can do: swipe up, swipe down, double tap, Home pressed while already home, and the
 * two-finger ones.
 */
object Actions {
    const val NOTHING = 0
    const val ALL_APPS = 1
    const val SEARCH = 2
    const val NOTIFICATIONS = 3
    const val QUICK_SETTINGS = 4
    const val LOCK = 5
    const val RECENTS = 6
    const val OPEN_APP = 7
    const val SETTINGS = 8
    const val SCREENSHOT = 9
    const val POWER = 10
    const val HIDDEN_APPS = 11
    const val HOME_MENU = 12
    const val FEED = 13
    /** The page overview: every page small, to choose the home page, take a page away, add one or a widget. */
    const val OVERVIEW = 14
    /** Call or text someone by saying so. */
    const val VOICE = 15

    val NAMES =
        listOf(
            "Nothing",
            "All apps",
            "Search",
            "Notifications",
            "Quick settings",
            "Lock the screen",
            "Recent apps",
            "Open an app",
            "KuePhone settings",
            "Screenshot",
            "Power menu",
            "Hidden apps",
            "Edit the home screen",
            "Your feed",
            "Page overview",
            "Voice",
        )

    /** The gestures, with what each is called on screen. */
    val GESTURES =
        listOf(
            "home" to "Home button on the home screen",
            "up" to "Swipe up",
            "down" to "Swipe down",
            "two_up" to "Two fingers swipe up",
            "two_down" to "Two fingers swipe down",
            "double" to "Double tap",
            "dtap_up" to "Double tap and swipe up",
            "dtap_down" to "Double tap and swipe down",
            "pinch_in" to "Pinch in",
            "pinch_out" to "Pinch out",
        )

    /** Whether the action needs KuePhone switched on under Accessibility in the phone's settings. */
    fun needsAccess(action: Int) = action in setOf(LOCK, RECENTS, SCREENSHOT, POWER)

    /** What the gesture [name] is set to do, in words. */
    fun describe(name: String): String {
        val a = Phone.gestures[name] ?: NOTHING
        if (a == OPEN_APP)
            return "Open " + (Phone.gestureApps[name]?.let { Apps.labelOf(it) }?.ifEmpty { null } ?: "an app")
        return NAMES.getOrElse(a) { "Nothing" }
    }

    /** Does what the gesture [name] is set to do. */
    fun run(context: Context, name: String) = act(context, Phone.gestures[name] ?: NOTHING, name)

    /** Does [a], for the gesture [name] or, with none, for a button. */
    fun act(context: Context, a: Int, name: String = "") {
        when (a) {
            NOTHING -> {}
            ALL_APPS -> Nav.drawer = true
            SEARCH -> {
                Drawer.searchFirst = true
                Nav.drawer = true
            }
            NOTIFICATIONS ->
                if (!KueAccess.act(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) pullDownNotifications(context)
            QUICK_SETTINGS ->
                if (!KueAccess.act(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)) pullDownQuickSettings(context)
            LOCK ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    access(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, a)
            RECENTS -> access(AccessibilityService.GLOBAL_ACTION_RECENTS, a)
            SCREENSHOT ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    access(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, a)
            POWER -> access(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG, a)
            OPEN_APP ->
                Phone.gestureApps[name]?.let { Apps.open(context, it) }
                    ?: Ui.say("Choose the app in Settings › KuePhone › Gestures")
            SETTINGS -> Nav.settings = true
            HIDDEN_APPS -> Guard.ask("Hidden apps") { Nav.sheet = Sheet.HiddenApps }
            HOME_MENU -> Nav.sheet = Sheet.HomeMenu
            FEED ->
                if (Phone.feedShown) Nav.goToPage = -1
                else Ui.say("The feed is switched off in Settings › KuePhone › Feed")
            OVERVIEW -> Nav.overview = true
            VOICE -> Voice.start(context)
        }
    }

    private fun access(global: Int, action: Int) {
        if (KueAccess.act(global)) return
        Report.note("gesture " + NAMES[action] + ": accessibility not on")
        Ui.say(NAMES[action] + " needs KuePhone switched on in Accessibility. Settings › KuePhone › Gestures.")
    }

    /** Opens the phone's Accessibility page, where KuePhone is switched on for lock, recents and screenshots. */
    fun openAccessibility(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/** Pulls the phone's quick settings down. */
fun pullDownQuickSettings(context: Context) {
    runCatching {
        @Suppress("WrongConstant") val bar = context.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandSettingsPanel").invoke(bar)
    }
        .onFailure {
            Report.note("couldn't pull quick settings down: " + (it.cause?.message ?: it.message))
            Ui.say("This phone didn't let KuePhone open quick settings")
        }
}

/**
 * KuePhone's accessibility helper: only used to lock the screen, open recent apps, take a screenshot or show the power
 * menu when a gesture asks. It reads nothing on the screen.
 */
class KueAccess : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        on = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        on = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    companion object {
        private var instance: KueAccess? = null
        var on by mutableStateOf(false)
            private set

        fun act(global: Int): Boolean = instance?.performGlobalAction(global) ?: false

        /** Whether KuePhone is switched on under Accessibility (read from the phone's settings). */
        fun enabled(context: Context): Boolean = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.contains(context.packageName + "/") == true
        }
            .getOrDefault(false)
    }
}
