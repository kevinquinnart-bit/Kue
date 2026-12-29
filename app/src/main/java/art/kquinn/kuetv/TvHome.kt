// v2026.12.29
package art.kquinn.kuetv

import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock

/**
 * KueTV as the TV's own home screen, for any Android TV or Google TV that allows it, not Fire TV. The TV then opens
 * KueTV itself whenever it starts and on the Home button, with nothing of KueTV's needing to be running first. Done
 * through the TV's own debugging, as "Switch on" is:
 * - KueTV's home-screen entry is switched on and set as the home screen;
 * - the TV's other home screens (Google TV's, and Google TV's stand-in for it) are switched off, and their names kept
 *   on the TV, so "Give back the TV's home screen" can switch exactly those on again. The TV's settings stay as they
 *   were (they are never switched off).
 *
 * It doesn't stay so by itself. Android switches a TV's home app on again whenever the store updates it, and that goes
 * before any other home screen. So KueTV remembers that it is meant to be the home screen ([wanted]) and looks whether
 * it is: when it starts, when it is opened, when the TV comes on or starts, when another app changes, and now and then.
 * Exit only lends the place, until the TV is next switched off or KueTV is opened.
 */
object TvHome {
    const val ALIAS = "art.kquinn.kuetv/art.kquinn.kuetv.TvHome"
    private const val KEPT = "kuetv_switched_off_homes"
    private const val HOMES =
        "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
    private const val WANTED = "home"
    private const val ASKED = "home-asked"
    private const val USED = "home-key-used"
    private const val DAY_MS = 24 * 60 * 60_000L

    /** One at a time: made the home screen, given back, lent, or looked at. */
    private val turn = ReentrantLock()
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Goes up each time the TV's home screen may have become another, for the screens that go by [isOn]. */
    var changes by mutableIntStateOf(0)
        private set

    internal fun changed() {
        main.post { changes++ }
    }

    /** Whether the viewer is asked if KueTV should be the home screen again, as it can't be without them. */
    var asking by mutableStateOf(false)

    /** Once they said yes: what is being done, or what the TV asks of them. */
    var doing by mutableStateOf("")

    /** Why it couldn't be done. */
    var wrong by mutableStateOf("")

    /** What the TV answered to a command, and whether it did it. */
    internal class Said(val done: Boolean, val text: String, val all: String = text)

    /**
     * Runs commands on the TV through its own debugging, for at most so many seconds. A test puts a TV of its own here.
     */
    internal var onTv: (Context, Long, ((String) -> Said) -> String) -> String = { context, seconds, work ->
        TvDebugging.on(context, TvDebugging.THIS_TV, seconds) { tv ->
            work { c -> tv.shell(c).let { Said(it.exitCode == 0, it.output.trim(), it.allOutput.trim()) } }
        }
    }
    internal var trust: (Context) -> TvDebugging.Trust = TvDebugging::trust

    private fun prefs(context: Context) = context.getSharedPreferences("tv-start", Context.MODE_PRIVATE)

    private fun entry(context: Context) = ComponentName(context.packageName, "art.kquinn.kuetv.TvHome")

    private fun homeButton() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    /** Whether a home screen's app is the TV's own, or another's: not KueTV, nor the TV's settings (kept on always). */
    private fun isOther(app: String) =
        app != "art.kquinn.kuetv" && app != "android" && !app.contains("settings", ignoreCase = true)

    /** The packages of the home screens in the TV's answer, other than KueTV's and the TV's settings. */
    fun othersIn(answer: String): List<String> =
        Regex("([A-Za-z][\\w.]*)/([\\w.$]+)")
            .findAll(answer)
            .map { it.groupValues[1] }
            .filter(::isOther)
            .distinct()
            .toList()

