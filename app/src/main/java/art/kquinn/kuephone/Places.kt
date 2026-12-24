// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Exact places on the home screen. Every app and folder has a page, row and column; every widget on a home page a
 * page, row and column and a size in rows and columns. Nothing moves unless it is moved, or something is put on top
 * of it (then it goes to the nearest free place on its page, or the next page with room). Pure Kotlin, so it is
 * tested on a computer.
 */

/** How many rows and columns a home widget covers on grid [g]. */
fun WidgetSlot.span(g: GridSize): Pair<Int, Int> {
    val rows = ceil((heightDp + down) / g.rowDp.coerceAtLeast(1f) - 0.04f).toInt().coerceIn(1, g.rows.coerceAtLeast(1))
    val cols = (widthPct * g.cols / 100f).roundToInt().coerceIn(1, g.cols.coerceAtLeast(1))
    return rows to cols
}

/**
 * The same, on page [page]: never taller than the rows that page has (the first page has fewer, under the search bar),
 * so a widget made too tall stays on its page instead of jumping to a new one.
 */
fun WidgetSlot.spanOn(g: GridSize, page: Int): Pair<Int, Int> {
    val (rs, cs) = span(g)
    val room = (g.end(page) - g.top(page)).coerceAtLeast(1)
    return rs.coerceAtMost(room) to cs
}

/** The height in dp that covers exactly [rows] rows. */
private fun heightOf(rows: Int, g: GridSize): Int = (rows * g.rowDp).toInt()

/** The fewest rows Kue panel [w] is made smaller to on grid [g] ([Panels.leastHeight]). */
private fun Layout.leastRows(w: WidgetSlot, g: GridSize): Int =
    ceil(Panels.leastHeight(panelWidgets[w.widgetId].orEmpty()) / g.rowDp.coerceAtLeast(1f) - 0.04f)
        .toInt()
        .coerceAtLeast(1)

/**
 * Room for something [heightDp] tall and [cols] places (all of them, unless said) wide on page [page]: the widgets
 * there close up, then the Kue panels with most to spare are made shorter a row at a time. Unchanged when it still
 * can't fit; apps and folders never move.
 */
fun Layout.makeRoom(page: Int, heightDp: Int, g: GridSize, cols: Int = g.cols): Layout {
    if (page < 0) return this
    val rows = WidgetSlot(0, heightDp, 100, page).spanOn(g, page).first
    fun Layout.has() = occupancy(g).firstArea(page, rows, cols) != null
    if (has()) return this
    var l = closeUp(page, g)
    while (!l.has()) {
        val w =
            l.widgets
                .filter {
                    it.page == page &&
                        it.row >= 0 &&
                        (isPanelWidget(it.widgetId) || it.widgetId == KueCard.ID && Phone.cardApps)
                }
                .map {
                    it to
                        it.spanOn(g, page).first -
                            (if (it.widgetId == KueCard.ID) l.leastCardRows(g) else l.leastRows(it, g))
                }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
                ?.first ?: return this
        val h = minOf(w.heightDp, heightOf(w.spanOn(g, page).first - 1, g))
        l =
            l.copy(widgets = l.widgets.map { if (it.widgetId == w.widgetId) it.copy(heightDp = h, down = 0) else it })
                .closeUp(page, g)
    }
    return l
}

/** The widgets on page [page] each moved up as far as nothing is in the way. */
private fun Layout.closeUp(page: Int, g: GridSize): Layout {
    var l = this
    for (id in widgets.filter { it.page == page && it.row >= 0 }.sortedBy { it.row }.map { it.widgetId }) {
        val w = l.widgets.first { it.widgetId == id }
        val occ = l.occupancy(g, setOf("w:$id"))
        val (rs, cs) = w.spanOn(g, page)
        var r = w.row
        while (r - 1 >= g.top(page) && occ.areaFree(page, r - 1, w.col, rs, cs)) r--
        if (r != w.row)
            l = l.copy(widgets = l.widgets.map { if (it.widgetId == id) it.copy(row = r, down = 0) else it })
    }
    return l
}

