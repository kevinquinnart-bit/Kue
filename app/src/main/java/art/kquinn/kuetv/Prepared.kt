// v2026.12.29
package art.kquinn.kuetv

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import okhttp3.CacheControl
import okhttp3.Request

/**
 * KueTV's code made ready to run, while the TV is off.
 *
 * Put on in the usual way, an app's code is worked out piece by piece as it runs, which is slow, and slowest just after
 * the app opens. Put on together with a list of what it runs (KueTV.dm, made with each build), Android works all that
 * out beforehand. KueTV is closed while it does, so this waits until the TV has been off for a while: an update that is
 * waiting goes on then, and one put on by hand is put on once more with its list.
 *
 * Android 12 and later let an app do this to itself without asking. A TV that asks all the same isn't tried again.
 */
object Prepared {
    const val LABEL = "Update while the TV is in standby"

    /** On the installer's answers to this, which nobody at the TV asked for: no question of its is shown. */
    const val QUIETLY = "quietly"

    /** The alarm for the TV having been off long enough. */
    const val DUE = "due"

    /** The alarms that only wake the TV up, for [keepAwake]. */
    const val WAKE = "wake"

    /** How long the TV has been off before anything is done: it may be switched straight back on. */
    private const val OFF_FOR_MS = 2 * 60_000L

    /** The longest the TV is kept awake for KueTV to hand the app over. */
    private const val AT_MOST_MS = 3 * 60_000L

    /** Nothing is begun with a recording this near. */
    private const val CLEAR_MS = 10 * 60_000L

    /** The storage it needs, as the app is written out a second time. */
    private const val ROOM = 600L * 1024 * 1024

    /** How much of the start of Android's own copy of the code is read, for the word on how it was made. */
    private const val HEAD = 64 * 1024

    /** Where Android keeps that copy, by the kind of chip. */
    private val CHIPS = listOf("arm", "arm64", "x86", "x86_64")

    /** When the TV is woken while the app is put on, in seconds from the start. */
    private val WAKE_AFTER_S = listOf(4, 8, 15, 30, 60)

    private fun prefs(context: Context) = context.getSharedPreferences("prepared", Context.MODE_PRIVATE)

    /** Whether this can be done here: a TV, with Android 12 or later. A phone does it by itself while it charges. */
    fun suits(context: Context): Boolean = isTv(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun on(context: Context): Boolean = prefs(context).getBoolean("on", true)

    fun on(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("on", on).apply()
        Choices.touch()
    }

    /** How Android holds KueTV's code, in its own word; null when it can't be told. */
    private fun state(context: Context): String? = runCatching {
        // Android lets an app read these, but not list what is there.
        CHIPS.map { File(File(context.applicationInfo.sourceDir).parentFile, "oat/$it/base.odex") }
            .firstOrNull { it.exists() }
            ?.inputStream()
            ?.use { input -> ByteArray(HEAD).let { stateIn(it.copyOf(input.read(it).coerceAtLeast(0))) } }
    }
        .getOrNull()

    /**
     * The word Android keeps with an app's code on how it was made: "speed-profile" when from a list, "verify" bare.
     */
    internal fun stateIn(head: ByteArray): String? =
        String(head, Charsets.ISO_8859_1)
            .substringAfter("compiler-filter\u0000", "")
            .substringBefore('\u0000')
            .ifEmpty { null }

    internal fun isReady(state: String?): Boolean =
        state != null && (state.startsWith("speed") || state.startsWith("everything"))

    private fun folder(context: Context) = File(context.filesDir, "prepared").apply { mkdirs() }

    private fun list(context: Context, build: Int) = File(folder(context), "$build.dm")

    /** Fetches the list for [build], the one on the download now, if it will be of use. Call off the main thread. */
    fun fetchList(context: Context, build: Int) {
        if (!suits(context) || !on(context) || list(context, build).exists()) return
        if (build == BuildConfig.VERSION_CODE && isReady(state(context))) return
        runCatching {
            val request =
                Request.Builder()
                    .url(Updates.LIST_URL)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("User-Agent", Provider.USER_AGENT)
                    .build()
            val bytes =
                Provider.http.newCall(request).execute().use {
                    if (!it.isSuccessful) throw IOException("the download answered " + it.code)
                    it.body.bytes()
                }
            val inside = buildInside(bytes)
            if (inside != build) throw IOException("it is for build $inside")
            val part = File(folder(context), "part")
            part.writeBytes(bytes)
            if (!part.renameTo(list(context, build))) throw IOException("it couldn't be kept")
            val wanted = setOf(list(context, build).name, list(context, BuildConfig.VERSION_CODE).name)
            folder(context).listFiles().orEmpty().filter { it.name !in wanted }.forEach { it.delete() }
        }
            .onFailure { Report.note("Updates", "the list of what build $build runs couldn't be had: " + it.message) }
    }

    /** The build a list was made with, written inside it. */
    internal fun buildInside(list: ByteArray): Int? = runCatching {
        ZipInputStream(list.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }
                .first { it.name == "manifest.json" }
                .let { JsonParser.parseString(zip.readBytes().decodeToString()).asJsonObject["versionCode"].asInt }
        }
    }
        .getOrNull()

