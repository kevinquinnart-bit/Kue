// v2026.12.26
package art.kquinn.kuetv

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import java.nio.IntBuffer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The names in Home's boxes show whole at every text size, on a narrow phone and on a TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class HomeNamesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** The test screen's drawing library has to be started on this thread, not by whatever first reads a picture. */
    @Before
    fun startDrawing() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
    }

    private fun everyNameShows(phone: Boolean) {
        val library =
            Library(
                listOf(Category("1", "UK")),
                listOf(Channel("10", "BBC One", "", "1", "http://tv.example/10.ts", 0)),
                emptyList(),
                emptyList(),
            )
        var scale by mutableStateOf(1f)
        rule.setContent {
            val d = LocalDensity.current
            key(scale) {
                CompositionLocalProvider(
                    LocalTextScale provides scale,
                    LocalDensity provides Density(d.density, d.fontScale * scale),
                ) {
                    PartForChecks(library, Favourites(rule.activity), "Home", phone = phone)
                }
            }
        }
        val names = Section.entries.map { it.label }
        for (size in Choices.textSizeScales) {
            scale = size
            rule.waitForIdle()
            val words = SemanticsMatcher("words") { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
            val seen = ArrayList<String>()
            val cut = ArrayList<String>()
            rule.onAllNodes(words, useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
                val got = ArrayList<TextLayoutResult>()
                n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(got)
                val r = got.firstOrNull() ?: return@forEach
                val name = r.layoutInput.text.text
                if (name !in names) return@forEach
                seen += name
                if (r.lineCount > 1 || r.isLineEllipsized(0)) cut += name
            }
            assertEquals("at $size, of $seen", emptyList<String>(), cut)
            assertEquals("the boxes are there at $size", true, seen.containsAll(listOf("Recordings", "Catch-up")))
        }
    }

    @Test fun onATv() = everyNameShows(phone = false)

    @Test
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    fun onAPhone() = everyNameShows(phone = true)
}
