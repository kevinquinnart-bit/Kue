// v2026.12.30
package android.view

import android.os.Handler
import android.os.Looper
import kue.base.Screen
import kue.base.nowMillis

/** A button pressed on a remote or a keyboard, by Android's numbers. */
class KeyEvent(val action: Int = ACTION_DOWN, val keyCode: Int = 0, val repeatCount: Int = 0) {
    val eventTime: Long = nowMillis()
    val downTime: Long = eventTime
    val isCanceled = false
    val isShiftPressed = false

    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val KEYCODE_HOME = 3
        const val KEYCODE_BACK = 4
        const val KEYCODE_0 = 7
        const val KEYCODE_9 = 16
        const val KEYCODE_DPAD_UP = 19
        const val KEYCODE_DPAD_DOWN = 20
        const val KEYCODE_DPAD_LEFT = 21
        const val KEYCODE_DPAD_RIGHT = 22
        const val KEYCODE_DPAD_CENTER = 23
        const val KEYCODE_VOLUME_UP = 24
        const val KEYCODE_VOLUME_DOWN = 25
        const val KEYCODE_SPACE = 62
        const val KEYCODE_ENTER = 66
        const val KEYCODE_MENU = 82
        const val KEYCODE_MEDIA_PLAY_PAUSE = 85
        const val KEYCODE_PAGE_UP = 92
        const val KEYCODE_PAGE_DOWN = 93
        const val KEYCODE_NUMPAD_0 = 144
        const val KEYCODE_NUMPAD_9 = 153
        const val KEYCODE_GUIDE = 172
        const val KEYCODE_PROG_RED = 183
        const val KEYCODE_PROG_GREEN = 184
        const val KEYCODE_PROG_YELLOW = 185
        const val KEYCODE_PROG_BLUE = 186
    }
}

/** Something done as the next picture of the page is drawn. */
class Choreographer private constructor() {
    private val main = Handler(Looper.getMainLooper())

    fun interface FrameCallback {
        fun doFrame(at: Long)
    }

    fun postFrameCallback(then: FrameCallback) {
        main.postDelayed({ then.doFrame(nowMillis() * 1_000_000) }, 16)
    }

    companion object {
        private val one = Choreographer()

        fun getInstance(): Choreographer = one
    }
}

object WindowInsets {
    object Type {
        fun statusBars(): Int = 1

        fun navigationBars(): Int = 2

        fun systemBars(): Int = 7
    }
}

/** The bars at the top and bottom of the screen, taken away while a film is on. */
class WindowInsetsController internal constructor() {
    var systemBarsBehavior = 0

    fun hide(which: Int) = Screen.bars(false)

    fun show(which: Int) = Screen.bars(true)

    companion object {
        const val BEHAVIOR_DEFAULT = 1
        const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2
    }
}

abstract class ViewGroup {
    open class LayoutParams(var width: Int, var height: Int) {
        companion object {
            const val MATCH_PARENT = -1
            const val WRAP_CONTENT = -2
        }
    }

    companion object {
        const val FOCUS_BEFORE_DESCENDANTS = 0x20000
        const val FOCUS_AFTER_DESCENDANTS = 0x40000
        const val FOCUS_BLOCK_DESCENDANTS = 0x60000
    }
}
