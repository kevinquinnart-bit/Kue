// v2026.12.27
package art.kquinn.kuetv

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.io.File
import java.nio.IntBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Recordings ticked and deleted together: by touch on a phone, and with the remote on a TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi")
class RecordingsTickTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val names = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel")

    private fun left(): List<String> = Recordings.here(rule.activity).map { it.name.removeSuffix(".ts") }.sorted()

    private fun settle(ms: Long) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 50).toInt()) {
            looper.idle()
            rule.mainClock.advanceTimeBy(50)
            Thread.sleep(4)
        }
        looper.idle()
    }

    private fun open(phone: Boolean) {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        names.forEach { File(Recordings.folder(rule.activity), "$it.ts").writeBytes(ByteArray(2 shl 20)) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            PartForChecks(
                Library(emptyList(), emptyList(), emptyList(), emptyList()),
                Favourites(rule.activity),
                "Recordings",
                phone = phone,
            )
        }
        settle(1_500)
    }

    private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun tap(text: String) {
        val all = rule.onAllNodes(hasText(text))
        all[all.fetchSemanticsNodes().size - 1].performClick()
        settle(500)
    }

    private fun box(name: String) = rule.onAllNodes(hasContentDescription("Select $name"))[0]

    private fun ticked(): Int =
        rule
            .onAllNodes(
                SemanticsMatcher("ticked") {
                    it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On
                }
            )
            .fetchSemanticsNodes()
            .size

    private fun picture(name: String) {
        val folder = System.getenv("KUE_PICTURES") ?: return
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use {
            rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @After
    fun clear() {
        Recordings.here(rule.activity).forEach { it.delete() }
    }

    @Test
    fun onAPhoneTheTickedOnesGoTogether() {
        open(phone = true)
        picture("tick-none")
        assertFalse("nothing to press until one is ticked", shown("Delete 1"))
        val (a, b) = Recordings.here(rule.activity).take(2).map { it.name.removeSuffix(".ts") }
        box(a).performClick()
        settle(300)
        assertEquals(1, ticked())
        // With one ticked, a tap anywhere on another ticks it, and doesn't open it.
        tap(b)
        assertEquals(2, ticked())
        picture("tick-two")
        tap("Delete 2")
        assertTrue(shown("Delete 2 recordings?"))
        assertEquals("not before it is asked", names.size, left().size)
        tap("Delete")
        settle(500)
        assertEquals(names - a - b, left())
        assertFalse(shown("Delete 2"))
    }

    @Test
    fun selectAllAndSelectNone() {
        open(phone = true)
        tap("Select all")
        picture("tick-all")
        assertTrue(shown("Delete " + names.size))
        tap("Select none")
        assertEquals(0, ticked())
        assertFalse(shown("Delete " + names.size))
        // Held, a recording is ticked.
        val a = Recordings.here(rule.activity)[0].name.removeSuffix(".ts")
        rule.onAllNodes(hasText(a))[0].performTouchInput { longClick() }
        settle(500)
        assertEquals(1, ticked())
        tap("Select all")
        tap("Delete " + names.size)
        tap("Delete")
        settle(500)
        assertEquals(emptyList<String>(), left())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
    fun onATvTheyAreChosenUnderDelete() {
        open(phone = false)
        assertFalse(shown("Select all"))
        tap("Watched or all")
        tap("Choose which")
        settle(300)
        assertTrue(shown("Select all"))
        val a = Recordings.here(rule.activity)[0].name.removeSuffix(".ts")
        tap(a)
        picture("tick-tv")
        assertTrue(shown("Delete 1"))
        tap("Delete 1")
        assertTrue(shown("Delete 1 recording?"))
        tap("Delete")
        settle(500)
        assertEquals(names - a, left())
        assertFalse("and it is over", shown("Select all"))
    }
}
