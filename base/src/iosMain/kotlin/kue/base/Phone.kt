// v2026.12.30
package kue.base

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.cinterop.useContents
import platform.Foundation.NSBundle
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** The iPhone the app is on, and the app's own page of it. */
object Phone {
    lateinit var app: Application
    var activity: ComponentActivity? = null
    lateinit var page: UIViewController

    /** Whether the app's page is covered over in the app switcher. */
    var hidden = false

    private fun told(name: String): String? = NSBundle.mainBundle.objectForInfoDictionaryKey(name) as? String

    val id: String
        get() = NSBundle.mainBundle.bundleIdentifier ?: "art.kquinn.kue"

    val name: String
        get() = told("CFBundleDisplayName") ?: told("CFBundleName") ?: "Kue"

    val version: String
        get() = told("CFBundleShortVersionString") ?: "0"

    val build: Int
        get() = told("CFBundleVersion")?.toIntOrNull() ?: 1

    fun onMain(run: () -> Unit) {
        if (NSThread.isMainThread) run() else dispatch_async(dispatch_get_main_queue(), run)
    }

    fun width(): Int = UIScreen.mainScreen.bounds.useContents { size.width.toInt() }

    fun height(): Int = UIScreen.mainScreen.bounds.useContents { size.height.toInt() }

    /** Whether the phone itself is on its dark look, whatever the app shows. */
    var night by mutableStateOf(true)
        private set

    fun dark(): Boolean = night

    /** Looks at which look the phone is on. */
    fun look() {
        val now = UIScreen.mainScreen.traitCollection.userInterfaceStyle != UIUserInterfaceStyle.UIUserInterfaceStyleLight
        if (now == night) return
        night = now
        activity?.onConfigurationChanged(Configuration())
    }

    /** Whether the app's page is a light one, with dark signs on it. */
    var light = false
        private set

    fun show(light: Boolean) = onMain {
        if (this.light == light) return@onMain
        this.light = light
        dress()
    }

    /** The colour behind the page, all of it opaque; null until the app says. */
    var behind by mutableStateOf<Int?>(null)

    /** Every window of the app on the look its page has. */
    fun dress() {
        val look =
            if (light) UIUserInterfaceStyle.UIUserInterfaceStyleLight else UIUserInterfaceStyle.UIUserInterfaceStyleDark
        for (w in UIApplication.sharedApplication.windows) (w as? UIWindow)?.overrideUserInterfaceStyle = look
        page.overrideUserInterfaceStyle = look
        (page.parentViewController ?: page).setNeedsStatusBarAppearanceUpdate()
    }

    /** The page on top of all the others. */
    fun top(): UIViewController {
        var at = page
        while (true) at = at.presentedViewController?.takeIf { !it.isBeingDismissed() } ?: return at
    }

    fun present(sheet: UIViewController) = onMain {
        val from = top()
        // An iPad shows some sheets as a bubble, which has to come from somewhere.
        sheet.popoverPresentationController?.let {
            it.sourceView = from.view
            it.sourceRect = from.view.bounds
            it.permittedArrowDirections = 0u
        }
        from.presentViewController(sheet, true, null)
    }

    fun canOpen(address: String): Boolean =
        NSURL.URLWithString(address)?.let { UIApplication.sharedApplication.canOpenURL(it) } ?: false

    /** [heard] is told whether anything took it. */
    fun open(address: String, heard: (Boolean) -> Unit) {
        val url = NSURL.URLWithString(address) ?: return heard(false)
        onMain { UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>()) { went -> heard(went) } }
    }

    fun open(address: String): Boolean {
        val url = NSURL.URLWithString(address) ?: return false
        onMain { UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null) }
        return true
    }

    private val awake = HashSet<Any>()

    fun awake(who: Any): Boolean = who in awake

    fun keepAwake(who: Any, on: Boolean) = onMain {
        if (on) awake += who else awake -= who
        UIApplication.sharedApplication.idleTimerDisabled = awake.isNotEmpty()
    }

    private var wasBright: Double? = null

    /** The screen as bright as [to], 0 to 1; null puts it back as the person had it. */
    fun brightness(to: Float?) = onMain {
        val screen = UIScreen.mainScreen
        if (to != null) {
            if (wasBright == null) wasBright = screen.brightness
            screen.brightness = to.toDouble()
        } else {
            wasBright?.let { screen.brightness = it }
            wasBright = null
        }
    }
}