/** Takes a widget or panel off; the page it was on goes too when it was the last one and nothing is left on it. */
fun Layout.takeOff(id: Int): Layout {
    val page = widgets.firstOrNull { it.widgetId == id }?.page ?: return removePanelWidget(id)
    val l = removePanelWidget(id)
    return if (page > 0 && page == l.pageCount - 1 && l.pageIsEmpty(page)) l.copy(pageCount = page) else l
}

/** Who is where on each page: the id of the app, folder or widget ("w:" + number) filling each place. */
class Occupancy(private val g: GridSize) {
    private val pages = HashMap<Int, Array<Array<String?>>>()

    private fun page(p: Int) = pages.getOrPut(p) { Array(g.rows) { arrayOfNulls<String>(g.cols) } }

    fun blocked(p: Int, r: Int): Boolean = r < g.top(p) || r >= g.end(p)

    fun at(p: Int, r: Int, c: Int): String? =
        if (r !in 0 until g.rows || c !in 0 until g.cols) "edge" else page(p)[r][c]

    fun free(p: Int, r: Int, c: Int): Boolean =
        p >= 0 && r in 0 until g.rows && c in 0 until g.cols && !blocked(p, r) && page(p)[r][c] == null

    fun areaFree(p: Int, r: Int, c: Int, rs: Int, cs: Int): Boolean {
        if (p < 0 || r < 0 || c < 0 || r + rs > g.rows || c + cs > g.cols) return false
        for (y in r until r + rs) for (x in c until c + cs) if (!free(p, y, x)) return false
        return true
    }

    fun mark(p: Int, r: Int, c: Int, rs: Int, cs: Int, id: String) {
        for (y in r until r + rs) for (x in c until c + cs) page(p)[y][x] = id
    }

    /** The first free place on page [p] in reading order, or null. */
    fun firstFree(p: Int): Spot? {
        for (r in 0 until g.rows) for (c in 0 until g.cols) if (free(p, r, c)) return Spot(p, r, c)
        return null
    }

    /** The free place on page [p] nearest to row [r], column [c], or null. */
    fun nearestFree(p: Int, r: Int, c: Int): Spot? {
        var best: Spot? = null
        var bestD = Int.MAX_VALUE
        for (y in 0 until g.rows) for (x in 0 until g.cols) if (free(p, y, x)) {
            val d = (y - r) * (y - r) * 4 + (x - c) * (x - c) * 3
            if (d < bestD) {
                bestD = d
                best = Spot(p, y, x)
            }
        }
        return best
    }

    /** The first place on page [p] where an area [rs] by [cs] is free, or null. */
    fun firstArea(p: Int, rs: Int, cs: Int): Spot? {
        for (r in 0 until g.rows) for (c in 0 until g.cols) if (areaFree(p, r, c, rs, cs)) return Spot(p, r, c)
        return null
    }
}

/**
 * Makes the layout fit grid [g]: widgets first (an earlier one in the list keeps its place over a later one), then apps
 * and folders in their places; anything without a free place goes to the nearest free place on its page, else the next
 * page with room, else a new page. The first time (a layout from before places were kept) the old order is laid out as
 * it looked: empty places stay empty and a page mark starts a new page. [hint] gives a page to look on first for an
 * item that has lost its place.
 */
