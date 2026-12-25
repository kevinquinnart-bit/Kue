// v2026.12.25
package androidx.core.view

import android.view.View
import android.view.Window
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
    var isAppearanceLightStatusBars = false
    var isAppearanceLightNavigationBars = false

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