    /** The apps with a home screen that is switched on, other than KueTV and the TV's settings. */
    private fun others(context: Context): List<ApplicationInfo> = runCatching {
        context.packageManager
            .queryIntentActivities(homeButton(), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.applicationInfo }
            .filter { isOther(it.packageName) }
            .distinctBy { it.packageName }
    }
        .getOrDefault(emptyList())

    /** Whether home screens were switched off by KueTV and not given back yet (read on the TV itself). */
    fun switchedOff(context: Context): Boolean = runCatching {
        Settings.Global.getString(context.contentResolver, KEPT)
    }
        .getOrNull()
        .let { !it.isNullOrBlank() && it != "none" }

    /** Whether the TV's home screen is KueTV now. */
    fun isOn(context: Context): Boolean = runCatching {
        val home = context.packageManager.resolveActivity(homeButton(), PackageManager.MATCH_DEFAULT_ONLY)
        home?.activityInfo?.packageName == context.packageName
    }
        .getOrDefault(false)

    /**
     * Whether KueTV is meant to be the TV's home screen: from when it is made so until the TV's own is given back in
     * Settings, whatever the TV or Exit does in between.
     */
    fun wanted(context: Context): Boolean {
        val p = prefs(context)
        // Made so by a KueTV that didn't write it down: seen from how it left the TV.
        if (!p.contains(WANTED) && (isOn(context) || switchedOff(context))) wish(context, true)
        return p.getBoolean(WANTED, false)
    }

    private fun wish(context: Context, on: Boolean) = prefs(context).edit().putBoolean(WANTED, on).apply()

    /** KueTV was the home screen once, by a KueTV that didn't write down whether it was given back on purpose. */
    private fun wasOnce(context: Context): Boolean =
        !prefs(context).contains(WANTED) &&
            context.packageManager.getComponentEnabledSetting(entry(context)) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    /** KueTV's own home-screen entry, switched on or off by KueTV. */
    private fun alias(context: Context, on: Boolean) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                entry(context),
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
     * From Settings, on the TV itself: KueTV made its home screen, or [on] false, the TV's own given back for good. The
     * answer is the outcome. Off the screen's thread.
     */
    fun set(context: Context, on: Boolean, say: (String) -> Unit): String {
        turn.lock()
        try {
            val before = wanted(context)
            // Written down first: the TV's own coming on would otherwise be put right at once.
            wish(context, on)
            val said = change(context, on, 120, say)
            if (isOn(context) == on) settled(context) else wish(context, before)
            return said
        } finally {
            turn.unlock()
        }
    }

    /**
     * For Exit: the TV's own home screen on again, until the TV is next switched off or KueTV is opened. The answer is
     * what went wrong, or null. Off the screen's thread.
     */
    fun lend(context: Context, say: (String) -> Unit): String? {
        turn.lock()
        try {
            HomeGuard.left(context, true)
            val said = change(context, false, 120, say)
            if (isOn(context)) {
                HomeGuard.left(context, false)
                return said
            }
            WaitService.keep(context)
            return null
        } finally {
            turn.unlock()
        }
    }

    /** The viewer would rather keep the home screen the TV has now. */
    fun leaveIt(context: Context) {
        wish(context, false)
        settled(context)
        Thread {
            turn.lock()
            try {
                // What KueTV had switched off goes on again too, if the TV lets it in without asking.
                if (switchedOff(context) && trust(context) == TvDebugging.Trust.YES) change(context, false, 20) {}
                else if (others(context).isNotEmpty()) alias(context, false)
            } finally {
                turn.unlock()
            }
        }
            .start()
    }

    /** The viewer's yes to being asked. */
    fun yes(context: Context) {
        if (doing.isNotEmpty() || wrong.isNotEmpty()) return
        doing = "Asking the TV…"
        Thread {
            val said = set(context, true) { step -> main.post { if (doing.isNotEmpty()) doing = step } }
            val done = isOn(context)
            main.post {
                doing = ""
                if (done) kueToast(context, "KueTV is the TV's home screen again.") else wrong = said
            }
        }
            .start()
    }

