// v2026.12.29
package art.kquinn.kuetv

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.tv.TvContract
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import java.io.File
import java.util.concurrent.Executor

/**
 * KueTV as the TV's Home button. Fire OS won't let Amazon's home screen be switched off or replaced, so this waits for
 * it to come to the front and opens KueTV over it straight away, the way dumbtv's home screen does:
 * - a plain black cover, made ready when the watcher starts, goes up at once so Amazon's home screen isn't seen;
 * - KueTV is opened by an alarm, which a Fire TV starts at once (an ordinary start waits 5 seconds after Home);
 * - Fire OS can leave its home screen on top after a quick burst of starts, so it tries again each second until KueTV
 *   is in front (for up to 8 seconds), and stops as soon as any other app comes to the front;
 * - the cover comes down as soon as KueTV is on screen, or after 1.5 seconds whatever happens. It only works while it
 *   is switched on in the TV's accessibility settings (done from a computer), and it reads nothing on screen: it only
 *   hears which app has come to the front.
 */
class HomeGuard : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())

    /**
     * Where the TV hands every press of the remote to this watcher. A thread of its own: the TV waits for the answer
     * before a press goes on, the letting go of it too. Answered on the screen's thread, a press made while that was
     * busy was let go of half a second late, and the TV took it for a button held down: one press moved two or three.
     */
    private val presses by lazy { HandlerThread("Remote").apply { start() } }
    private var toBind = false

    override fun onCreate() {
        super.onCreate()
        toBind = true
    }

    /** Asked for once by Android as it joins the watcher to the TV (up to Android 12), for where to call it. */
    override fun getMainLooper(): Looper =
        if (toBind) {
            toBind = false
            presses.looper
        } else super.getMainLooper()

    /** The same, from Android 13. */
    @RequiresApi(28)
    override fun getMainExecutor(): Executor =
        if (toBind) {
            toBind = false
            val h = Handler(presses.looper)
            Executor { h.post(it) }
        } else super.getMainExecutor()

    /** Everything but the presses is for the screen's thread. */
    private fun onScreen(what: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) what() else main.post(what)
    }

    private var cover: View? = null
    private var onAmazonHome = false
    private var lastLaunch = 0L
    private var firstAsk = 0L
    private val retry = Runnable { retryHome() }
    private val uncover = Runnable { cover?.visibility = View.GONE }

    /**
     * The TV's own home screen when it isn't a Fire TV (Google TV, Android TV): each app that answers the Home button,
     * other than KueTV and Amazon's, with the screens it opens. Read from the TV itself, once, so one that is switched
     * off is read too: the TV can switch it on again.
     */
    private val tvHomes: Map<String, Set<String>> by lazy {
        runCatching {
                packageManager
                    .queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                        PackageManager.MATCH_ALL or PackageManager.MATCH_DISABLED_COMPONENTS,
                    )
                    .map { it.activityInfo }
                    .filter { it.packageName != packageName && it.packageName != AMAZON_HOME }
                    .groupBy({ it.packageName }, { it.targetActivity ?: it.name })
                    .mapValues { it.value.toSet() }
            }
            .getOrDefault(emptyMap())
    }

    /** The TV's own home app and when its home screen last came up (uptime). */
    private var homeCame = "" to -60_000L
    private val toldOther = HashSet<String>()

    /** The last app the TV put in front, for the report when the TV comes on. */
    private var lastFront = ""

    override fun onServiceConnected() = onScreen(::connected)

    private fun connected() {
        running = this
        ScreenReader.look(this)
        val view =
            View(this).apply {
                setBackgroundColor(Color.BLACK)
                visibility = View.GONE
            }
        val params =
            WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.OPAQUE,
                )
                .apply { windowAnimations = 0 }
        runCatching {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(view, params)
            cover = view
        }
            .onFailure { Report.note("Home", "cover: " + it.message) }
        Report.note(
            "Home",
            "Home button watcher on" +
                if (tvHomes.isEmpty()) ""
                else
                    "; the TV's own home screen: " +
                        tvHomes.entries.joinToString(", ") { (app, screens) ->
                            app + " / " + screens.joinToString(" or ") { it.substringAfterLast('.') }
                        },
        )
        TvRemote.start(this)
        watching(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Read here: Android may use the event again for the next one.
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()
        onScreen { cameToFront(pkg, cls) }
    }

    internal fun cameToFront(pkg: String, cls: String) {
        Log.i("KueHome", "front: $pkg / $cls (KueTV in front: $inFront)")
        // Straight after the TV's home screen came up, a window with no name of its own is the app that was left, seen
        // once more as it closes. Nobody opened it, so it stops nothing.
        val sinceHome = SystemClock.uptimeMillis() - homeCame.second
        if (pkg != packageName && pkg != homeCame.first && sinceHome < 3_000 && cls.startsWith("android.")) return
        if (pkg != "com.android.systemui" && pkg != "android") {
            lastFront = pkg + (if (cls.isNotEmpty()) " / " + cls.substringAfterLast('.') else "")
            PhoneLink.inFront(pkg)
        }
        when {
            pkg == AMAZON_HOME -> {
                onAmazonHome = cls == AMAZON_HOME_SCREEN
                // The TV's settings live inside Amazon's home screen: while they were asked for, it is left alone.
                if (!onAmazonHome || !Launcher.isHome(this) || left(this)) {
                    stop()
                    return
                }
                // The TV's settings live inside Amazon's home screen: while they open (the first 3 seconds) it is let
                // through; after that, Amazon's home screen coming up (Home or Back when done) brings KueTV back.
                if (SystemClock.uptimeMillis() < pausedUntil) {
                    stop()
                    return
                }
                firstAsk = SystemClock.uptimeMillis()
                retryHome()
            }
            // The TV's own home screen (Google TV, Android TV): brought back to KueTV as Amazon's is. Its other screens
            // (its app list, its settings panels) are let through, as any other app. One that comes straight after the
            // home screen, before anybody could have asked for it (Google TV's "Who's watching?"), is part of it.
            tvHomes[pkg] != null -> {
                val now = SystemClock.uptimeMillis()
                if (cls in tvHomes[pkg].orEmpty()) homeCame = pkg to now
                // So is any of its screens as the TV comes on: Google TV puts "Who's watching?" over KueTV by itself.
                val byItself = wakingNow() && !pkg.contains("settings", ignoreCase = true)
                onAmazonHome = byItself || homeCame.first == pkg && now - homeCame.second < 3_000
                if (!onAmazonHome && cls.isNotEmpty() && toldOther.add("$pkg/$cls"))
                    Report.note(
                        "Home",
                        "the TV's home app showed another screen: " + cls.substringAfterLast('.') + "; left alone",
                    )
                if (!onAmazonHome || !opensWithTv(this) || left(this)) {
                    stop()
                    if (!onAmazonHome && !wakingNow()) cancelAlarm(this)
                    return
                }
                // It has no business here where KueTV is the TV's home screen.
                if (TvHome.wanted(this)) TvHome.look(this, "the TV's own home screen came up")
                if (SystemClock.uptimeMillis() < pausedUntil) {
                    stop()
                    return
                }
                firstAsk = SystemClock.uptimeMillis()
                retryHome()
            }
            pkg == "com.android.systemui" || pkg == "android" || pkg.startsWith("com.amazon.tv.settings") -> Unit
            // Amazon's Appstore shows its pages inside Amazon's home screen: opening it hands straight over to the home
            // screen, so that hand-over is let through like the settings.
            pkg == APPSTORE -> {
                onAmazonHome = false
                stop()
                cancelAlarm(this)
                pause()
            }
            // KueTV's own windows: only KueTV itself being in front counts as arrived.
            pkg == packageName ->
                if (inFront) {
                    onAmazonHome = false
                    pausedUntil = 0
                    stop()
                }
            // Any other app in front: the user went there, so nothing may pull them back. Except in the first seconds
            // after
            // the TV comes on: that is the TV putting back what was on before, and KueTV's start mustn't be dropped.
            else -> {
                onAmazonHome = false
                pausedUntil = 0
                stop()
                if (!wakingNow()) cancelAlarm(this)
            }
        }
    }

    /**
     * The Home button itself, caught before Fire OS acts on it: KueTV opens straight away, without Amazon's home screen
     * coming up first. Held down, it opens Fire TV's Quick Settings, as holding Home does on a Fire TV. Only while
     * KueTV is the Home screen; if Fire OS doesn't hand the button over, the watcher above still brings KueTV back.
     * After Exit it is the TV's own button again.
     */
    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null || event.keyCode != KeyEvent.KEYCODE_HOME || !Launcher.isHome(this) || left(this))
            return false
        if (event.action == KeyEvent.ACTION_UP) {
            val held = event.eventTime - event.downTime
            onScreen {
                if (held >= 600) {
                    Report.note("Home", "Home held: Quick Settings")
                    Launcher.openTvTool(this, "quick settings")
                } else {
                    Report.note("Home", "Home pressed: KueTV opened at once")
                    onAmazonHome = false
                    stop()
                    openKueTv(this)
                }
            }
        }
        return true
    }

    private fun retryHome() {
        main.removeCallbacks(retry)
        val now = SystemClock.uptimeMillis()
        if (running !== this || !onAmazonHome || inFront || now - firstAsk > 8_000) return
        if (now - lastLaunch >= 1_000) {
            if (lastLaunch < firstAsk) Report.note("Home", "the TV's home screen came up; KueTV brought back")
            lastLaunch = now
            Log.i("KueHome", "opening KueTV")
            showCover()
            openKueTv(this)
        }
        main.postAtTime(retry, lastLaunch + 1_000)
    }

    private fun stop() {
        main.removeCallbacks(retry)
    }

    fun showCover() {
        val v = cover ?: return
        v.visibility = View.VISIBLE
        main.removeCallbacks(uncover)
        main.postDelayed(uncover, 1_500)
    }

    fun removeCover() {
        main.post {
            main.removeCallbacks(uncover)
            cover?.visibility = View.GONE
        }
    }

    override fun onInterrupt() {}

    // When the TV stops the watcher, and how: so the report shows it, not just its absence.
    override fun onUnbind(intent: Intent?): Boolean {
        Report.note("Home", "Home button watcher stopped by the TV")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        // The TV keeps answering the phone while KueTV is running (TvRemote is also started when KueTV opens).
        Report.note("Home", "Home button watcher closed")
        stop()
        main.removeCallbacks(uncover)
        cover?.let { v -> runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } }
        cover = null
        if (running === this) running = null
        presses.quitSafely()
        super.onDestroy()
    }

    companion object {
        /** When the screen last came on (uptime), heard by KueTV itself whether or not the watcher was running. */
        @Volatile var screenOnAt = -60_000L
        private val wakeMain = Handler(Looper.getMainLooper())
        @Volatile internal var waking = 0L

        fun wakingNow() = waking > 0 && SystemClock.uptimeMillis() - waking < 7_000

        /**
         * Whether KueTV is to open when the TV comes on: KueTV is the TV's home screen, or "Opens with the TV" is on.
         */
        fun opensWithTv(context: Context): Boolean =
            TvHome.wanted(context) || TvHome.isOn(context) || Launcher.isHome(context)

        /** Without the watcher, Android lets KueTV open itself only with leave to show over other apps. */
        private fun mayOpen(context: Context): Boolean =
            running != null || runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

        /**
         * The TV coming on. Heard by KueTV's own process, which the TV keeps while the watcher is switched off and on.
         * A Google TV coming on goes back to what was on before, so KueTV is opened: at once, then again at 1, 3 and 6
         * seconds while it isn't in front. The TV going to standby ends what Exit lent.
         */
        fun listenForScreen(app: Context) {
            val r =
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        if (intent.action == Intent.ACTION_SCREEN_OFF) {
                            TvHome.tvOff(app)
                            return
                        }
                        if (intent.action != Intent.ACTION_SCREEN_ON) return
                        screenOnAt = SystemClock.uptimeMillis()
                        PhoneLink.knock()
                        Report.note(
                            "Home",
                            "the TV came on; watcher " +
                                (if (running != null) "running" else "not running yet") +
                                "; may open over apps: " +
                                runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false),
                        )
                        wakeUp(app, "the TV came on")
                    }
                }
            runCatching {
                val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, filter, Context.RECEIVER_EXPORTED)
                else app.registerReceiver(r, filter)
            }
                .onFailure { Report.note("Home", "couldn't listen for the TV coming on: " + it.message) }
        }

        /** The watcher is on: what the TV did just before that it couldn't see. */
        fun watching(context: Context) {
            val since = SystemClock.uptimeMillis() - screenOnAt
            // A TCL TV switches the watcher off and on again as it comes on, so the screen came on while it was off:
            // KueTV is opened now that it is back. Looked at first, as the TV may have started only minutes ago.
            if (since < 20_000L) wakeUp(context, "the TV came on (watcher back " + since / 1000 + " s later)")
            // The TV starting from cold (a restart, or a TV that switches fully off): the watcher starts with it.
            else if (SystemClock.elapsedRealtime() < 5 * 60_000L) startedUp(context)
        }

        /**
         * The TV starting from cold. Heard from the watcher and from Android's own start-up message, whichever comes
         * first, and answered once for each start, so KueTV never comes over what was opened since. Where KueTV is the
         * TV's home screen the TV opens it by itself.
         */
        fun startedUp(context: Context) {
            val app = context.applicationContext
            val start = runCatching {
                Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT)
            }
                .getOrDefault(-1)
            val kept = app.getSharedPreferences("tv-start", Context.MODE_PRIVATE)
            if (start >= 0 && kept.getInt("started", -1) == start) return
            if (!mayOpen(app) && !TvHome.isOn(app)) {
                // The watcher may be here in a moment, and then it may.
                TvHome.look(app, "the TV started up")
                return
            }
            kept.edit().putInt("started", start).apply()
            if (TvHome.isOn(app) || Resumes.count > 0) {
                left(app, false)
                Report.note("Home", "the TV started up; KueTV " + if (inFront) "in front" else "opened with it")
                TvHome.look(app, "the TV started up")
            } else wakeUp(app, "the TV started up")
        }

        fun wakeUp(context: Context, why: String) {
            if (!opensWithTv(context)) {
                Report.note("Home", "$why; KueTV isn't set to open with the TV")
                return
            }
            // The TV switched on again: Exit's leave to stay on the TV's own home screen is over.
            left(context, false)
            TvHome.look(context, why)
            if (wakingNow()) return
            if (!mayOpen(context)) {
                Report.note("Home", "$why; KueTV may not open over other apps")
                return
            }
            Report.note("Home", "$why; KueTV " + (if (inFront) "already in front" else "opening"))
            waking = SystemClock.uptimeMillis()
            step(context.applicationContext)
        }

        /**
         * KueTV put back where it was before it was put on afresh, with the TV off: opened out of sight, for when the
         * TV comes on. The TV on again already: opened as when it comes on. The watcher is given time to start first,
         * as Android lets KueTV open itself only with that running or as the TV's home screen.
         */
        fun openAgain(context: Context) {
            if (!opensWithTv(context)) return
            if (context.getSystemService(PowerManager::class.java).isInteractive)
                wakeUp(context, "the TV came on while KueTV was being put on")
            else wakeMain.postDelayed({ if (!inFront) openNow(context, 0) }, 5_000)
        }

        private fun step(context: Context) {
            val since = SystemClock.uptimeMillis() - waking
            if (since > 7_000) return
            if (inFront) {
                Report.note("Home", "KueTV in front " + since / 100 / 10.0 + " s after the TV came on")
                return
            }
            if (!PhoneLink.raised(context)) openNow(context, since)
            val next = listOf(1_000L, 3_000L, 6_000L).firstOrNull { it > since }
            if (next == null) {
                wakeMain.postDelayed(
                    { if (!inFront) Report.note("Home", "KueTV still not in front 7 s after the TV came on") },
                    1_000,
                )
                return
            }
            wakeMain.postAtTime({ step(context) }, waking + next)
        }

        /**
         * Started straight away, not through an alarm: on a TCL an alarm's start doesn't come after the TV wakes.
         * Android lets this through with the watcher running or with leave to open over other apps.
         */
        private fun openNow(context: Context, since: Long) {
            running?.showCover()
            val direct = runCatching { context.startActivity(OneScreen.intent(context, home = true)) }
            if (since < 500)
                Report.note(
                    "Home",
                    "opening KueTV: " +
                        (direct.exceptionOrNull()?.let { "refused (" + it.javaClass.simpleName + ")" } ?: "asked"),
                )
            if (direct.isFailure) openKueTv(context)
        }

        const val AMAZON_HOME = "com.amazon.tv.launcher"
        private const val AMAZON_HOME_SCREEN = "com.amazon.tv.launcher.ui.HomeActivity_vNext"
        const val APPSTORE = "com.amazon.venezia"

        /** The watcher while it is running, so KueTV can take the cover down once it is on screen. */
        @Volatile var running: HomeGuard? = null

        /**
         * Until when Amazon's home screen is left alone: the few seconds the TV's settings (which live inside it) take
         * to open.
         */
        @Volatile var pausedUntil = 0L

        /**
         * Puts the TV to sleep, as its remote's power button does: Android's lock-screen action, which on a TV is
         * standby. Only the Home button watcher may ask for it, so false when it isn't running.
         */
        fun sleepTv(): Boolean {
            val guard = running ?: return false
            if (Build.VERSION.SDK_INT < 28) return false
            val ok = runCatching { guard.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
            Report.note("Home", "put the TV to sleep: " + if (ok) "done" else "refused")
            return ok
        }

        /** Leaves Amazon's home screen alone while the TV's settings open. */
        fun pause() {
            pausedUntil = SystemClock.uptimeMillis() + 3_000L
        }

        /** Leaves Amazon's home screen alone for longer: while the installer opens over KueTV. */
        fun pauseFor(ms: Long) {
            pausedUntil = SystemClock.uptimeMillis() + ms
        }

        /**
         * KueTV was left with Exit: the TV's own home screen, and its Home button, are let be until KueTV is opened
         * again or the TV is next switched on. Kept on the TV, as Android can start the watcher afresh in between.
         */
        fun left(context: Context): Boolean =
            context.getSharedPreferences("tv-start", Context.MODE_PRIVATE).getBoolean("left", false)

        fun left(context: Context, on: Boolean) {
            if (left(context) != on)
                context.getSharedPreferences("tv-start", Context.MODE_PRIVATE).edit().putBoolean("left", on).apply()
        }

        /** True while KueTV's screen is in front. */
        @Volatile var inFront = false

        /**
         * After KueTV is updated, Fire OS can leave the Home watcher switched on but not running. If the computer gave
         * KueTV leave to change that setting, it switches the watcher off and on again, which starts it.
         */
        fun wakeIfAsleep(context: Context) {
            if (running != null || !Launcher.isHome(context)) return
            if (
                context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") !=
                    PackageManager.PERMISSION_GRANTED
            )
                return
            val cr = context.contentResolver
            val key = "enabled_accessibility_services"
            val now = Settings.Secure.getString(cr, key).orEmpty()
            val mine = context.packageName + "/" + HomeGuard::class.java.name
            val others = now.split(':').filter { it.isNotBlank() && !it.equals(mine, ignoreCase = true) }
            runCatching {
                Settings.Secure.putString(cr, key, others.joinToString(":"))
                Settings.Secure.putString(cr, key, (others + mine).joinToString(":"))
                Settings.Secure.putString(cr, "accessibility_enabled", "1")
                Report.note("Home", "Home button watcher started again")
            }
            // After an update the TV has once kept the watcher off until it restarted. So it is looked for again, and
            // the viewer told the one thing that brings it back.
            Thread.sleep(6_000)
            if (running == null) {
                Report.note("Home", "Home button watcher still not running 6 s after starting it again")
                // Only a Fire TV, where the watcher is what brings Home to KueTV. Where KueTV is the TV's own home
                // screen, Home comes to KueTV without it.
                if (isFire(context) && !TvHome.isOn(context))
                    Handler(Looper.getMainLooper()).post {
                        kueToast(
                            context,
                            "Home goes to Fire TV until a restart. Restart: hold Select and Play for 5 seconds.",
                        )
                    }
            }
        }

        /** KueTV on screen: the cover can come down. */
        fun shown() {
            inFront = true
            running?.removeCover()
        }

        private fun launch(context: Context): PendingIntent {
            val noAnimation = ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
            return PendingIntent.getActivity(
                context,
                7,
                OneScreen.intent(context, home = true),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                noAnimation,
            )
        }

        /**
         * Opens KueTV over the TV's own home screen, straight away. A Fire TV holds that back for 5 seconds after Home,
         * but not when it comes from an alarm set for now. Other TVs let it through, and there an alarm comes 5 seconds
         * late.
         */
        fun openKueTv(context: Context) {
            val opened = { runCatching { context.startActivity(OneScreen.intent(context, home = true)) }.isSuccess }
            if (!isFire(context) && opened()) return
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            runCatching {
                alarms.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime(),
                    launch(context),
                )
            }
                .onFailure { Report.note("Home", "alarm: " + it.message) }
        }

        /** Drops a waiting start, so it can't pull the user back after they opened another app. */
        fun cancelAlarm(context: Context) {
            runCatching { (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(launch(context)) }
        }
    }
}

