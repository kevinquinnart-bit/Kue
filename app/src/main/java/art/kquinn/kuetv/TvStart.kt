// v2026.12.24
package art.kquinn.kuetv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
    private const val ADB_PORT = 5555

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
        val outcome = switchOn(context, "127.0.0.1", say)
        return if (Launcher.isHome(context)) "Done. KueTV now opens when the TV comes on and on the Home button."
        else outcome
    }

    private fun switchOn(context: Context, tv: String, say: (String) -> Unit): String {
        val dir = File(context.filesDir, "tv-key").apply { mkdirs() }
        val private = File(dir, "adbkey")
        val public = File(dir, "adbkey.pub")
        if (!private.exists() || !public.exists())
            runCatching { dadb.AdbKeyPair.generate(private, public) }
                .onFailure {
                    Report.note("TV start", "couldn't make the phone's key: " + it.message)
                    return "The phone couldn't get ready. Try again."
                }
        val keys = runCatching {
            dadb.AdbKeyPair.read(private, public)
        }
            .getOrElse {
                return "The phone couldn't get ready. Try again."
            }
        say(
            if (tv == "127.0.0.1") "On the TV: tick \"Always allow\", then OK."
            else "If the TV asks whether to allow this phone: tick \"Always allow\", then OK."
        )
        val pool = Executors.newSingleThreadExecutor()
        val job =
            pool.submit<Boolean> {
                dadb.Dadb.create(tv, ADB_PORT, keys).use { d ->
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
            }
        return try {
            if (job.get(120, TimeUnit.SECONDS)) {
                Report.note("TV start", "on, on the TV at " + tv)
                "Done. The TV now opens KueTV when it comes on and on the Home button."
            } else "The TV said no. Try again."
        } catch (e: TimeoutException) {
            job.cancel(true)
            "Nothing was accepted on the TV in time. Press Start again, then OK on the TV."
        } catch (e: Exception) {
            val why = (e.cause ?: e).let { it.javaClass.simpleName + ": " + it.message }
            Report.note("TV start", "couldn't reach the TV's ADB debugging: $why")
            "The TV said no. Check step 1 (" +
                (if (isFire(context)) "ADB" else "USB") +
                " debugging on), then press " +
                (if (tv == "127.0.0.1") "Switch on" else "Start") +
                " again."
        } finally {
            pool.shutdownNow()
        }
    }
}

/**
 * KueTV as the TV's own home screen, for any Android TV or Google TV that allows it, not Fire TV. The TV then opens
 * KueTV itself whenever it starts and on the Home button, with nothing of KueTV's needing to be running first. Done
 * through the TV's own debugging, as "Switch on" is:
 * - KueTV's home-screen entry is switched on and set as the home screen;
 * - the TV's other home screens (Google TV's, and Google TV's stand-in for it) are switched off, and their names kept
 *   on the TV, so "Give back the TV's home screen" can switch exactly those on again. The TV's settings stay as they
 *   were (they are never switched off).
 */
object TvHome {
    const val ALIAS = "art.kquinn.kuetv/art.kquinn.kuetv.TvHome"
    private const val KEPT = "kuetv_switched_off_homes"
    private const val ADB_PORT = 5555

    /**
     * The packages of the home screens in the TV's answer, other than KueTV's and the TV's settings (kept on always).
     */
    fun othersIn(answer: String): List<String> =
        Regex("([A-Za-z][\\w.]*)/([\\w.$]+)")
            .findAll(answer)
            .map { it.groupValues[1] }
            .filter { it != "art.kquinn.kuetv" && it != "android" && !it.contains("settings", ignoreCase = true) }
            .distinct()
            .toList()

    /** Whether home screens were switched off by KueTV and not given back yet (read on the TV itself). */
    fun switchedOff(context: Context): Boolean = runCatching {
        Settings.Global.getString(context.contentResolver, KEPT)
    }
        .getOrNull()
        .let { !it.isNullOrBlank() && it != "none" }

    /**
     * The TV left without a home screen: KueTV switched the TV's own off but isn't the home screen itself. Put back at
     * once, on the TV, when KueTV starts and when the TV starts.
     */
    fun repairIfBroken(context: Context) {
        if (isFire(context) || !switchedOff(context) || isOn(context)) return
        Report.note("TV home", "the TV's own home screen is off and KueTV isn't the home screen: putting the TV's back")
        val outcome = set(context.applicationContext, "127.0.0.1", false) {}
        Report.note("TV home", "putting back: $outcome")
    }

    /** Whether the TV's home screen is KueTV now. */
    fun isOn(context: Context): Boolean = runCatching {
        val home =
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
        home?.activityInfo?.packageName == context.packageName
    }
        .getOrDefault(false)

