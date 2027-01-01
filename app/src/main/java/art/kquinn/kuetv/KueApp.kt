// v2026.12.29.2
package art.kquinn.kuetv

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import de.blinkt.openvpn.core.ICSOpenVPNApplication
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * KueTV's app as a whole. It is the VPN engine's own start-up (which sets up its notices, and the link from the VPN,
 * running in a process of its own, to KueTV's screens), plus one thing of KueTV's: if any part of the app stops with an
 * error, in either process, what went wrong is written into the Report before Android closes it, so it can be sent and
 * the cause found.
 */
class KueApp : ICSOpenVPNApplication() {
    override fun onCreate() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(thread, error) }
            previous?.uncaughtException(thread, error)
        }
        super.onCreate()
        // Only KueTV's own process (the VPN runs in a second one, which starts this too).
        val main = Build.VERSION.SDK_INT < 28 || Application.getProcessName() == packageName
        if (main) Thread { runCatching { readSettings() } }.start()
        // The key to what is kept locked: the first screen needs it, and the device takes a moment to give it.
        if (main) Thread { runCatching { Safe.ready(this) } }.start()
        // Straight after an update KueTV handed over: open it before anything else.
        runCatching {
            if (Report.file == null) Report.keepIn(File(filesDir, "report.txt"))
            if (main) Reopen.onStart(this)
            if (main) PhoneSetup.app = this
            // Why KueTV last closed, when Android closed it (a crash in the phone or TV's own parts leaves no error of
            // KueTV's to write): said once in the Report.
            if (main) LastExit.note(this)
            // On the TV: answer the phone (Play on the TV, sleep) from the moment KueTV runs.
            if (main && isTv(this)) TvRemote.start(this)
            // On the TV: KueTV opens when the TV comes on, heard here so it is heard even while the watcher is off.
            if (main && isTv(this)) HomeGuard.listenForScreen(this)
            // On the TV: KueTV keeps its place as the home screen, where it has it.
            if (main && isTv(this)) TvHome.start(this)
            // On the TV: its code made ready, and updates put on, while the TV is off.
            if (main && isTv(this)) Prepared.listen(this)
            if (main && isTv(this)) Thread { runCatching { Prepared.onStart(this) } }.start()
            // On the TV: the Irish players go on through the phone, when that is on.
            if (main && isTv(this)) Thread { runCatching { PhoneLink.resume(this) } }.start()
        }
        KueDns.load(this)
        // Posters and photos in memory: a set amount for this device's size, whatever Android would let KueTV have.
        SingletonImageLoader.setSafe { c ->
            val room = InHand.most(this).toLong().coerceAtMost(64L * 1_048_576)
            ImageLoader.Builder(c).memoryCache { MemoryCache.Builder().maxSizeBytes(room).build() }.build()
        }
        if (main) Thread { runCatching { readyAhead() } }.start()
    }

    /**
     * What loads the pictures, and the player library's own parts: the first screen has a picture and a small TV on it,
     * and would stand still while each was made ready.
     */
    @OptIn(UnstableApi::class)
    private fun readyAhead() {
        SingletonImageLoader.get(this)
        ExoPlayer.Builder(this)
        DefaultTrackSelector(this)
        DefaultMediaSourceFactory(this)
    }

    /**
     * Every settings file, read in side by side while the first screen is still being put together: it asks for a dozen
     * and more, and waited for each in turn.
     */
    private fun readSettings() {
        val files = File(applicationInfo.dataDir, "shared_prefs").list().orEmpty()
        files.filter { it.endsWith(".xml") }.forEach { getSharedPreferences(it.removeSuffix(".xml"), MODE_PRIVATE) }
    }

    private var lastMemoryNote = 0L

    /**
     * Android saying the TV is short of memory. Android can close KueTV for this without any error of KueTV's, so
     * nothing else would be written: this line is what shows it happened.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            return
        val now = SystemClock.uptimeMillis()
        if (now - lastMemoryNote < 30_000) return
        lastMemoryNote = now
        val words =
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "KueTV is next to be closed"
                level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "KueTV is in the list to be closed"
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "KueTV is behind other apps"
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "very short while KueTV is in front"
                else -> "short while KueTV is in front"
            }
        runCatching { Report.note("Memory", "the TV is short of memory ($words, level $level); " + Memory.line(this)) }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { Report.note("Memory", "the TV is out of memory; " + Memory.line(this)) }
    }

    private fun writeCrash(thread: Thread, error: Throwable) {
        val trace =
            StringWriter()
                .also { error.printStackTrace(PrintWriter(it)) }
                .toString()
                .lines()
                .filter { it.isNotBlank() }
                .take(40)
        val process = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Application.getProcessName() else "?"
        val stamp = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date())
        // Straight to the file: in the VPN's own process the Report has not been started.
        val lines =
            listOf("$stamp  Crash: KueTV stopped (process $process, thread ${thread.name})") +
                trace.map { "$stamp  Crash: " + Report.clean(it) }
        File(filesDir, "report.txt").appendText(lines.joinToString("") { it + "\n" })
    }
}

/** The TV's memory in a line: how much is free, of how much, and how much KueTV itself is using. */
object Memory {
    fun line(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        val mine = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
        val native = Debug.getNativeHeapAllocatedSize() / 1_048_576
        return "free " +
            info.availMem / 1_048_576 +
            " MB of " +
            info.totalMem / 1_048_576 +
            " MB" +
            (if (info.lowMemory) " (Android counts this as low)" else "") +
            "; KueTV using " +
            mine +
            " MB, plus " +
            native +
            " MB for video and sound, allowed " +
            rt.maxMemory() / 1_048_576 +
            " MB"
    }
}

