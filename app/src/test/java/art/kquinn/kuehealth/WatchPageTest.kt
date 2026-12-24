// v2026.12.24
package art.kquinn.kuehealth

// The watch page draws, and says so plainly when Bluetooth is off.

import android.bluetooth.BluetoothAdapter
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchPageTest {
    @Test
    fun drawsAndSaysBluetoothIsOff() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        KueSettings.init(activity)
        @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()?.let { shadowOf(it).setEnabled(false) }
        runBlocking { WatchLink.go(activity) }
        assertNull(WatchLink.read)
        assertEquals("", WatchLink.doing)
        assertTrue(WatchLink.problem, "Bluetooth is off" in WatchLink.problem)
        var drawn = false
        activity.setContent { Box(Modifier.onGloballyPositioned { drawn = true }) { WatchPage.Show {} } }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)) }
        assertTrue(drawn)
    }
}