    /** KueTV's own home-screen entry, switched on or off by KueTV. */
    private fun alias(context: Context, on: Boolean) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, "art.kquinn.kuetv.TvHome"),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
            Report.note("TV home", "KueTV's home-screen entry " + if (on) "on" else "off")
        }
            .onFailure {
                Report.note("TV home", "KueTV's home-screen entry: " + it.javaClass.simpleName + " " + it.message)
            }
    }

    /**
     * Switches KueTV in as the TV's home screen, or [on] false gives the TV's own back. Only on the TV itself ([tv] is
     * "127.0.0.1"): KueTV's own entry has to be switched by KueTV on the TV. Off the screen's thread.
     */
    fun set(context: Context, tv: String, on: Boolean, say: (String) -> Unit): String {
        if (tv != "127.0.0.1") return "Do this on the TV: KueTV › Settings › Opens with the TV."
        val dir = File(context.filesDir, "tv-key").apply { mkdirs() }
        val private = File(dir, "adbkey")
        val public = File(dir, "adbkey.pub")
        if (!private.exists() || !public.exists())
            runCatching { dadb.AdbKeyPair.generate(private, public) }
                .onFailure {
                    return "Couldn't get ready. Try again."
                }
        val keys = runCatching {
            dadb.AdbKeyPair.read(private, public)
        }
            .getOrElse {
                return "Couldn't get ready. Try again."
            }
        say(
            if (tv == "127.0.0.1") "On the TV: tick \"Always allow\", then OK."
            else "If the TV asks whether to allow this phone: tick \"Always allow\", then OK."
        )
        val pool = Executors.newSingleThreadExecutor()
        val job =
            pool.submit<String> {
                dadb.Dadb.create(tv, ADB_PORT, keys).use { d ->
                    fun run(c: String): Boolean {
                        val r = d.shell(c)
                        Report.note(
                            "TV home",
                            c +
                                ": " +
                                (if (r.exitCode == 0) "done" else "refused (" + r.allOutput.trim().take(100) + ")"),
                        )
                        return r.exitCode == 0
                    }
                    val maker = d.shell("getprop ro.product.manufacturer").output.trim()
                    if (maker.equals("Amazon", ignoreCase = true))
                        return@submit "Fire TV doesn't let another app be its home screen. \"Opens with the TV\" is the way on a Fire TV."
                    val homes =
                        "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
                    fun putBack() {
                        val kept =
                            d.shell("settings get global $KEPT")
                                .output
                                .trim()
                                .takeUnless { it == "null" || it == "none" }
                                .orEmpty()
                        for (p in kept.split(',').filter { it.isNotBlank() }) run("pm enable $p")
                        alias(context, false)
                        run("settings delete global $KEPT")
                    }
                    // KueTV's home-screen entry is switched by KueTV itself, as the TV refuses that to its own
                    // debugging. Done first, so the TV is never left with no home screen.
                    if (on) {
                        alias(context, true)
                        val others = othersIn(d.shell(homes).output)
                        run("settings put global $KEPT " + others.joinToString(",").ifEmpty { "none" })
                        // Leave to open over other apps: how Android lets KueTV bring itself up when the TV comes on,
                        // even in the moments the TV has KueTV's watcher switched off (a TCL does that as it wakes).
                        run("appops set art.kquinn.kuetv SYSTEM_ALERT_WINDOW allow")
                        run("cmd package set-home-activity --user 0 $ALIAS")
                        for (p in others) run("pm disable-user --user 0 $p")
                    } else putBack()
                    Thread.sleep(1_000)
                    // Read on the TV itself, as Android answers the Home button (the debugging's own answer came back
                    // empty).
                    val ours = isOn(context)
                    Report.note("TV home", "the TV's home screen is " + (if (ours) "KueTV" else "not KueTV") + " now")
                    // Not taken: everything put back as it was, so the TV is never left without its own home screen.
                    if (on && !ours) putBack()
                    when {
                        on && ours ->
                            "Done. KueTV is the TV's home screen: it opens when the TV comes on and on the Home button."
                        on ->
                            "The TV didn't take KueTV as its home screen, so everything was put back as it was. Send a report from Settings › Problem report."
                        !ours -> "Done. The TV's own home screen is back."
                        else -> "The TV kept KueTV as its home screen. Send a report from Settings › Problem report."
                    }
                }
            }
        return try {
            job.get(120, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            job.cancel(true)
            "Nothing was accepted on the TV in time. Try again, then OK on the TV."
        } catch (e: Exception) {
            val why = (e.cause ?: e).let { it.javaClass.simpleName + ": " + it.message }
            Report.note("TV home", "couldn't reach the TV's debugging: $why")
            "Couldn't reach the TV. Turn on USB debugging (Settings › Device Preferences › Developer options), then try again."
        } finally {
            pool.shutdownNow()
        }
    }
}
