package art.kquinn.kuephone

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class PicturesTest {
    @Test
    fun pictures() {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(a); Store.init(a); Phone.chooseCardApps(true); Phone.chooseCardAppRows(2); Phone.chooseCardOrder(CardRows.OWN)
        val names = listOf("AI", "Browsers", "Google", "Kue", "Games", "Music", "News", "Shopping", "Social Media", "Sport", "Tools", "Travel")
        val folders = names.mapIndexed { i, n -> FolderItem("f$i", n, listOf("a$i", "b$i")) }
        Store.update { Layout(home = folders + AppItem("z"), widgets = listOf(WidgetSlot(KueCard.ID, 600, 100, 0, 0, 0)), cardItems = folders.map { it.id }.let { it.take(7) + "app:z" + it.drop(7) }, cardSplit = 6, pageCount = 2, gridded = true) }
        a.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { KueCard.Card(fill = true) } }
        fun shot(n: String) {
            val v = a.window.decorView
            var b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            repeat(25) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); b.eraseColor(0); v.draw(Canvas(b)); Thread.sleep(10) }
            File("build/pictures").mkdirs(); File("build/pictures/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        shot("1-before")
        Drags.start(AppItem("z"), false, androidx.compose.ui.geometry.Offset(361f, 1430f)); Drags.move(androidx.compose.ui.geometry.Offset(361f, 1430f)); shot("2-into")
    }
}
