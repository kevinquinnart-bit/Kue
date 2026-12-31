// v2026.12.31
package art.kquinn.kuephone

import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The picture of the day: the list is whole, each day has its own, and it is cut to the phone's shape. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DailyTest {
    private val list = Daily.all(RuntimeEnvironment.getApplication())

    @Test
    fun everyPictureInTheListIsWhole() {
        val lines =
            RuntimeEnvironment.getApplication().assets.open("pictures.txt").bufferedReader().readLines().count {
                it.isNotBlank() && !it.startsWith("#")
            }
        assertEquals(lines, list.size)
        assertTrue(list.size > 300)
        assertEquals("each once", list.size, list.map { it.id }.distinct().size)
        for (p in list) {
            assertTrue(p.id, p.title.isNotBlank() && p.kind in Daily.KINDS.map { it.first }.drop(1) && p.season in "-wsua")
            assertTrue(p.id, p.url.startsWith("https://") && p.url.endsWith(".jpg"))
            val (l, t, r, b) = p.edges
            assertTrue(p.id, l in 0f..0.2f && t in 0f..0.2f && r in 0.8f..1f && b in 0.8f..1f)
            assertTrue(p.id, p.across in 0f..1f && p.down in 0f..1f)
            assertFalse("no long dash in ${p.title}", p.title.contains('—'))
        }
    }

    @Test
    fun eachDayHasItsOwn() {
        val from = LocalDate.of(2027, 1, 1)
        val month = (0L until 31).map { Daily.choose(list, from.plusDays(it), false, "", 0)!!.id }
        assertEquals(31, month.distinct().size)
        assertEquals(month[0], Daily.choose(list, from, false, "", 0)!!.id)
        assertNotEquals("another is another", month[0], Daily.choose(list, from, false, "", 1)!!.id)
        for ((letter, _) in Daily.KINDS.drop(1)) assertEquals(letter, Daily.choose(list, from, false, letter, 3)!!.kind)
        assertEquals(null, Daily.choose(emptyList(), from, false, "", 0))
    }

    @Test
    fun snowIsForWinter() {
        assertEquals("w", Daily.season(LocalDate.of(2026, 12, 31), false))
        assertEquals("s", Daily.season(LocalDate.of(2026, 3, 1), false))
        assertEquals("u", Daily.season(LocalDate.of(2026, 8, 31), false))
        assertEquals("a", Daily.season(LocalDate.of(2026, 9, 1), false))
        assertEquals("summer in Sydney", "u", Daily.season(LocalDate.of(2026, 12, 31), Daily.isSouth("Australia/Sydney")))
        assertFalse(Daily.isSouth("Europe/London"))
        val july = (0L until 31).map { Daily.choose(list, LocalDate.of(2027, 7, 1).plusDays(it), false, "", 0)!!.season }
        assertTrue(july.none { it in listOf("w", "s", "a") })
    }

    private fun picture(across: Float, down: Float = 0.5f) =
        Daily.Picture("S", "-", "The Great Wave", "Katsushika Hokusai", "about 1830–32", "M", "1", "x.jpg",
            listOf(0.1f, 0.05f, 0.9f, 0.95f), across, down)

    @Test
    fun theCutIsTheScreensShapeInsideTheEdges() {
        val r = Daily.part(picture(1f), 4000, 3000, 1080, 2400)
        assertEquals("from under its edge", 150, r.top)
        assertEquals(2850, r.bottom)
        assertEquals("as far right as it goes", 3600, r.right)
        assertEquals(1080f / 2400, r.width().toFloat() / r.height(), 0.002f)
        val tall = Daily.part(picture(0.5f, 0f), 1000, 4000, 1080, 2400)
        assertEquals(100, tall.left)
        assertEquals(900, tall.right)
        assertEquals(200, tall.top)
        assertEquals(1080f / 2400, tall.width().toFloat() / tall.height(), 0.002f)
    }

    @Test
    fun theWallpaperIsTheScreensSize() {
        val whole = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888)
        whole.eraseColor(Color.BLUE)
        val f = File.createTempFile("picture", ".jpg")
        f.outputStream().use { whole.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        val cut = Daily.cut(f, picture(0.3f), 540, 1200)
        assertEquals(540 to 1200, cut.width to cut.height)
        f.delete()
    }

    @Test
    fun saysWhatItIs() {
        assertEquals(
            "The Great Wave, by Katsushika Hokusai, about 1830–32. The Metropolitan Museum of Art, New York.",
            picture(0f).line,
        )
        val wave = list.first { it.title == "The Great Wave" }
        assertTrue(wave.page.startsWith("https://www.metmuseum.org/art/collection/search/"))
    }
}
