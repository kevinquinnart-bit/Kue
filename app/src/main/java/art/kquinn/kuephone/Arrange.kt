// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sizes changed while looking at the home screen itself. The home screen shrinks to the top of the screen, a short
 * panel sits under it, and each change shows at once. The arrow at the top left puts everything back as it was when the
 * panel opened.
 */
object Arrange {
    /** Where the panel's top edge is, in pixels, so the home screen can be drawn just above it. 0 when it isn't up. */
    var top by mutableFloatStateOf(0f)
        private set

    val on: Boolean
        get() = Nav.sheet?.let { sees(it) } == true

    /** Whether the page is seen small above sheet [s], so what is done there shows on it at once. */
    fun sees(s: Sheet): Boolean =
        when (s) {
            is Sheet.Arrange,
            is Sheet.AddPanel,
            is Sheet.BarEdit,
            is Sheet.BoxEdit,
            is Sheet.FolderStyle,
            Sheet.AppRows -> true
            // An app held in All apps has that behind it, not the page.
            is Sheet.Cover -> !Nav.drawer
            else -> false
        }

    /** The page drawn just above [to]; 0 when that sheet goes. */
    fun under(to: Float) {
        top = to
    }

    /** How big the home screen is drawn, [height] being the whole screen's. */
    fun scale(height: Float): Float =
        if (!on || top <= 0f || height <= 0f) 1f else (top / height * 0.98f).coerceIn(0.35f, 1f)

    private class Before(
        val layout: Layout,
        val grid: GridSize?,
        val columns: Int,
        val rows: Int,
        val icon: Int,
        val asked: Int,
        val names: Boolean,
        val nameSize: Int,
    ) {
        fun putBack() {
            Phone.chooseColumns(columns)
            Phone.chooseRows(rows)
            Phone.chooseIconStep(asked)
            Phone.fitIconStep(icon)
            Phone.chooseLabelSize(nameSize)
            Phone.chooseLabels(names)
            // The things on the pages go back once the page has its old rows and columns again.
            MainScope().launch {
                var tries = 0
                while (Store.grid != grid && tries++ < 40) delay(25)
                Store.update { layout }
                Dial.sizing(true)
            }
        }
    }

    /** The icons as big as was asked for, or as [fits]: with fewer rows or columns again they are bigger again. */
    internal fun shrinkFor(fits: () -> Boolean) {
        Phone.fitIconStep(Phone.iconAsked)
        while (!fits() && Phone.iconStep > 0) Phone.fitIconStep(Phone.iconStep - 1)
        if (!fits()) Ui.say("That's as many as fit")
    }

    /** Whether [across] by [down] icons and their names have room in [width] by [height] dp. */
    private fun fits(width: Int, across: Int, height: Float, down: Int, names: Float): Boolean =
        width / (KueCard.iconDp + 8) >= across && height / (KueCard.iconDp + 7f + names) >= down

    /** [dial]: that quick dial's sizes; null for the home screen's own. */
    @Composable
    fun Show(dial: Int?) {
        val before =
            remember(dial) {
                Before(
                    Store.layout,
                    Store.grid,
                    Phone.columns,
                    Phone.rows,
                    Phone.iconStep,
                    Phone.iconAsked,
                    Phone.labels,
                    Phone.labelSize,
                )
            }
        DisposableEffect(dial) {
            if (dial != null) Dial.sizing(true)
            onDispose {
                top = 0f
                Dial.sizing(false)
            }
        }
        LaunchedEffect(dial) {
            if (dial == null) return@LaunchedEffect
            val on = Store.layout.slotOf(dial)
            if (on != null && on.page >= 0) Nav.goToPage = on.page
        }
        Sheets.Frame(
            if (dial == null) "Rows and sizes" else "Quick dial size",
            { Sheets.Emblem(PhoneIcons.RESIZE) },
            end = { IconButton(PhoneIcons.UNDO, "Put back as it was") { before.putBack() } },
            onBounds = { top = it.top },
        ) {
            KueSettings.Rows(K.look) {
                if (dial != null) Dial.Sizes(dial)
                else {
                    if (Store.layout.pageCount > 1)
                        KueSettings.Stepper("Page", Nav.page + 1, 1, Store.layout.pageCount, K.look) {
                            Nav.goToPage = it - 1
                        }
                    // What is really on the screen, not what was asked for: big icons leave room for fewer.
                    val g = Store.grid
                    val across = g?.cols ?: Phone.columns
                    val down = g?.rows ?: Phone.rows
                    val width = LocalConfiguration.current.screenWidthDp - if (Phone.padding) 20 else 0
                    val height = if (g == null) 0f else g.rows * g.rowDp
                    val names = if (Phone.labels) Phone.labelSp * 1.45f * LocalDensity.current.fontScale else 0f
                    KueSettings.Stepper("Apps across", across, 3, 12, K.look) { n ->
                        Phone.chooseColumns(n)
                        shrinkFor { fits(width, n, height, down, names) }
                    }
                    KueSettings.Stepper("Rows", down, 4, 12, K.look) { n ->
                        Phone.chooseRows(n)
                        shrinkFor { fits(width, across, height, n, names) }
                    }
                    KueSettings.Scale("Icon size", 7, Phone.iconStep, K.look) { Phone.chooseIconStep(it) }
                    KueSettings.Choices(
                        "App names",
                        listOf("Off", "Small", "Medium", "Large"),
                        if (Phone.labels) Phone.labelSize + 1 else 0,
                        K.look,
                    ) {
                        Phone.chooseLabels(it > 0)
                        if (it > 0) Phone.chooseLabelSize(it - 1)
                    }
                }
            }
        }
    }
}