fun Layout.normalize(g: GridSize, hint: Map<String, Int> = emptyMap()): Layout {
    if (g.rows < 1 || g.cols < 1) return this
    val occ = Occupancy(g)
    var pages = pageCount.coerceAtLeast(1)
    pages = maxOf(pages, (widgets.filter { it.page >= 0 }.maxOfOrNull { it.page } ?: 0) + 1)
    if (gridded) pages = maxOf(pages, (spots.values.maxOfOrNull { it.page } ?: 0) + 1)

    // Widgets on home pages, in two goes: first every widget that has a place, which keeps it (an earlier widget wins
    // over a later one; apps and folders under it move); later the ones without a place, put where they fit around
    // the apps and folders, so adding a widget never moves an app (on a new page if there's no room).
    val placedWidgets = widgets.toMutableList()
    val waiting = ArrayList<Int>()
    widgets.forEachIndexed { i, w ->
        if (w.page < 0) return@forEachIndexed
        val (rs, cs) = w.spanOn(g, w.page)
        // Grown past the page's foot or right edge: moved up or left just enough to fit, keeping its page.
        val top = g.top(w.page)
        val r = w.row.coerceAtMost(g.end(w.page) - rs).coerceAtLeast(top)
        val c = w.col.coerceAtMost(g.cols - cs).coerceAtLeast(0)
        if (w.row >= 0 && w.col >= 0 && occ.areaFree(w.page, r, c, rs, cs)) {
            occ.mark(w.page, r, c, rs, cs, "w:" + w.widgetId)
            if (r != w.row || c != w.col) placedWidgets[i] = w.copy(row = r, col = c)
            return@forEachIndexed
        }
        // Grown into something else on its page: only as tall as fits where it is, never thrown to another page.
        val least = if (isPanelWidget(w.widgetId)) leastRows(w, g) else (rs + 1) / 2
        val fits =
            if (w.widgetId == KueCard.ID || w.row < top || w.col < 0) null
            else (rs - 1 downTo least).firstOrNull { occ.areaFree(w.page, w.row, c, it, cs) }
        if (fits != null) {
            occ.mark(w.page, w.row, c, fits, cs, "w:" + w.widgetId)
            placedWidgets[i] = w.copy(col = c, heightDp = minOf(w.heightDp, heightOf(fits, g)), down = 0)
        } else waiting += i
    }
    fun placeWaiting() {
        for (i in waiting) {
            // Its place among the other panels is lost with its row.
            val w = placedWidgets[i].copy(down = 0)
            var p = w.page
            // A Kue panel is made smaller to go on the page asked for before another page is tried.
            if (isPanelWidget(w.widgetId)) {
                val (rs, cs) = w.spanOn(g, p)
                val got =
                    (rs downTo minOf(rs, leastRows(w, g))).firstNotNullOfOrNull { n ->
                        occ.firstArea(p, n, cs)?.let { n to it }
                    }
                if (got != null) {
                    val (n, s) = got
                    occ.mark(p, s.row, s.col, n, cs, "w:" + w.widgetId)
                    placedWidgets[i] =
                        w.copy(
                            row = s.row,
                            col = s.col,
                            heightDp = if (n == rs) w.heightDp else minOf(w.heightDp, heightOf(n, g)),
                            down = if (n == rs) w.down else 0,
                        )
                    continue
                }
            }
            var tries = 0
            while (tries++ < 300) {
                if (p >= pages) pages = p + 1
                val (rs, cs) = w.spanOn(g, p)
                val s = occ.firstArea(p, rs, cs)
                if (s != null) {
                    occ.mark(p, s.row, s.col, rs, cs, "w:" + w.widgetId)
                    placedWidgets[i] = w.copy(page = p, row = s.row, col = s.col)
                    break
                }
                p++
            }
        }
    }

    // Each once: a second icon with the same id would stop the rows being drawn.
    val items = home.filter { it is AppItem || it is FolderItem }.distinctBy { it.id }
    // Apps and folders in the Kue card's rows have no place in the grid. With the card taken off, they go back on the
    // pages.
    val hasCard = widgets.any { it.widgetId == KueCard.ID }
    val itemIds = items.map { it.id }.toSet()
    val inCard = if (!hasCard) emptyList() else cardItems.filter { it in itemIds }.distinct()
    val firstRow =
        if (cardSplit < 0 || inCard.isEmpty()) -1 else cardItems.take(cardSplit).distinct().count { it in itemIds }
    val gridItems = items.filter { it.id !in inCard }
    val out = HashMap<String, Spot>()
    fun placeFrom(start: Int, near: Spot?): Spot {
        var p = start.coerceAtLeast(0)
        val first = p
        // Its own page (nearest to where it was), then later pages, then earlier ones, then a new page.
        val order = (first until pages) + (0 until first)
        for (q in order) {
            val s = if (near != null && q == near.page) occ.nearestFree(q, near.row, near.col) else occ.firstFree(q)
            if (s != null) return s
        }
        p = pages
        while (true) {
            pages = p + 1
            occ.firstFree(p)?.let {
                return it
            }
            p++
        }
    }

    if (!gridded) {
        // A layout with no places kept: widgets at the top, then in order, empty places kept, page marks start new
        // pages.
        placeWaiting()
        var p = 0
        var cell = 0
        val per = g.rows * g.cols
        fun nextFree(): Spot {
            while (true) {
                if (cell >= per) {
                    p++
                    cell = 0
                }
                if (p >= pages) pages = p + 1
                val r = cell / g.cols
                val c = cell % g.cols
                if (occ.free(p, r, c)) return Spot(p, r, c)
                cell++
            }
        }
        for (it in home.filter { x -> x.id !in inCard }) when (it) {
            is PageBreak -> {
                p++
                cell = 0
                if (p >= pages) pages = p + 1
            }
            is Gap -> {
                nextFree()
                cell++
            }
            is AppItem,
            is FolderItem -> {
                val s = nextFree()
                occ.mark(s.page, s.row, s.col, 1, 1, it.id)
                out[it.id] = s
                cell++
            }
        }
    } else {
        val lost = ArrayList<Item>()
        for (it in gridItems) {
            val s = spots[it.id]
            if (s != null && occ.free(s.page, s.row, s.col)) {
                occ.mark(s.page, s.row, s.col, 1, 1, it.id)
                out[it.id] = s
            } else lost += it
        }
        placeWaiting()
        for (it in lost) {
            val was = spots[it.id]
            val s = placeFrom(hint[it.id] ?: was?.page ?: 0, was)
            occ.mark(s.page, s.row, s.col, 1, 1, it.id)
            out[it.id] = s
        }
    }
    return copy(
        home = items,
        widgets = placedWidgets.toList(),
        spots = out,
        cardItems = inCard,
        cardSplit = firstRow,
        pageCount = pages.coerceAtLeast(1),
        gridded = true,
    )
}

