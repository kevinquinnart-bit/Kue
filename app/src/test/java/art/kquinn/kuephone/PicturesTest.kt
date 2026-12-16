package art.kquinn.kuephone

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
        Phone.chooseHomeSearchBar(true)
        val colours = listOf(0xFF4DA3FF, 0xFFFF7A59, 0xFF43C27A, 0xFFFFD23F, 0xFFB57BFF, 0xFFE5484D)
        val apps = (0 until 10).flatMap { i -> listOf("a$i", "b$i") }.mapIndexed { i, k ->
            AppEntry(k, listOf("Gmail", "WhatsApp", "Chrome", "X", "KueSounds", "Claude", "Camera", "Monzo", "eufy", "Maps", "Reddit", "Vinted")[i % 12], "pkg$i", android.content.ComponentName("pkg$i", "x"), android.os.Process.myUserHandle(), false, 0L)
        }
        fun put(name: String, type: Class<*>, v: Any) = Apps::class.java.getDeclaredMethod(name, type).apply { isAccessible = true }.invoke(Apps, v)
        put("setAll", List::class.java, apps)
        put("setByKey", Map::class.java, apps.associateBy { it.key })
        @Suppress("UNCHECKED_CAST") val icons = Apps::class.java.getDeclaredField("icons").apply { isAccessible = true }.get(Apps) as MutableMap<String, androidx.compose.ui.graphics.ImageBitmap>
        apps.forEachIndexed { i, e ->
            val b = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(b).drawRoundRect(0f, 0f, 256f, 256f, 60f, 60f, android.graphics.Paint().apply { color = colours[i % 6].toInt() })
            icons[e.key] = b.asImageBitmap()
            repeat(20 - i) { Phone.opened(e.key) }
        }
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

    @Test fun health() {
        ready()
        captureRoboImage("build/outputs/roborazzi/health.png") {
            androidx.compose.foundation.layout.Column(Modifier.background(K.Panel)) {
                for (v in listOf(1_885 to mapOf("sleep" to "7h 54", "heart" to "71", "calories" to "116"), 10_240 to mapOf("sleep" to "5h 08", "heart" to "134", "calories" to "1,502")))
                    Box(Modifier.width(160.dp).padding(vertical = 10.dp)) { KueCard.HealthSquare(v.first, v.second, true, androidx.compose.ui.platform.LocalContext.current) }
            }
        }
    }

    /** The widest time, an alarm set. */
    @Test fun alarm() {
        ready()
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val am = c.getSystemService(android.app.AlarmManager::class.java)
        am.setAlarmClock(android.app.AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 3 * 3600_000L, null), android.app.PendingIntent.getBroadcast(c, 0, android.content.Intent("x"), android.app.PendingIntent.FLAG_IMMUTABLE))
        captureRoboImage("build/outputs/roborazzi/alarm.png") {
            Box(Modifier.fillMaxSize().background(K.Page)) { Box(Modifier.fillMaxWidth().height(590.dp)) { KueCard.Card(fill = true) } }
        }
    }

    private fun folderList(way: Int, file: String) {
        ready(); Phone.chooseFolderSort(way); Nav.sheet = Sheet.PickFolder("a1")
        captureRoboImage("build/outputs/roborazzi/$file.png") { Box(Modifier.fillMaxSize().background(K.Page)) { Sheets.Show() } }
        Nav.sheet = null
    }
    @Test fun folderListAToZ() = folderList(0, "folders-az")
    @Test fun folderListMostUsed() = folderList(1, "folders-used")
}
