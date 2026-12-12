package art.kquinn.kuephone

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * KuePhone drawn on a stand-in phone, so a crash at start shows its real cause in the build (v1, 12 December 2026:
 * Kevin's phone said "KuePhone keeps stopping" and KuePhone's own report can't be opened while it does).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class StartTest {
    private fun settle() { repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) } }

    @Test
    fun kueCardDrawsFullPage() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        Phone.init(activity)
        Phone.chooseCardApps(true)
        activity.setContent { Box(Modifier.size(360.dp, 700.dp)) { KueCard.Card(fill = true) } }
        settle()
    }

    @Test
    fun kuePhoneStarts() {
        Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        settle()
    }
}