/** Who fills each place under grid [g] (call on a layout already made to fit it). */
fun Layout.occupancy(g: GridSize, leaveOut: Set<String> = emptySet()): Occupancy {
    val occ = Occupancy(g)
    for (w in widgets) if (w.page >= 0 && w.row >= 0 && "w:" + w.widgetId !in leaveOut) {
        val (rs, cs) = w.spanOn(g, w.page)
        occ.mark(
            w.page,
            w.row,
            w.col,
            rs.coerceAtMost(g.rows - w.row),
            cs.coerceAtMost(g.cols - w.col),
            "w:" + w.widgetId,
        )
    }
    for ((id, s) in spots) if (id !in leaveOut && s.row in 0 until g.rows && s.col in 0 until g.cols)
        occ.mark(s.page, s.row, s.col, 1, 1, id)
    return occ
}

/**
 * Puts the app or folder [id] (or [newItem], dragged out of All apps) exactly at [to]. Something already there swaps
 * into the place the dragged one came from on the home screen; from the dock or All apps, it goes to the nearest free
 * place on its page instead. Out of the dock, the dock keeps an empty place.
 */
fun Layout.moveTo(id: String, to: Spot, g: GridSize, newItem: Item? = null): Layout {
    val from = where(id)
    val moving = from?.let { list(it.first)[it.second] } ?: newItem ?: return this
    if (moving !is AppItem && moving !is FolderItem) return this
    if (from == null && moving is AppItem && hasIcon(moving.key)) return this
    // Out of the Kue card's rows, if it was there.
    var l = cardWithout(setOf(moving.id))
    // Out of the dock: the dock closes up.
    if (from?.first == Zone.DOCK) l = l.copy(dock = l.dock.toMutableList().also { it.removeAt(from.second) }).trimGaps()
    if (from == null || from.first == Zone.DOCK) l = l.copy(home = l.home + moving)
    val occupant = l.spots.entries.firstOrNull { it.value == to && it.key != moving.id }?.key
    val sp = l.spots.toMutableMap()
    val old = if (from?.first == Zone.HOME) sp[moving.id] else null
    sp[moving.id] = to
    val hint = HashMap<String, Int>()
    if (occupant != null) {
        if (old != null) sp[occupant] = old
        else {
            sp.remove(occupant)
            hint[occupant] = to.page
        }
    }
    return l.copy(spots = sp).normalize(g, hint)
}

