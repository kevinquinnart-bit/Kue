package art.kquinn.kuetv

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * KueTV opening by itself when the TV switches on, and when Home is pressed (Kevin, 10 December 2026: the JVC never
 * had it). This is the Home button watcher ([HomeGuard]). Fire TV only lets an app switch it on with a leave the
 * TV's debugging connection gives: on Kevin's first TV that was done from a computer. Here KueTV asks the TV's own
 * ADB debugging for it, from the TV itself, once; the TV asks the viewer to Allow. After that KueTV switches the
 * watcher on and off by itself, and ADB debugging can be turned off again.
 */
object AutoStart {
    private const val LEAVE = "android.permission.WRITE_SECURE_SETTINGS"
    private const val KEY = "enabled_accessibility_services"

    /** Goes up when it is switched on or off: Settings shows it afresh. */
    var changes by mutableIntStateOf(0)
        private set

    /** Its page in Settings › This TV. */
    var screenOpen by mutableStateOf(false)

    /** Only Fire TV: the watcher knows Amazon's home screen, no other. */
    fun fireTv(context: Context): Boolean = context.packageManager.hasSystemFeature("amazon.hardware.fire_tv")

    /** Switched on in the TV's settings. */
    fun on(context: Context): Boolean = Launcher.isHome(context)

    /** Whether KueTV has the leave to switch it on and off itself. */
    fun canSwitch(context: Context): Boolean = context.checkSelfPermission(LEAVE) == PackageManager.PERMISSION_GRANTED

    /** Whether ADB debugging is on in the TV's Developer options. */
    fun debuggingOn(context: Context): Boolean =
        runCatching { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.ADB_ENABLED, 0) == 1 }.getOrDefault(false)

    private fun mine(context: Context) = context.packageName + "/" + HomeGuard::class.java.name

    /** The setting's new value: the others as they were, with the watcher added or taken out. */
    internal fun switched(now: String, mine: String, on: Boolean): String {
        val others = now.split(':').filter { it.isNotBlank() && !it.equals(mine, ignoreCase = true) && !it.equals(mine.substringBefore('/') + "/.HomeGuard", ignoreCase = true) }
        return (if (on) others + mine else others).joinToString(":")
    }

    /** Switches the watcher on or off with the leave already given. True when it is now as asked. */
    fun set(context: Context, on: Boolean): Boolean {
        if (!canSwitch(context)) return false
        val cr = context.contentResolver
        val ok = runCatching {
            val now = android.provider.Settings.Secure.getString(cr, KEY).orEmpty()
            android.provider.Settings.Secure.putString(cr, KEY, switched(now, mine(context), on))
            if (on) android.provider.Settings.Secure.putString(cr, "accessibility_enabled", "1")
        }.onFailure { Report.note("Starting up", "couldn't switch " + (if (on) "on" else "off") + ": " + it.javaClass.simpleName + " " + (it.message ?: "")) }.isSuccess
        val done = ok && on(context) == on
        Report.note("Starting up", "open KueTV when the TV switches on: " + (if (done) (if (on) "on" else "off") else "still " + if (on(context)) "on" else "off"))
        changes++
        return done
    }

    /**
     * Asks the TV's own ADB debugging for the leave, then switches the watcher on. The TV shows "Allow USB debugging?"
     * the first time; the connection waits up to 2 minutes for it. Off the screen's thread. The answer: whether it
     * worked, and what to tell the viewer.
     */
    fun getLeave(context: Context): Pair<Boolean, String> {
        if (canSwitch(context)) return set(context, true) to if (on(context)) "Switched on." else "It wouldn't switch on."
        if (!debuggingOn(context)) return false to "ADB debugging is off. Do step 1 first."
        val result = runCatching {
            val dir = File(context.filesDir, "adb")
            val priv = File(dir, "adbkey")
            val pub = File(dir, "adbkey.pub")
            if (!priv.exists() || !pub.exists()) dadb.AdbKeyPair.generate(priv, pub)
            val keys = dadb.AdbKeyPair.read(priv, pub)
            dadb.Dadb.create("127.0.0.1", 5555, keys, connectTimeout = 10_000, socketTimeout = 120_000).use { adb ->
                val grant = adb.shell("pm grant " + context.packageName + " " + LEAVE)
                Report.note("Starting up", "leave asked of the TV: answer " + grant.exitCode + " " + grant.allOutput.trim().take(120))
                if (grant.exitCode != 0) return@runCatching false to "The TV said no: " + grant.allOutput.trim().take(120)
                // Switched on through the same connection too, in case the leave only reaches KueTV after a restart.
                val now = android.provider.Settings.Secure.getString(context.contentResolver, KEY).orEmpty()
                adb.shell("settings put secure " + KEY + " '" + switched(now, mine(context), true) + "'")
                adb.shell("settings put secure accessibility_enabled 1")
                true to ""
            }
        }.getOrElse {
            Report.note("Starting up", "the TV's debugging connection: " + it.javaClass.simpleName + " " + (it.message ?: ""))
            val why = (it.message ?: "").lowercase()
            return false to when {
                it is java.net.ConnectException || "refused" in why -> "The TV's debugging connection didn't answer. Check ADB debugging is on, then try again."
                it is java.net.SocketTimeoutException || "timed out" in why -> "No Allow on the TV in time. Try again, and press Allow when the TV asks."
                else -> "It didn't work: " + it.javaClass.simpleName + ". Try again, and press Allow when the TV asks."
            }
        }
        if (!result.first) return result
        Thread.sleep(1_500)
        changes++
        val done = on(context)
        Report.note("Starting up", "after the leave: " + if (done) "on" else "not on yet")
        return done to if (done) "Switched on. KueTV now comes up when the TV switches on. ADB debugging can be turned off again." else
            "The TV gave the leave, but it isn't on yet. Switch the TV off and on, then look here again."
    }
}