    /** Something to put on: [app] is build [build], and [list] what it runs, if that is here. */
    private class Job(val build: Int, val app: File, val list: File?) {
        override fun toString() = "$build" + if (list != null) " with its list" else ""
    }

    /** The update that is waiting, or the KueTV running once more, if its code isn't ready and its list is here. */
    private fun next(context: Context): Job? {
        val mine = BuildConfig.VERSION_CODE
        val here = { build: Int -> list(context, build).takeIf { it.exists() } }
        val waiting = Updates.downloaded(context)
        val job =
            when {
                waiting != null -> Job(waiting.first, waiting.second, here(waiting.first))
                isReady(state(context)) -> null
                else -> here(mine)?.let { Job(mine, File(context.applicationInfo.sourceDir), it) }
            }
        return job?.takeIf {
            // Each is tried once: what didn't work isn't gone at again every night.
            prefs(context).getString("tried", "") != it.toString() &&
                prefs(context).getString("asks", "") != Build.FINGERPRINT &&
                Updates.mayInstall(context) &&
                Storage.free(context) > ROOM
        }
    }

    private val main = Handler(Looper.getMainLooper())

    /** Hears the TV going off and coming on. Once, from KueTV's own process. */
    fun listen(app: Context) {
        if (!suits(app)) return
        val heard =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action != Intent.ACTION_SCREEN_OFF)
                        app.getSystemService(AlarmManager::class.java).cancel(asked(app, DUE, 0))
                    else if (on(app) && next(app) != null) alarm(app, DUE, 0, OFF_FOR_MS)
                }
            }
        val both = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(heard, both, Context.RECEIVER_EXPORTED)
        else app.registerReceiver(heard, both)
    }

    private fun asked(app: Context, what: String, number: Int): PendingIntent =
        PendingIntent.getBroadcast(
            app,
            number,
            Intent(app, UpdateReceiver::class.java).setAction(what),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** An alarm rather than a wait: a TV that is off is soon asleep, and may close KueTV first. */
    private fun alarm(app: Context, what: String, number: Int, afterMs: Long) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        val kind = AlarmManager.ELAPSED_REALTIME_WAKEUP
        val at = SystemClock.elapsedRealtime() + afterMs
        runCatching { alarms.setExactAndAllowWhileIdle(kind, at, asked(app, what, number)) }
            // Without leave to be exact it comes some minutes late.
            .onFailure { alarms.setAndAllowWhileIdle(kind, at, asked(app, what, number)) }
    }

    /** The TV has been off long enough, unless it is on again. [done] is told when there is nothing more to do here. */
    fun due(context: Context, done: () -> Unit) {
        val app = context.applicationContext
        val awake =
            app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuetv:prepared")
        awake.acquire(AT_MOST_MS)
        Thread {
            val handedOver = runCatching { go(app) }.onFailure { failed(app, it.message.orEmpty()) }.getOrDefault(false)
            done()
            // Kept awake until Android closes KueTV to put it on.
            if (handedOver) SystemClock.sleep(AT_MOST_MS / 2)
            runCatching { awake.release() }
        }
            .start()
    }

    /** What KueTV is in the middle of that closing it would spoil; null when nothing. */
    fun busy(context: Context): String? {
        val now = System.currentTimeMillis()
        return when {
            Recordings.timedNow.isNotEmpty() || Recordings.recordingNow != null -> "recording"
            Recordings.copying != null -> "copying a recording to Google Drive"
            PhoneShare.sharing.isNotBlank() -> "lending a video to the TV"
            TimedStore.all(context).any {
                RecordOn.forHere(context, it.where) && it.startMs < now + CLEAR_MS && it.stopMs > now
            } -> "a recording is about to start"
            // One that comes back by itself when KueTV opens is no loss while a TV is off.
            Vpn.isOn && !(isTv(context) && Vpn.connectOnOpen(context)) -> "the VPN is on"
            else -> null
        }
    }

    private fun tvIsOn(context: Context) = context.getSystemService(PowerManager::class.java).isInteractive

    /** True once something has been handed to the installer. */
    private fun go(app: Context): Boolean {
        if (tvIsOn(app)) return false
        val job = next(app) ?: return false
        val why =
            busy(app)
                ?: if (app.getSystemService(AudioManager::class.java).isMusicActive) "something is playing" else null
        if (why != null) {
            Report.note("Updates", "the TV is off, but $why: build $job left for another time")
            return false
        }
        return put(app, job)
    }

    /**
     * Hands [job] to Android's installer, which closes KueTV, puts it on and starts it again. False when the TV has
     * been switched on meanwhile: it is left for the next time.
     */
    private fun put(app: Context, job: Job): Boolean {
        val installer = app.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                setSize(job.app.length() + (job.list?.length() ?: 0))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                // The list is known for this app's by its name.
                for ((name, file) in listOf("base.apk" to job.app, "base.dm" to job.list)) {
                    if (file == null) continue
                    session.openWrite(name, 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out, 256 * 1024) }
                        session.fsync(out)
                    }
                }
                if (tvIsOn(app)) {
                    session.abandon()
                    return false
                }
                Report.note("Updates", "the TV is off: putting on build $job")
                prefs(app)
                    .edit()
                    .putString("tried", job.toString())
                    .putLong("at", System.currentTimeMillis())
                    .putInt("from", BuildConfig.VERSION_CODE)
                    .commit()
                keepAwake(app)
                val answer = Intent(app, UpdateReceiver::class.java).putExtra(QUIETLY, true)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                session.commit(PendingIntent.getBroadcast(app, id, answer, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
        return true
    }

    /**
     * Wakes the TV a few times while the app is put on. KueTV is closed for it, so it can't keep the TV awake itself,
     * and a TV asleep halfway would have the rest of it still to do when it is next switched on.
     */
    private fun keepAwake(app: Context) {
        for (after in WAKE_AFTER_S) alarm(app, WAKE, after, after * 1_000L)
    }

    private fun failed(context: Context, why: String) {
        Report.note("Updates", "couldn't be put on while the TV is off: $why")
        prefs(context).edit().remove("at").apply()
    }

    /** The installer's answer. A question from it is taken back: nobody is there, and this isn't tried again. */
    fun answered(context: Context, status: Int, message: String, session: Int) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                runCatching { context.packageManager.packageInstaller.abandonSession(session) }
                prefs(context).edit().putString("asks", Build.FINGERPRINT).apply()
                failed(context, "this TV asks about it, so it is left to Install")
            }
            else -> {
                // Called off as the TV came on: its turn is still to come.
                if (tvIsOn(context)) prefs(context).edit().remove("tried").apply()
                failed(context, "status $status: $message")
            }
        }
    }

    /**
     * KueTV starting on a TV: how its code is held, for the report. Just put on while the TV was off, it goes back to
     * where it was, there for when the TV comes on. Call off the main thread.
     */
    fun onStart(context: Context) {
        val state = state(context)
        Report.note(
            "App",
            "its code is " +
                (if (isReady(state)) "ready beforehand" else "worked out as it runs") +
                " (" +
                (state ?: "Android doesn't say") +
                ")",
        )
        val p = prefs(context)
        val at = p.getLong("at", 0)
        if (at == 0L) return
        val changedAt = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        if (changedAt < at) return
        p.edit().remove("at").putBoolean("say", BuildConfig.VERSION_CODE > p.getInt("from", Int.MAX_VALUE)).apply()
        Report.note("Updates", "put on while the TV was off, in " + (changedAt - at) / 1000 + " s")
        main.post { HomeGuard.openAgain(context) }
    }

    /** KueTV on screen for the first time since an update went on by itself: says so. */
    fun say(context: Context) {
        if (!suits(context) || !prefs(context).getBoolean("say", false)) return
        if (!tvIsOn(context)) return
        prefs(context).edit().remove("say").apply()
        val app = context.applicationContext
        // Once the TV has a picture.
        main.postDelayed({ kueToast(app, "Updated to " + BuildConfig.VERSION_NAME + " while the TV was off.") }, 5_000)
    }
}
