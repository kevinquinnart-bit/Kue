// v2026.12.24
package art.kquinn.kuephone

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/** A website on the home screen renamed by tapping through its menu on a stand-in phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class RenameTest {
    private lateinit var activity: ComponentActivity

    private fun pass(steps: Int = 25) =
        repeat(steps) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
            Thread.sleep(10)
        }

    private fun roots(v: View): List<RootForTest> =
        (if (v is RootForTest) listOf(v) else emptyList()) +
            (if (v is ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList())

    private fun nodes(): List<SemanticsNode> {
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        return roots(activity.window.decorView).flatMap { all(it.semanticsOwner.rootSemanticsNode) }
    }

    private fun words(n: SemanticsNode) =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun shown() = nodes().flatMap { words(it) }

    private fun tap(name: String) {
        val n =
            nodes().firstOrNull { name in words(it) && it.config.getOrNull(SemanticsActions.OnClick) != null }
                ?: error("no \"$name\" to tap; on the screen: " + shown())
        n.config[SemanticsActions.OnClick].action!!.invoke()
        pass()
    }

    private fun type(text: String) {
        val n =
            nodes().firstOrNull { it.config.getOrNull(SemanticsActions.SetText) != null }
                ?: error("nowhere to type; on the screen: " + shown())
        n.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text))
        pass()
    }

    @Test
    fun aWebsiteIsRenamedFromItsMenu() {
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Pins.init(activity)
        Store.init(activity)
        val key = Pins.addWeb(activity, "https://mysite.example", "MySite")!!
        Store.update { Layout(home = listOf(AppItem(key))) }
        activity.setContent { Sheets.Show() }
        Nav.sheet = Sheet.AppMenu(key)
        pass()
        assertTrue("the menu isn't showing: " + shown(), "MySite" in shown())
        tap("Rename")
        type("My shop")
        tap("Save")
        assertEquals("My shop", Apps.labelOf(key))
        // Kept for next time, and its picture and address are untouched.
        Phone.init(activity)
        Pins.init(activity)
        assertEquals("My shop", Apps.labelOf(key))
        assertEquals("MySite", Pins.label(key))
        // Its own name back.
        Nav.sheet = Sheet.AppMenu(key)
        pass()
        assertTrue("the menu keeps the old name: " + shown(), "My shop" in shown())
        tap("Rename")
        tap("Its own name")
        assertEquals("MySite", Apps.labelOf(key))
    }
}
