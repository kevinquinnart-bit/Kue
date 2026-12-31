// v2026.12.31
package kue.base

import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.net.Way
import android.os.Handler
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.Lifecycle
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid
import platform.UIKit.UIColor
import platform.UIKit.UIViewController

/** Runs an app's one page on an iPhone, from the phone's own word that it has opened, come forward or gone back. */
object Host {
    private var here = false

    /** What an app does as it is left, while the phone still gives it a moment. */
    val leaving = ArrayList<() -> Unit>()

    /** Told once the page is being drawn, for the checks. */
    var ready = false
        private set

    /** Gets the app itself going, with no page yet: for the moments the phone gives it while it is closed. */
    fun wake(app: () -> Application, activity: () -> ComponentActivity) {
        if (Phone.activity != null) return
        Phone.app = app()
        Phone.look()
        Way.start()
        Notices.start()
        Phone.app.onCreate()
        Phone.activity = activity().also { it.move(Lifecycle.Event.ON_CREATE) }
    }

    fun page(page: Long, light: Boolean): UIViewController {
        val activity = Phone.activity!!
        val first = Color(page)
        val view = View(activity)
        val controller =
            ComposeUIViewController(
                configure = {
                    onFocusBehavior = OnFocusBehavior.FocusableAboveKeyboard
                    enforceStrictPlistSanityCheck = false
                }
            ) {
                val room = LocalWindowInfo.current.containerSize
                val density = LocalDensity.current
                val configuration =
                    remember(room, density) {
                        with(density) {
                            Configuration(room.width.toDp().value.toInt(), room.height.toDp().value.toInt())
                        }
                    }
                CompositionLocalProvider(
                    LocalContext provides activity,
                    LocalView provides view,
                    LocalConfiguration provides configuration,
                ) {
                    Box(Modifier.fillMaxSize().background(Phone.behind?.let { Color(it) } ?: first)) {
                        activity.content?.invoke()
                    }
                }
                ready = true
            }
        controller.view.backgroundColor =
            UIColor(
                red = first.red.toDouble(),
                green = first.green.toDouble(),
                blue = first.blue.toDouble(),
                alpha = 1.0,
            )
        Phone.page = controller
        Phone.show(light)
        Phone.dress()
        return controller
    }

    /** The app is in front. */
    fun forward() {
        Phone.look()
        if (here) return
        here = true
        Notices.look {}
        Phone.activity?.move(Lifecycle.Event.ON_START)
        Phone.activity?.move(Lifecycle.Event.ON_RESUME)
        Alarms.look()
        work {}
    }

    /** The app has gone from the front. */
    fun back() {
        if (!here) return
        here = false
        val app = UIApplication.sharedApplication
        var moment = UIBackgroundTaskInvalid
        fun over() {
            if (moment != UIBackgroundTaskInvalid) app.endBackgroundTask(moment)
            moment = UIBackgroundTaskInvalid
        }
        moment = app.beginBackgroundTaskWithExpirationHandler { over() }
        Phone.activity?.move(Lifecycle.Event.ON_PAUSE)
        Phone.activity?.move(Lifecycle.Event.ON_STOP)
        for (l in leaving) runCatching { l() }
        Prefs.flush()
        Handler().postDelayed({ over() }, 4000)
    }

    /** Another app, a link or a shared file has opened this one. */
    fun link(address: String) {
        val uri = Uri.parse(address)
        if (uri.scheme == "file")
            platform.Foundation.NSURL.URLWithString(address)?.let {
                return Doors.hand(Intent(Intent.ACTION_VIEW, Picked.add(it)))
            }
        // The app's own address with nothing after it only brings it forward.
        if (uri.host.isNullOrEmpty() && uri.path.isNullOrEmpty() && uri.query == null) return
        Doors.hand(Intent(Intent.ACTION_VIEW, uri))
    }

    /** One of the things the app's icon offers when it is held: what is asked for, and what goes with it. */
    fun held(what: Map<String, String>) {
        val intent = Intent(what["action"] ?: Intent.ACTION_VIEW)
        for ((name, value) in what) if (name != "action") intent.putExtra(name, value)
        Doors.hand(intent)
    }

    /** The work that is due, for the moments the phone gives the app while it is closed. */
    fun work(done: () -> Unit) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { WorkManager.getInstance(Phone.app).due() }
            Prefs.flush()
            done()
        }
    }

    /** In how many seconds the next work is due; under nothing when there is none. */
    fun nextWork(): Double {
        val at = WorkManager.getInstance(Phone.app).next()
        return if (at == 0L) -1.0 else (at - nowMillis()).coerceAtLeast(0) / 1000.0
    }

    fun swipedBack(): Boolean = BackStack.go()

    val canGoBack: Boolean
        get() = BackStack.waiting

    val hides: Boolean
        get() = Phone.hidden
}
