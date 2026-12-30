// v2026.12.30
package androidx.core.view

import android.view.View
import android.view.Window
import kue.base.Phone
import kue.base.Screen

object WindowInsetsCompat {
    object Type {
        fun statusBars(): Int = 1

        fun navigationBars(): Int = 2

        fun systemBars(): Int = 7
    }
}

class WindowInsetsControllerCompat internal constructor() {
    var systemBarsBehavior = 0

    /** Dark signs along the top, for a light page; the phone's own sheets and keyboard are light with it. */
    var isAppearanceLightStatusBars: Boolean
        get() = Phone.light
        set(on) = Phone.show(on)

    var isAppearanceLightNavigationBars: Boolean
        get() = Phone.light
        set(on) {}

    fun hide(which: Int) = Screen.bars(false)

    fun show(which: Int) = Screen.bars(true)

    companion object {
        const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2
    }
}

object WindowCompat {
    fun getInsetsController(window: Window, view: View): WindowInsetsControllerCompat = WindowInsetsControllerCompat()

    fun setDecorFitsSystemWindows(window: Window, fits: Boolean) {}
}