/** Why Android last closed KueTV, written into the Report once, where Android keeps it (Android 11 and later). */
object LastExit {
    /**
     * Every close Android recorded since the last time KueTV looked, for each of KueTV's processes, with its reason
     * whatever it is. A crash in the device's own parts also gives the names of the parts it was in, read from
     * Android's crash record.
     */
    fun note(context: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return
            val prefs = context.getSharedPreferences("lastExit", Context.MODE_PRIVATE)
            // The newest close already told of, so each is told once.
            val seen = prefs.getLong("seen2", 0L)
            val all = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            val fresh = all.filter { it.timestamp > seen }.sortedBy { it.timestamp }
            all.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("seen2", it).apply() }
            var crashed = false
            for (last in fresh) {
                val crash =
                    last.reason == ApplicationExitInfo.REASON_CRASH ||
                        last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                val record = if (crash || last.reason == ApplicationExitInfo.REASON_ANR) recordOf(last) else null
                val full = crash && outOfMemory(record, Report.all())
                if (crash && !full) crashed = true
                val at = SimpleDateFormat("d MMM HH:mm:ss", Locale.UK).format(Date(last.timestamp))
                val part =
                    if (last.processName == context.packageName) "KueTV"
                    else "KueTV's " + last.processName.substringAfter(':') + " part"
                val extra = buildList {
                    last.description?.takeIf { it.isNotBlank() }?.let { add(Report.clean(it).take(160)) }
                    if (
                        last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                            last.reason == ApplicationExitInfo.REASON_SIGNALED
                    )
                        add("signal " + last.status + signalName(last.status))
                    else if (last.reason == ApplicationExitInfo.REASON_EXIT_SELF) add("code " + last.status)
                    add("using " + last.pss / 1024 + " MB")
                }
                    .joinToString(" · ")
                Report.note("App", "$part last closed at $at by Android: " + why(last.reason) + " ($extra)")
                if (full) Report.note("App", "KueTV had run out of the memory it is allowed")
                if (record != null)
                    names(record)
                        .take(10)
                        .ifEmpty { null }
                        ?.let {
                            Report.note("App", "where: " + it.joinToString(" < "))
                        }
            }
            if (crashed) PictureProfile.afterCrash(context) else PictureProfile.done(context)
        }
            .onFailure { Report.note("App", "couldn't read why Android last closed KueTV: " + it.javaClass.simpleName) }
    }

    /** Android's reason, in words; ones without words given by number, so none is left out. */
    fun why(reason: Int): String =
        when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "an error in KueTV"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "a crash in the device's own parts (native)"
            ApplicationExitInfo.REASON_ANR -> "it stopped answering"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "the device was short of memory"
            ApplicationExitInfo.REASON_SIGNALED -> "a signal"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "it was closed by hand"
            ApplicationExitInfo.REASON_USER_STOPPED -> "it was stopped by hand"
            ApplicationExitInfo.REASON_EXIT_SELF -> "it closed itself"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "it failed to start"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "it used too much of the device"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "something it depends on closed"
            ApplicationExitInfo.REASON_OTHER -> "another reason Android didn't name"
            ApplicationExitInfo.REASON_FREEZER -> "it was frozen in the background"
            ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "the app was switched off or on"
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "an update"
            ApplicationExitInfo.REASON_UNKNOWN -> "no reason recorded"
            else -> "reason number $reason"
        }

    private fun signalName(n: Int): String =
        when (n) {
            4 -> " (SIGILL)"
            6 -> " (SIGABRT)"
            7 -> " (SIGBUS)"
            9 -> " (SIGKILL)"
            11 -> " (SIGSEGV)"
            15 -> " (SIGTERM)"
            else -> ""
        }

    /** Android's record of a crash or a freeze: null when it kept none. */
    private fun recordOf(last: ApplicationExitInfo): ByteArray? =
        if (Build.VERSION.SDK_INT < 31) null
        else runCatching { last.traceInputStream?.use { it.readNBytesCompat(512 * 1024) } }.getOrNull()

    /**
     * Whether a crash was KueTV running out of the memory it is allowed: named in Android's [record] of it, or in the
     * last of the report's [lines] before it. Public for the tests.
     */
    fun outOfMemory(record: ByteArray?, lines: List<String>): Boolean {
        val sign = "OutOfMemoryError"
        return record?.toString(Charsets.ISO_8859_1).orEmpty().contains(sign) || lines.takeLast(40).any { sign in it }
    }

    private fun InputStream.readNBytesCompat(most: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < most) {
            val n = read(buf, 0, minOf(buf.size, most - out.size()))
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * Readable names in the record (it is mostly numbers): program pieces (.so) and the functions in them, in order,
     * each once. Public for the tests.
     */
    fun names(bytes: ByteArray): List<String> {
        val found = LinkedHashSet<String>()
        val run = StringBuilder()
        fun end() {
            val t = run.toString().trim()
            run.setLength(0)
            if (t.length < 4) return
            val piece = t.substringAfterLast('/')
            if (t.contains(".so") || t.contains("::") || t.startsWith("Java_") || t.startsWith("at "))
                found += piece.take(120)
        }
        for (b in bytes) {
            val c = b.toInt() and 0xff
            if (c in 32..126) run.append(c.toChar()) else end()
        }
        end()
        return found.toList()
    }
}
