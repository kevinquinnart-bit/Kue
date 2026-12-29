// v2026.12.29
package art.kquinn.kuetv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.IntBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The way out of KueTV to the TV's own home screen: always in sight, reached with the remote, and it really leaves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class ExitTest {
    @get:Rule(order = 0)
    val tv =
        object : ExternalResource() {
            override fun before() {
                InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
                    .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
            }
        }

    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private class Spot(val name: String, val left: Float, val right: Float, val on: Boolean)

    private fun spots(): List<Spot> =
        rule
            .onAllNodes(
                SemanticsMatcher("can have the remote") { it.config.getOrNull(SemanticsProperties.Focused) != null }
            )
            .fetchSemanticsNodes()
            .map { n ->
                Spot(
                    (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())
                        .joinToString("/"),
                    n.boundsInRoot.left / 2,
                    n.boundsInRoot.right / 2,
                    n.config[SemanticsProperties.Focused],
                )
            }

    private fun on(): String = spots().firstOrNull { it.on }?.name ?: "nothing"

    private fun settle(ms: Long) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 50).toInt()) {
            looper.idle()
            rule.mainClock.advanceTimeBy(50)
        }
        looper.idle()
    }

    /** Whether KueTV is the home screen is read on another thread. */
    private fun waitForTheOtherThread() =
        repeat(20) {
            Thread.sleep(50)
            settle(50)
        }

    private fun press(key: Key) {
        rule.onAllNodes(isRoot())[0].performKeyInput { pressKey(key, 20) }
        settle(600)
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle(600)
    }

    private fun watcher(on: Boolean) =
        Settings.Secure.putString(
            rule.activity.contentResolver,
            "enabled_accessibility_services",
            if (on) rule.activity.packageName + "/" + HomeGuard::class.java.name else "",
        )

    private fun open(part: String, text: Float = 1f) {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        val library =
            Library(
                listOf(Category("1", "UK | Entertainment")),
                (0 until 20).map { Channel("c$it", "Channel ${100 + it}", "", "1", "http://127.0.0.1:1/$it.ts", 7) },
                emptyList(),
                emptyList(),
                account = Account("http://127.0.0.1:1", "someone", "p", ""),
            )
        val favourites = Favourites(rule.activity)
        favourites.toggleAll(library.channels.take(8).map { Favourites.key(it, true) })
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(
                LocalTextScale provides text,
                LocalDensity provides Density(LocalDensity.current.density, text),
            ) {
                PartForChecks(library, favourites, part)
            }
        }
        settle(2_000)
    }

    private fun picture(name: String) {
        val folder = System.getenv("KUE_PICTURES") ?: return
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use {
            rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @After
    fun quiet() {
        watcher(false)
        HomeGuard.left(rule.activity, false)
        Exit.asking = false
        Weather.showForChecks(null)
    }

    private fun wentHome(): Boolean {
        val next = Shadows.shadowOf(rule.activity).nextStartedActivity ?: return false
        return next.action == Intent.ACTION_MAIN && next.hasCategory(Intent.CATEGORY_HOME)
    }

    @Test
    fun onHomeItComesAfterSettingsAndBackLandsOnIt() {
        watcher(true)
        open("Home")
        picture("home")
        back()
        assertEquals(Exit.NAME, on())
        val exit = spots().single { it.name == Exit.NAME }
        assertTrue("slid into sight: ${exit.left} to ${exit.right}", exit.left > 0 && exit.right <= 960)
        picture("home-exit")
        press(Key.DirectionLeft)
        assertFalse("◀ goes back to the tiles: " + on(), on() == Exit.NAME)
        back()
        assertFalse(wentHome())
        press(Key.DirectionCenter)
        assertTrue("to the TV's own home screen", wentHome())
        assertTrue("KueTV closes behind it", rule.activity.isFinishing)
        assertTrue("and the Home button is the TV's own", HomeGuard.left(rule.activity))
    }

    @Test
    fun backLandsOnItFromTheRowsBelowToo() {
        watcher(true)
        open("Home")
        press(Key.DirectionDown)
        assertTrue("on a channel: " + on(), "Channel" in on())
        back()
        assertEquals(Exit.NAME, on())
    }

    @Test
    fun backLandsOnItOnceKueTvBecomesTheHomeScreen() {
        open("Home")
        watcher(true)
        TvHome.changed()
        waitForTheOtherThread()
        back()
        assertEquals(Exit.NAME, on())
    }

    @Test
    fun backNeverClosesTheTvsHomeScreen() {
        val entry = ComponentName(rule.activity.packageName, "art.kquinn.kuetv.TvHome")
        fun home(on: Int) = rule.activity.packageManager.setComponentEnabledSetting(entry, on, 1)
        home(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        assertTrue(TvHome.isOn(rule.activity))
        var page by mutableStateOf(false)
        var heard = 0
        rule.setContent {
            BackStays()
            if (page) BackHandler { heard++ }
        }
        waitForTheOtherThread()
        back()
        assertFalse("still opening", rule.activity.isFinishing)
        page = true
        settle(300)
        back()
        assertEquals("a page's own Back comes first", 1, heard)
        page = false
        home(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        TvHome.changed()
        waitForTheOtherThread()
        back()
        assertTrue("where it isn't, Back leaves as it always has", rule.activity.isFinishing)
    }

    @Test
    fun alongTheTilesItComesLast() {
        open("Home")
        val passed = ArrayList<String?>()
        repeat(14) {
            press(Key.DirectionRight)
            passed += on()
        }
        assertEquals(Exit.NAME, on())
        assertEquals("straight after Settings", "Settings", passed[passed.indexOf(Exit.NAME) - 1])
    }

    @Test
    fun itIsTheLastThingInTheBarOnEveryOtherPage() {
        open("Live TV")
        val exit = spots().single { it.name == Exit.NAME }
        assertTrue("whole on the screen: ${exit.left} to ${exit.right}", exit.left > 0 && exit.right <= 960)
        picture("live")
        press(Key.DirectionUp)
        repeat(14) { press(Key.DirectionRight) }
        assertEquals(Exit.NAME, on())
        picture("live-exit")
        press(Key.DirectionLeft)
        assertEquals("Settings", on())
    }

    @Test
    fun theLargestTextLeavesItInSight() {
        // With the weather there too, which takes more of the bar.
        Weather.showForChecks("-12°")
        open("Live TV", 1.2f)
        picture("live-largest")
        for (name in listOf("Settings", Exit.NAME)) {
            val it = spots().single { it.name == name }
            assertTrue("$name whole: ${it.left} to ${it.right}", it.right - it.left > 36 && it.right <= 960)
        }
    }

    @Test
    fun theWatcherLetsTheTvBeUntilKueTvIsOpenedAgain() {
        val context: Context = rule.activity
        watcher(true)
        assertTrue(Launcher.isHome(context))
        assertFalse(HomeGuard.left(context))
        HomeGuard.left(context, true)
        assertTrue(HomeGuard.left(context))
        // The TV switched on again.
        HomeGuard.wakeUp(context, "a check")
        assertFalse(HomeGuard.left(context))
    }
}
