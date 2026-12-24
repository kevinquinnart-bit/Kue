// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The dashboard taken apart: one panel taken out beside what is left, or all of them at once, each where it was, with
 * the rows of apps left at the foot. The dashboard with apps in it fills what the other widgets on its page leave,
 * rather than always the whole page. Pure Kotlin, tested on a computer.
 */
private fun rowsFor(dp: Float, g: GridSize): Int = ceil(dp / g.rowDp.coerceAtLeast(1f) - 0.04f).toInt().coerceAtLeast(1)

private fun Layout.card(): WidgetSlot? = widgets.firstOrNull { it.widgetId == KueCard.ID && it.page >= 0 }

/** How tall the dashboard's rows of apps are; 0 when it holds none. */
internal fun shelfDp(): Float =
    if (!Phone.cardApps) 0f
    else
        Phone.cardAppRows * (Phone.dockIconDp + Phone.labelSp * 1.45f + 14f) +
            24f +
            (0 until Phone.cardAppRows).count { "c$it" in Phone.twoLined } * (Home.twoSp() - Phone.labelSp * 1.45f)

/** How tall panel [key] is made in [rows] rows of its own: all of them, but for the bar, which is a bar. */
private fun tallFor(key: String, rows: Int, g: GridSize): Int =
    (rows * g.rowDp).toInt().let { if (key == Panels.TOOLS) minOf(it, Panels.startHeight(key)) else it }

/** The lines of panels in the dashboard, down it. */
private fun Layout.cardLines(): List<List<String>> =
    Panels.boxes(panels) { look(it) }.flatMap { b -> b.lines.map { it.keys } }

/**
 * The fewest rows the dashboard with apps in it is made to give way to: its apps, and its panels drawn a good deal
 * smaller.
 */
internal fun Layout.leastCardRows(g: GridSize): Int =
    rowsFor(shelfDp() + cardLines().sumOf { l -> l.maxOf { Panels.leastHeight(it) } * 0.7 }.toFloat(), g)

/**
 * The rows the dashboard with apps in it has on its page: all the page, or, with other widgets there, the free rows
 * round it.
 */
fun Layout.cardRoom(g: GridSize): IntRange {
    val c = card() ?: return 0 until g.rows
    val all = g.top(c.page) until g.end(c.page)
    if (widgets.none { it.page == c.page && it.row >= 0 && it.widgetId != c.widgetId }) return all
    val runs = clearRows(c.page, g, setOf("w:" + c.widgetId))
    return runs.firstOrNull { c.row in it } ?: runs.maxByOrNull { it.last - it.first } ?: all
}

/** Panel [key]'s own things (quick dial's people) copied to the panel [id] it has become. */
private fun Layout.carry(key: String, id: Int): Layout =
    if (key != Panels.DIAL) this
    else
        withDial(id, dialFor(0))
            .copy(dialAcross = dialAcross + (id to acrossFor(0)), dialPhoto = dialPhoto + (id to photoStepFor(0)))

/**
 * The dashboard's panel [key] made a panel of its own. With apps in it the dashboard gives up rows at its top for it;
 * without, it goes in free room on the same page. The only panel of a dashboard with no apps takes its place.
 */
fun Layout.freePanel(key: String, g: GridSize? = null): Layout {
    val card = widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return this
    if (key !in panels) return this
    val fills = Phone.cardApps && g != null && card.page >= 0 && card.row >= 0
    if (panels.size == 1 && !Phone.cardApps) {
        val made = addPanelWidget(key, card.page)
        val id = made.panelWidgets.keys.min()
        return made.carry(key, id).let { l ->
            l.copy(
                panels = Panels.START,
                widgets =
                    l.widgets
                        .filter { it.widgetId != KueCard.ID }
                        .map { if (it.widgetId == id) card.copy(widgetId = id) else it },
            )
        }
    }
    val rest = copy(panels = panels - key)
    if (fills) {
        val has = card.spanOn(g, card.page).first
        val spare = has - rest.leastCardRows(g)
        val n =
            minOf(
                rowsFor(Panels.startHeight(key).toFloat(), g),
                maxOf(spare, rowsFor(Panels.leastHeight(key).toFloat(), g)),
            )
        if (n < has) {
            val made = rest.addPanelWidget(key, card.page)
            val id = made.panelWidgets.keys.min()
            return made.carry(key, id).let { l ->
                l.copy(
                    widgets =
                        l.widgets.map {
                            when (it.widgetId) {
                                id -> it.copy(row = card.row, col = 0, widthPct = 100, heightDp = tallFor(key, n, g))
                                KueCard.ID -> it.copy(row = card.row + n, heightDp = ((has - n) * g.rowDp).toInt() - 2)
                                else -> it
                            }
                        }
                )
            }
        }
    }
    val made = if (g == null) rest.addPanelWidget(key, card.page) else rest.addPanelFitting(key, card.page, g)
    return made.carry(key, made.panelWidgets.keys.min())
}

