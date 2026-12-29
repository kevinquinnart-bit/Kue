// v2026.12.29
package art.kquinn.kuetv

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.ConnectException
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

/** What KueTV says about being the TV's home screen: when it has lost its place, and on the way out. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TvHomeCardsTest {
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

    private val before = TvHome.onTv

    @After
    fun quiet() {
        TvHome.onTv = before
        TvHome.asking = false
        TvHome.doing = ""
        TvHome.wrong = ""
        Exit.asking = false
    }

    /** Lets time pass. Changes are passed on by hand, as an earlier test can end with the app's own way of it stuck. */
    private fun settle(ms: Long) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 50).toInt()) {
            looper.idle()
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeBy(50)
        }
        looper.idle()
    }

    private fun press(key: Key) {
        rule.onAllNodes(isRoot())[0].performKeyInput { pressKey(key, 20) }
        settle(600)
    }

    private fun words(): String =
        rule
            .onAllNodes(SemanticsMatcher("has words") { it.config.getOrNull(SemanticsProperties.Text) != null })
            .fetchSemanticsNodes()
            .joinToString(" | ") { n -> n.config[SemanticsProperties.Text].joinToString("/") { it.text } }

    private fun show(what: @Composable () -> Unit) {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalPhone provides false) {
                Box(Modifier.fillMaxSize().background(Looks.backdrop)) { what() }
            }
        }
        settle(1_000)
    }

    private fun picture(name: String) {
        val folder = System.getenv("KUE_PICTURES") ?: return
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use {
            rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Composable
    private fun Question() {
        val context = LocalContext.current
        Box(
            Modifier.fillMaxSize().onPreviewKeyEvent {
                answered(it, { TvHome.yes(context) }) { TvHome.no(context) }
            }
        ) {
            if (TvHome.asking) TvHomePopUp(Modifier.align(Alignment.TopCenter))
        }
    }

    @Test
    fun backLeavesTheTvAsItIs() {
        TvHome.asking = true
        show { Question() }
        picture("home-question")
        assertTrue(words(), "Make KueTV the home screen again?" in words())
        press(Key.Back)
        assertFalse(TvHome.asking)
        assertFalse(words(), "home screen" in words())
    }

    @Test
    fun okAsksTheTvAndSaysWhatWentWrong() {
        TvHome.onTv = { _, _, _ -> throw ConnectException("refused") }
        TvHome.asking = true
        show { Question() }
        press(Key.DirectionCenter)
        for (i in 0 until 60) if (TvHome.wrong.isEmpty()) settle(100).also { Thread.sleep(50) }
        settle(300)
        picture("home-question-wrong")
        assertTrue(words(), "Turn on USB debugging" in words())
        assertFalse("not written down as KueTV's", TvHome.wanted(rule.activity))
        press(Key.Back)
        assertFalse(TvHome.asking)
        assertEquals("", TvHome.wrong)
    }

    @Test
    fun exitSaysKueTvComesBack() {
        Exit.asking = true
        show { Box(Modifier.fillMaxSize()) { ExitCard(Modifier.align(Alignment.Center)) } }
        picture("home-exit-card")
        assertTrue(words(), "Go to the TV's own home screen" in words())
        assertTrue(words(), "KueTV opens again when the TV next comes on" in words())
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFalse("Stay in KueTV", Exit.asking)
    }
}
