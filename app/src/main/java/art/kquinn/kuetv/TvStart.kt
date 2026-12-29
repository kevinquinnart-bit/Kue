// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import java.util.concurrent.TimeoutException

/**
 * Making a TV open KueTV when it comes on, and on the Home button, from KueTV on the phone.
 *
 * A Fire TV (and many Android TVs) won't let an app switch this on by itself, and its own settings don't list it: it is
 * switched on once from another device over the TV's "ADB debugging". The phone does that here, over the Wi-Fi: it
 * turns on KueTV's Home button watcher and gives KueTV leave to switch the watcher back on after each update. The TV
 * asks once whether to trust this phone.
 */
object TvStart {
    const val WATCHER = "art.kquinn.kuetv/art.kquinn.kuetv.HomeGuard"

    /** The steps shown on the phone, in Settings › Make the TV open KueTV. */
    val stepsOnPhone =
        listOf(
            "1. On the TV: Settings › My Fire TV › Developer options › ADB debugging: On.",
            "   No Developer options? Settings › My Fire TV › About, then press OK on the TV's name 7 times.",
            "   Not a Fire TV: Settings › Device Preferences › Developer options › USB debugging: On.",
            "2. Open KueTV on the TV. Phone and TV on the same Wi-Fi.",
            "3. Press Start below.",
            "4. If the TV asks whether to allow this phone: tick Always allow, then OK. It only asks the first time.",
        )

    /** The steps shown on the TV, in Settings › Opens with the TV: done on the TV itself, no phone needed. */
    fun stepsOnTv(fire: Boolean): List<String> =
        listOf(
            "1. Turn on " +
                (if (fire) "ADB debugging" else "USB debugging") +
                ": Open Developer options below. " +
                revealDeveloper(fire),
            "2. Come back here and press Switch on.",
            "3. When the TV asks whether to allow it: tick Always allow, then OK.",
        )

    /** How to make Developer options show, when the TV hides them. */
    fun revealDeveloper(fire: Boolean): String =
        if (fire) "Not there? Settings › My Fire TV › About, then press OK on the TV's name 7 times."
        else "Not there? Settings › Device Preferences › About, then press OK on Build 7 times."

    /**
     * The commands that turn it on, given what the TV has on now ("null" or "a:b"). Plain Kotlin, so it can be checked.
     */
    fun commands(now: String): List<String> {
        val others =
            now.trim()
                .takeUnless { it == "null" }
                .orEmpty()
                .split(':')
                .filter { it.isNotBlank() && !it.equals(WATCHER, ignoreCase = true) }
        return listOf(
            "pm grant art.kquinn.kuetv android.permission.WRITE_SECURE_SETTINGS",
            "appops set art.kquinn.kuetv GET_USAGE_STATS allow",
            "settings put secure enabled_accessibility_services " + (others + WATCHER).joinToString(":"),
            "settings put secure accessibility_enabled 1",
            // Leave to open over other apps: KueTV can bring itself up when the TV comes on, even while the TV has the
            // watcher switched off.
            "appops set art.kquinn.kuetv SYSTEM_ALERT_WINDOW allow",
        )
    }

    /**
     * From the phone: does it. [say] tells the viewer what to do on the TV meanwhile. The answer is the outcome. Off
     * the screen's thread.
     */
    fun fromPhone(context: Context, say: (String) -> Unit): String {
        val mine = PhoneSetup.localAddress() ?: return "Your phone isn't on Wi-Fi."
        say("Finding the TV…")
        val tv = TvRemote.findTv(context, mine) ?: return "No TV found. Open KueTV on the TV, then try again."
        return switchOn(context, tv, say)
    }

    /**
     * On the TV itself: the TV's own debugging, reached from inside the TV, does the same as the phone would. Off the
     * screen's thread.
     */
    fun onTv(context: Context, say: (String) -> Unit): String {
        say("Asking the TV…")
        val outcome = switchOn(context, TvDebugging.THIS_TV, say)
        return if (Launcher.isHome(context)) "Done. KueTV now opens when the TV comes on and on the Home button."
        else outcome
    }

    private fun switchOn(context: Context, tv: String, say: (String) -> Unit): String {
        val here = tv == TvDebugging.THIS_TV
        say(
            if (here) "On the TV: tick \"Always allow\", then OK."
            else "If the TV asks whether to allow this phone: tick \"Always allow\", then OK."
        )
        return try {
            val on =
                TvDebugging.on(context, tv, 120) { d ->
                    val now = d.shell("settings get secure enabled_accessibility_services").output
                    for (c in commands(now)) {
                        val r = d.shell(c)
                        Report.note(
                            "TV start",
                            c.substringBefore(' ', c) +
                                " " +
                                c.split(' ').getOrNull(1).orEmpty() +
                                ": " +
                                (if (r.exitCode == 0) "done" else "refused (" + r.allOutput.trim().take(80) + ")"),
                        )
                    }
                    d.shell("settings get secure enabled_accessibility_services")
                        .output
                        .contains(WATCHER, ignoreCase = true)
                }
            if (on) {
                Report.note("TV start", "on, on the TV at " + tv)
                "Done. The TV now opens KueTV when it comes on and on the Home button."
            } else "The TV said no. Try again."
        } catch (e: TvDebugging.NoKey) {
            Report.note("TV start", "couldn't make a key: " + e.message)
            "The phone couldn't get ready. Try again."
        } catch (e: TimeoutException) {
            "Nothing was accepted on the TV in time. Press Start again, then OK on the TV."
        } catch (e: Exception) {
            Report.note(
                "TV start",
                "couldn't reach the TV's ADB debugging: " + e.javaClass.simpleName + ": " + e.message,
            )
            "The TV said no. Check step 1 (" +
                (if (isFire(context)) "ADB" else "USB") +
                " debugging on), then press " +
                (if (here) "Switch on" else "Start") +
                " again."
        }
    }
}