/**
 * Moves the apps and folders [ids] together to the home screen, filling free places from [to] on in reading order (then
 * the next pages, then a new page), in their order on the screen.
 */
fun Layout.moveGroupTo(ids: Collection<String>, to: Spot, g: GridSize): Layout {
    val set = ids.toSet()
    val fromDock = dock.filter { it.id in set && (it is AppItem || it is FolderItem) }
    val inHome =
        home
            .filter { it.id in set && (it is AppItem || it is FolderItem) }
            .sortedWith(compareBy({ spots[it.id]?.page ?: 0 }, { spots[it.id]?.row ?: 0 }, { spots[it.id]?.col ?: 0 }))
    val moving = inHome + fromDock
    if (moving.isEmpty()) return this
    var l = cardWithout(set).copy(home = home + fromDock, dock = dock.filter { it.id !in set }, spots = spots - set)
    val occ = l.occupancy(g)
    val sp = l.spots.toMutableMap()
    var pages = l.pageCount
    var p = to.page.coerceAtLeast(0)
    var cell = to.row * g.cols + to.col
    for (m in moving) {
        while (true) {
            if (cell >= g.rows * g.cols) {
                p++
                cell = 0
            }
            if (p >= pages) pages = p + 1
            val r = cell / g.cols
            val c = cell % g.cols
            cell++
            if (occ.free(p, r, c)) {
                occ.mark(p, r, c, 1, 1, m.id)
                sp[m.id] = Spot(p, r, c)
                break
            }
        }
    }
    l = l.copy(spots = sp, pageCount = pages)
    return l.normalize(g)
}

/**
 * Puts the home-page widget [widgetId] with its top left at [to] (kept inside the page). It goes first among the
 * widgets, so it keeps that place; apps and folders under it go to the nearest free places on the page.
 */
fun Layout.placeWidgetAt(widgetId: Int, to: Spot, g: GridSize, down: Int = 0): Layout {
    val w = widgets.firstOrNull { it.widgetId == widgetId } ?: return this
    val moved = w.copy(page = to.page.coerceAtLeast(0), down = down)
    val (rs, cs) = moved.spanOn(g, moved.page)
    val top = g.top(moved.page)
    val row = to.row.coerceIn(top, (g.end(moved.page) - rs).coerceAtLeast(top))
    val col = to.col.coerceIn(0, (g.cols - cs).coerceAtLeast(0))
    val placed = moved.copy(row = row, col = col)
    val under =
        spots
            .filter { (_, s) -> s.page == placed.page && s.row in row until row + rs && s.col in col until col + cs }
            .keys
    val hint = under.associateWith { placed.page }
    return copy(widgets = listOf(placed) + widgets.filter { it.widgetId != widgetId }, spots = spots - under)
        .normalize(g, hint)
}

/**
 * Closes up every empty place: the apps and folders, in their order on the screens, fill the free places from the first
 * page on (widgets stay where they are); pages left with nothing on them go.
 */
fun Layout.packUp(g: GridSize): Layout {
    val ordered =
        home
            .filter { it is AppItem || it is FolderItem }
            .sortedWith(
                compareBy(
                    { spots[it.id]?.page ?: Int.MAX_VALUE },
                    { spots[it.id]?.row ?: 0 },
                    { spots[it.id]?.col ?: 0 },
                )
            )
    val packed = copy(home = ordered, spots = emptyMap(), gridded = true).normalize(g)
    val used =
        maxOf(
            packed.spots.values.maxOfOrNull { it.page } ?: 0,
            packed.widgets.filter { it.page >= 0 }.maxOfOrNull { it.page } ?: 0,
        ) + 1
    return packed.copy(pageCount = used)
}

/**
 * Puts the app or folder [id] (or [newItem], dragged out of All apps) into the Kue card's rows, out of the grid: just
 * before [before], in its row; else at the end of [row] (0 the first, 1 the second), or of the last row. One already in
 * the card moves. A row takes any number.
 */
