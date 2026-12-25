// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The layout locked: nothing on the home screen can be dragged. When something is held and pulled all the same, that is
 * said there and then, with the lock to let go in one tap.
 */
object LayoutLock {
    /** What the switch says under its name while it is on. */
    val note: String
        get() = if (Phone.layoutLocked) "On, so nothing can be moved" else ""

    internal var asked by mutableStateOf(false)
        private set

    /** At the top, clear of the dock, when that is where it was pulled. */
    private var high by mutableStateOf(false)

    /**
     * Something was held and pulled at [at]. Whether that has been answered: never on the Simple home screen, which is
     * locked for good.
     */
    fun pulled(at: Offset): Boolean {
        if (!Phone.layoutLocked || SimpleLayout.on) return false
        if (!asked) Report.note("something was pulled with the layout locked")
        high = Drags.dockArea.contains(at)
        asked = true
        return true
    }

    fun unlock() {
        asked = false
        Phone.chooseLayoutLocked(false)
        Ui.say("Unlocked. Hold anything and drag it.")
    }

    @Composable
    fun Bar() {
        if (!asked || Nav.sheet != null || Nav.settings) return
        LaunchedEffect(Phone.layoutLocked) {
            if (Phone.layoutLocked) delay(8_000)
            asked = false
        }
        Sizing.FootBar(top = high) {
            with(Sizing) {
                Words(
                    "The layout is locked, so nothing can be moved",
                    13,
                    K.Ink,
                    modifier = Modifier.weight(2f).padding(start = 12.dp),
                )
                Foot(KueSettings.Icons.LOCK, "Unlock", main = true) { unlock() }
            }
        }
    }
}
