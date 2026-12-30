// v2026.12.30
package art.kquinn.kuephone

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

/** The keypad's raised keys: a tap types the number, and one held does its other job. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class KeypadTest {
    /** In real time as well: how long a key is held is timed by the clock on the wall. */
    private fun pass(ms: Long) =
        repeat((ms / 20).toInt()) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        }

    @Before
    fun clear() {
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Dialler.typed = ""
    }

    /** The middle of a key, by its column and row, counted up from the call button. */
    private fun press(column: Int, row: Int, ms: Long) {
        val a =
            Robolectric.buildActivity(DiallerActivity::class.java, Intent().putExtra("tab", 2)).setup().get()
        pass(1500)
        val v = a.window.decorView
        val x = 132f + column * 228f
        val y = 790f + row * 136f
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        pass(ms)
        v.dispatchTouchEvent(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
        pass(400)
    }

    @Test
    fun aTapTypes() {
        press(1, 1, 40)
        assertEquals("5", Dialler.typed)
    }

    @Test
    fun noughtHeldIsPlus() {
        press(1, 3, 900)
        assertEquals("+", Dialler.typed)
    }

    @Test
    fun aHeldNumberIsNotTypedAsWell() {
        press(1, 1, 900)
        assertEquals("", Dialler.typed)
    }
}
