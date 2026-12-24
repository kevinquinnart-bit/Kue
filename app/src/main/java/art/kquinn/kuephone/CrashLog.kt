// v2026.12.24
package art.kquinn.kuephone

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Why KuePhone closed. Two records go into the report, so the cause is read, not guessed: a crash inside KuePhone, with
 * what went wrong, written the moment it happens and reported at the next start; and every time Android ended KuePhone,
 * from Android's own record (Android 11 and newer), with when, why (crash, freeze, low memory, an update going on,
 * stopped by the phone…), whether KuePhone was showing or in the background, and how much memory it held.
 */
object CrashLog {
    @Volatile private var installed = false

    /**
     * The last crash's words when it happened in the last 10 minutes; shown before the home screen until "Carry on".
     */
    var recent by mutableStateOf<String?>(null)

    fun install(context: Context) {
        val app = context.applicationContext
        val file = File(app.filesDir, "last-crash.txt")
        if (file.exists()) {
            runCatching {
                if (System.currentTimeMillis() - file.lastModified() < 10 * 60_000L) recent = file.readText()
            }
            runCatching {
                Report.note("KuePhone crashed last time: " + file.readText().lines().take(18).joinToString(" | "))
                file.renameTo(File(app.filesDir, "last-crash-seen.txt"))
            }
        }
        Report.note("KuePhone started (" + BuildConfig.VERSION_NAME + ")")
        Thread { exits(app) }.apply { isDaemon = true }.start()
        if (installed) return
        installed = true
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val trace = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
                file.writeText(
                    SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date()) +
                        " · KuePhone " +
                        BuildConfig.VERSION_NAME +
                        " · " +
                        thread.name +
                        "\n" +
                        trace.lines().take(40).joinToString("\n")
                )
            }
            before?.uncaughtException(thread, e)
        }
    }

    /** Android's reasons, by its own numbers (so older and newer Androids read the same). */
    fun reason(n: Int): String =
        when (n) {
            1 -> "KuePhone closed itself"
            2 -> "stopped by a signal"
            3 -> "the phone was short of memory"
            4 -> "a crash"
            5 -> "a crash in Android's own code"
            6 -> "it froze (not responding)"
            7 -> "it couldn't start"
            8 -> "a permission was changed"
            9 -> "it used too much of the phone"
            10 -> "stopped by you (force stop or swiped away)"
            11 -> "the phone's user was switched off"
            12 -> "something it needed stopped"
            13 -> "another reason Android didn't name"
            14 -> "frozen by the phone to save power"
            15 -> "KuePhone was switched off or changed"
            16 -> "an update went on"
            else -> "a reason Android didn't say ($n)"
        }

    /** Whether KuePhone was on the screen or in the background, from Android's number for it. */
    fun place(importance: Int): String =
        when {
            importance <= 100 -> "showing"
            importance <= 200 -> "visible"
            importance <= 325 -> "in the background, working"
            else -> "in the background"
        }

    /** Each ending not seen before, oldest first, at most 10. */
    private fun exits(app: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching {
            val prefs = app.getSharedPreferences("crashlog", Context.MODE_PRIVATE)
            val seen = prefs.getLong("exitSeen", 0L)
            val am = app.getSystemService(ActivityManager::class.java)
            val list =
                am.getHistoricalProcessExitReasons(app.packageName, 0, 32)
                    .filter { it.timestamp > seen }
                    .sortedBy { it.timestamp }
            if (list.isEmpty()) {
                Report.note("Android's record: no new endings since the last look")
                return
            }
            for (x in list.takeLast(10)) {
                Report.note(
                    "Android ended KuePhone at " +
                        SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date(x.timestamp)) +
                        ": " +
                        reason(x.reason) +
                        " · " +
                        place(x.importance) +
                        " · memory " +
                        (x.pss / 1024) +
                        " MB" +
                        (x.description?.takeIf { it.isNotBlank() }?.let { " · Android says: $it" } ?: "")
                )
            }
            prefs.edit().putLong("exitSeen", list.last().timestamp).apply()
        }
            .onFailure { Report.note("Android's record couldn't be read: " + it.message) }
    }
}
