// v2026.12.26
package art.kquinn.kuetv

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import java.net.URLEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** The box over a live channel, and its buttons, worked by a remote whose buttons are held down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class InfoBoxTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settle(ms: Long = 300) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(ms)
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun hold(key: Key, ms: Long) {
        rule.onRoot().performKeyInput {
            keyDown(key)
            advanceEventTime(ms)
            keyUp(key)
        }
        settle()
    }

    private fun shown(text: String) =
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun soon(what: String): Boolean {
        repeat(60) {
            if (shown(what)) return true
            Thread.sleep(50)
            settle(100)
        }
        return shown(what)
    }

    private fun watch(vararg urls: String) {
        rule.mainClock.autoAdvance = false
        val streams = urls.mapIndexed { i, url -> Stream(if (i == 0) "FHD" else "HD $i", url) }
        rule.setContent {
            PlayerScreen(
                listOf(Playable("Premier Sports 1", streams[0].url, streams = streams)),
                0,
                live = true,
                onClose = {},
            )
        }
        settle()
    }

    @Test
    fun okHeldOnPictureMovesOneStreamOnNotThroughThemAll() {
        // Many small files (.m3u8), so nothing is copied; nothing answers there.
        watch(*Array(6) { "http://127.0.0.1:1/$it.m3u8" })
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertTrue("on the first stream", shown("1 of 6"))
        hold(Key.DirectionCenter, 2_000)
        assertTrue("held for two seconds: the next stream", shown("2 of 6"))
    }

    @Test
    fun theButtonsWorkWhileAMessageKeepsTheBoxUp() {
        // A portal that doesn't answer: the box says so, and stays up saying it.
        watch("kuestalker:" + URLEncoder.encode("http://127.0.0.1:1|00:1A:79:AB:CD:EF", "UTF-8") + "/live")
        repeat(40) {
            Thread.sleep(50)
            settle(50)
        }
        // ▶ goes straight onto the buttons: Pause, then Record.
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        // Longer than the box stays up by itself. The message is still there, and so are the buttons.
        repeat(12) { settle(1_000) }
        assertTrue("the box is still up, with its message", shown("Premier Sports 1") && shown("Options"))
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue("▶ ▶ on to Options, and OK opens it", soon("Picture shape"))
    }

    @Test
    fun theBoxSaysWhoseStreamIsPlayingAndWhatIsOnThatOne() {
        rule.mainClock.autoAdvance = false
        val now = System.currentTimeMillis()
        val on = { title: String -> listOf(Programme(title, "", now - 600_000, now + 3_600_000, "")) }
        val streams =
            listOf(
                Stream("HD", "http://127.0.0.1:1/1.m3u8", place = "IRE"),
                Stream(
                    "FHD",
                    "http://127.0.0.1:1/2.m3u8",
                    place = "UK",
                    elsewhere = Elsewhere({ on("Rugby from Leeds") }, null),
                ),
            )
        val channel =
            Playable("Premier Sports 1", streams[0].url, streams = streams, guide = { on("Hurling from Cork") })
        rule.setContent { PlayerScreen(listOf(channel), 0, live = true, onClose = {}) }
        settle(1_500)
        press(Key.DirectionCenter)
        assertTrue("the Irish one, and its programme", shown("IRE HD · 1 of 2") && shown("Hurling from Cork"))
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        settle(1_500)
        assertTrue("the UK one, and its own programme", shown("UK FHD · 2 of 2") && shown("Rugby from Leeds"))
        assertFalse(shown("Hurling from Cork"))
    }

    @Test
    fun aHeldArrowGoesAlongARowAtAPaceAndNothingLateCounts() {
        val held = HeldArrow()
        // Sent 20 times a second for a second, along a row: about 7 moves, not 20.
        var moves = (0 until 20).count { !held.drops(across = true, sentAt = 1_000L + it * 50, now = 1_000L + it * 50) }
        assertEquals(7, moves)
        moves = (0 until 20).count { !held.drops(across = false, sentAt = 5_000L + it * 50, now = 5_000L + it * 50) }
        assertEquals("down a list, every one", 20, moves)
        assertTrue("one that waited in a busy spell is left out", held.drops(false, sentAt = 9_000, now = 9_400))
    }

    @Test
    fun theScreenIsDescribedOnlyForSomethingThatReadsIt() {
        val manager = rule.activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        fun service(pkg: String) =
            AccessibilityServiceInfo().also { info ->
                val from = ResolveInfo().apply { serviceInfo = ServiceInfo().apply { packageName = pkg } }
                AccessibilityServiceInfo::class.java
                    .getDeclaredField("mResolveInfo")
                    .apply { isAccessible = true }
                    .set(info, from)
            }
        val own = service(rule.activity.packageName)
        val shadow = Shadows.shadowOf(manager)
        shadow.setEnabledAccessibilityServiceList(listOf(own))
        ScreenReader.look(rule.activity)
        assertFalse("only KueTV's own Home watcher", ScreenReader.on)
        shadow.setEnabledAccessibilityServiceList(listOf(own, service("com.google.android.marvin.talkback")))
        ScreenReader.look(rule.activity)
        assertTrue("a real screen reader too", ScreenReader.on)
        shadow.setEnabledAccessibilityServiceList(emptyList())
        ScreenReader.look(rule.activity)
        assertTrue(ScreenReader.on)
    }
}
