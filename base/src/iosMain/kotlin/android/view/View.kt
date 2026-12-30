// v2026.12.30
package android.view

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.Runnable
import kue.base.Phone
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UISelectionFeedbackGenerator
import platform.UIKit.UIView
import platform.UIKit.setAccessibilityElementsHidden

/** A part of the screen: which one the caller stands on, its buzz, and keeping the screen on. */
open class View(open val context: Context) {
    /** The phone's own view behind this one, for the few kinds that have one. */
    open val native: UIView?
        get() = null

    val rootView: View
        get() = this

    /** How large it is to be: here the page around it says so. */
    var layoutParams: ViewGroup.LayoutParams? = null

    /** The page around it sees each touch first, so that a swipe there can be the page's own. */
    var shares by mutableStateOf(false)

    open var isHorizontalScrollBarEnabled = true
    open var isVerticalScrollBarEnabled = true

    /** Whether VoiceOver reads it. */
    var importantForAccessibility: Int = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        set(to) {
            field = to
            native?.setAccessibilityElementsHidden(to == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
        }

    fun interface OnLayoutChangeListener {
        fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, oldL: Int, oldT: Int, oldR: Int, oldB: Int)
    }

    private val laid = ArrayList<OnLayoutChangeListener>()

    fun addOnLayoutChangeListener(told: OnLayoutChangeListener) {
        laid += told
    }

    fun removeOnLayoutChangeListener(told: OnLayoutChangeListener) {
        laid -= told
    }

    /** It was given a size, in dots. */
    protected fun laidOut(wide: Int, tall: Int) {
        for (l in laid.toList()) l.onLayoutChange(this, 0, 0, wide, tall, 0, 0, 0, 0)
    }

    fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {}

    var isFocusable = false
    var isFocusableInTouchMode = false

    var keepScreenOn: Boolean
        get() = Phone.awake(this)
        set(on) = Phone.keepAwake(this, on)

    var visibility: Int = VISIBLE
    var tag: Any? = null

    val width: Int
        get() = context.resources.displayMetrics.widthPixels

    val height: Int
        get() = context.resources.displayMetrics.heightPixels

    val isAttachedToWindow: Boolean
        get() = true

    fun performHapticFeedback(kind: Int): Boolean {
        Phone.onMain {
            if (kind == HapticFeedbackConstants.LONG_PRESS || kind == HapticFeedbackConstants.CONFIRM)
                UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium).impactOccurred()
            else UISelectionFeedbackGenerator().selectionChanged()
        }
        return true
    }

    fun performHapticFeedback(kind: Int, flags: Int): Boolean = performHapticFeedback(kind)

    fun playSoundEffect(which: Int) {}

    fun post(run: Runnable): Boolean {
        Phone.onMain { run.run() }
        return true
    }

    fun postDelayed(run: Runnable, millis: Long): Boolean = Handler().postDelayed(run, millis)

    fun requestFocus(): Boolean = true

    fun invalidate() {}

    companion object {
        const val VISIBLE = 0
        const val INVISIBLE = 4
        const val GONE = 8
        const val IMPORTANT_FOR_ACCESSIBILITY_AUTO = 0
        const val IMPORTANT_FOR_ACCESSIBILITY_YES = 1
        const val IMPORTANT_FOR_ACCESSIBILITY_NO = 2
        const val IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS = 4
    }
}


object HapticFeedbackConstants {
    const val LONG_PRESS = 0
    const val VIRTUAL_KEY = 1
    const val KEYBOARD_TAP = 3
    const val CLOCK_TICK = 4
    const val CONTEXT_CLICK = 6
    const val CONFIRM = 16
    const val REJECT = 17
    const val SEGMENT_TICK = 26
}

/**
 * The app's window: whether the screen stays on, how bright it is, and whether its page hides from the app switcher.
 */
class Window internal constructor() {
    private var flags = 0

    val decorView: View
        get() = View(Phone.app)

    val insetsController: WindowInsetsController? = WindowInsetsController()

    var statusBarColor: Int = 0
    var navigationBarColor: Int = 0

    var attributes: WindowManager.LayoutParams = WindowManager.LayoutParams()
        set(to) {
            field = to
            if (to.screenBrightness >= 0) Phone.brightness(to.screenBrightness) else Phone.brightness(null)
        }

    fun addFlags(more: Int) = put(flags or more)

    fun clearFlags(less: Int) = put(flags and less.inv())

    fun setFlags(to: Int, among: Int) = put((flags and among.inv()) or (to and among))

    private fun put(to: Int) {
        flags = to
        Phone.keepAwake(this, to and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        Phone.hidden = to and WindowManager.LayoutParams.FLAG_SECURE != 0
    }

    /** The colour behind the page, which shows along the top and foot of the screen. */
    fun setBackgroundDrawable(what: Drawable?) {
        if (what is ColorDrawable) Phone.behind = what.color
    }

    fun setLayout(width: Int, height: Int) {}
}

object WindowManager {
    class LayoutParams {
        var screenBrightness: Float = -1f

        companion object {
            const val FLAG_KEEP_SCREEN_ON = 128
            const val FLAG_SECURE = 8192
            const val FLAG_FULLSCREEN = 1024
            const val BRIGHTNESS_OVERRIDE_NONE = -1f
            const val BRIGHTNESS_OVERRIDE_FULL = 1f
        }
    }
}
