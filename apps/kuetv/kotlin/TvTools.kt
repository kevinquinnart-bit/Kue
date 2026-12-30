// v2026.12.30
package art.kquinn.kuetv

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable

/** The other apps on a TV, its settings and its tools. An iPhone keeps all of them to itself. */
object DeviceApps {
    class App(val packageName: String, val name: String, val picture: Bitmap?)

    fun list(context: Context, square: Boolean = false): List<App> = emptyList()

    fun matching(apps: List<App>, typed: String): List<App> = apps
}

object Launcher {
    const val AMAZON_STORE = ""

    class TvSetting(val label: String, val icon: String, val below: String)

    fun isHome(context: Context): Boolean = false

    fun tvSettings(context: Context): List<TvSetting> = emptyList()

    fun tvTools(context: Context): List<DeviceApps.App> = emptyList()

    fun open(context: Context, setting: TvSetting): Boolean = false

    fun openTvSettings(context: Context, developer: Boolean = false): Boolean = false

    fun openTvTool(context: Context, name: String): Boolean = false

    fun openLeavingHome(context: Context, pkg: String): Boolean = false

    fun openAppstore(context: Context): Boolean = false
}

/** Setting a TV up from here goes through a door only Android opens. */
object TvStart {
    fun stepsOnTv(fire: Boolean): List<String> = emptyList()

    fun revealDeveloper(fire: Boolean): String = ""

    val stepsOnPhone: List<String> = emptyList()

    fun fromPhone(context: Context, say: (String) -> Unit): String = "An iPhone can't do this."

    fun onTv(context: Context, say: (String) -> Unit): String = "An iPhone can't do this."
}

object TvHome {
    const val changes = 0
    const val asking = false
    const val doing = ""
    const val wrong = ""

    fun isOn(context: Context): Boolean = false

    fun wanted(context: Context): Boolean = false

    fun start(app: Context) {}

    fun look(context: Context, why: String) {}

    fun lookNow(context: Context, why: String, atMostMs: Long) {}

    fun yes(context: Context) {}

    fun no(context: Context) {}

    fun leaveIt(context: Context) {}

    fun set(context: Context, on: Boolean, say: (String) -> Unit): String = "An iPhone can't do this."

    fun lend(context: Context, say: (String) -> Unit): String? = "An iPhone can't do this."
}

/** Fetching for a TV over a phone's own connection is between Android devices. */
object PhoneLink {
    const val NAME = ""
    const val playersOnly = false
    val changes = 0
    val turn = Any()

    fun resume(context: Context) {}

    fun knock() {}

    fun raised(context: Context): Boolean = false

    fun asked(context: Context, from: String, said: Map<String, String>): String? = null
}

@Composable internal fun PhoneLinkQuestion() {}
