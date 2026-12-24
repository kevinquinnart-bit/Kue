// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints

/** How what a box shows fits the height the box has. */
object Shares {
    /**
     * One thing drawn to the whole width of the room it has. When it needs more height than that, it is laid out wider
     * and drawn smaller, so all of it shows; when it needs less, laid out narrower and drawn up to [most] times bigger.
     */
    data class Whole(val most: Float) : MeasurePolicy {
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val m = measurables.first()
            val wide = constraints.maxWidth
            var by = 1f
            if (constraints.hasBoundedHeight)
                for (t in 0 until 4) {
                    val asks = m.minIntrinsicHeight((wide / by).toInt()).coerceAtLeast(1)
                    val fits = constraints.maxHeight / asks.toFloat()
                    if (fits >= by && (t > 0 || fits < 1.02f || most <= 1f)) break
                    by = fits.coerceIn(0.2f, most)
                }
            val p = m.measure(Constraints(maxWidth = (wide / by).toInt()))
            val h = if (constraints.hasBoundedHeight) constraints.maxHeight else p.height
            if (p.height * by > h + 1f) by = h / p.height.toFloat()
            return layout(wide, h) {
                p.placeWithLayer((wide - p.width) / 2, (h - p.height) / 2) {
                    scaleX = by
                    scaleY = by
                }
            }
        }
    }
}
