package art.kquinn.kuetv

import android.app.Application
import android.os.Build
import de.blinkt.openvpn.core.ICSOpenVPNApplication
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * KueTV's app as a whole. It is the VPN engine's own start-up (which sets up its notices, and the link
 * from the VPN, running in a process of its own, to KueTV's screens), plus one thing of KueTV's: if any
 * part of the app stops with an error, in either process, what went wrong is written into the Report
 * before Android closes it, so it can be sent and the cause found.
 */
class KueApp : ICSOpenVPNApplication() {
    override fun onCreate() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(thread, error) }
            previous?.uncaughtException(thread, error)
        }
        super.onCreate()
        // Straight after an update KueTV handed over: open it before anything else (Kevin, 25 November 2026).
        runCatching {
            if (Report.file == null) Report.keepIn(java.io.File(filesDir, "report.txt"))
            // Only KueTV's own process (the VPN runs in a second one, which starts this too).
            val main = android.os.Build.VERSION.SDK_INT < 28 || android.app.Application.getProcessName() == packageName
            if (main) Reopen.onStart(this)
            // Why KueTV last closed, when Android closed it (a crash in the phone or TV's own parts leaves no error of
            // KueTV's to write): said once in the Report (Kevin, 17 December 2026: films crashing the app).
            if (main) LastExit.note(this)
            // On the TV: answer the phone (Play on the TV, sleep) from the moment KueTV runs.
            if (main && isTv(this)) TvRemote.start(this)
            // On the TV: KueTV opens when the TV comes on, heard here so it is heard even while the watcher is off.
            if (main && isTv(this)) HomeGuard.listenForScreen(this)
        }
        KueDns.load(this)
    }

    private var lastMemoryNote = 0L

    /**
     * Android saying the TV is short of memory. Android can close KueTV for this without any error of KueTV's, so
     * nothing else would be written: this line is what shows it happened.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastMemoryNote < 30_000) return
        lastMemoryNote = now
        val words = when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "KueTV is next to be closed"
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "KueTV is in the list to be closed"
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "KueTV is behind other apps"
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "very short while KueTV is in front"
            else -> "short while KueTV is in front"
        }
        runCatching { Report.note("Memory", "the TV is short of memory ($words, level $level); " + Memory.line(this)) }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { Report.note("Memory", "the TV is out of memory; " + Memory.line(this)) }
    }

    private fun writeCrash(thread: Thread, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            .lines().filter { it.isNotBlank() }.take(40)
        val process = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Application.getProcessName() else "?"
        val stamp = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date())
        // Straight to the file: in the VPN's own process the Report has not been started.
        val lines = listOf("$stamp  Crash: KueTV stopped (process $process, thread ${thread.name})") +
            trace.map { "$stamp  Crash: " + Report.clean(it) }
        File(filesDir, "report.txt").appendText(lines.joinToString("") { it + "\n" })
    }
}

/** The TV's memory in a line: how much is free, of how much, and how much KueTV itself is using. */
object Memory {
    fun line(context: android.content.Context): String {
        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        val mine = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
        val native = android.os.Debug.getNativeHeapAllocatedSize() / 1_048_576
        return "free " + info.availMem / 1_048_576 + " MB of " + info.totalMem / 1_048_576 + " MB" +
            (if (info.lowMemory) " (Android counts this as low)" else "") +
            "; KueTV using " + mine + " MB, plus " + native + " MB for video and sound, allowed " + rt.maxMemory() / 1_048_576 + " MB"
    }
}

