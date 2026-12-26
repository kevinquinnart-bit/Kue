package art.kquinn.kuetv

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class NavWalkTest {
    @get:Rule(order = 0) val notTouch = object : org.junit.rules.ExternalResource() { override fun before() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication().packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true) } }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    class Spot(val id: Int, val name: String, val l: Int, val t: Int, val r: Int, val b: Int, val seen: Float, val on: Boolean) {
        override fun toString() = "$name [$l,$t ${r - l}x${b - t}${if (seen < 0.98f) " seen " + (seen * 100).toInt() + "%" else ""}]"
    }
    private val focusable = SemanticsMatcher("focusable") { it.config.getOrNull(SemanticsProperties.Focused) != null }
    private fun spots(): List<Spot> = rule.onAllNodes(focusable).fetchSemanticsNodes(atLeastOneRootRequired = false).map { n ->
        val words = n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("/") { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString("/")
        val p: Offset = n.positionInRoot; val v = n.boundsInRoot
        val area = n.size.width.toFloat() * n.size.height
        Spot(n.id, words.take(34).replace('\n', ' ').ifEmpty { "?" }, (p.x / 2).toInt(), (p.y / 2).toInt(), ((p.x + n.size.width) / 2).toInt(), ((p.y + n.size.height) / 2).toInt(), if (area == 0f) 1f else v.width * v.height / area, n.config[SemanticsProperties.Focused])
    }
    private fun on(all: List<Spot>) = all.filter { it.on }.minByOrNull { (it.r - it.l) * (it.b - it.t) }
    private fun settle(ms: Long) { val s = Shadows.shadowOf(Looper.getMainLooper()); var left = ms
        while (left > 0) { s.idle(); rule.mainClock.advanceTimeBy(minOf(50, left)); left -= 50 }; s.idle() }
    private fun press(k: Key, wait: Long) { rule.onAllNodes(isRoot())[0].performKeyInput { pressKey(k, 30) }; settle(wait) }
    private val out = StringBuilder()
    private fun say(s: String) { out.append(s).append('\n') }

    private fun walk(k: Key, wait: Long, max: Int): List<Spot?> {
        val path = ArrayList<Spot?>(); var same = 0
        path += on(spots())
        for (i in 0 until max) { press(k, wait); val now = on(spots()); if (now?.id == path.last()?.id) { if (++same == 2) break } else { same = 0; path += now } }
        return path
    }

    private fun library(): Library {
        val live = listOf("UK | Entertainment", "UK | Sports", "UK | News", "IRE | Irish", "UK | Kids", "UK | Movies", "UK | Music", "US | Sports", "UK | Documentaries", "World").mapIndexed { i, n -> Category("L$i", n) }
        val ch = (0 until 120).map { i -> Channel("c$i", (if (i % 10 == 1) "Sports " else "Channel ") + (100 + i) + " HD", "", "L" + i % 10, "http://127.0.0.1:1/$i.ts", if (i % 3 == 0) 7 else 0) }
        val fc = (0 until 14).map { Category("F$it", "Movies $it") }
        val films = (0 until 150).map { Film("f$it", "Film number ${100 + it}", "", "F" + it % 14, "http://127.0.0.1:1/movie/$it.mp4", 1000L + it, 5f + it % 5, 1990 + it % 35) }
        val sc = (0 until 12).map { Category("S$it", "Shows $it") }
        val shows = (0 until 100).map { Show("s$it", "Series number ${100 + it}", "", "S" + it % 12) }
        return Library(live, ch, fc, films, sc, shows, account = Account("http://127.0.0.1:1", "someone", "p", ""))
    }

    private fun check(name: String, part: String, page: String? = null, downs: Int = 40, rows: Boolean = true, tv: Boolean = true) {
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
        val c = rule.activity; val lib = library(); val fav = Favourites(c)
        runCatching { for (i in 0 until 9) fav.toggleAll(listOf(Favourites.key(lib.channels[i], true))) }
        CloudRecorder.set(c, "http://127.0.0.1:1", "0123456789abcdef")
        val now0 = System.currentTimeMillis()
        for (i in 0 until 120) NowNext.keepForChecks("c$i", (0 until 14).map { n -> val len = if (i % 3 == 1) 90 else if (i % 3 == 2) 30 else 60; Programme("P$i-$n", "", now0 + (n - 3) * len * 60_000L - 600_000, now0 + (n - 2) * len * 60_000L - 600_000, "about") })
        if (tv) LastLive.item = Playable("Channel 100", "http://127.0.0.1:1/1.ts")
        rule.mainClock.autoAdvance = false
        rule.setContent { PartForChecks(lib, fav, part, page, false) }
        settle(1500); Thread.sleep(800); settle(1500)
        try {
            say("#### $name  start: " + on(spots()))
            val down = walk(Key.DirectionDown, 700, downs)
            say("DOWN: " + down.joinToString("\n      ") { it.toString() })
            say("  at the end, on screen: " + spots().filter { it.seen > 0.3f && it.t > 60 }.joinToString(" · ") { it.name + "@" + it.l + "," + it.t })
            val up = walk(Key.DirectionUp, 700, downs + 6)
            say("UP:   " + up.joinToString("\n      ") { it.toString() })
            val fast = walk(Key.DirectionDown, 70, downs)
            settle(1000)
            say("FAST DOWN same as slow: " + (fast.map { it?.name } == down.map { it?.name } || fast.map { it?.name }.drop(1) == down.map { it?.name }) + "  " + fast.joinToString(" > ") { it?.name ?: "LOST" })
            walk(Key.DirectionUp, 200, downs + 6)
            if (rows) {
                var last: Int? = null; var still = 0
                for (i in 0 until downs) {
                    val from = on(spots()) ?: break
                    val right = walk(Key.DirectionRight, 500, 16)
                    val left = walk(Key.DirectionLeft, 500, 18)
                    say("ROW " + right.joinToString(" > ") { it?.let { s -> s.name + "@" + s.l + "," + s.t + (if (s.seen < 0.98f) " HALF" else "") } ?: "LOST" })
                    say("  BACK " + left.joinToString(" > ") { it?.let { s -> s.name + "@" + s.l + "," + s.t + (if (s.seen < 0.98f) " HALF" else "") } ?: "LOST" })
                    // back to where the row began, as near as the arrows get
                    for (n in 0 until 6) if (on(spots())?.id != from.id && (on(spots())?.l ?: 0) < from.l) press(Key.DirectionRight, 500)
                    press(Key.DirectionDown, 700)
                    val now = on(spots())?.id
                    if (now == last || now == from.id) { if (++still == 2) break } else still = 0
                    last = now
                }
            }
        } catch (e: Throwable) { say("STOPPED: $e") }
        File("build/shots").mkdirs(); File("build/shots/walk-" + name.replace(' ', '_') + ".txt").writeText(out.toString())
    }

    private fun inside(name: String, part: String, downs: Int, page: Boolean = true) {
        val c = rule.activity; val lib = library(); val fav = Favourites(c)
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1))
        rule.mainClock.autoAdvance = false
        rule.setContent { PartForChecks(lib, fav, part, null, false) }
        settle(2500)
        try {
            repeat(downs) { press(Key.DirectionDown, 500) }
            say("#### $name on " + on(spots())); press(Key.DirectionCenter, 1500); Thread.sleep(1500); settle(1500)
            say("opened, on: " + on(spots()) + " of " + spots().filter { it.seen > 0.3f }.joinToString(" · ") { it.name + "@" + it.l + "," + it.t })
            val d = walk(Key.DirectionDown, 700, 14); say("DOWN " + d.joinToString(" > ") { it?.toString() ?: "LOST" })
            val u = walk(Key.DirectionUp, 700, 18); say("UP " + u.joinToString(" > ") { it?.toString() ?: "LOST" })
            say("RIGHT " + walk(Key.DirectionRight, 500, 14).joinToString(" > ") { it?.toString() ?: "LOST" })
        } catch (e: Throwable) { say("STOPPED: $e") }
        File("build/shots").mkdirs(); File("build/shots/walk-in-" + name.replace(' ', '_') + ".txt").writeText(out.toString())
    }
    @Test fun chan() = check("Two columns", "Settings", "Channels and guide", rows = false, tv = false)
    @Test fun inFilm() = inside("film", "Movies", 3)
    @Test fun inShow() = inside("show", "Series", 3)
    @Test fun inCatchUp() = inside("catch-up channel", "Catch-up", 2)
    @Test fun inGuide() = inside("guide channel", "TV Guide", 2)
    @Test fun home() = check("Home", "Home", downs = 12)
    @Test fun live() = check("Live TV", "Live TV", downs = 14)
    @Test fun guide() = check("TV Guide", "TV Guide", downs = 14)
    @Test fun catchup() = check("Catch-up", "Catch-up", downs = 14)
    @Test fun films() = check("Movies", "Movies", downs = 10)
    @Test fun series() = check("Series", "Series", downs = 10)
    @Test fun recordings() = check("Recordings", "Recordings")
    @Test fun apps() = check("TV apps", "TV apps", downs = 6)
    @Test fun search() = check("Search", "Search", downs = 14)
    @Test fun settings() = check("Settings", "Settings")
    @Test fun set1() = check("Set " + SettingsPlan.pages[0].name, "Settings", SettingsPlan.pages[0].name, rows = false)
    @Test fun set2() = check("Set " + SettingsPlan.pages[1].name, "Settings", SettingsPlan.pages[1].name, rows = false)
    @Test fun set3() = check("Set " + SettingsPlan.pages[2].name, "Settings", SettingsPlan.pages[2].name, rows = false)
    @Test fun set4() = check("Set " + SettingsPlan.pages[3].name, "Settings", SettingsPlan.pages[3].name, rows = false)
    @Test fun set5() = check("Set " + SettingsPlan.pages[4].name, "Settings", SettingsPlan.pages[4].name, rows = false)
    @Test fun set6() = check("Set " + SettingsPlan.pages[5].name, "Settings", SettingsPlan.pages[5].name, rows = false)
    @Test fun set7() = check("Set " + SettingsPlan.pages[6].name, "Settings", SettingsPlan.pages[6].name, rows = false)
    @Test fun set8() = check("Set " + SettingsPlan.pages[7].name, "Settings", SettingsPlan.pages[7].name, rows = false)
}
