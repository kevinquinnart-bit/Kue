// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.roundToInt

/**
 * How big the icons in an open folder are, the same in every one: two fingers anywhere on it make them bigger or
 * smaller, or a step at a time at its foot. Fewer go to a line as they get bigger.
 */
object FolderIcons {
    /** Never while nothing is to be changed: with the layout locked, or on the Simple home screen. */
    private val can: Boolean
        get() = !Phone.layoutLocked && !SimpleLayout.on

    /** How many go to a line: one fewer than on the home screen, or as many as there is room for. */
    @Composable
    fun across(): Int {
        val wide = LocalConfiguration.current.screenWidthDp - SIDES
        return fits(wide, Phone.folderIconDp, (minOf(Phone.columns, 5) - 1).coerceIn(3, 4))
    }

    /** As many icons of [icon] dp, up to [most], as have room in [wide] dp with air between them; never one alone. */
    internal fun fits(wide: Int, icon: Int, most: Int): Int = (wide / (icon + AIR)).coerceIn(2, most)

    /** Names get bigger along with the icons, but not as much. */
    val names: Float
        get() = (1f + (Phone.folderIconPct - 100) * 0.0035f).coerceIn(0.9f, 1.3f)

    /** Two fingers on it, wherever they are, size the icons; what is under them isn't pressed or scrolled then. */
    fun pinched(): Modifier =
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                // How far apart the two were as they came down, and the size then.
                var from = 0f
                var was = 0
                var pinched = false
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val on = ev.changes.filter { it.pressed }
                        if (on.isEmpty()) break
                        // One being dragged is moved by its own finger; another beside it does nothing.
                        if (on.size >= 2 && can && Drags.now == null) {
                            val apart = (on[0].position - on[1].position).getDistance().coerceAtLeast(1f)
                            if (from == 0f) {
                                from = apart
                                was = Phone.folderIconPct
                            } else Phone.sizeFolderIcons((was * apart / from).roundToInt(), keep = false)
                            pinched = true
                        } else from = 0f
                        // From the second finger on, all of it is the pinch, to the last finger up.
                        if (pinched) ev.changes.forEach { it.consume() }
                    }
                } finally {
                    if (pinched) Phone.sizeFolderIcons(Phone.folderIconPct)
                }
            }
        }

    /** Their size, a step at a time. */
    @Composable
    fun Size() {
        if (can) Steps()
    }

    @Composable
    fun Steps(label: String = "Icon size") {
        val all = Phone.FOLDER_ICONS
        StyleCard.Steps(label, Phone.folderIconPct, all.first, all.last) { Phone.sizeFolderIcons(it) }
    }

    /** What the sheet keeps at its sides, both together. */
    private const val SIDES = 40

    /** The least between two icons. */
    private const val AIR = 10
}