/** Whether there is something to split: more than one panel, or a panel above the apps. */
fun Layout.canSplit(): Boolean = card() != null && (panels.size > 1 || Phone.cardApps && panels.isNotEmpty())

/**
 * Every panel in the dashboard made one of its own, in the same places: down the page in order, side by side where they
 * were. Its rows of apps stay at the foot. Unchanged when the page hasn't a row for each.
 */
fun Layout.splitDashboard(g: GridSize): Layout {
    val card = card() ?: return this
    if (!canSplit() || card.row < 0) return this
    val lines = cardLines()
    val apps = Phone.cardApps
    // From its top row down as far as nothing else is in the way.
    val occ = occupancy(g, setOf("w:" + card.widgetId))
    val top = card.row
    var end = top
    while (end < g.end(card.page) && occ.areaFree(card.page, end, 0, 1, g.cols)) end++
    val room = end - top
    // Each line's rows, the apps' last: their usual height, brought down to what fits, the one with most to spare
    // first.
    val usual =
        lines.map { l -> l.maxOf { Panels.startHeight(it) }.toFloat() } + if (apps) listOf(shelfDp()) else emptyList()
    val least =
        lines.map { l -> l.maxOf { Panels.leastHeight(it) }.toFloat() } + if (apps) listOf(shelfDp()) else emptyList()
    if (usual.size > room) return this
    val rows = usual.map { rowsFor(it, g) }.toMutableList()
    while (rows.sum() > room) {
        val i = rows.indices.filter { rows[it] > 1 }.maxByOrNull { (rows[it] - 1) * g.rowDp / least[it] } ?: return this
        rows[i]--
    }
    var l = this
    var r = top
    lines.forEachIndexed { n, keys ->
        val total = keys.sumOf { look(it).asks }.toFloat()
        var col = 0
        var used = 0
        keys.forEachIndexed { j, k ->
            used += look(k).asks
            val to =
                if (j == keys.size - 1) g.cols
                else (g.cols * used / total).roundToInt().coerceIn(col + 1, g.cols - (keys.size - 1 - j))
            l = l.addPanelWidget(k, card.page)
            val id = l.panelWidgets.keys.min()
            l =
                l.carry(k, id).let { x ->
                    x.copy(
                        widgets =
                            x.widgets.map {
                                if (it.widgetId == id)
                                    it.copy(
                                        row = r,
                                        col = col,
                                        widthPct = (100f * (to - col) / g.cols).roundToInt(),
                                        heightDp = tallFor(k, rows[n], g),
                                    )
                                else it
                            }
                    )
                }
            col = to
        }
        r += rows[n]
    }
    return if (apps)
        l.copy(
            panels = emptyList(),
            widgets =
                l.widgets.map {
                    if (it.widgetId == KueCard.ID) it.copy(row = r, heightDp = ((end - r) * g.rowDp).toInt() - 2)
                    else it
                },
        )
    else l.copy(panels = Panels.START, widgets = l.widgets.filter { it.widgetId != KueCard.ID })
}

// Dragging

/** Where something dragged lands: its top left, and the rows and columns it has there. */
data class Land(val spot: Spot, val rows: Int, val cols: Int)

/**
 * Panel [key] lifted off the dashboard, or a button off its bar ([from]), not placed yet: the layout with it, and its
 * number.
 */
fun Layout.pullOut(key: String, from: Int, g: GridSize): Pair<Layout, Int> {
    if (from != KueCard.ID) {
        val l = splitTools(from, g)
        return l to
            (l.panelWidgets.entries.filter { it.key !in panelWidgets && it.value == key }.minOfOrNull { it.key }
                ?: from)
    }
    if (panels.size == 1 && !Phone.cardApps) return freePanel(key).let { it to it.panelWidgets.keys.min() }
    val page = widgets.firstOrNull { it.widgetId == from }?.page ?: 0
    val made = copy(panels = panels - key).addPanelWidget(key, page)
    val id = made.panelWidgets.keys.min()
    return made.carry(key, id) to id
}

