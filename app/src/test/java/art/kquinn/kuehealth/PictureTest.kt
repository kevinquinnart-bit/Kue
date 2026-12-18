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
    protected val a by lazy { Robolectric.buildActivity(MainActivity::class.java).create().start().resume().visible().get() }
    protected fun shot(name: String, page: String, days: List<Day>, phone: String) {
        a; Health.state = "ok"; Health.phone = phone
        Health.reading = Reading(days, emptyList(), Heart(null, null, null, null, null), days.flatMap { it.parts.keys }.toSet(), emptySet(), emptySet(), Instant.now())
        a.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { if (page == "today") TodayPage.Show {} else SettingsPage.Show {} } }
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(20) }
        Health.state = "ok"; Health.phone = phone
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(20) }
        val v = a.window.decorView
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1179, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(4200, 1 shl 30)); v.layout(0, 0, 1179, 4200)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    protected val t = LocalDate.now()
    protected fun week(last: Day) = (6L downTo 1L).map { Day(t.minusDays(it), 4000 + it * 500, 3000.0) } + last
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class BothTest : Shots() {
    @Test fun draw() {
        shot("both", "today", week(Day(t, 5950, 4460.0, mapOf("VeryFit" to 2000L, "phone" to 5900L), 4000)), "on")
    }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PhoneOnlyTest : Shots() {
    @Test fun draw() {
        shot("phoneonly", "today", week(Day(t, 5200, 3900.0, mapOf("phone" to 5200L), 0)), "on")
    }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class AskTest : Shots() {
    @Test fun draw() {
        shot("ask", "today", week(Day(t, 2000, 1500.0, mapOf("VeryFit" to 2000L), 0)), "ask")
    }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class SettingsTest : Shots() {
    @Test fun draw() {
        shot("settings", "settings", week(Day(t, 2000, 1500.0)), "on")
    }
}
