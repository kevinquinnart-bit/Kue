// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Where something dragged lands on a page, and the rows of apps' own box. Pure Kotlin, tested on a computer.
 */

private fun rowsFor(dp: Float, g: GridSize): Int = ceil(dp / g.rowDp.coerceAtLeast(1f) - 0.04f).toInt().coerceAtLeast(1)

/** How tall the rows of apps are with nothing to spare: each its icons, the names under them, and room for a count. */
internal fun rowsDp(): Float =
    (0 until Phone.cardAppRows)
        .map { r ->
            val name =
                if (!Phone.labels) 0f
                else if ("c$r" in Phone.twoLined) Home.twoSp() * Store.letters + Home.tails(Store.letters)
                else Phone.labelSp * 1.45f * Store.letters
            KueCard.iconDp + 18f + name
        }
        .sum()

/** How tall they are by themselves. */
internal fun shelfDp(): Float = rowsDp() + 16f

// Dragging

/** Where something dragged lands: its top left, and the rows and columns it has there. */
data class Land(val spot: Spot, val rows: Int, val cols: Int)

/**
 * Where widget [id], [rows] by [cols], goes when let go with its top left at [to]. Nothing else is ever sent to another
 * page to let it in: then it takes the nearest place it fits, shorter if need be. Null when the page has no place for
 * it at all.
 */
fun Layout.landing(id: Int, to: Spot, rows: Int, cols: Int, g: GridSize): Land? {
    val page = to.page
    val rs = rows.coerceIn(1, (g.end(page) - g.top(page)).coerceAtLeast(1))
    val cs = cols.coerceIn(1, g.cols)
    val row = to.row.coerceIn(g.top(page), (g.end(page) - rs).coerceAtLeast(g.top(page)))
    val col = to.col.coerceIn(0, g.cols - cs)
    val without = copy(widgets = widgets.filter { it.widgetId != id })
    val here = Land(Spot(page, row, col), rs, cs)
    val after = place(id, here, g)
    if (without.widgets.all { w -> after.widgets.first { it.widgetId == w.widgetId }.page == w.page }) return here
    val occ = without.occupancy(g)
    val least =
        if (isPanelWidget(id)) rowsFor(leastBox(id).toFloat(), g).coerceAtMost(rs)
        else (rs + 1) / 2
    for (n in rs downTo least) {
        var best: Spot? = null
        var bestD = Int.MAX_VALUE
        for (r in g.top(page)..g.end(page) - n) for (c in 0..g.cols - cs) if (occ.areaFree(page, r, c, n, cs)) {
            val d = (r - row) * (r - row) * 4 + (c - col) * (c - col)
            if (d < bestD) {
                bestD = d
                best = Spot(page, r, c)
            }
        }
        best?.let {
            return Land(it, n, cs)
        }
    }
    return null
}

/** Puts widget [id] at [land]. */
fun Layout.place(id: Int, land: Land, g: GridSize, down: Int = 0): Layout {
    val w = widgets.firstOrNull { it.widgetId == id }?.copy(down = down, over = 0) ?: return this
    val (rs, cs) = w.spanOn(g, land.spot.page)
    val put =
        w.copy(
            page = land.spot.page,
            row = land.spot.row,
            col = land.spot.col,
            heightDp = if (rs == land.rows) w.heightDp else (land.rows * g.rowDp).toInt(),
            widthPct = if (cs == land.cols) w.widthPct else (100f * land.cols / g.cols).roundToInt(),
        )
    return copy(widgets = listOf(put) + widgets.filter { it.widgetId != id }).placeWidgetAt(id, land.spot, g, down)
}

/**
 * The row, and how far below its top, for a panel [tall] dp high let go [y] dp down page [page], kept on the page. Just
 * where it is let go, or with [close] the nearest it can sit without taking one more row than it needs.
 */
fun GridSize.settle(y: Float, tall: Float, page: Int, close: Boolean = false): Pair<Int, Int> {
    val dp = rowDp.coerceAtLeast(1f)
    val rows = ceil(tall / dp - 0.04f).toInt().coerceIn(1, (end(page) - top(page)).coerceAtLeast(1))
    val last = (end(page) - rows).coerceAtLeast(top(page))
    val spare = (rows * dp - tall).coerceAtLeast(0f)
    val foot = last * dp + spare
    val at = y.coerceIn(top(page) * dp, foot)
    // Within a hair of the foot of the page, or of the top of a row, it goes to it.
    if (foot - at < 6f) return last to spare.toInt()
    val row = floor(at / dp).toInt().coerceIn(top(page), last)
    val over = at - row * dp
    if (over < 6f) return row to 0
    if (row < last && dp - over < 6f) return row + 1 to 0
    if (!close || over <= spare) return row to over.toInt()
    return if (row < last && dp - over < over - spare) row + 1 to 0 else row to spare.toInt()
}

/** A new dashboard on page [page]: its usual panels and the rows of apps, made boxes when the page is drawn. */
fun Layout.withCard(page: Int): Layout =
    copy(panels = Panels.START, panelWidgets = panelWidgets - KueCard.ID)
        .addWidget(WidgetSlot(KueCard.ID, KueCard.FULL_DP, 100, page))

/** The rows of apps in a box on page [page], as tall as they need, and the others there make way. */
fun Layout.withRows(page: Int, g: GridSize?): Layout {
    if (hasCard()) return this
    val tall = Panels.startHeight(Panels.ROWS)
    val l = copy(panels = emptyList(), panelWidgets = panelWidgets + (KueCard.ID to Panels.ROWS))
    val room = if (g == null) l else l.makeRoom(page, tall, g)
    return room.addWidget(WidgetSlot(KueCard.ID, tall, 100, page))
}