    /** Not now: not asked again until KueTV has been the home screen and lost it once more. */
    fun no(context: Context) {
        if (doing.isNotEmpty()) return
        prefs(context).edit().putBoolean(ASKED, true).apply()
        wrong = ""
        asking = false
    }

    private fun settled(context: Context) {
        if (prefs(context).contains(ASKED)) prefs(context).edit().remove(ASKED).apply()
        if (asking) main.post { asking = false }
    }

    private fun ask(context: Context) {
        if (!prefs(context).getBoolean(ASKED, false)) main.post { asking = true }
    }

    private fun change(context: Context, on: Boolean, seconds: Long, say: (String) -> Unit): String {
        if (trust(context) == TvDebugging.Trust.NO) say("On the TV: tick \"Always allow\", then OK.")
        return try {
            onTv(context, seconds) { tv ->
                fun run(c: String): Boolean {
                    val said = tv(c)
                    Report.note(
                        "TV home",
                        c + ": " + (if (said.done) "done" else "refused (" + said.all.take(100) + ")"),
                    )
                    return said.done
                }
                prefs(context).edit().putLong(USED, System.currentTimeMillis()).apply()
                if (on) takeOver(context, tv, ::run) else giveBack(context, tv, ::run)
            }
        } catch (e: TvDebugging.NoKey) {
            Report.note("TV home", "couldn't make a key: " + e.message)
            "Couldn't get ready. Try again."
        } catch (e: TimeoutException) {
            "Nothing was accepted on the TV in time. Try again, then OK on the TV."
        } catch (e: Exception) {
            Report.note("TV home", "couldn't reach the TV's debugging: " + e.javaClass.simpleName + ": " + e.message)
            "Couldn't reach the TV. Turn on USB debugging (Settings › Device Preferences › Developer options), then try again."
        }
    }

    private fun kept(tv: (String) -> Said): List<String> =
        tv("settings get global $KEPT")
            .text
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" && it != "none" }

    private fun takeOver(context: Context, tv: (String) -> Said, run: (String) -> Boolean): String {
        if (tv("getprop ro.product.manufacturer").text.equals("Amazon", ignoreCase = true))
            return "Fire TV doesn't let another app be its home screen. \"Opens with the TV\" is the way on a Fire TV."
        // KueTV's home-screen entry is switched by KueTV itself, as the TV refuses that to its own debugging. Done
        // first, so the TV is never left with no home screen.
        alias(context, true)
        val others = othersIn(tv(HOMES).text)
        // With those from the last time, some of which may still be off.
        val all = (kept(tv) + others).distinct()
        run("settings put global $KEPT " + all.joinToString(",").ifEmpty { "none" })
        // Leave to open over other apps: how Android lets KueTV bring itself up when the TV comes on, even in the
        // moments the TV has KueTV's watcher switched off (a TCL does that as it wakes).
        run("appops set art.kquinn.kuetv SYSTEM_ALERT_WINDOW allow")
        run("cmd package set-home-activity --user 0 $ALIAS")
        for (p in others) run("pm disable-user --user 0 $p")
        // Read on the TV itself, as Android answers the Home button (the debugging's own answer came back empty).
        if (now(context, true))
            return "Done. KueTV is the TV's home screen: it opens when the TV comes on and on the Home button."
        // Not taken: everything put back as it was, so the TV is never left without its own home screen.
        giveBack(context, tv, run)
        return "The TV didn't take KueTV as its home screen, so everything was put back as it was. Send a report from Settings › Problem report."
    }

    private fun giveBack(context: Context, tv: (String) -> Said, run: (String) -> Boolean): String {
        for (p in kept(tv)) run("pm enable $p")
        // Not one came on: KueTV stays, as the TV would have no home screen at all.
        if (others(context).isNotEmpty()) {
            alias(context, false)
            run("settings delete global $KEPT")
        }
        return if (!now(context, false)) "Done. The TV's own home screen is back."
        else "The TV kept KueTV as its home screen. Send a report from Settings › Problem report."
    }

