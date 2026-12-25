// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The small ones of a box all together in a grid: how many to a line, and whether in with the rest or in a box of its
 * own. Every choice is a picture of it, and is seen on the page as it is picked.
 */
object Grids {
    /** What [Styles.open] has the choices for: its grid, not its looks. */
    var on by mutableStateOf(false)
        private set

    /** The home screen as it was before: every choice is made from that, so one can be picked after another. */
    private var from: Layout? = null
    private var across = 0
    private var own = false

    /** Whether the small ones by [id] can be a grid: two of them or more in its box, on a page or the feed. */
    fun can(id: Int): Boolean {
        val l = Store.layout
        return l.smallWith(id).size > 1 && (l.slotOf(id)?.page ?: Layout.DOCK_PAGE) != Layout.DOCK_PAGE
    }

    fun open(id: Int) {
        from = Store.layout
        across = Store.layout.gridOf(id)
        own = Store.layout.onlySmall(id)
        on = true
        Styles.open = id
    }

    /** Any other choices are for looks. */
    fun done() {
        on = false
        from = null
    }

    /** Where on the screen the top and the foot of the small ones by [id] are; null when they aren't on a page. */
    fun reach(id: Int): Pair<Float, Float>? {
        val l = Store.layout
        val g = Store.grid ?: return null
        val w = l.slotOf(id)?.takeIf { it.page >= 0 } ?: return null
        val page = Drags.grids[w.page] ?: return null
        val by = page.height / (g.rows * g.rowDp)
        val has = insideOf(w, Store.wide)
        val foot = l.footOf(w.widgetId, w.page, g)
        val top = foot - (l.drawnOn(w.page, g)[w.widgetId]?.tall ?: 0f)
        val all = l.smallWith(id).toSet()
        val p = l.tilesWith(id).places(has.w, has.h).filterKeys { it in all }.values
        if (p.isEmpty()) return null
        return page.top + (top + BOX_Y + p.minOf { it.y }) * by to page.top + (top + BOX_Y + p.maxOf { it.foot }) * by
    }

    @Composable
    fun Choices(id: Int) {
        val l = Store.layout
        val all = l.smallWith(id)
        val start = from
        if (all.size < 2 || start == null) {
            Styles.open = null
            return
        }
        fun pick(n: Int, alone: Boolean) {
            val made = start.inGrid(id, n, alone, Store.grid)
            Store.update { made }
            across = n
            own = Store.layout.onlySmall(id)
            if (alone && !own) Ui.say("No room on this page for another box.")
            Report.note("grid of ${all.size}, $n across" + if (own) " on its own" else "")
        }
        val now = l.gridOf(id)
        val ways = (1..4).filter { it <= all.size }
        Styles.Offered {
            Words("Grid of ${all.size}", 15, bold = true)
            Styles.Pictures(
                ways.map { "$it \u00d7 ${(all.size + it - 1) / it}" },
                ways.indexOf(now),
                { pick(ways[it], own) },
                tall = 84,
            ) { n ->
                Cells(all, ways[n])
            }
            Styles.Pictures(
                listOf("In with the rest", "A box of its own"),
                if (l.onlySmall(id)) 1 else 0,
                { pick(if (across > 0) across else minOf(3, all.size), it == 1) },
                tall = 72,
            ) { n ->
                Where(n == 1, if (now > 0) now else minOf(3, all.size), all.size)
            }
        }
    }

    /** The small ones [all], [n] to a line, each its sign where there is room for it. */
    @Composable
    private fun Cells(all: List<Int>, n: Int) {
        val l = Store.layout
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            for ((id, p) in Tiles.grid(all, n)!!.places(maxWidth.value, maxHeight.value, 3f)) {
                val key = l.panelWidgets[id] ?: continue
                val size = minOf(p.w * 0.7f, p.h * 0.8f, 22f)
                Box(
                    Modifier.offset(p.x.dp, p.y.dp)
                        .size(p.w.dp, p.h.dp)
                        .background(K.Raised, RoundedCornerShape(minOf(p.h / 4f, 5f).dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    KueCard.Sign(key, l.styleFor(id), size.dp)
                }
            }
        }
    }

    /** A small drawing of the page: the grid under the time in its box, or in a box under that. */
    @Composable
    private fun Where(alone: Boolean, n: Int, count: Int) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            val w = 76f
            val x = (maxWidth.value - w) / 2f
            val h = maxHeight.value
            val lines = (count + n - 1) / n
            val grid = minOf(lines * 11f - 3f, h * 0.45f)

            @Composable
            fun part(x: Float, y: Float, w: Float, h: Float, lit: Boolean) =
                Box(
                    Modifier.offset(x.dp, y.dp)
                        .size(w.dp, h.dp)
                        .background(if (lit) K.Accent else K.Soft.copy(alpha = 0.3f), RoundedCornerShape(3.dp))
                )

            @Composable
            fun box(y: Float, h: Float) =
                Box(Modifier.offset(x.dp, y.dp).size(w.dp, h.dp).border(1.dp, K.Soft, RoundedCornerShape(6.dp)))
            val pad = 5f
            val top = if (alone) h - grid - pad * 2 - 4f else h
            box(0f, top)
            val from = if (alone) top + 4f + pad else top - pad - grid
            if (alone) box(top + 4f, grid + pad * 2)
            val free = (if (alone) top - pad else from - 4f) - pad
            part(x + pad, pad, w - pad * 2, (free - 4f) * 0.55f, false)
            part(x + pad, pad + (free - 4f) * 0.55f + 4f, w - pad * 2, (free - 4f) * 0.45f, false)
            for (p in Tiles.grid((1..count).toList(), n)!!.places(w - pad * 2, grid, 3f).values) part(
                x + pad + p.x,
                from + p.y,
                p.w,
                p.h,
                true,
            )
        }
    }
}