/** The TV's own channel list: the aerial's channels and the ones the TV apps (ITVX, Channel 4, 5, Pluto TV) add. */
object TvChannels {
    class Row(val id: Long, val input: String, val name: String, val number: String, val type: String)

    fun read(context: Context): List<Row> = runCatching {
        context.contentResolver
            .query(
                TvContract.Channels.CONTENT_URI,
                arrayOf("_id", "input_id", "display_name", "display_number", "type"),
                null,
                null,
                null,
            )
            ?.use { c ->
                val out = ArrayList<Row>()
                while (c.moveToNext()) out +=
                    Row(
                        c.getLong(0),
                        c.getString(1).orEmpty(),
                        c.getString(2).orEmpty(),
                        c.getString(3).orEmpty(),
                        c.getString(4).orEmpty(),
                    )
                out
            }
            .orEmpty()
    }
        .onFailure { Report.note("TV channels", "refused: " + it.javaClass.simpleName) }
        .getOrDefault(emptyList())

    /** Writes the list to KueTV's folder on the TV, for reading from a computer. */
    fun writeProbe(context: Context) {
        val rows = read(context)
        val text = buildString {
            append("channels the TV lets KueTV see: ").append(rows.size).append('\n')
            rows.forEach { r ->
                append(r.id)
                    .append('\t')
                    .append(r.number)
                    .append('\t')
                    .append(r.name)
                    .append('\t')
                    .append(r.type)
                    .append('\t')
                    .append(r.input)
                    .append('\n')
            }
        }
        runCatching { File(context.getExternalFilesDir(null), "tv-channels.txt").writeText(text) }
    }
}
