// v2026.12.31
package art.kquinn.kuephotos

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import java.io.File
import java.util.zip.ZipInputStream
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The same in every Kue app, bar its package name.
 *
 * Making an update quick to put on, and putting it on without being asked:
 * - the update is written into Android's installer as soon as it has downloaded, out of sight, so pressing Install only
 *   has to say "go" (on the TV that writing took 2 to 6 seconds with nothing happening);
 * - only this device's own half of the app is downloaded (TVs and phones use different chips: the whole app carries the
 *   parts for both);
 * - it goes on together with a list of what the app runs ([fetchList]), so that Android has the app's code ready to
 *   run. Without one it is worked out piece by piece as the app is used, which is slow after every update;
 * - an update still coming down when the app is left is seen through ([KueUpdateJob]);
 * - on a phone that allows it, the update goes on by itself a while after the app is left ([left]);
 * - an app that isn't opened looks for a new version about once a day all the same ([daily]).
 */
object KueUpdate {
    private fun prefs(context: Context) = context.getSharedPreferences("kue-update", Context.MODE_PRIVATE)

    /** The kind of chip this app's parts were put on for: "arm64-v8a" or "armeabi-v7a". Null when it can't be told. */
    fun chip(context: Context): String? =
        when (File(context.applicationInfo.nativeLibraryDir ?: "").name) {
            "arm64" -> "arm64-v8a"
            "arm" -> "armeabi-v7a"
            else -> Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
        }

    /** The download of only this device's half of the app (".../KueTV.apk" gives ".../KueTV-armeabi-v7a.apk"). */
    fun ownHalf(context: Context, whole: String): String? =
        chip(context)?.let { whole.removeSuffix(".apk") + "-" + it + ".apk" }

