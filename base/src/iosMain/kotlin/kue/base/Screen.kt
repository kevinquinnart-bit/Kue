// v2026.12.25
package kue.base

import platform.UIKit.setNeedsStatusBarAppearanceUpdate
import platform.UIKit.setNeedsUpdateOfHomeIndicatorAutoHidden

/** The phone's own signs at the top and bottom of the screen: the time, and the line at the foot. */
object Screen {
    var barsShow = true
        private set

    fun bars(show: Boolean) = Phone.onMain {
        if (show == barsShow) return@onMain
        barsShow = show
        val page = Phone.page.parentViewController ?: Phone.page
        page.setNeedsStatusBarAppearanceUpdate()
        page.setNeedsUpdateOfHomeIndicatorAutoHidden()
    }
}
