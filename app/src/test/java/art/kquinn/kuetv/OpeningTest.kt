// v2026.12.27.3
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** KueTV's opening: when it shows, that any button ends it and does nothing else, and that it ends as the logo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class OpeningTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After fun quiet() = Opening.over()

    private fun key(action: Int, code: Int, repeat: Int = 0) = KeyEvent(0, 0, action, code, repeat)

    private fun logo(size: Int): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
            context.getDrawable(R.drawable.kuetv_mark)!!.apply {
                setBounds(0, 0, size, size)
                draw(Canvas(b))
            }
        }

    @Test
    fun showsWhenKueTvIsOpenedAndNotWhenItIsOpenedAtSomething() {
        val main = Intent(Intent.ACTION_MAIN)
        assertTrue(Opening.suits(Intent(main).addCategory(Intent.CATEGORY_LAUNCHER), false))
        assertTrue(Opening.suits(Intent(main).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), false))
        assertFalse("a search", Opening.suits(Intent(Intent.ACTION_SEARCH), false))
        val home = Intent(main).addCategory(Intent.CATEGORY_HOME)
        assertFalse("the Home button: back to KueTV", Opening.suits(home, false))
        assertTrue("the TV just switched on", Opening.suits(home, true))
    }

    @Test
    fun aButtonEndsItAndDoesNothingElse() {
        val ok = KeyEvent.KEYCODE_DPAD_CENTER
        Opening.begin()
        assertTrue("the pages under it aren't drawn while it moves", Opening.moving)
        assertFalse("the volume still works", Opening.takes(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        assertTrue(Opening.showing)
        assertTrue(Opening.takes(key(KeyEvent.ACTION_DOWN, ok)))
        assertFalse(Opening.showing)
        assertFalse("and are as soon as it ends", Opening.moving)
        assertTrue("held", Opening.takes(key(KeyEvent.ACTION_DOWN, ok, 1)))
        assertTrue("let go", Opening.takes(key(KeyEvent.ACTION_UP, ok)))
        assertFalse("the next press is KueTV's", Opening.takes(key(KeyEvent.ACTION_DOWN, ok)))
        assertFalse(Opening.takes(key(KeyEvent.ACTION_UP, ok)))
    }

    @Test
    fun switchedOffInSettingsItStaysOff() {
        assertTrue("on to begin with", Opening.on(context))
        Opening.on(context, false)
        assertFalse(Opening.on(context))
        Opening.on(context, true)
    }

    @Test
    fun picturesAreReadyBeforeTheyAreDueAndNoneIsSkipped() {
        val feed = OpeningFeed(context.assets, 10)
        feed.start()
        val until = System.currentTimeMillis() + 20_000
        while (!feed.full() && System.currentTimeMillis() < until) Thread.sleep(5)
        assertTrue("the first ten, before it begins", feed.full())
        assertEquals("and no more than that are held", 9, feed.upTo())
        val seen = HashSet<Bitmap>()
        var due = 0
        while (due < OpeningReel.PICTURES && System.currentTimeMillis() < until) {
            // The opening waits for a picture that isn't ready.
            if (feed.upTo() < due) {
                Thread.sleep(2)
                continue
            }
            seen += feed.at(due)!!
            due++
        }
        assertEquals("all of them, one after the other", OpeningReel.PICTURES, due)
        assertTrue("written over, not kept: " + seen.size, seen.size <= 14)
        feed.close()
        assertEquals("a TV with 1.7 GB", 27, OpeningFeed.room(1_765L * 1_048_576))
        assertEquals("a phone with 8 GB", 48, OpeningFeed.room(8_000L * 1_048_576))
    }

    @Test
    fun everyPictureIsThereAndItEndsAsTheLogoItself() {
        for (n in 0 until OpeningReel.PICTURES) context.assets.open("opening/%03d.webp".format(n)).close()
        val folder = System.getenv("KUE_PICTURES")?.let { File(it).apply { mkdirs() } }
        val reel = OpeningReel({ OpeningFeed.read(context.assets, it, null) }, ::logo)
        val screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen)
        for (ms in listOf(0L, 300L, 600L, 900L, 1_300L, 1_700L, 1_990L, 2_100L, 2_400L)) {
            reel.draw(canvas, ms, 1f)
            if (folder != null)
                File(folder, "opening-%04d.png".format(ms)).outputStream().use {
                    screen.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
        }
        // The end: the logo as KueTV draws it, in the middle of the screen.
        val size = (1080 * 0.62f / OpeningReel.AROUND).toInt()
        val left = (1920 - 1080 * 0.62f / OpeningReel.AROUND) / 2
        val top = (1080 - 1080 * 0.62f / OpeningReel.AROUND) / 2
        val real = logo(size)
        for ((x, y) in listOf(0.5f to 0.04f, 0.2f to 0.5f, 0.36f to 0.5f, 0.5f to 0.52f, 0.6f to 0.7f)) {
            val shown = screen.getPixel((left + size * x).toInt(), (top + size * y).toInt())
            val wanted = real.getPixel((size * x).toInt(), (size * y).toInt())
            for (part in listOf<(Int) -> Int>(Color::red, Color::green, Color::blue)) assertTrue(
                "at $x, $y",
                abs(part(shown) - part(wanted)) < 12,
            )
        }
        // The last picture has the logo's shapes where the logo has them, so the one becomes the other in place.
        reel.draw(canvas, 1_999L, 1f)
        assertNotNull(screen)
        assertEquals("the page shows round it", 0, Color.alpha(screen.getPixel(60, 60)))
        for ((x, y) in listOf(0.03f to 0.5f, 0.97f to 0.5f, 0.5f to 0.03f, 0.5f to 0.97f)) assertTrue(
            "the frame reaches its edge at $x, $y",
            Color.alpha(screen.getPixel((left + size * x).toInt(), (top + size * y).toInt())) > 200,
        )
    }
}