fun Layout.intoCard(id: String, newItem: Item? = null, before: String? = null, row: Int? = null): Layout {
    val existing = item(id)
    val item = existing ?: newItem ?: return this
    if (item !is AppItem && item !is FolderItem) return this
    if (existing == null && item is AppItem && hasIcon(item.key)) return this
    val inDock = dock.any { it.id == id }
    val without = cardWithout(setOf(id))
    val rest = without.cardItems.toMutableList()
    val split = without.cardSplit
    val at =
        before?.let { rest.indexOf(it) }?.takeIf { it >= 0 }
            ?: if (row == 0 && split >= 0) split.coerceAtMost(rest.size) else rest.size
    val inFirst = split >= 0 && (at < split || at == split && row == 0)
    rest.add(at, id)
    return copy(
            home = if (existing == null || inDock) home + item else home,
            dock = if (inDock) dock.filter { it.id != id } else dock,
            cardItems = rest,
            cardSplit = if (inFirst) split + 1 else split,
            spots = spots - id,
        )
        .trimGaps()
}

/** Every app and folder on home page [page] goes into the Kue card's rows, in reading order. */
fun Layout.fillCard(page: Int): Layout {
    val ids =
        spots
            .filter { it.value.page == page }
            .entries
            .sortedWith(compareBy({ it.value.row }, { it.value.col }))
            .map { it.key }
    return copy(cardItems = cardItems + ids.filter { it !in cardItems }, spots = spots - ids.toSet())
}

/** Takes [id] out of the Kue card's rows; it goes to the nearest free place in the grid. */
fun Layout.outOfCard(id: String): Layout = cardWithout(setOf(id))

/**
 * The Kue card back on the first page with the apps there in its rows, running the page's full length; empty pages at
 * the end go.
 */
fun Layout.cardHome(g: GridSize): Layout {
    val card = widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return this
    val top = g.topRows
    val full = ((g.end(0) - top) * g.rowDp).toInt() - 2
    val filled =
        fillCard(0)
            .copy(
                widgets =
                    widgets.map {
                        if (it.widgetId == card.widgetId)
                            it.copy(page = 0, row = top, col = 0, heightDp = full, widthPct = 100)
                        else it
                    }
            )
    val placed = filled.placeWidgetAt(card.widgetId, Spot(0, top, 0), g)
    return placed.trimPages()
}

/** Nothing on home page [p]: no app or folder (empty places don't count) and no widget. */
fun Layout.pageIsEmpty(p: Int): Boolean =
    spots.none { (id, s) -> s.page == p && !id.startsWith("gap:") } && widgets.none { it.page == p }

/** Empty pages at the end go (none of their places used, no widget on them). */
fun Layout.trimPages(): Layout {
    val used =
        maxOf(spots.values.maxOfOrNull { it.page } ?: 0, widgets.filter { it.page >= 0 }.maxOfOrNull { it.page } ?: 0) +
            1
    return if (used < pageCount) copy(pageCount = used) else this
}

/** A new empty page at the end. */
fun Layout.newPage(): Layout = copy(pageCount = pageCount + 1)

/**
 * Takes home page [page] away: its apps, folders and widgets go to free places on the page before (or the next page
 * with room), and later pages move back one.
 */
fun Layout.removePageAt(page: Int, g: GridSize): Layout {
    if (pageCount <= 1) return this
    val back = (page - 1).coerceAtLeast(0)
    val hint = HashMap<String, Int>()
    val sp = HashMap<String, Spot>()
    for ((id, s) in spots) when {
        s.page == page -> hint[id] = back
        s.page > page -> sp[id] = s.copy(page = s.page - 1)
        else -> sp[id] = s
    }
    val ws = widgets.map {
        when {
            it.page < 0 -> it
            it.page == page -> it.copy(page = back, row = -1, col = -1)
            it.page > page -> it.copy(page = it.page - 1)
            else -> it
        }
    }
    return copy(spots = sp, widgets = ws, pageCount = pageCount - 1).normalize(g, hint)
}
