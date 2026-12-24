// v2026.12.24
package art.kquinn.kuephone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The gap between the boxes, changed with the page itself in full view. One number for the sides and for top and
 * bottom; Close up takes out any empty room left between them.
 */
object Gaps {
    var on by mutableStateOf(false)
        private set

    /** Goes up with every tap, so the bar stays while it is being used. */
    private var taps by mutableIntStateOf(0)

    /** The home screen before Close up, and just after it: Put back shows only while nothing else has moved since. */
    private var before by mutableStateOf<Pair<Layout, Layout>?>(null)

    fun open() {
        Nav.sheet = null
        Nav.settings = false
        Nav.drawer = false
        Nav.resizing = null
        before = null
        on = true
    }

    fun done() {
        on = false
        before = null
    }

    @Composable
    fun Bar() {
        if (!on || Nav.sheet != null || Nav.settings || Nav.drawer) return
        BackHandler { done() }
        val gap = Phone.gapUnderDp
        // Every tap is kept as it is made: left alone, the bar goes.
        LaunchedEffect(gap, Store.layout, taps) {
            delay(7_000)
            done()
        }
        val undo = before?.takeIf { it.second == Store.layout }?.first
        Sizing.FootBar {
            with(Sizing) {
                Foot("M5 12h14", "Closer") {
                    taps++
                    Phone.chooseBoxGap((gap - 2).coerceAtLeast(0))
                }
                Column(
                    Modifier.width(48.dp).padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Words(gap.toString(), 20, K.Accent, bold = true, centre = true)
                    Words("Gap", 12, K.Soft, centre = true)
                }
                Foot(KueSettings.Icons.PLUS, "Wider") {
                    taps++
                    Phone.chooseBoxGap(gap + 2)
                }
                if (undo != null)
                    Foot(PhoneIcons.UNDO, "Put back") {
                        before = null
                        Store.update { undo }
                    }
                else
                    Foot("M12 3v6M9 6.5L12 9.5l3-3M12 21v-6M9 17.5l3-3 3 3M5 12h14", "Close up") {
                        val g = Store.grid
                        val was = Store.layout
                        if (g != null) Store.update { it.pullTogether(Nav.page, g) }
                        if (Store.layout == was) Ui.say("Nothing to close up here") else before = was to Store.layout
                    }
            }
        }
    }
}
