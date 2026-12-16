package art.kquinn.kuephone

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h806dp-xhdpi")
class PicturesTest {
    private fun ready() {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(a)
        Phone.chooseCardApps(true)
        val names = listOf("Shopping", "Games", "Google", "Health & Fitness", "Social Media", "Browsers", "Sport", "Developer", "Office", "Kue")
        val folders = names.mapIndexed { i, n -> FolderItem("f$i", n, listOf("a$i", "b$i"), look = 2) }
        Store.update { it.copy(home = folders, cardItems = folders.map { f -> f.id }, panels = listOf("time", "health", "diary"), widgets = listOf(WidgetSlot(KueCard.ID, KueCard.FULL_DP))) }
        val today = java.time.LocalDate.now()
        val codes = listOf(3, 51, 61, 65, 80)
        val w = Forecast.Weather("Whetstone", 12.0, 3, true, 0, codes.mapIndexed { i, c -> Forecast.Day(today.plusDays(i.toLong()).toString(), c, 14.0 - i, 11.0 - i, 20, "08:00", "15:50") }, System.currentTimeMillis())
        KueCard::class.java.getDeclaredMethod("setWeather", Forecast.Weather::class.java).apply { isAccessible = true }.invoke(KueCard, w)
    }

    // His phone: 806 dp tall, less the status bar, the dock and the phone's own buttons.
    @Test fun card() {
        ready()
        captureRoboImage("build/outputs/roborazzi/card.png") {
            Box(Modifier.fillMaxSize().background(K.Page)) { Box(Modifier.fillMaxWidth().height(590.dp)) { KueCard.Card(fill = true) } }
        }
    }

    @Test fun cardNoHealth() {
        ready()
        Store.update { it.withPanel("health", false) }
        captureRoboImage("build/outputs/roborazzi/card-no-health.png") {
            Box(Modifier.fillMaxSize().background(K.Page)) { Box(Modifier.fillMaxWidth().height(590.dp)) { KueCard.Card(fill = true) } }
        }
    }

    @Test fun mostUsed() {
        ready()
        Nav.sheet = Sheet.MostUsed
        captureRoboImage("build/outputs/roborazzi/most-used.png") { Box(Modifier.fillMaxSize().background(K.Page)) { Sheets.Show() } }
        Nav.sheet = null
    }
}
