package art.kquinn.kuesounds

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws Home's boxes and the Jukebox on a pretend phone and saves the pictures (build/screens), so they can be looked
 * at before a build goes out. Covers are made up here: plain colours with a name on them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h880dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val out = File("build/screens").apply { mkdirs() }

    private fun cover(name: String, a: Int, b: Int): File {
        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, a, b, Shader.TileMode.CLAMP) })
        c.drawText(name, 20f, 160f, Paint().apply { color = android.graphics.Color.WHITE; textSize = 34f; isAntiAlias = true })
        val f = File(RuntimeEnvironment.getApplication().cacheDir, "$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun save(name: String) {
        // Covers load in the background: give them a moment.
        repeat(20) { Thread.sleep(100); rule.waitForIdle() }
        val img = rule.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { img.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun home() {
        val covers = listOf(cover("Dubliners", 0xFF2E7D32.toInt(), 0xFF1565C0.toInt()), cover("Dylan", 0xFF6A1B9A.toInt(), 0xFF283593.toInt()), cover("Pogues", 0xFFBF360C.toInt(), 0xFF4E342E.toInt()))
        fun S(name: String, icon: String, line: String, warn: Boolean = false, art: List<Any> = emptyList(), go: () -> Unit) = Front.Spot(name, icon, line, warn, art, go)
        val listen = listOf(
            S("Music", KueSettings.Icons.MUSIC, "2,866 songs", false, listOf(covers[1])) {},
            S("Albums", SongIcons.ALBUM, "1,572 albums", false, covers) {},
            S("Playlists", KueSettings.Icons.PLAYLIST, "Make your first", false, emptyList()) {},
            S("Favourites", KueSettings.Icons.STAR, "1 song", false, listOf(covers[2])) {},
            S("Podcasts", KueSettings.Icons.MIC, "1,422 new episodes", false, emptyList()) {},
            S("Radio", KueSettings.Icons.RADIO, "Live stations", false, emptyList()) {},
            S("Books", MoreIcons.BOOK, "Audiobooks and ebooks", false, covers) {},
        )
        val discover = listOf(
            S("Say what to play", KueSettings.Icons.MIC, "\"U2 One\", a playlist, a book") {},
            S("Name that song", SongIcons.WAVE, "Listen, or what's playing") {},
            S("Find by the words", MoreIcons.FIND_WORDS, "Songs from words you remember") {},
            S("Most played", MoreIcons.CHART, "Your top songs, artists, genres") {},
        )
        rule.setContent {
            Column(Modifier.fillMaxSize().background(K.Page).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.GroupLabel("Listen", Ui.look)
                Front.Boxes(listen, 3)
                KueSettings.GroupLabel("Discover", Ui.look)
                Front.Boxes(discover, 2)
                Front.WideBox(S("Settings", KueSettings.Icons.GEAR, "Version 0.1.163") {})
            }
        }
        save("home")
    }

    @Test
    fun jukebox() {
        val names = listOf("The Dubliners", "Bob Dylan", "The Pogues", "Christy Moore", "Planxty", "U2", "The Chieftains")
        val colours = listOf(0xFF2E7D32, 0xFF6A1B9A, 0xFFBF360C, 0xFF00838F, 0xFF5D4037, 0xFF37474F, 0xFFAD1457)
        val discs = names.mapIndexed { i, n ->
            val f = cover(n.replace(" ", ""), colours[i].toInt(), 0xFF101830.toInt())
            Jukebox.Disc("a:$n", n, "25 albums · 401 songs", { f }, Glyph.PERSON, false, { emptyList() }, {}, {})
        }
        rule.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { Jukebox.Wheel(discs.drop(0)) {} } }
        save("jukebox")
    }
}