    /** Whether KueTV is the home screen once the TV has settled: up to 3 seconds for it to be as [expected]. */
    private fun now(context: Context, expected: Boolean): Boolean {
        for (i in 0 until 12) if (isOn(context) != expected) SystemClock.sleep(250)
        val ours = isOn(context)
        Report.note("TV home", "the TV's home screen is " + (if (ours) "KueTV" else "not KueTV") + " now")
        changed()
        return ours
    }

    /** When KueTV last took its place back by itself, so it never goes back and forth with something else on the TV. */
    internal val taken = ArrayDeque<Long>()

    private fun tooOften(): Boolean {
        val time = SystemClock.elapsedRealtime()
        while (taken.isNotEmpty() && time - taken.first() > 10 * 60_000L) taken.removeFirst()
        if (taken.size >= 3) return true
        taken.addLast(time)
        return false
    }

    /** [lookNow], on a thread of its own. */
    fun look(context: Context, why: String) {
        val app = context.applicationContext
        Thread { runCatching { lookNow(app, why) } }.start()
    }

    /**
     * Sees whether KueTV is the TV's home screen where it is meant to be, and takes its place back where the TV will
     * have that without a question; otherwise the viewer is asked in KueTV. [why]: what made it look, for the report.
     * [waitMs]: how long to wait for another look to finish. Off the screen's thread.
     */
    fun lookNow(context: Context, why: String, waitMs: Long = 0) {
        if (isFire(context) || !turn.tryLock(waitMs, TimeUnit.MILLISECONDS)) return
        try {
            val meant = wanted(context)
            LookJob.keep(context, meant)
            if (isOn(context)) {
                settled(context)
                keepTrust(context)
                return
            }
            val others = others(context)
            if (others.isEmpty() && (meant || switchedOff(context))) {
                // Nothing at all to go home to: KueTV's own entry is what is missing.
                Report.note("TV home", "$why; the TV has no home screen on: KueTV is put in")
                alias(context, true)
                changed()
                return
            }
            if (!meant) {
                if (wasOnce(context)) ask(context)
                return
            }
            if (!HomeGuard.left(context)) takeBack(context, why, others)
        } finally {
            WaitService.keep(context)
            turn.unlock()
        }
    }

    /** KueTV is meant to be the TV's home screen and isn't: lent by Exit, or the TV has its own on again. */
    fun waiting(context: Context): Boolean = wanted(context) && !isOn(context)

    private var lastNote = ""

    /** Written once while it stays so, however often it is looked at. */
    private fun noteOnce(text: String) {
        if (text != lastNote) Report.note("TV home", text)
        lastNote = text
    }

    private fun takeBack(context: Context, why: String, others: List<ApplicationInfo>) {
        val found = "the TV's home screen is " + others.joinToString(", ") { it.packageName } + ", not KueTV"
        // One the viewer put on the TV is theirs to have.
        if (others.any { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }) {
            noteOnce("$found; left, as it didn't come with the TV")
            return
        }
        var trusted = trust(context)
        // A TV that has only just started takes a while to answer.
        for (wait in listOf(5_000L, 10_000L, 15_000L)) {
            if (trusted != TvDebugging.Trust.AWAY || SystemClock.elapsedRealtime() > 5 * 60_000L) break
            SystemClock.sleep(wait)
            trusted = trust(context)
        }
        when {
            trusted != TvDebugging.Trust.YES -> {
                val reason =
                    if (trusted == TvDebugging.Trust.NO) "would ask first"
                    else "doesn't answer (" + TvDebugging.trouble + ")"
                noteOnce("$found; the TV $reason, so the viewer is asked")
                ask(context)
            }
            tooOften() -> noteOnce("$found; taken back 3 times in 10 minutes already, so left for now")
            else -> {
                lastNote = ""
                Report.note("TV home", "$why; $found; taking its place back")
                change(context, true, 30) {}
                if (isOn(context)) settled(context) else ask(context)
            }
        }
    }

