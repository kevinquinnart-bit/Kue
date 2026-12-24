// v2026.12.24
package art.kquinn.kuehealth

// The figures and the watch page drawn to a picture, so they can be looked at (build/figures).

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class FiguresTest {
    @Test
    fun drawn() {
        // Frames only as the clock is moved on; otherwise the stand-in phone races through the ones that never stop.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        KueSettings.init(activity)
        val day = LocalDate.of(2026, 12, 23)
        val read =
            WatchRead(
                "Your watch",
                Instant.now(),
                85,
                Ido.Now(5230, 3900, 64),
                Ido.Total(day, 5230, 3900, 412),
                null,
                Ido.Points(day, listOf(Ido.Point(59_280, 97))),
            )
        activity.setContent {
            Column(
                Modifier.fillMaxSize().background(K.Page).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                WatchPage.Found(read)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Figures.Ring(1.2f, K.Accent, HealthIcons.STEPS)
                    Figures.Heart(48)
                    Figures.Moon(0.8f)
                }
                Figures.Range(46, 139, 64)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (s in listOf(18, 20, 24, 42)) KueSettings.Icon(HealthIcons.STEPS, s.dp, K.KueBlue)
                }
                Figures.Calling()
            }
        }
        val out = File("build/figures").apply { mkdirs() }
        val view = activity.window.decorView
        for ((i, ms) in listOf(480L, 800L, 2400L).withIndex()) {
            // A few steps only: the hearts and stars never stop, so every one is drawn again.
            repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            File(out, "$i.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(
                "nothing drawn",
                (0 until b.width step 7).any { x ->
                    (0 until b.height step 7).any { y -> b.getPixel(x, y) != b.getPixel(0, 0) }
                },
            )
        }
    }
}
