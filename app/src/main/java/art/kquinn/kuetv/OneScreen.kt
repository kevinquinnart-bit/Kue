// v2026.12.28
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import java.lang.ref.WeakReference

/**
 * KueTV's one screen, however it is opened.
 *
 * Android keeps an app opened as the TV's home screen apart from the same app opened in the ordinary way, and made a
 * second screen of KueTV for the other: each with every list of its own, and both kept busy whenever KueTV came to the
 * front. So KueTV opens itself in one way only, the one that suits how the TV has it.
 */
internal object OneScreen {
    /** On an intent of KueTV's own: whether it asks for KueTV's Home, or for KueTV as it was left. */
    private const val HOME = "home"

    private var last: WeakReference<MainActivity>? = null

    /** The screen in use, while there is one. */
    val screen: MainActivity?
        get() = last?.get()?.takeIf { !it.isDestroyed && !it.isFinishing }

    /** Opens KueTV, or brings it forward. With [home] it goes to its own Home, as the remote's Home button has it. */
    fun intent(context: Context, home: Boolean = false): Intent =
        Intent(Intent.ACTION_MAIN)
            .apply {
                if (TvHome.isOn(context)) addCategory(Intent.CATEGORY_HOME).setPackage(context.packageName)
                else setClass(context, MainActivity::class.java)
            }
            .putExtra(HOME, home)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Whether [intent] asks for KueTV's Home. The TV's own, for the Home button, always does. */
    fun asksHome(intent: Intent): Boolean = intent.getBooleanExtra(HOME, intent.hasCategory(Intent.CATEGORY_HOME))

    /** A screen of KueTV is starting: any before it, opened the other way, is closed. */
    fun starting(screen: MainActivity) {
        last
            ?.get()
            ?.takeIf { it !== screen && !it.isDestroyed && !it.isFinishing }
            ?.let {
                Report.note("App", "a second screen of KueTV: the first is closed")
                it.finishAndRemoveTask()
            }
        last = WeakReference(screen)
    }

    /** Whether [screen] is the one in use, not one being closed behind it. */
    fun isInUse(screen: MainActivity): Boolean = last?.get() === screen
}
