// v2026.12.31
import kue.app.App
import kue.base.Host
import kue.base.Phone
import kue.base.Screen
import kue.base.Swift
import platform.UIKit.UIViewController

/** What the iPhone tells the app, and what it asks of it. */
object Kue {
    fun page(): UIViewController = App.open()

    fun wake() = App.wake()

    fun forward() = Host.forward()

    fun back() = Host.back()

    fun link(address: String) = Host.link(address)

    fun held(what: Map<String, String>) = Host.held(what)

    fun work(done: () -> Unit) = Host.work(done)

    fun nextWork(): Double = Host.nextWork()

    fun swipedBack(): Boolean = Host.swipedBack()

    fun canGoBack(): Boolean = Host.canGoBack

    fun hides(): Boolean = Host.hides

    fun ready(): Boolean = Host.ready

    /** The phone went to its dark look or its light one. */
    fun look() = Phone.look()

    /** Puts a new window of the app on the look its page has. */
    fun dress() = Phone.dress()

    /** Whether the time and the line at the foot show, or a film has the whole screen. */
    fun bars(): Boolean = Screen.barsShow

    /** Lets the app ask Swift for something, by name. */
    fun door(name: String, to: (List<Any?>) -> Any?) = Swift.door(name, to)

    /** Tells the app of something that happened on Swift's side. */
    fun tell(name: String, what: List<Any?>) = Swift.tell(name, what)
}
