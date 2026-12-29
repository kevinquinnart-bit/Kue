// v2026.12.29
package art.kquinn.kuetv

import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import org.junit.Assert.assertEquals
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

/**
 * Settings as a TV and a phone show them: every word in full at each text size, and the remote going where it should.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class SettingsPagesTest {
    /**
     * A real TV: worked by a remote, where a test screen starts as a touch one and the remote can land on nothing; and
     * known as a TV, so a page scrolls to keep the line the remote is on a third of the way down.
     */
    @get:Rule(order = 0)
    val aTv =
        object : ExternalResource() {
            override fun before() {
                InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
                    .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
            }
        }

    /** A cloud recorder that answers, with its subtitles switched off. */
    private val recorder = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val ADD_ONS = "My add-ons"

    private var page by mutableStateOf<String?>(null)
    private var scale by mutableStateOf(1f)

    private fun open(phone: Boolean) {
        val account = Account("http://tv.example", "someone", "p", "")
        val library =
            Library(
                listOf(Category("1", "UK | Entertainment")),
                listOf(Channel("1", "BBC One", "", "1", "http://tv.example/1.ts", 7)),
                emptyList(),
                emptyList(),
                account = account,
            )
        Providers.keep(rule.activity, account)
        Providers.keep(rule.activity, Account("http://other.example", "another", "p", ""))
        RecordOn.set(rule.activity, RecordOn.BOTH)
        rule.setContent {
            val d = LocalDensity.current
            key(page, scale) {
                CompositionLocalProvider(
                    LocalTextScale provides scale,
                    LocalDensity provides Density(d.density, d.fontScale * scale),
                ) {
                    when (page) {
                        // The VPN page and My add-ons open over the main screen.
                        SettingsPlan.VPN -> CompositionLocalProvider(LocalPhone provides phone) { VpnForChecks() }
                        ADD_ONS -> CompositionLocalProvider(LocalPhone provides phone) { AddOnsForChecks() }
                        else -> PartForChecks(library, Favourites(rule.activity), "Settings", page, phone)
                    }
                }
            }
        }
        settle()
    }

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    /** The words on the page that don't all show. */
    private fun cutShort(): List<String> {
        val words = SemanticsMatcher("words") { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
        return rule.onAllNodes(words, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n ->
            val got = ArrayList<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(got)
            val r = got.firstOrNull() ?: return@mapNotNull null
            val last = r.lineCount - 1
            val whole = r.layoutInput.text.text.trimEnd()
            whole.takeIf {
                it.isNotEmpty() && (r.isLineEllipsized(last) || r.getLineEnd(last, visibleEnd = true) < it.length)
            }
        }
    }

    private fun everyPageShowsEveryWord(phone: Boolean) {
        open(phone)
        val pages = SettingsPlan.pages.filterNot { (it.tvOnly && phone) || (it.phoneOnly && !phone) }.map { it.name }
        for (size in Choices.textSizeScales) for (p in listOf(null) + pages + ADD_ONS) {
            page = p
            scale = size
            settle()
            assertEquals((p ?: "Settings") + " at " + size, emptyList<String>(), cutShort())
        }
    }

    @Test fun onATvNothingIsCutShort() = everyPageShowsEveryWord(phone = false)

    @Test
    @Config(qualifiers = "w393dp-h852dp-xhdpi")
    fun onAPhoneNothingIsCutShort() = everyPageShowsEveryWord(phone = true)

    private fun theRecordersSwitchIsWhole(phone: Boolean) {
        recorder.createContext("/api/status") { e ->
            val status =
                """{"free_gb": 40, "plans": 0, "words": {"on": false, "now": "", "left": 0, "why": "", "large": true,
                "memory": 11900, "free": 9000, "cores": 2, "kind": "aarch64"}}"""
            e.sendResponseHeaders(200, status.length.toLong())
            e.responseBody.use { it.write(status.toByteArray()) }
        }
        recorder.start()
        try {
            open(phone)
            CloudRecorder.set(rule.activity, "http://127.0.0.1:" + recorder.address.port, "k".repeat(24))
            page = "Watching"
            val says = "Made by the recorder, ready before you watch · English"
            for (size in Choices.textSizeScales) {
                scale = size
                rule.waitUntil(10_000) {
                    rule.onAllNodesWithText(says, substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                settle()
                assertEquals("at $size", emptyList<String>(), cutShort())
            }
        } finally {
            recorder.stop(0)
            CloudRecorder.set(rule.activity, "", "")
        }
    }

    @Test fun onATvTheRecordersSwitchIsWhole() = theRecordersSwitchIsWhole(phone = false)

    @Test
    @Config(qualifiers = "w393dp-h852dp-xhdpi")
    fun onAPhoneTheRecordersSwitchIsWhole() = theRecordersSwitchIsWhole(phone = true)

    /** What the remote is on: its words, or its name where it is only a picture. */
    private fun remote(): String =
        rule.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" + ") {
            val words = it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { t -> t.text }
            (words.ifEmpty { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }).joinToString(
                " · "
            )
        }

    /** Where the remote has been, for the message when a step fails. */
    private val trail = ArrayList<String>()

    private fun press(key: Key) {
        rule.onAllNodes(isRoot())[0].performKeyInput { pressKey(key) }
        settle()
        trail += key.toString().substringAfterLast("Direction").substringAfterLast(' ') + " " + remote()
    }

    /** Presses [key], and says what the remote is on if that isn't what was expected. */
    private fun press(key: Key, lands: String, how: String) {
        press(key)
        assertTrue("$how, expected $lands · the remote is on: " + remote(), remote().startsWith(lands))
    }

    @Test
    fun theRemoteGoesIntoAPageDownItAcrossItAndBackOut() {
        open(phone = false)
        assertTrue("starts on the gear · the remote is on: " + remote(), remote().startsWith("Settings"))
        press(Key.DirectionDown, "Search all settings", "▼ from the gear")
        press(Key.DirectionDown, "Watching", "▼ to the first box, not the one nearest the search")
        press(Key.DirectionRight, "Channels and guide", "▶")
        press(Key.DirectionLeft, "Watching", "◀ back")
        press(Key.DirectionCenter, "Subtitles", "OK opens the page on its first setting")
        press(Key.DirectionDown, "Make missing subtitles", "▼ the next line")
        press(Key.DirectionRight)
        val across = remote()
        assertTrue(
            "▶ the other column · on: $across",
            listOf("Surround sound", "Night mode").any { across.startsWith(it) },
        )
        press(Key.DirectionLeft)
        assertTrue("◀ back · on: " + remote(), listOf("Subtitles", "Make missing").any { remote().startsWith(it) })
        val passed = ArrayList<String>()
        repeat(9) {
            press(Key.DirectionDown)
            passed += remote()
        }
        assertTrue("▼ goes on from one section to the next: $passed", passed.any { it.startsWith("When KueTV opens") })
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertTrue("Back returns to the box it came from · on: " + remote(), remote().startsWith("Watching"))
    }

    private fun on(): SemanticsNode? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    /** The bar along the top ends here. */
    private val barEnds = 110f

    private fun called(n: SemanticsNode): String =
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" · ") { it.text }
            ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()

    @Test
    fun theRemoteReachesEverySetting() {
        open(phone = false)
        val pages = SettingsPlan.pages.filterNot { it.phoneOnly || it.name == SettingsPlan.VPN }.map { it.name }
        for (p in pages) {
            page = p
            settle()
            trail.clear()
            trail += "starts on " + remote()
            val all =
                rule
                    .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused))
                    .fetchSemanticsNodes()
                    .filter { it.positionInRoot.y >= barEnds }
            val seen = HashMap<Int, SemanticsNode>()
            /** One press; false once the remote can go no further that way, or is in the bar along the top. */
            fun step(key: Key): Boolean {
                val from = on()?.id
                press(key)
                val to = on() ?: return false
                if (to.positionInRoot.y < barEnds) return false
                seen[to.id] = to
                return to.id != from
            }
            // From the gear into the page, then all the way down each side and back up to the gear.
            for (side in listOf(Key.DirectionLeft, Key.DirectionRight)) {
                step(Key.DirectionDown)
                step(side)
                for (way in listOf(Key.DirectionDown, Key.DirectionUp)) {
                    var left = 120
                    while (left-- > 0 && step(way)) Unit
                }
                assertTrue("$p: ▲ ends on the gear · $trail", remote().startsWith("Settings"))
            }
            // Choices side by side count as reached when one of them is: ◀ ▶ go along them.
            val rows = seen.values.map { it.layoutInfo.coordinates.parentLayoutCoordinates }
            val missed =
                all.filterNot { it.id in seen || it.layoutInfo.coordinates.parentLayoutCoordinates in rows }
                    .map(::called)
            assertEquals("$p: can't be reached with the remote · $trail", emptyList<String>(), missed)
        }
    }

    @Test
    fun theColumnsComeOutEven() {
        assertEquals(0, columnBreak(emptyList(), 10))
        assertEquals(1, columnBreak(listOf(300), 10))
        assertEquals(1, columnBreak(listOf(100, 100), 10))
        assertEquals(2, columnBreak(listOf(360, 340, 480, 130), 12))
        assertEquals(1, columnBreak(listOf(900, 100, 100, 100), 12))
        // A long list at the end has a column of its own.
        assertEquals(4, columnBreak(listOf(150, 200, 150, 150, 2000), 12))
        assertEquals(2012, tallerColumn(listOf(150, 200, 150, 150, 2000), 12, 4))
    }
}
