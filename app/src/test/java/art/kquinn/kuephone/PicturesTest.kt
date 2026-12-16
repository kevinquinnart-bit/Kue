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
import androidx.compose.runtime.Composable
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
    private fun settle() { repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(5) } }

    @Suppress("UNCHECKED_CAST")
    private fun <T> put(name: String, v: T) {
        val f = Apps::class.java.getDeclaredField("$name\$delegate"); f.isAccessible = true
        (f.get(Apps) as androidx.compose.runtime.MutableState<T>).value = v
    }

    private fun shot(activity: ComponentActivity, name: String, before: () -> Unit = {}, content: @Composable () -> Unit) {
        activity.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { content() } }
        settle(); before(); settle()
        val v = activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/pictures").mkdirs()
        File("build/pictures/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun pictures() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Store.init(activity)
        Phone.chooseCardApps(true)
        val names = listOf("AI", "Browsers", "Developer", "Google", "Kue", "Money & Crypto", "Music & Video", "News", "Shopping", "Social Media", "Sport", "Tools", "Travel")
        fun key(n: String) = "com.$n/.Main"
        val list = names.flatMap { n -> (1..3).map { "${n.filter(Char::isLetter)}$it" } } + "dream"
        val entries = list.map { AppEntry(key(it), if (it == "dream") "Local Dream" else it, "com.$it", ComponentName("com.$it", ".Main"), Process.myUserHandle(), false, System.currentTimeMillis() - if (it == "dream") 1000L else 9L * 86400_000) }
        put("all", entries); put("byKey", entries.associateBy { it.key }); put("loaded", true)
        val folders = names.mapIndexed { i, n -> FolderItem("f$i", n, (1..3).map { key("${n.filter(Char::isLetter)}$it") }) }
        Store.update { Layout(home = folders, widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 0)), cardItems = folders.map { it.id }, gridded = true) }
        repeat(9) { Phone.opened(key("Sport1")) }; repeat(6) { Phone.opened(key("Travel1")) }; repeat(4) { Phone.opened(key("AI2")) }
        // As a new app arrives.
        Store.update { KueCard.addNew(it, key("dream")) }
        Store.update { Categories.refile(it, listOf(key("dream") to "AI"), true) { "n" } }
        shot(activity, "1-card-most-used") { KueCard.Card(fill = true) }
        Phone.chooseCardFoldersAbove(true)
        shot(activity, "2-card-folders-above") { KueCard.Card(fill = true) }
        Phone.chooseCardFoldersAbove(false)
        shot(activity, "3-app-menu", { Nav.sheet = Sheet.AppMenu(key("dream")) }) { Sheets.Show() }
        Nav.sheet = null
        shot(activity, "4-settings") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.Stepper("Rows of apps", 2, 1, 2, K.look) { }
                KueSettings.Choices("Sort the rows", CardRows.NAMES, 0, K.look) { }
                KueSettings.Toggle("Folders above, apps below", "Folders in the first row and single apps in the second. Off: shared over both.", false, K.look) { }
                KueSettings.Toggle("Every app in a folder", "Each app goes in the folder it fits, new ones too. Hold an app to see or change its folder.", true, K.look) { }
            }
        }
    }
}
