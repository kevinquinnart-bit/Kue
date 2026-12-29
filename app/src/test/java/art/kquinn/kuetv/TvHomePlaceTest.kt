// v2026.12.29
package art.kquinn.kuetv

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/**
 * KueTV keeping its place as the TV's home screen, on a pretend Google TV: its own home app goes before any other while
 * it is switched on, and an update from the store switches it on again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvHomePlaceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val apps = app.packageManager
    private val google =
        ComponentName("com.google.android.apps.tv.launcherx", "com.google.android.apps.tv.launcherx.home.HomeActivity")
    private val kueTv = ComponentName(app.packageName, "art.kquinn.kuetv.TvHome")
    private val asked = ArrayList<String>()
    private var trust = TvDebugging.Trust.YES

    /** The TV refusing to switch its own home app off. */
    private var stubborn = false

    private val sameTv = TvHome.onTv
    private val sameTrust = TvHome.trust

    @Before
    fun aGoogleTv() {
        shadowOf(apps).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        ShadowSettings.setCanDrawOverlays(true)
        putOn(google, ApplicationInfo.FLAG_SYSTEM, 2)
        TvHome.trust = { trust }
        TvHome.onTv = { _, _, work -> work(::answer) }
    }

    @After
    fun off() {
        TvHome.onTv = sameTv
        TvHome.trust = sameTrust
        TvHome.taken.clear()
        WaitService.asked = false
        HomeGuard.screenOnAt = -60_000L
        HomeGuard.waking = 0L
        HomeGuard.running = null
        TvHome.asking = false
        TvHome.wrong = ""
    }

    private fun putOn(home: ComponentName, flags: Int, before: Int) {
        val info =
            PackageInfo().apply {
                packageName = home.packageName
                applicationInfo =
                    ApplicationInfo().apply {
                        packageName = home.packageName
                        this.flags = flags
                    }
            }
        shadowOf(apps).apply {
            installPackage(info)
            addActivityIfNotPresent(home)
            addIntentFilterForActivity(
                home,
                IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addCategory(Intent.CATEGORY_DEFAULT)
                    priority = before
                },
            )
        }
    }

    private fun switch(screen: ComponentName, on: Boolean) =
        apps.setComponentEnabledSetting(
            screen,
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )

    /** What the TV's debugging does with a command. */
    private fun answer(command: String): TvHome.Said {
        asked += command
        val word = command.split(' ')
        return when {
            command.startsWith("getprop") -> TvHome.Said(true, "TCL")
            command.startsWith("cmd package query-activities") ->
                TvHome.Said(
                    true,
                    apps.queryIntentActivities(home(), 0).joinToString("\n") {
                        it.activityInfo.packageName + "/" + it.activityInfo.name
                    },
                )
            command.startsWith("settings get") ->
                TvHome.Said(true, Settings.Global.getString(app.contentResolver, word.last()) ?: "null")
            command.startsWith("settings put") ->
                TvHome.Said(Settings.Global.putString(app.contentResolver, word[3], word[4]), "")
            command.startsWith("settings delete") ->
                TvHome.Said(Settings.Global.putString(app.contentResolver, word.last(), null), "")
            command.startsWith("pm disable-user") && !stubborn -> {
                switch(google, false)
                TvHome.Said(true, "new state: disabled-user")
            }
            command.startsWith("pm enable") -> {
                switch(google, true)
                TvHome.Said(true, "new state: enabled")
            }
            else -> TvHome.Said(!stubborn, "")
        }
    }

    private fun home() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    private fun homeIs(): String? =
        apps.resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun look() {
        TvHome.lookNow(app, "a check")
        idle()
    }

    private fun prefs() = app.getSharedPreferences("tv-start", Context.MODE_PRIVATE)

    /** Up to 5 seconds for something done on another thread. */
    private fun soon(what: () -> Boolean): Boolean {
        for (i in 0 until 100) {
            idle()
            if (what()) return true
            Thread.sleep(50)
        }
        return false
    }

    @Test
    fun madeTheHomeScreenAndGivenBackForGood() {
        assertEquals(google.packageName, homeIs())
        assertFalse(TvHome.wanted(app))
        assertTrue(TvHome.set(app, true) {}.startsWith("Done"))
        assertEquals(app.packageName, homeIs())
        assertTrue(TvHome.wanted(app))
        assertTrue("pm disable-user --user 0 " + google.packageName in asked)
        assertTrue(TvHome.set(app, false) {}.startsWith("Done"))
        assertEquals(google.packageName, homeIs())
        assertFalse(TvHome.wanted(app))
        look()
        assertEquals("not taken again", google.packageName, homeIs())
        assertFalse("nor asked about", TvHome.asking)
    }

    @Test
    fun theStoreUpdatesGoogleTvAndKueTvTakesItsPlaceBack() {
        TvHome.set(app, true) {}
        switch(google, true)
        assertEquals(google.packageName, homeIs())
        assertTrue("it still opens with the TV", HomeGuard.opensWithTv(app))
        look()
        assertEquals(app.packageName, homeIs())
        assertFalse("without a question", TvHome.asking)
        // Both times it was switched off are given back together.
        TvHome.set(app, false) {}
        assertEquals(google.packageName, homeIs())
        assertFalse(TvHome.switchedOff(app))
    }

    @Test
    fun anOlderKueTvsPlaceIsKnownAndKept() {
        // As an older KueTV leaves the TV: its entry on, Google TV's off and written down. Then the store's update.
        switch(kueTv, true)
        Settings.Global.putString(app.contentResolver, "kuetv_switched_off_homes", google.packageName)
        switch(google, true)
        assertTrue(TvHome.wanted(app))
        look()
        assertEquals(app.packageName, homeIs())
    }

    @Test
    fun anOlderKueTvThatGaveItAwayAsksOnce() {
        switch(kueTv, false)
        look()
        assertTrue(TvHome.asking)
        assertEquals("nothing is done unasked", google.packageName, homeIs())
        TvHome.no(app)
        look()
        assertFalse("asked once", TvHome.asking)
        assertFalse(TvHome.wanted(app))
    }

    @Test
    fun yesMakesItTheHomeScreenAgain() {
        switch(kueTv, false)
        look()
        TvHome.yes(app)
        assertTrue(soon { homeIs() == app.packageName && !TvHome.asking && TvHome.doing.isEmpty() })
        assertTrue(TvHome.wanted(app))
        assertEquals("", TvHome.wrong)
    }

    @Test
    fun aTvThatWasNeverKueTvsIsLeftAlone() {
        look()
        assertFalse(TvHome.asking)
        assertEquals(emptyList<String>(), asked)
        assertFalse(HomeGuard.opensWithTv(app))
    }

    @Test
    fun whereTheTvWouldAskTheViewerIsAskedFirst() {
        TvHome.set(app, true) {}
        switch(google, true)
        asked.clear()
        trust = TvDebugging.Trust.NO
        look()
        assertEquals("the TV isn't bothered", emptyList<String>(), asked)
        assertTrue(TvHome.asking)
        TvHome.no(app)
        look()
        assertFalse("not again and again", TvHome.asking)
        assertTrue("KueTV still opens with the TV", HomeGuard.opensWithTv(app))
        // Taken back, and lost once more: asked about once more.
        TvHome.set(app, true) {}
        switch(google, true)
        look()
        assertTrue(TvHome.asking)
    }

    @Test
    fun exitOnlyLendsIt() {
        TvHome.set(app, true) {}
        assertEquals("nothing went wrong", null, TvHome.lend(app) {})
        assertEquals(google.packageName, homeIs())
        look()
        assertEquals("not taken back at once", google.packageName, homeIs())
        assertTrue(TvHome.wanted(app))
        assertEquals(
            "it stays running to hear the TV going off",
            WaitService::class.java.name,
            shadowOf(app).nextStartedService?.component?.className,
        )
        TvHome.tvOff(app)
        assertTrue("back when the TV goes to standby", soon { homeIs() == app.packageName })
        assertFalse(HomeGuard.left(app))
    }

    @Test
    fun exitIsOverWhenKueTvIsOpenedOrTheTvComesOn() {
        TvHome.set(app, true) {}
        TvHome.lend(app) {}
        assertTrue(HomeGuard.left(app))
        HomeGuard.wakeUp(app, "a check")
        assertFalse(HomeGuard.left(app))
        assertTrue(soon { homeIs() == app.packageName })
    }

    @Test
    fun aHomeScreenTheViewerPutOnIsTheirs() {
        TvHome.set(app, true) {}
        putOn(ComponentName("com.example.home", "com.example.home.Home"), 0, 1)
        asked.clear()
        look()
        assertEquals("com.example.home", homeIs())
        assertEquals(emptyList<String>(), asked)
        assertFalse(TvHome.asking)
    }

    @Test
    fun notBackAndForthForEver() {
        TvHome.set(app, true) {}
        var times = 0
        for (i in 0 until 6) {
            switch(google, true)
            look()
            if (homeIs() == app.packageName) times++
        }
        assertEquals(3, times)
    }

    @Test
    fun aTvThatWontIsPutBackAsItWas() {
        stubborn = true
        assertTrue(TvHome.set(app, true) {}.startsWith("The TV didn't take KueTV"))
        assertEquals(google.packageName, homeIs())
        assertFalse(TvHome.wanted(app))
        assertFalse(TvHome.switchedOff(app))
    }

    @Test
    fun aTvIsNeverLeftWithNoHomeScreen() {
        // KueTV taken off and put on again: its entry is off, and Google TV's still is.
        Settings.Global.putString(app.contentResolver, "kuetv_switched_off_homes", google.packageName)
        switch(google, false)
        assertEquals(null, homeIs())
        look()
        assertEquals(app.packageName, homeIs())
        assertEquals("nothing had to be asked of the TV", emptyList<String>(), asked)
    }

    @Test
    fun theTvStartingOpensKueTvOnceAndSeesToItsPlace() {
        TvHome.set(app, true) {}
        switch(google, true)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        Resumes.count = 0
        while (shadowOf(app).nextStartedActivity != null) Unit
        TimedReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, opened?.component?.className)
        assertTrue(soon { homeIs() == app.packageName })
        // The watcher starting a little later: the viewer may be watching something by now.
        switch(google, true)
        while (shadowOf(app).nextStartedActivity != null) Unit
        HomeGuard.startedUp(app)
        assertEquals(null, shadowOf(app).nextStartedActivity)
        assertEquals(7, prefs().getInt("started", -1))
    }

    @Test
    fun afterExitTheTvComingOnOpensKueTvEvenJustAfterARestart() {
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        prefs().edit().putInt("started", 7).commit()
        Settings.Secure.putString(
            app.contentResolver,
            "enabled_accessibility_services",
            app.packageName + "/" + HomeGuard::class.java.name,
        )
        HomeGuard.left(app, true)
        HomeGuard.inFront = false
        while (shadowOf(app).nextStartedActivity != null) Unit
        HomeGuard.screenOnAt = -60_000L
        HomeGuard.watching(app)
        assertEquals("the watcher starting by itself", null, shadowOf(app).nextStartedActivity)
        HomeGuard.screenOnAt = SystemClock.uptimeMillis()
        HomeGuard.watching(app)
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className)
        assertFalse("Exit is over", HomeGuard.left(app))
    }

    /** The Home button watcher on, with KueTV not in front, and how often it has opened KueTV since last asked. */
    private inner class Watching {
        val guard: HomeGuard = Robolectric.buildService(HomeGuard::class.java).create().get()

        init {
            Settings.Secure.putString(
                app.contentResolver,
                "enabled_accessibility_services",
                app.packageName + "/" + HomeGuard::class.java.name,
            )
            HomeGuard.inFront = false
            HomeGuard.running = guard
            pass(20)
        }

        fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(seconds, TimeUnit.SECONDS)

        fun opened(): Int {
            var n = 0
            while (true) {
                val next = shadowOf(app).nextStartedActivity ?: return n
                if (next.component?.className == MainActivity::class.java.name) n++
            }
        }
    }

    @Test
    fun theAppLeftBehindClosingDoesntStopHomeFromBringingKueTv() {
        val tv = Watching()
        tv.opened()
        tv.guard.cameToFront(google.packageName, google.className)
        tv.guard.cameToFront("com.android.tv.settings", "android.widget.FrameLayout")
        tv.opened()
        tv.pass(2)
        assertTrue("asked for again, as something came over it", tv.opened() > 0)
        // One that is really opened says its own name, and is let be.
        tv.guard.cameToFront("com.example.films", "com.example.films.Main")
        tv.opened()
        tv.pass(9)
        assertEquals(0, tv.opened())
    }

    @Test
    fun whosWatchingDoesntStayOverKueTvAsTheTvComesOn() {
        val tv = Watching()
        val chooser = google.packageName + ".profile.chooser.ProfileChooserActivity"
        tv.opened()
        tv.guard.cameToFront(google.packageName, chooser)
        tv.pass(2)
        assertEquals("opened by somebody: let be", 0, tv.opened())
        HomeGuard.waking = SystemClock.uptimeMillis()
        tv.guard.cameToFront(google.packageName, chooser)
        assertTrue("put up by the TV as it came on", tv.opened() > 0)
        tv.guard.cameToFront("com.android.tv.settings", "com.android.tv.settings.MainSettings")
        tv.pass(9)
        assertEquals("Settings is let be even then", 0, tv.opened())
    }
}