/**
 * Where widget [id], [rows] by [cols], goes when let go with its top left at [to]. On the page of the dashboard with
 * apps it goes above or below the dashboard, whichever is nearer, which gives it rows. Nothing else is ever sent to
 * another page to let it in: then it takes the nearest place it fits, shorter if need be. Null when the page has no
 * place for it at all.
 */
fun Layout.landing(id: Int, to: Spot, rows: Int, cols: Int, g: GridSize): Land? {
    val page = to.page
    val rs = rows.coerceIn(1, (g.end(page) - g.top(page)).coerceAtLeast(1))
    val cs = cols.coerceIn(1, g.cols)
    val row = to.row.coerceIn(g.top(page), (g.end(page) - rs).coerceAtLeast(g.top(page)))
    val col = to.col.coerceIn(0, g.cols - cs)
    val without = copy(widgets = widgets.filter { it.widgetId != id })
    val button = panelWidgets[id] in Panels.BUTTONS
    if (Phone.cardApps && id != KueCard.ID && without.card()?.page == page) {
        val room = without.cardRoom(g)
        if (row + rs - 1 >= room.first && row <= room.last) {
            val has = room.last - room.first + 1
            val n = minOf(rs, has - without.leastCardRows(g))
            if (n < 1) return null
            val above = row + rs / 2f < (room.first + room.last + 1) / 2f
            return Land(
                Spot(page, if (above) room.first else room.last - n + 1, if (button) col else 0),
                n,
                if (button) cs else g.cols,
            )
        }
    }
    val here = Land(Spot(page, row, col), rs, cs)
    val after = place(id, here, g)
    if (without.widgets.all { w -> after.widgets.first { it.widgetId == w.widgetId }.page == w.page }) return here
    val occ = without.occupancy(g)
    val least =
        if (isPanelWidget(id)) rowsFor(Panels.leastHeight(panelWidgets[id].orEmpty()).toFloat(), g).coerceAtMost(rs)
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

/** Whether page [page] has the dashboard with apps, which takes all the rows the rest leave. */
fun Layout.cardFills(page: Int): Boolean = Phone.cardApps && card()?.page == page

/** Puts widget [id] at [land]; the dashboard with apps on that page takes the rows that leaves. */
fun Layout.place(id: Int, land: Land, g: GridSize, down: Int = 0): Layout {
    val w = widgets.firstOrNull { it.widgetId == id }?.copy(down = down) ?: return this
    val (rs, cs) = w.spanOn(g, land.spot.page)
    val put =
        w.copy(
            page = land.spot.page,
            row = land.spot.row,
            col = land.spot.col,
            heightDp = if (rs == land.rows) w.heightDp else (land.rows * g.rowDp).toInt(),
            widthPct = if (cs == land.cols) w.widthPct else (100f * land.cols / g.cols).roundToInt(),
        )
    val l = copy(widgets = listOf(put) + widgets.filter { it.widgetId != id })
    val card = l.card()
    val room = if (card != null && Phone.cardApps && id != KueCard.ID && card.page == put.page) l.cardRoom(g) else null
    val made =
        if (room == null) l
        else
            l.copy(
                widgets =
                    l.widgets.map {
                        if (it.widgetId == KueCard.ID)
                            it.copy(row = room.first, heightDp = ((room.last - room.first + 1) * g.rowDp).toInt() - 2)
                        else it
                    }
            )
    return made.placeWidgetAt(id, land.spot, g, down)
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

/** A dashboard with nothing left in it goes, and with it the row of the page it had. */
fun Layout.withoutEmptyCard(): Layout =
    if (panels.isEmpty() && !Phone.cardApps && widgets.any { it.widgetId == KueCard.ID }) removeWidget(KueCard.ID)
    else this

/** The dashboard put on page [page], with its usual panels when it has none. */
fun Layout.withCard(page: Int): Layout =
    (if (panels.isEmpty()) standardPanels() else this).addWidget(WidgetSlot(KueCard.ID, KueCard.FULL_DP, 100, page))
