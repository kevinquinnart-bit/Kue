// v2027.1.1
package art.kquinn.kuephone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * KuePhone's accessibility helper. It locks the screen, opens recent apps, takes a screenshot or shows the power menu
 * when a gesture asks; and for a WhatsApp call begun in KuePhone ([AppCall]) it looks at WhatsApp's page and presses
 * its buttons. It is told of nothing and looks at nothing at any other time.
 */
class KueAccess : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        here = this
        on = true
        watch(null)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        uncover()
        here = null
        on = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    /** Takes notice of app [pkg]'s page while a call by it is on; of nothing when null. */
    fun watch(pkg: String?) {
        runCatching {
            val i = serviceInfo ?: return
            i.eventTypes =
                if (pkg == null) 0
                else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            i.packageNames = arrayOf(pkg ?: packageName)
            i.flags =
                if (pkg == null) AccessibilityServiceInfo.DEFAULT
                else
                    AccessibilityServiceInfo.DEFAULT or
                        AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                        AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                        AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            serviceInfo = i
        }
            .onFailure { Report.note("accessibility: " + it.message) }
    }

    /** The app whose page the phone's keys go to now; null when it can't be told. */
    fun front(): String? = runCatching {
        windows.firstOrNull { it.isFocused }?.root?.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
    }
        .getOrNull()

    /** All that stands on app [pkg]'s page now. */
    fun page(pkg: String): List<AppCall.Thing> = runCatching {
        val roots =
            windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { it.root }
                .filter { it.packageName == pkg }
                .ifEmpty { listOfNotNull(rootInActiveWindow?.takeIf { it.packageName == pkg }) }
        val out = ArrayList<AppCall.Thing>()
        val left = ArrayDeque(roots)
        while (left.isNotEmpty() && out.size < MOST) {
            val n: AccessibilityNodeInfo = left.removeFirst()
            val words = listOfNotNull(n.text, n.contentDescription).joinToString(" ").trim()
            out += AppCall.Thing(n.viewIdResourceName.orEmpty(), words, n.isClickable, n.isChecked || n.isSelected, n)
            for (i in 0 until n.childCount) n.getChild(i)?.let { left += it }
        }
        out
    }
        .getOrDefault(emptyList())

    // KuePhone's own page over the app's

    private var cover: Cover? = null
    val covered: Boolean
        get() = cover != null

    /**
     * Draws [what] over everything on the screen, the phone's keys too, until [uncover]; never for longer than
     * [LONGEST].
     */
    fun cover(what: @Composable () -> Unit) {
        uncover()
        val c = Cover(this, what)
        runCatching { getSystemService(WindowManager::class.java).addView(c.view, Cover.place()) }
            .onSuccess {
                cover = c
                c.view.postDelayed({ if (cover === c) uncover() }, LONGEST)
            }
            .onFailure { Report.note("cover: " + it.message) }
    }

    /** The height in pixels of the phone's bars at the top and the foot of the screen; null before Android 11. */
    fun bars(): Pair<Int, Int>? =
        if (Build.VERSION.SDK_INT < 30) null
        else
            runCatching {
                getSystemService(WindowManager::class.java)
                    .maximumWindowMetrics
                    .windowInsets
                    .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
                    .let { it.top to it.bottom }
            }
                .getOrNull()

    fun uncover() {
        val c = cover ?: return
        cover = null
        runCatching { getSystemService(WindowManager::class.java).removeViewImmediate(c.view) }
        c.done()
    }

    /** A window of its own for a page, with the life a page needs. */
    private class Cover(context: Context, what: @Composable () -> Unit) : SavedStateRegistryOwner {
        private val life = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle
            get() = life

        override val savedStateRegistry: SavedStateRegistry
            get() = saved.savedStateRegistry

        val view = ComposeView(context)

        init {
            saved.performRestore(null)
            life.currentState = Lifecycle.State.RESUMED
            view.setViewTreeLifecycleOwner(this)
            view.setViewTreeSavedStateRegistryOwner(this)
            view.setContent(what)
        }

        fun done() {
            life.currentState = Lifecycle.State.DESTROYED
        }

        companion object {
            /** All of the screen, above the app in front and its own pop-ups; the phone's keys still go to that app. */
            fun place() =
                WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.OPAQUE,
                    )
                    .apply {
                        if (Build.VERSION.SDK_INT >= 30) {
                            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                            fitInsetsTypes = 0
                        } else if (Build.VERSION.SDK_INT >= 28)
                            layoutInDisplayCutoutMode =
                                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        title = "KuePhone call"
                    }
        }
    }

    companion object {
        /** More than any page of a call has. */
        private const val MOST = 600
        private const val LONGEST = 20_000L

        internal var here: KueAccess? = null
            private set

        var on by mutableStateOf(false)
            private set

        fun act(global: Int): Boolean = here?.performGlobalAction(global) ?: false

        /** Whether KuePhone is switched on under Accessibility (read from the phone's settings). */
        fun enabled(context: Context): Boolean = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.contains(context.packageName + "/") == true
        }
            .getOrDefault(false)
    }
}
