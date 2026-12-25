// v2026.12.25
import kue.app.App
import kue.base.Host
import platform.UIKit.UIViewController

/** What the iPhone tells the app, and what it asks of it. */
object Kue {
    fun page(): UIViewController = App.open()

    fun wake() = App.wake()

    fun forward() = Host.forward()

    fun back() = Host.back()

    fun link(address: String) = Host.link(address)

    fun work(done: () -> Unit) = Host.work(done)

    fun nextWork(): Double = Host.nextWork()

    fun swipedBack(): Boolean = Host.swipedBack()

    fun canGoBack(): Boolean = Host.canGoBack

    fun hides(): Boolean = Host.hides

    fun ready(): Boolean = Host.ready
}
