// v2026.12.28.2
package art.kquinn.kuetv

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.IntBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

/** The app driven with a remote's arrows: nothing on a page is passed over, and no press lands somewhere unexpected. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class ArrowsTest {
    /**
     * A TV: no touch, and Android's TV feature. It is cut off from the internet, as a row that comes from there would
     * turn up halfway through a walk.
     */
    @get:Rule(order = 0)
    val tv =
        object : ExternalResource() {
            private val nowhere =
                listOf("http", "https").flatMap { listOf("$it.proxyHost" to "127.0.0.1", "$it.proxyPort" to "1") }

            override fun after() = nowhere.forEach { (name, _) -> System.clearProperty(name) }

            override fun before() {
                nowhere.forEach { (name, to) -> System.setProperty(name, to) }
                InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
                Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
                    .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
            }
        }

    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private class Spot(val id: Int, val name: String, val x: Int, val y: Int, val tall: Int, val on: Boolean) {
        override fun toString() = "$name at $x,$y"
    }

    private fun spots(): List<Spot> =
        rule
            .onAllNodes(
                SemanticsMatcher("can have the remote") { it.config.getOrNull(SemanticsProperties.Focused) != null }
            )
            .fetchSemanticsNodes()
            .map { n ->
                val words =
                    n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                Spot(
                    n.id,
                    words.joinToString("/"),
                    (n.positionInRoot.x / 2).toInt(),
                    (n.positionInRoot.y / 2).toInt(),
                    n.size.height / 2,
                    n.config[SemanticsProperties.Focused],
                )
            }

    private fun on(): Spot? = spots().firstOrNull { it.on }

    private fun settle(ms: Long) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 50).toInt().coerceAtLeast(1)) {
            looper.idle()
            rule.mainClock.advanceTimeBy(50)
        }
        looper.idle()
    }

    private fun press(key: Key, thenWait: Long = 600) {
        rule.onAllNodes(isRoot())[0].performKeyInput { pressKey(key, 20) }
        settle(thenWait)
    }

    /** Where the remote goes with [key] pressed until it goes no further, its start included. */
    private fun walk(key: Key, most: Int = 120): List<Spot> {
        val path = ArrayList<Spot>()
        on()?.let { path += it }
        repeat(most) {
            press(key)
            val now = on() ?: throw AssertionError("the remote is on nothing after " + path.last())
            if (now.id == path.lastOrNull()?.id) return path
            path += now
        }
        return path
    }

    private fun library(): Library {
        val lists = listOf("UK | Entertainment", "UK | Sports", "UK | News", "IRE | Irish")
        return Library(
            lists.mapIndexed { i, n -> Category("L$i", n) },
            (0 until 40).map {
                Channel("c$it", "Channel ${100 + it} HD", "", "L" + it % 4, "http://127.0.0.1:1/$it.ts", 7)
            },
            listOf(Category("F", "Drama")),
            (0 until 80).map {
                Film("f$it", "Film ${100 + it}", "", "F", "http://127.0.0.1:1/movie/$it.mp4", 1000L - it, 5f, 2000)
            },
            listOf(Category("S", "Drama")),
            (0 until 80).map { Show("s$it", "Show ${100 + it}", "", "S") },
            account = Account("http://127.0.0.1:1", "someone", "p", ""),
        )
    }

    @After
    fun quiet() {
        LastLive.item = null
    }

    /**
     * [tv]: with the small TV showing, as it is once something has been watched. [ms]: how long it is left to settle.
     */
    private fun open(part: String, tv: Boolean = false, ms: Long = 2_000) {
        if (tv) LastLive.item = Playable("Channel 100", "http://127.0.0.1:1/1.ts")
        // Android's picture code, woken here: otherwise the first picture made off the screen stops the test.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        val library = library()
        val favourites = Favourites(rule.activity)
        favourites.toggleAll(library.channels.take(8).map { Favourites.key(it, true) })
        favourites.toggleAll(library.films.take(7).map { Favourites.key(it, true) })
        favourites.toggleAll(library.shows.take(7).map { Favourites.key(it) })
        rule.mainClock.autoAdvance = false
        rule.setContent { PartForChecks(library, favourites, part) }
        settle(ms)
    }

    @Test
    fun everySettingIsReachedWithDownAlone() {
        val page = mutableStateOf("")
        val library = library()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            key(page.value) {
                if (page.value.isNotEmpty()) PartForChecks(library, Favourites(rule.activity), "Settings", page.value)
            }
        }
        val wrong = ArrayList<String>()
        for (p in SettingsPlan.pages.map { it.name } - SettingsPlan.VPN) {
            page.value = p
            settle(1_500)
            // From the top bar.
            while (on() == null || on()!!.y > 50) press(Key.DirectionUp, 200).also { if (on() == null) return@also }
            val path = walk(Key.DirectionDown, 200)
            val all = spots().filter { it.y > 50 || path.any { s -> s.id == it.id } }
            // Choices side by side are one stop: ◀ ▶ go along them.
            val missed = all.filter { s ->
                path.none { it.id == s.id } &&
                    path.none { on ->
                        all.firstOrNull { it.id == on.id }?.let { it.y == s.y && it.tall == s.tall } == true
                    }
            }
            // The two columns' lines can be level with each other, so by column as well.
            val passed = all.filter { s -> path.none { it.id == s.id } && s.tall > 41 }
            if (missed.isNotEmpty() || passed.isNotEmpty()) wrong += "$p: " + (missed + passed).distinct()
            val last = path.last().name
            if (last != "Back to Settings") wrong += "$p ends on $last: " + path.takeLast(6)
            val up = walk(Key.DirectionUp, 200)
            if (up.last().y > 50) wrong += "$p: ▲ ends on " + up.last()
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun downFromTheBarIsTheFirstThingAndSettingsBoxesEndAtTheirRow() {
        open("Settings")
        press(Key.DirectionDown)
        assertTrue(on().toString(), on()!!.name.startsWith("Search all settings"))
        press(Key.DirectionDown)
        assertTrue(on().toString(), on()!!.name.startsWith(SettingsPlan.WATCHING))
        val along = walk(Key.DirectionRight)
        assertEquals("the three in the row, and no further", 3, along.size)
        assertEquals(1, along.map { it.y }.distinct().size)
        press(Key.DirectionUp)
        assertTrue(on().toString(), on()!!.name.startsWith("Search all settings"))
    }

    @Test
    fun recordingsStartsOnItsFirstBox() {
        open("Recordings")
        press(Key.DirectionDown)
        assertTrue(on().toString(), on()!!.name.startsWith("Device"))
    }

    @Test fun postersKeepToTheirColumnHoweverFast() = columns("Movies")

    @Test fun seriesKeepToTheirColumnHoweverFast() = columns("Series")

    @Test fun appsKeepToTheirColumnHoweverFast() = columns("TV apps")

    @Test
    fun theSmallTvDoesntDrawTheRemoteAwayFromThePosters() {
        open("Movies", tv = true)
        settle(1_000)
        press(Key.DirectionDown)
        assertTrue(on().toString(), on()!!.name.startsWith("Sort"))
        press(Key.DirectionDown)
        val poster = on()!!
        assertTrue("the first poster, not the small TV: $poster", poster.tall > 100 && poster.x < 320)
        press(Key.DirectionUp)
        assertTrue(on().toString(), on()!!.name.startsWith("Sort"))
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        val small = on()!!
        assertTrue("▶ goes on to the small TV: $small", small.x > 600)
        press(Key.DirectionLeft)
        assertTrue("and ◀ back: " + on(), on()!!.name.startsWith("Watched"))
    }

    @Test
    fun goingDownTheGuideKeepsToTheMoment() {
        val now = System.currentTimeMillis()
        val minute = 60_000L
        for (i in 0 until 40) NowNext.keepForChecks(
            "c$i",
            // Every other channel has a long film on; the rest a run of half hours.
            if (i % 2 == 1)
                listOf(
                    Programme("Before $i", "", now - 100 * minute, now - 70 * minute, ""),
                    Programme("Now $i", "", now - 70 * minute, now + 150 * minute, ""),
                    Programme("After $i", "", now + 150 * minute, now + 200 * minute, ""),
                )
            else
                (-3..8).map { n ->
                    Programme(
                        (if (n == 0) "Now " else if (n < 0) "Before " else "After ") + i,
                        "",
                        now + (n * 30 - 10) * minute,
                        now + (n * 30 + 20) * minute,
                        "",
                    )
                },
        )
        open("TV Guide", tv = true)
        press(Key.DirectionDown)
        assertEquals("the day shown", "Today", on()!!.name)
        press(Key.DirectionDown)
        assertTrue("the first channel's name: " + on(), on()!!.name.contains("Channel"))
        press(Key.DirectionRight)
        assertTrue("what is on now: " + on(), on()!!.name.startsWith("Now "))
        val x = on()!!.x
        for (gap in listOf(600L, 50L)) {
            val seen = ArrayList<Spot>()
            for (key in List(7) { Key.DirectionDown } + List(6) { Key.DirectionUp }) {
                press(key, gap)
                seen += on()!!
            }
            assertEquals(
                "a press each $gap ms: $seen",
                emptyList<Spot>(),
                seen.filterNot { it.name.startsWith("Now ") },
            )
            assertEquals("a channel at a time: $seen", 7, seen.take(7).map { it.name }.distinct().size)
            settle(600)
            press(Key.DirectionUp)
        }
        assertEquals("the guide hasn't slid sideways", x, on()!!.x)
    }

    private fun columns(part: String) {
        open(part)
        settle(1_000)
        while (true) {
            val before = on()
            press(Key.DirectionDown)
            if (on()!!.tall > 100) break
            check(on()?.id != before?.id) { "never came to the pictures: $before" }
        }
        while (on()!!.x > 320) press(Key.DirectionLeft)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        val column = on()!!
        for (gap in listOf(600L, 50L, 150L)) {
            val seen = ArrayList<Spot>()
            for (key in List(6) { Key.DirectionDown } + List(6) { Key.DirectionUp }) {
                press(key, gap)
                seen += on()!!
            }
            assertEquals("$part, a press each $gap ms: $seen", listOf(column.x), seen.map { it.x }.distinct())
            settle(1_000)
            assertEquals("back where it began, a press each $gap ms", column.name, on()!!.name)
            assertEquals("six different rows", 6, seen.take(6).map { it.name }.distinct().size)
        }
        // A row's end is its end.
        val row = walk(Key.DirectionRight)
        assertEquals(row.toString(), 1, row.map { it.y }.distinct().size)
    }

    @Test
    fun homeGoesRowByRowBothWays() {
        open("Home")
        settle(2_000)
        val down = walk(Key.DirectionDown).map { it.name }
        val up = walk(Key.DirectionUp).map { it.name }
        assertTrue("several rows: $down", down.size > 3)
        // Up may go one further, to the banner over the tiles.
        assertEquals(down.reversed(), up.take(down.size))
    }

    @Test
    fun downOnHomeBeforeItsRowsAreThereStillGoesToTheFirst() {
        open("Home", ms = 100)
        val tile = on()
        press(Key.DirectionDown, 0)
        settle(2_000)
        val row = on()!!
        assertTrue("from $tile to $row", row.y > tile!!.y && "Channel 100" in row.name)
    }

    @Test
    fun aGridsNextPlace() {
        // 12 things, 5 to a row: 0-4, 5-9, 10 and 11.
        val to = { key: Key, from: Int -> gridStep(key, from, 5, 12) }
        assertEquals(7, to(Key.DirectionDown, 2))
        assertEquals("a short last row: its last", 11, to(Key.DirectionDown, 9))
        assertEquals("no further down", 10, to(Key.DirectionDown, 10))
        assertEquals(5, to(Key.DirectionUp, 10))
        assertNull("out at the top", to(Key.DirectionUp, 3))
        assertEquals("a row's end", 4, to(Key.DirectionRight, 4))
        assertEquals("the last of all", 11, to(Key.DirectionRight, 11))
        assertNull("out at the side", to(Key.DirectionLeft, 5))
        assertEquals(6, to(Key.DirectionLeft, 7))
        assertNull(gridStep(Key.DirectionDown, -1, 5, 12))
    }

    @Test
    fun boxesFollowOnDownOneColumnThenTheNext() {
        val (a, b, c) = List(3) { FlowSpot() }
        val end = FlowEnd()
        joinUp(listOf(a to 0, b to 0, c to 1), end)
        assertEquals(b, a.next)
        assertEquals("the foot of one column, the head of the next", c, b.next)
        assertNull("then the end", c.next)
        assertTrue("▲ at the head of a column leaves the boxes", a.heads && c.heads && !b.heads)
        assertEquals(c, end.last)
    }

    @Test
    fun thePhonesStripShowsTheSectionChosen() {
        assertEquals("in sight already", 100, stripScroll(100, 700, 150, 400))
        assertEquals("off to the right", 500, stripScroll(100, 700, 900, 1200))
        assertEquals("off to the left", 40, stripScroll(100, 700, 40, 300))
        assertEquals("never before the start", 0, stripScroll(100, 700, -56, 100))
    }
}