/** Why Android last closed KueTV, written into the Report once, where Android keeps it (Android 11 and later). */
object LastExit {
    /**
     * Every close Android recorded since the last time KueTV looked, for each of KueTV's processes, with its reason
     * whatever it is (version 2, 17 December 2026: version 1 said nothing for reasons it had no words for, so the
     * crash on playing a torrent left no line). A crash in the device's own parts also gives the names of the parts
     * it was in, read from Android's crash record.
     */
    fun note(context: android.content.Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching {
            val am = context.getSystemService(android.app.ActivityManager::class.java) ?: return
            val prefs = context.getSharedPreferences("lastExit", android.content.Context.MODE_PRIVATE)
            // A new mark, so the closes version 1 passed over (the torrent crashes) are told once now.
            val seen = prefs.getLong("seen2", 0L)
            val all = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            val fresh = all.filter { it.timestamp > seen }.sortedBy { it.timestamp }
            all.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("seen2", it).apply() }
            var crashed = false
            for (last in fresh) {
                val crash = last.reason == android.app.ApplicationExitInfo.REASON_CRASH || last.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
                if (crash) crashed = true
                val at = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date(last.timestamp))
                val part = if (last.processName == context.packageName) "KueTV" else "KueTV's " + last.processName.substringAfter(':') + " part"
                val extra = buildList {
                    last.description?.takeIf { it.isNotBlank() }?.let { add(Report.clean(it).take(160)) }
                    if (last.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE || last.reason == android.app.ApplicationExitInfo.REASON_SIGNALED) add("signal " + last.status + signalName(last.status))
                    else if (last.reason == android.app.ApplicationExitInfo.REASON_EXIT_SELF) add("code " + last.status)
                    add("using " + last.pss / 1024 + " MB")
                }.joinToString(" · ")
                Report.note("App", "$part last closed at $at by Android: " + why(last.reason) + " ($extra)")
                if (last.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE || last.reason == android.app.ApplicationExitInfo.REASON_ANR) where(last)?.let { Report.note("App", "where: $it") }
            }
            if (crashed) PictureProfile.afterCrash(context)
        }.onFailure { Report.note("App", "couldn't read why Android last closed KueTV: " + it.javaClass.simpleName) }
    }

    /** Android's reason, in words; ones without words given by number, so none is left out. */
    fun why(reason: Int): String = when (reason) {
        android.app.ApplicationExitInfo.REASON_CRASH -> "an error in KueTV"
        android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "a crash in the device's own parts (native)"
        android.app.ApplicationExitInfo.REASON_ANR -> "it stopped answering"
        android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "the device was short of memory"
        android.app.ApplicationExitInfo.REASON_SIGNALED -> "a signal"
        android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "it was closed by hand"
        android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "it was stopped by hand"
        android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "it closed itself"
        android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "it failed to start"
        android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
        android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "it used too much of the device"
        android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "something it depends on closed"
        android.app.ApplicationExitInfo.REASON_OTHER -> "another reason Android didn't name"
        android.app.ApplicationExitInfo.REASON_FREEZER -> "it was frozen in the background"
        android.app.ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "the app was switched off or on"
        android.app.ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "an update"
        android.app.ApplicationExitInfo.REASON_UNKNOWN -> "no reason recorded"
        else -> "reason number $reason"
    }

    private fun signalName(n: Int): String = when (n) {
        4 -> " (SIGILL)"; 6 -> " (SIGABRT)"; 7 -> " (SIGBUS)"; 9 -> " (SIGKILL)"; 11 -> " (SIGSEGV)"; 15 -> " (SIGTERM)"
        else -> ""
    }

    /** The parts named in Android's record of a native crash or a freeze: the program pieces it was in, first ones first. */
    private fun where(last: android.app.ApplicationExitInfo): String? {
        if (Build.VERSION.SDK_INT < 31) return null
        val bytes = runCatching { last.traceInputStream?.use { it.readNBytesCompat(512 * 1024) } }.getOrNull() ?: return null
        return names(bytes).take(10).joinToString(" < ").ifEmpty { null }
    }

    private fun java.io.InputStream.readNBytesCompat(most: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < most) {
            val n = read(buf, 0, minOf(buf.size, most - out.size()))
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Readable names in the record (it is mostly numbers): program pieces (.so) and the functions in them, in order, each once. Public for the tests. */
    fun names(bytes: ByteArray): List<String> {
        val found = LinkedHashSet<String>()
        val run = StringBuilder()
        fun end() {
            val t = run.toString().trim()
            run.setLength(0)
            if (t.length < 4) return
            val piece = t.substringAfterLast('/')
            if (t.contains(".so") || t.contains("::") || t.startsWith("Java_") || t.startsWith("at ")) found += piece.take(120)
        }
        for (b in bytes) {
            val c = b.toInt() and 0xff
            if (c in 32..126) run.append(c.toChar()) else end()
        }
        end()
        return found.toList()
    }
}
