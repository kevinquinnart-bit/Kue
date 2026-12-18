package art.kquinn.kuehealth
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

abstract class Shots {
    val t: LocalDate = LocalDate.now()
    val z: ZoneId = ZoneId.systemDefault()
    fun at(d: LocalDate, h: Int, m: Int = 0): Instant = d.atTime(h, m).atZone(z).toInstant()
    val walk = listOf(7 to 600L, 8 to 1500L, 9 to 300L, 12 to 900L, 13 to 450L, 17 to 1800L, 18 to 700L, 21 to 120L)
    fun day(back: Long, k: Double, off: Boolean): Day {
        val d = t.minusDays(back); val p = ArrayList<Piece>()
        for ((h, n) in walk) { val c = (n * k).toLong(); p += Piece("phone", at(d, h), at(d, h, 59), if (h == 13) 20 else c); if (!off || h > 12) p += Piece("VeryFit", at(d, h), at(d, h, 59), (c * 1.04).toLong()) }
        val s = Consensus.settle(p, d, z); return Day(d, s.total, s.total * 0.72, s.parts, s.phoneAdded, s.hours, s.by)
    }
    val days = listOf(day(6, 1.0, false), day(5, 0.5, false), day(4, 1.4, false), day(3, 0.8, true), day(2, 0.7, false), day(1, 1.1, true), day(0, 0.9, false))
    fun night(b: Long, m: Long) = Night(t.minusDays(b), at(t.minusDays(b + 1), 23, 20), at(t.minusDays(b), 7, 5), m, m / 5, m / 2, m - m / 5 - m / 2, 22)
    fun reading(quiet: Boolean) = Reading(days, if (quiet) listOf(night(6, 236), night(5, 240)) else listOf(night(0, 431), night(1, 402), night(2, 460), night(4, 380)), if (quiet) Heart(null, null, null, null, null) else Heart(52, 74, 131, 58, 71L to Instant.now()), setOf("phone", "VeryFit"), emptySet(), emptySet(), Instant.now(), "VeryFit" to (if (quiet) at(t.minusDays(5), 22) else Instant.now()))
    fun shot(name: String, quiet: Boolean = false, screen: @androidx.compose.runtime.Composable () -> Unit) {
        val a = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().visible().get()
        Health.state = "ok"; Health.phone = "on"; Health.reading = reading(quiet)
        a.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { screen() } }
        repeat(60) { if (it == 5) { Health.state = "ok"; Health.reading = reading(quiet) }; shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); Thread.sleep(5) }
        val v = a.window.decorView
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1179, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(3600, 1 shl 30)); v.layout(0, 0, 1179, 3600)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class TodayTest : Shots() {
    @Test fun draw() { shot("today") { TodayPage.Show({}, { _, _ -> }) } }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class QuietTest : Shots() {
    @Test fun draw() { shot("quiet", true) { TodayPage.Show({}, { _, _ -> }) } }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class DayStepsTest : Shots() {
    @Test fun draw() { shot("steps") { DayPage.Show(reading(false), t.minusDays(1), Part.STEPS, { _, _ -> }, {}) } }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class DaySleepTest : Shots() {
    @Test fun draw() { shot("sleep") { DayPage.Show(reading(false), t, Part.SLEEP, { _, _ -> }, {}) } }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class DayHeartTest : Shots() {
    @Test fun draw() { shot("heart") { androidx.compose.foundation.layout.Column { Charts.ScrubLine(listOf(7,8,9,10,12,13,17,18,21).mapIndexed { i, h -> (h + 0.5f) / 24 to listOf(61f,88f,79f,72f,95f,70f,112f,84f,66f)[i] }, Shades.Heart, androidx.compose.ui.unit.Dp(150f), 4) {}; DayPage.Show(reading(false), t, Part.HEART, { _, _ -> }, {}) } } }
}