    /**
     * Fetches the list of what build [build] runs, which is beside the app at [whole] on the download (".../KueTV.dm"
     * by ".../KueTV.apk"). Null when it can't be had or is no use here: the update goes on without it, as it always
     * can. Call off the main thread.
     */
    fun fetchList(context: Context, http: OkHttpClient, whole: String, build: Int): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        if (prefs(context).getString("listRefused", null) == Build.FINGERPRINT) return null
        return runCatching {
            val url = whole.removeSuffix(".apk") + ".dm"
            val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
            val list = http.newCall(request).execute().use { if (it.isSuccessful) it.body.bytes() else null }
            if (list == null || buildOf(list) != build) return null
            File(context.cacheDir, "update.dm").apply { writeBytes(list) }
        }
            .getOrNull()
    }

    /** The build that a list was made with, written inside it. */
    internal fun buildOf(list: ByteArray): Int? = runCatching {
        ZipInputStream(list.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "manifest.json" }
            "\"versionCode\":(\\d+)".toRegex().find(zip.readBytes().decodeToString())?.groupValues?.get(1)?.toInt()
        }
    }
        .getOrNull()

    /**
     * Writes [file] (build [build]) into Android's installer, not yet put on, with the [list] of what it runs if there
     * is one. Gives back true once it is there. A different build waiting there is taken out first. Call off the main
     * thread.
     */
    fun prepare(context: Context, file: File, build: Int, list: File? = null): Boolean {
        if (waiting(context) >= build) return true
        val installer = context.packageManager.packageInstaller
        dropWaiting(context)
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length() + (list?.length() ?: 0L))
                // Android 12 and later: no question when this app put the running version on itself.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                // Android knows the list for this app's by its name.
                for ((name, part) in listOf("base.apk" to file, "base.dm" to list)) {
                    if (part == null) continue
                    session.openWrite(name, 0, part.length()).use { out ->
                        part.inputStream().use { it.copyTo(out, 256 * 1024) }
                        session.fsync(out)
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
        prefs(context).edit().putInt("session", id).putInt("build", build).putBoolean("listed", list != null).apply()
        list?.delete()
        return true
    }

    /**
     * The build written into the installer and waiting to be put on; 0 when there is none (or Android has let it go).
     */
    fun waiting(context: Context): Int {
        val p = prefs(context)
        val id = p.getInt("session", -1)
        if (id < 0) return 0
        val there = runCatching { context.packageManager.packageInstaller.getSessionInfo(id) }.getOrNull()
        if (there == null) {
            p.edit().remove("session").remove("build").apply()
            return 0
        }
        return p.getInt("build", 0)
    }

    /**
     * Puts on the build waiting in the installer: Android asks (when it must) and answers [answer], the app's own
     * receiver, with a word that it went on [byItself]. False when nothing is waiting. Quick: the app is already there.
     */
    fun putOn(context: Context, answer: Class<*>, byItself: Boolean = false): Boolean {
        if (waiting(context) <= 0) return false
        val p = prefs(context)
        val id = p.getInt("session", -1)
        val flags =
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val said = Intent(context, answer).putExtra(BY_ITSELF, byItself).putExtra(LISTED, p.getBoolean("listed", false))
        val done = PendingIntent.getBroadcast(context, id, said, flags)
        context.packageManager.packageInstaller.openSession(id).use { it.commit(done.intentSender) }
        p.edit().remove("session").remove("build").apply()
        return true
    }

    /** Takes out an update written into the installer and not yet put on. */
    fun dropWaiting(context: Context) {
        val p = prefs(context)
        val id = p.getInt("session", -1)
        if (id >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(id) }
        p.edit().remove("session").remove("build").apply()
    }

    /** The newest version is the one running: anything this app left in the installer goes. */
    fun tidy(context: Context) {
        val installer = context.packageManager.packageInstaller
        runCatching { installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } } }
        prefs(context).edit().remove("session").remove("build").apply()
    }

    // Going on by itself
    //
    // An update closes the app and all it has open. So it doesn't go on the moment the app is left, when the app may
    // only have opened the camera or a list of files, or be wanted again in a moment. An alarm comes a while later, and
    // the update goes on then if nothing would be cut off by it.

    /** The alarm for the app having been left a while; it carries which look this is. */
    private const val LEFT = "left"

    /** Goes with the installer's answer: whether the update went on by itself. */
    private const val BY_ITSELF = "byItself"

    /** Goes with it too: whether the update had a list of what it runs. */
    private const val LISTED = "listed"

    /** The installer's words for an app that it can't take as it is. */
    private val REFUSED = setOf(PackageInstaller.STATUS_FAILURE, PackageInstaller.STATUS_FAILURE_INVALID)

    private const val A_WHILE_MS = 2 * 60_000L

    /** When the app has opened a page outside itself, as whoever is using it is expected back. */
    private const val EXPECTED_MS = 15 * 60_000L

    /** With something still going on, it is looked at again after this long, then after twice as long, and so on. */
    private const val AGAIN_MS = 15 * 60_000L
    private const val LOOKS = 7

    /** Nothing goes on with an alarm clock this near: it couldn't ring with the app closed. */
    private const val ALARM_MS = 10 * 60_000L

    /** Whether updates go on by themselves: a switch in Settings, on to start. */
    fun byItself(context: Context): Boolean = prefs(context).getBoolean("byItself", true)

    /** Switched off, the look once a day stops too. On again, it is back when the app is next left. */
    fun byItself(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("byItself", on).apply()
        if (!on) context.getSystemService(JobScheduler::class.java).cancel(DAILY)
    }

    /** Whether an update can go on by itself here. */
    fun quiet(context: Context): Boolean = whyAsked(context) == null

    /**
     * Why an update waits to be pressed here; null when it can go on by itself. Android 12 and later let an app put its
     * own update on without a question if it also put on the version running. A phone that asked all the same isn't
     * tried again until the next.
     */
    private fun whyAsked(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return "Android asks about it before Android 12"
        if (!byItself(context)) return "that is switched off in Settings"
        if (prefs(context).getInt("asked", 0) == BuildConfig.VERSION_CODE) return "this phone asked about it"
        val packages = context.packageManager
        if (!packages.canRequestPackageInstalls()) return "the phone hasn't been told that it may install apps"
        val from = runCatching { packages.getInstallSourceInfo(context.packageName).installingPackageName }.getOrNull()
        return if (from == context.packageName) null else "the version running was put on by " + (from ?: "hand")
    }

    /** How many text boxes on screen hold something typed. */
    @Volatile private var typing = 0

    /**
     * Goes with a text box holding [text]. Typed and not yet kept, it would be lost if the app were closed, so no
     * update goes on by itself while it is there.
     */
    @Composable
    fun Typing(text: String) {
        val before = remember { text }
        if (text != before)
            DisposableEffect(Unit) {
                typing++
                onDispose { typing-- }
            }
    }

    /** When the app last opened a page outside itself; 0 for never. */
    @Volatile private var sentOutAt = 0L

    /** The app is opening [page]: a website, a map, the phone's settings. Not counted: one of its own, or a Kue app. */
    fun opens(page: Intent) {
        if (page.component?.packageName.orEmpty().startsWith("art.kquinn.")) return
        sentOutAt = SystemClock.elapsedRealtime()
    }

    /** Whether any of the app's screens is open. Told most of a second after the last one goes. */
    fun isOpen(): Boolean = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** False from [opened] until [left]. */
    @Volatile private var isLeft = true

    /** Left only in that the screen went off over it: the app is what shows when that comes on again. */
    @Volatile private var isUnderneath = false

    /** Left for a page that it opened: whoever is using it is expected back. */
    @Volatile private var isExpected = false

    /** The app is in front. */
    fun opened() {
        isLeft = false
    }

    /**
     * The app has been left: what is waiting goes on in a while, through [receiver], and what is still coming down
     * ([fetching]) is seen through by [job]. Both are the app's own.
     */
    fun left(context: Context, receiver: Class<*>, job: Class<out JobService>, fetching: Boolean) {
        isUnderneath = !context.getSystemService(PowerManager::class.java).isInteractive
        isExpected = sentOutAt > 0 && SystemClock.elapsedRealtime() - sentOutAt < 30_000
        isLeft = true
        unseen(context, false)
        if (fetching) seeThrough(context, job)
        goesOnLater(context, receiver)
    }

    /** An update has come down. If the app was left meanwhile, it goes on in a while. */
    fun fetched(context: Context, receiver: Class<*>) {
        if (isLeft) goesOnLater(context, receiver)
    }

    private fun goesOnLater(context: Context, receiver: Class<*>) {
        if (waiting(context) <= 0) return
        context.getSystemService(AlarmManager::class.java).cancel(alarm(context, receiver, 1))
        if (isUnderneath || typing > 0) return
        lookAfter(if (isExpected) EXPECTED_MS else A_WHILE_MS, context, receiver, 1)
    }

    /** The number of the job below, far above those that Android's own libraries count up from nothing. */
    private const val JOB = 2_000_000_001

    /** An update is coming down. If the app has been left, [job] sees it through. */
    fun seeThrough(context: Context, job: Class<out JobService>) {
        if (!isLeft || KueUpdateJob.isOn) return
        fun plain() = JobInfo.Builder(JOB, ComponentName(context, job)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        val jobs = context.getSystemService(JobScheduler::class.java)
        runCatching {
            // At once where Android can and will, else when its turn comes.
            val atOnce =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    jobs.schedule(plain().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
            if (!atOnce) jobs.schedule(plain().build())
        }
    }

    /** The number of the job that looks for a new version about once a day. */
    internal const val DAILY = 2_000_000_002

    private const val DAY_MS = 24 * 60 * 60_000L

    /**
     * Has [job] look for a new version about once a day, on Wi-Fi, whether or not the app is opened. Not where an
     * update has to be pressed anyway. Android keeps this up through a restart of the phone.
     */
    fun daily(context: Context, job: Class<out JobService>) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (!quiet(context)) return jobs.cancel(DAILY)
        // Set going once: again would start the day afresh each time.
        if (jobs.getPendingJob(DAILY) != null) return
        val once =
            JobInfo.Builder(DAILY, ComponentName(context, job))
                .setPeriodic(DAY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPersisted(true)
        runCatching { jobs.schedule(once.build()) }
    }

    /** Whether the update came of the look once a day, with nobody using the app: its notice makes no sound. */
    fun unseen(context: Context): Boolean = prefs(context).getBoolean("unseen", false)

    internal fun unseen(context: Context, on: Boolean) = prefs(context).edit().putBoolean("unseen", on).apply()

    private fun alarm(context: Context, receiver: Class<*>, look: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, receiver).setAction(LEFT).putExtra(LEFT, look),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun lookAfter(ms: Long, context: Context, receiver: Class<*>, look: Int) =
        context
            .getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + ms,
                alarm(context, receiver, look),
            )

    /**
     * For the app's own [receiver]: sees to [intent] if it is about an update going on by itself, and says whether it
     * was. [busy] is what the app is in the middle of, null when nothing; [note] writes in its report.
     */
    fun heard(
        receiver: BroadcastReceiver,
        context: Context,
        intent: Intent,
        busy: () -> String?,
        note: (String) -> Unit,
    ): Boolean {
        val app = context.applicationContext
        if (intent.action == LEFT) {
            val until = receiver.goAsync()
            Thread {
                runCatching { look(app, receiver.javaClass, intent.getIntExtra(LEFT, 1), busy, note) }
                    .onFailure { note("couldn't go on by itself: " + it.message) }
                until.finish()
            }
                .start()
            return true
        }
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, 0)
        // Lest it was the list that wouldn't do, the next goes on without one.
        if (status in REFUSED && intent.getBooleanExtra(LISTED, false))
            prefs(app).edit().putString("listRefused", Build.FINGERPRINT).apply()
        val asks = status == PackageInstaller.STATUS_PENDING_USER_ACTION
        if (!asks || !intent.getBooleanExtra(BY_ITSELF, false)) return false
        // Nobody pressed anything, so the question isn't put over what is on screen. The app offers the update instead.
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0)
        runCatching { app.packageManager.packageInstaller.abandonSession(session) }
        prefs(app).edit().putInt("asked", BuildConfig.VERSION_CODE).apply()
        note("waits for Update to be pressed: this phone asks about it")
        return true
    }

    /** A while after the app was left: what is waiting goes on, or is looked at again later. */
    internal fun look(
        context: Context,
        receiver: Class<*>,
        look: Int,
        busy: () -> String?,
        note: (String) -> Unit,
    ) {
        // Open again, it is left again too, and this starts afresh.
        if (isOpen() || waiting(context) <= 0) return
        val asked = whyAsked(context)
        if (asked != null) {
            // Said once for each update.
            val said = waiting(context).toString() + " " + asked
            if (prefs(context).getString("said", null) != said) note("waits for Update to be pressed: $asked")
            prefs(context).edit().putString("said", said).apply()
            return
        }
        val why = busy() ?: cutOff(context)
        if (why == null) {
            note("goes on now, by itself")
            putOn(context, receiver, byItself = true)
        } else {
            note("not gone on yet: $why")
            if (look < LOOKS) lookAfter(AGAIN_MS shl (look - 1), context, receiver, look + 1)
        }
    }

    /** What closing the app would cut off, as far as Android can tell; null when nothing. */
    private fun cutOff(context: Context): String? {
        val rings = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime ?: 0L
        return when {
            typing > 0 -> "something typed isn't kept yet"
            hasOthersOver(context) -> "it has another app's page open"
            context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL -> "a call is on"
            atWork(context) -> "it is still at work"
            rings - System.currentTimeMillis() in 0..ALARM_MS -> "an alarm is about to ring"
            else -> null
        }
    }

    /**
     * Whether the camera, a list of files or a sign-in is over the app's own page, which waits for what comes of it.
     */
    private fun hasOthersOver(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).appTasks.any { task ->
            val top = runCatching { task.taskInfo?.topActivity }.getOrNull()
            top != null && top.packageName != context.packageName
        }

    /** Whether the app is doing something that Android keeps it going for. It is told of its own services only. */
    @Suppress("DEPRECATION")
    private fun atWork(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE).any {
            it.foreground && it.uid == Process.myUid()
        }
}

/**
 * Sees an update's download through after the app has been left, and looks for a new version once a day. Android 15
 * cuts an app off from the internet a few seconds after it is left, and any Android may close it, but neither while it
 * has a job on. Each app has its own.
 */
abstract class KueUpdateJob : JobService() {
    /** Waits for the download that is going on, and begins it again if that was cut off. Not on the main thread. */
    abstract fun fetch()

    /** Looks for a new version and fetches it, to go on in a while. Not on the main thread. */
    abstract fun look()

    override fun onStartJob(job: JobParameters): Boolean {
        isOn = true
        val daily = job.jobId == KueUpdate.DAILY
        if (daily && !KueUpdate.isOpen()) KueUpdate.unseen(this, true)
        Thread {
            runCatching { if (daily) look() else fetch() }
            isOn = false
            jobFinished(job, false)
        }
            .start()
        return true
    }

    /** Stopped by Android, as with the internet gone: it is begun again later. */
    override fun onStopJob(job: JobParameters): Boolean {
        isOn = false
        return true
    }

    companion object {
        @Volatile
        var isOn = false
            private set
    }
}