    /** KueTV's key used once a day, as Android forgets one that isn't used for a week. */
    private fun keepTrust(context: Context) {
        val since = System.currentTimeMillis() - prefs(context).getLong(USED, 0L)
        if (since in 0 until DAY_MS) return
        prefs(context).edit().putLong(USED, System.currentTimeMillis()).apply()
        val trusted = trust(context)
        if (trusted != TvDebugging.Trust.YES)
            Report.note("TV home", "KueTV is the home screen; the TV's debugging wouldn't let it in unasked ($trusted)")
    }

    /** The TV went to standby. After Exit KueTV takes its place back now, so it is there when the TV comes on. */
    fun tvOff(context: Context) {
        if (!HomeGuard.left(context) || !wanted(context)) return
        HomeGuard.left(context, false)
        val awake =
            context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kuetv:home")
        awake.acquire(40_000)
        Thread {
            runCatching { lookNow(context, "the TV went to standby after Exit", 20_000) }
            runCatching { awake.release() }
        }
            .start()
    }

    /** From KueTV's own process on a TV: looks once, and again whenever an app on the TV is updated or switched on. */
    fun start(app: Context) {
        if (isFire(app)) return
        val again = Runnable { look(app, "an app on the TV changed") }
        val heard =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.data?.schemeSpecificPart == app.packageName) return
                    main.removeCallbacks(again)
                    main.postDelayed(again, 3_000)
                }
            }
        val apps =
            IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(heard, apps, Context.RECEIVER_EXPORTED)
        else app.registerReceiver(heard, apps)
        look(app, "KueTV started")
    }
}

/** Looks at the TV's home screen every few hours, for a change that came while KueTV wasn't running. */
class LookJob : JobService() {
    override fun onStartJob(job: JobParameters): Boolean {
        Thread {
            runCatching {
                // The TV is off, so what Exit lent is over.
                if (!getSystemService(PowerManager::class.java).isInteractive) HomeGuard.left(this, false)
                TvHome.lookNow(applicationContext, "a look now and then")
            }
            jobFinished(job, false)
        }
            .start()
        return true
    }

    override fun onStopJob(job: JobParameters) = false

    companion object {
        private const val ID = 61
        private const val EVERY_MS = 3 * 60 * 60_000L

        /** Kept going while [on], over a restart of the TV too. */
        fun keep(context: Context, on: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (!on) jobs.cancel(ID)
            else if (jobs.getPendingJob(ID) == null)
                runCatching {
                    jobs.schedule(
                        JobInfo.Builder(ID, ComponentName(context, LookJob::class.java))
                            .setPeriodic(EVERY_MS)
                            .setPersisted(true)
                            .build()
                    )
                }
                    .onFailure { Report.note("TV home", "couldn't set a look now and then: " + it.message) }
        }
    }
}

/**
 * Keeps KueTV running while it is meant to be the TV's home screen and isn't ([TvHome.waiting]), so it hears the TV
 * going to standby and coming on, and opens. As the home screen it is kept running by the TV.
 */
class WaitService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        runCatching {
            Notices.hold(
                this,
                45,
                "KueTV opens again when the TV next comes on",
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST,
            )
        }
            .onFailure { Report.note("TV home", "couldn't stay running: " + it.message) }
        if (TvHome.waiting(this)) return START_STICKY
        stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        @Volatile internal var asked = false

        /** Started or stopped, as it is needed now. */
        fun keep(context: Context) {
            val needed = TvHome.waiting(context)
            if (needed == asked) return
            asked = needed
            val service = Intent(context, WaitService::class.java)
            runCatching { if (needed) context.startForegroundService(service) else context.stopService(service) }
                .onFailure {
                    asked = false
                    Report.note("TV home", "couldn't stay running: " + it.message)
                }
        }
    }
}
