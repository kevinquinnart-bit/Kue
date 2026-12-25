// v2026.12.25
package art.kquinn.kuephone

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Kue panels up and down a page in dp, not whole rows. A panel still belongs to rows of the grid, for the apps and
 * folders around it, but where its top and foot are is measured: [WidgetSlot.down] is how far its top is below its
 * first row, or, below 0, up in what the panel above leaves of the row before; [WidgetSlot.over] is how far its foot
 * is into the first row of the panel under it.
 */

/** Where a widget is drawn: from the top of its first row (below 0: up into the room above), and how tall. */
data class Drawn(val sits: Float, val tall: Float)

/**
 * Where each widget on page [p] is drawn, with rows [dp] high. One with no place of its own sits up against the panel
 * above.
 */
fun Layout.drawnOn(p: Int, g: GridSize, dp: Float = g.rowDp): Map<Int, Drawn> {
    val out = HashMap<Int, Drawn>()
    val there = widgets.filter { it.page == p && it.row >= 0 }.sortedBy { it.row }
    // From the foot of the page up: how much of what hangs over its rows there is room for.
    val hang = HashMap<Int, Float>()
    fun low(w: WidgetSlot): Float =
        minOf(w.down.toFloat(), (w.spanOn(g, p).first * dp + (hang[w.widgetId] ?: 0f) - w.heightDp).coerceAtLeast(0f))
    for (w in there.asReversed()) if (w.over > 0 && isPanelWidget(w.widgetId)) {
        val (rs, cs) = w.spanOn(g, p)
        fun shares(b: WidgetSlot) = minOf(b.col + b.spanOn(g, p).second, w.col + cs) - maxOf(b.col, w.col)
        val under = there.filter { b -> b.row == w.row + rs && shares(b) > 0 }
        if (under.sumOf { shares(it) } >= cs && under.all { isPanelWidget(it.widgetId) })
            hang[w.widgetId] = minOf(w.over.toFloat(), under.minOf { low(it) }.coerceAtLeast(0f))
    }
    for (w in there) {
        val (rs, cs) = w.spanOn(g, p)
        val foot = rs * dp + (hang[w.widgetId] ?: 0f)
        // What the panels straight above leave of their rows.
        val room =
            there
                .filter { a ->
                    a.row < w.row &&
                        a.row + a.spanOn(g, p).first == w.row &&
                        a.col < w.col + cs &&
                        w.col < a.col + a.spanOn(g, p).second
                }
                .minOfOrNull { a ->
                    val d = out[a.widgetId] ?: Drawn(0f, 0f)
                    (a.spanOn(g, p).first * dp - d.sits - d.tall).coerceAtLeast(0f)
                } ?: 0f
        val panel = isPanelWidget(w.widgetId)
        out[w.widgetId] =
            when {
                !panel -> Drawn(-room, rs * dp)
                w.down > 0 -> Drawn(low(w), minOf(w.heightDp.toFloat(), foot))
                else ->
                    (if (w.down < 0) maxOf(w.down.toFloat(), -room) else -room).let {
                        Drawn(it, minOf(w.heightDp.toFloat(), foot - it))
                    }
            }
    }
    return out
}

private class Bit(
    val id: Int,
    var top: Float,
    var tall: Float,
    val least: Float,
    var from: Int,
    var to: Int,
    val fixed: Boolean,
) {
    val foot: Float
        get() = top + tall

    fun beside(o: Bit) = from < o.to && o.from < to
}

/**
 * Panel [id] put on page [page] with its top [y] dp down, [tall] dp high, [cols] columns from [col]. The other Kue
 * panels make way: they move along, then get shorter, and only then does it. Other apps' widgets stay just where they
 * are. Null when it can't be done, and never by sending anything to another page.
 *
 * [was] is where its top was on this page before (null when it wasn't there). Dragged, it changes places with a panel
 * once it is more than half over it, and goes up against the one above it when that is near, or when it only has room
 * with the ones below moving; [sized] (its edge pulled), the panels keep their order, one beside it gives way in width
 * before it is moved under it, and the ones up against its foot come up with it.
 */
fun Layout.fitPanel(
    id: Int,
    page: Int,
    y: Float,
    tall: Float,
    col: Int,
    cols: Int,
    g: GridSize,
    was: Float? = null,
    sized: Boolean = false,
): Layout? {
    val me = widgets.firstOrNull { it.widgetId == id } ?: return null
    if (page < 0 || g.rowDp < 1f) return null
    val dp = g.rowDp
    val start = g.top(page) * dp
    val end = g.end(page) * dp
    fun least(w: WidgetSlot) = leastBox(w.widgetId).toFloat()
    // As they are drawn now: one under this one can start up in the room this leaves of its rows.
    val all = drawnOn(page, g)
    val drawn = all.filterKeys { it != id }
    val others =
        widgets
            .filter { it.widgetId in drawn }
            .map { w ->
                val d = drawn.getValue(w.widgetId)
                val panel = isPanelWidget(w.widgetId)
                val at = w.row * dp + (if (panel) d.sits else 0f)
                Bit(
                    w.widgetId,
                    at,
                    d.tall,
                    minOf(d.tall, if (panel) least(w) else d.tall),
                    w.col,
                    w.col + w.spanOn(g, page).second,
                    !panel,
                )
            }
    val (from, to) =
        if (!sized || was == null) col to col + cols
        else besideIt(me, was, all[id]?.tall ?: tall, col, col + cols, others, g)
    val most = end - start
    val it = Bit(id, y, tall.coerceIn(minOf(least(me), most), most), minOf(least(me), tall, most), from, to, false)
    it.top = y.coerceIn(start, end - it.tall)
    val middle = it.top + it.tall / 2
    val (above, below) =
        others
            .sortedBy { b -> b.top }
            .partition { b ->
                val half = b.top + b.tall / 2
                when {
                    was == null -> half < middle
                    sized -> b.top < was
                    b.top < was -> half <= it.top
                    else -> half < it.foot
                }
            }

    /** As far up as [above] can be packed, and the lowest foot of it over the panel; null if something can't fit. */
    fun packed(): Pair<Map<Bit, Float>, Float>? {
        val at = HashMap<Bit, Float>()
        for (b in above) {
            val on = at.entries.filter { e -> e.key.beside(b) }.maxOfOrNull { e -> e.value + e.key.tall } ?: start
            if (b.fixed && on > b.top + 1f) return null
            at[b] = if (b.fixed) b.top else on
        }
        return at to (at.entries.filter { e -> e.key.beside(it) }.maxOfOrNull { e -> e.value + e.key.tall } ?: start)
    }
    /** The same downwards for [below]: the highest top of it under the panel. */
    fun dropped(): Pair<Map<Bit, Float>, Float>? {
        val at = HashMap<Bit, Float>()
        for (b in below.asReversed()) {
            val on = at.entries.filter { e -> e.key.beside(b) }.minOfOrNull { e -> e.value } ?: end
            if (b.fixed && on < b.foot - 1f) return null
            at[b] = if (b.fixed) b.top else on - b.tall
        }
        return at to (at.entries.filter { e -> e.key.beside(it) }.minOfOrNull { e -> e.value } ?: end)
    }
    if (sized && was != null) follow(it, was + (all[id]?.tall ?: tall), above, below)
    else {
        val on = above.filter { b -> b.beside(it) }.maxOfOrNull { b -> b.foot } ?: start
        val under = below.filter { b -> b.beside(it) }.minOfOrNull { b -> b.top } ?: end
        if (it.top > on && (it.top < on + 14f || it.foot > under)) it.top = on
    }
    var up = packed() ?: return null
    var low = dropped() ?: return null
    var tries = 0
    while (up.second + it.tall > low.second + 0.5f) {
        if (tries++ > 200) return null
        val short = up.second + it.tall - low.second
        // The one with most to spare gets shorter, among those really in the way; else the panel itself.
        val was =
            others.filter { b -> !b.fixed && b.tall - b.least > 0.5f }.sortedByDescending { b -> b.tall - b.least }
        var got = false
        for (b in was) {
            val h = b.tall
            b.tall = maxOf(b.least, h - short)
            val u = packed()
            val l = dropped()
            if (u != null && l != null && l.second - u.second > low.second - up.second + 0.5f) {
                up = u
                low = l
                got = true
                break
            }
            b.tall = h
        }
        if (got) continue
        if (it.tall - it.least < 0.5f) return null
        it.tall = maxOf(it.least, it.tall - short)
    }
    it.top = it.top.coerceIn(up.second, maxOf(up.second, low.second - it.tall))
    // From the panel outwards, each only as far as it has to go.
    val set = arrayListOf(it)
    for (b in above.asReversed()) {
        if (!b.fixed) b.top = minOf(b.top, (set.filter { s -> s.beside(b) }.minOfOrNull { s -> s.top } ?: end) - b.tall)
        set.add(b)
    }
    for (b in below) {
        if (!b.fixed)
            b.top = maxOf(b.top, set.filter { s -> s !in above && s.beside(b) }.maxOfOrNull { s -> s.foot } ?: start)
        set.add(b)
    }
    val rows = onRows(set, page, g) ?: return null
    val done = HashMap<Int, WidgetSlot>()
    for (r in rows) r.slot?.let { w -> done[w.widgetId] = w }
    // Any app or folder under a panel goes to the nearest free place.
    val covered = rows.filter { r -> !r.bit.fixed }
    val under =
        spots
            .filter { (_, s) ->
                s.page == page && covered.any { r -> s.row in r.from until r.to && s.col in r.bit.from until r.bit.to }
            }
            .keys
    val made =
        copy(
                widgets =
                    listOf(done.getValue(id)) +
                        widgets.filter { w -> w.widgetId != id }.map { w -> done[w.widgetId] ?: w },
                spots = spots - under,
            )
            .normalize(g, under.associateWith { page })
    return made.takeIf { l ->
        l.widgets.all { w ->
            val d = done[w.widgetId]
            if (d != null) w == d else w.page == widgets.first { o -> o.widgetId == w.widgetId }.page
        }
    }
}

/** Those of [below] that were up against the foot of [me], which was at [foot], or of one that was, come up with it. */
private fun follow(me: Bit, foot: Float, above: List<Bit>, below: List<Bit>) {
    if (me.foot > foot - 0.5f) return
    val gone = arrayListOf(me to foot)
    for (b in below.sortedBy { it.top }) {
        val on = gone.filter { (o, was) -> o.beside(b) && b.top - was < 4f }
        if (on.isEmpty() || b.fixed) continue
        // Not past anything else over it, which stays.
        val still =
            (above + below).filter { o ->
                o !== b && o.beside(b) && o.foot < b.top + 4f && gone.none { it.first === o }
            }
        val to = maxOf(on.maxOf { it.first.foot }, still.maxOfOrNull { it.foot } ?: 0f)
        if (to >= b.top) continue
        gone += b to b.foot
        b.top = to
    }
}

/**
 * [me], [tall] dp high from [top], is getting other sides: [from] and [to]. The edge between it and one beside it is
 * theirs together: that one gets narrower as far as it can, and one in line with it, wider when it does. One that can
 * give no more holds it back, until it is pulled over more than half of it. Its sides then.
 */
private fun Layout.besideIt(
    me: WidgetSlot,
    top: Float,
    tall: Float,
    from: Int,
    to: Int,
    others: List<Bit>,
    g: GridSize,
): Pair<Int, Int> {
    val left = me.col
    val right = me.col + me.spanOn(g, me.page).second
    var mine = from
    var end = to
    for (b in others) {
        if (b.fixed || b.top > top + tall - 6f || b.foot < top + 6f) continue
        val line = abs(b.top - top) < 8f && abs(b.tall - tall) < 8f
        val f = if (b.from >= right && (to > b.from || line && b.from == right)) to else b.from
        val t = if (b.to <= left && (from < b.to || line && b.to == left)) from else b.to
        if (t - f >= ceil(leastWide(b.id) * g.cols / Store.wide - 0.1f).toInt().coerceAtLeast(1)) {
            b.from = f
            b.to = t
        } else if (b.from >= right && (to - b.from) * 2 <= b.to - b.from) end = minOf(end, b.from)
        else if (b.to <= left && (b.to - from) * 2 <= b.to - b.from) mine = maxOf(mine, b.to)
    }
    return mine to end
}

/**
 * Widgets put on page [page] each with its top and height in dp as [at] says; the others there stay where they are.
 * Null when the page hasn't a row for each.
 */
internal fun Layout.laidAt(page: Int, g: GridSize, at: Map<Int, Pair<Float, Float>>): Layout? {
    val there = copy(widgets = widgets.filter { it.widgetId !in at }).drawnOn(page, g)
    val set =
        widgets
            .filter { it.widgetId in at || it.widgetId in there }
            .map { w ->
                val (top, tall) =
                    at[w.widgetId] ?: there.getValue(w.widgetId).let { d -> w.row * g.rowDp + d.sits to d.tall }
                val to = w.col.coerceAtLeast(0) + w.spanOn(g, page).second
                Bit(w.widgetId, top, tall - 0.5f, 0f, w.col.coerceAtLeast(0), to, w.widgetId !in at)
            }
    val done = (onRows(set, page, g) ?: return null).mapNotNull { it.slot }.associateBy { it.widgetId }
    return copy(widgets = widgets.map { done[it.widgetId] ?: it })
}

/**
 * The rows of apps with the height their icons and names need, on the page they are on: from the room under them, then
 * from what the others can spare, and on a page too small for all of them at their least, from what can be drawn
 * smaller. The same when they have it: nothing else is ever sized but by hand.
 */
fun Layout.appsFit(g: GridSize): Layout {
    val me = widgets.firstOrNull { it.widgetId == KueCard.ID && it.page >= 0 && it.row >= 0 } ?: return this
    val page = me.page
    val drawn = drawnOn(page, g)
    fun top(w: WidgetSlot) = w.row * g.rowDp + drawn.getValue(w.widgetId).sits
    fun tall(w: WidgetSlot) = drawn.getValue(w.widgetId).tall
    val need = leastBox(KueCard.ID).toFloat()
    // Put on the rows of the grid it can be drawn a hair shorter, which they have to spare.
    if (tall(me) >= need - 3.5f) return this
    fitPanel(me.widgetId, page, top(me), need, me.col, me.spanOn(g, page).second, g, top(me), sized = true)
        ?.takeIf { l -> l.drawnOn(page, g).getValue(me.widgetId).tall >= need - 3.5f }
        ?.let {
            return it
        }
    val there = widgets.filter { it.page == page && it.row >= 0 }
    if (there.any { !isPanelWidget(it.widgetId) }) return this
    // Down the page in lines: what is side by side is in one.
    val lines = ArrayList<MutableList<WidgetSlot>>()
    for (w in there.sortedBy { top(it) }) {
        val line = lines.lastOrNull()
        if (line != null && top(w) < line.maxOf { top(it) + tall(it) } - 6f) line += w else lines += mutableListOf(w)
    }
    val has = lines.map { l -> l.maxOf { top(it) + tall(it) } - l.minOf { top(it) } }
    fun stays(l: List<WidgetSlot>) = l.any { it.widgetId == KueCard.ID || panelWidgets[it.widgetId] == Panels.TOOLS }
    fun kept(n: Int) = if (!stays(lines[n])) 0f else if (me in lines[n]) need + 0.5f else has[n]
    val kept = lines.indices.map { kept(it) }.sum()
    val rest = lines.indices.filter { !stays(lines[it]) }.map { has[it] }.sum()
    val from = g.top(page) * g.rowDp
    val by = ((g.end(page) * g.rowDp - from - kept) / rest.coerceAtLeast(1f)).coerceIn(0.6f, 1f)
    var y = from
    val at = HashMap<Int, Pair<Float, Float>>()
    for (n in lines.indices) {
        val now = if (me in lines[n]) need + 0.5f else if (stays(lines[n])) has[n] else has[n] * by
        for (w in lines[n]) at[w.widgetId] = y to if (w == me) now else minOf(tall(w), now)
        y += now
    }
    return laidAt(page, g, at) ?: this
}

/** Whether the boxes on page [page] are all up against each other from its top, with nothing else on it. */
fun Layout.together(page: Int, g: GridSize): Boolean {
    val there = widgets.filter { it.page == page && it.row >= 0 }
    if (there.isEmpty() || there.any { !isPanelWidget(it.widgetId) }) return false
    if (spots.values.any { it.page == page }) return false
    val drawn = drawnOn(page, g)
    fun top(w: WidgetSlot) = w.row * g.rowDp + drawn.getValue(w.widgetId).sits
    fun foot(w: WidgetSlot) = top(w) + drawn.getValue(w.widgetId).tall
    fun beside(a: WidgetSlot, b: WidgetSlot) =
        a.col < b.col + b.spanOn(g, page).second && b.col < a.col + a.spanOn(g, page).second
    return there.all { w ->
        val over = there.filter { it !== w && beside(it, w) && foot(it) < top(w) + 6f }.maxOfOrNull { foot(it) }
        top(w) - (over ?: (g.top(page) * g.rowDp)) < 4f
    }
}

/** Where each widget on page [page] is drawn: its top, from that of the page, and its height, in dp. */
private fun Layout.measured(page: Int, g: GridSize): Map<Int, Pair<Float, Float>> {
    val drawn = drawnOn(page, g)
    return widgets
        .filter { it.widgetId in drawn }
        .associate { w ->
            val d = drawn.getValue(w.widgetId)
            w.widgetId to (w.row * g.rowDp + (if (isPanelWidget(w.widgetId)) d.sits else 0f) to d.tall)
        }
}

/** How far down its page the foot of [id] is, in dp. */
internal fun Layout.footOf(id: Int, page: Int, g: GridSize): Float =
    measured(page, g)[id]?.let { (top, tall) -> top + tall } ?: 0f

/**
 * As [change] has it, with [id] gone from where it was on a page. The others there are as tall as they were: closed up
 * if all of it was together, and else just where they were.
 */
internal fun Layout.leftBy(id: Int, g: GridSize?, change: () -> Layout): Layout {
    val me = widgets.firstOrNull { it.widgetId == id }
    val l = change()
    if (me == null || me.page < 0 || me.row < 0 || g == null || g.rowDp < 1f) return l
    return l.stacked(me.page, g, measured(me.page, g) - id, together(me.page, g))
}

/** With [id], if it is on a page, taken from it and still to be placed. */
internal fun Layout.liftedFrom(id: Int, g: GridSize): Layout {
    val me = widgets.firstOrNull { it.widgetId == id }?.takeIf { it.page >= 0 && it.row >= 0 } ?: return this
    val l = leftBy(id, g) { copy(widgets = widgets.filter { it.widgetId != id }) }
    return l.copy(widgets = listOf(me.onRows().copy(row = -1, col = -1)) + l.widgets)
}

/** A widget back on rows: which it covers, and (for a Kue panel) how it is kept. */
private class OnRows(val bit: Bit, val from: Int, val to: Int, val slot: WidgetSlot?)

/**
 * Things measured in dp put back on to rows: a row belongs to the panel higher up in it, and the next starts part of
 * the way up into it. Where that leaves the last of them without a row, it belongs to the one lower down, and the other
 * hangs over into it. Null when there are not enough rows for either.
 */
private fun Layout.onRows(set: List<Bit>, page: Int, g: GridSize): List<OnRows>? =
    onRows(set, page, g, false) ?: onRows(set, page, g, true)

private fun Layout.onRows(set: List<Bit>, page: Int, g: GridSize, hang: Boolean): List<OnRows>? {
    val dp = g.rowDp
    val rows = ArrayList<OnRows>()
    fun first(b: Bit) = floor(b.top / dp + 0.02f).toInt()
    val order = set.sortedBy { s -> s.top }
    for (b in order) {
        val w = widgets.first { s -> s.widgetId == b.id }
        val clear = rows.filter { r -> r.bit.beside(b) }.maxOfOrNull { r -> r.to } ?: g.top(page)
        if (b.fixed) {
            if (clear > w.row) return null
            rows.add(OnRows(b, w.row, w.row + w.spanOn(g, page).first, null))
            continue
        }
        val h = floor(b.tall + 0.5f).toInt()
        val row = maxOf(first(b), clear)
        var down = (b.top - row * dp).roundToInt()
        // 0 would let it slide up against the panel above.
        if (down == 0 && row == clear && row > g.top(page)) down = 1
        // One that ends above its own first row still has that row.
        var n = ceil((h + down) / dp - 0.04f).toInt().coerceAtLeast(1)
        var over = 0
        if (hang && n > 1) {
            val under = order.filter { u ->
                u !== b && !u.fixed && u.beside(b) && first(u) == row + n - 1 && u.top > b.foot - 1f
            }
            if (under.sumOf { u -> minOf(u.to, b.to) - maxOf(u.from, b.from) } >= b.to - b.from) {
                n--
                over = (h + down - n * dp).roundToInt().coerceAtLeast(0)
            }
        }
        if (row + n > g.end(page)) return null
        val pct =
            if (w.spanOn(g, page).second == b.to - b.from) w.widthPct
            else (100f * (b.to - b.from) / g.cols).roundToInt()
        val put = w.copy(page = page, row = row, col = b.from, down = down, over = over, heightDp = h, widthPct = pct)
        rows.add(OnRows(b, row, row + n, put))
    }
    return rows
}

/**
 * The page has got a little shorter or taller (the dock grew, its names were put on) or has other rows: everything on
 * it keeps its share, so what filled the page still does and nothing is squeezed or thrown about.
 */
fun Layout.refit(g: GridSize): Layout {
    if (g.rowDp < 1f || (fitDp == g.rowDp && fitRows == g.rows)) return this
    val was = if (fitDp > 0f && fitRows > 0) g.copy(rows = fitRows, rowDp = fitDp) else guessed(g)
    val by = g.rows * g.rowDp / (was.rows * was.rowDp)
    val kept = copy(fitDp = g.rowDp, fitRows = g.rows)
    if (by !in 0.6f..1.7f) return kept
    fun WidgetSlot.scaled() =
        copy(
            heightDp = (heightDp * by).roundToInt(),
            down = (down * by).roundToInt(),
            over = (over * by).roundToInt(),
        )
    if (was.rows == g.rows)
        return if (by == 1f) kept else kept.copy(widgets = widgets.map { if (it.page < 0) it else it.scaled() })
    // Other rows: a page of Kue panels is measured as it was and laid on the new ones.
    var l = kept
    for (p in widgets.filter { it.page >= 0 && it.row >= 0 }.map { it.page }.distinct()) {
        val there = widgets.filter { it.page == p && it.row >= 0 }
        if (there.any { !isPanelWidget(it.widgetId) }) continue
        val drawn = drawnOn(p, was)
        val set = there.map { w ->
            val d = drawn.getValue(w.widgetId)
            Bit(
                w.widgetId,
                (w.row * was.rowDp + d.sits) * by,
                d.tall * by - 0.5f,
                0f,
                w.col,
                w.col + w.spanOn(g, p).second,
                false,
            )
        }
        val done = l.onRows(set, p, g)?.associateBy { it.bit.id } ?: continue
        l = l.copy(widgets = l.widgets.map { done[it.widgetId]?.slot ?: it })
    }
    return l
}

/**
 * A layout from before the rows were kept: the nearest page to this one on which everything in it fits just as it is.
 */
private fun Layout.guessed(g: GridSize): GridSize {
    if (widgets.none { it.page >= 0 && isPanelWidget(it.widgetId) && it.row >= 0 }) return g
    val tall = g.rows * g.rowDp
    for (n in 0..40) for (rows in listOf(g.rows, g.rows + 1)) {
        val was = g.copy(rows = rows, rowDp = tall * (1f + n * 0.005f) / rows)
        if (normalize(was).widgets == widgets) return was
    }
    return g
}

/**
 * Page [page] with its Kue panels each moved up against what is above them, as tall as they were. Apps, folders and
 * other apps' widgets stay where they are.
 */
fun Layout.pullTogether(page: Int, g: GridSize): Layout =
    if (page < 0 || g.rowDp < 1f) this else stacked(page, g, measured(page, g), true)

/** Page [page] with what is on it where [at] says, in dp; and [close], its Kue panels up against what is above them. */
private fun Layout.stacked(page: Int, g: GridSize, at: Map<Int, Pair<Float, Float>>, close: Boolean): Layout {
    val dp = g.rowDp
    val bits =
        widgets
            .filter { it.page == page && it.widgetId in at }
            .map { w ->
                val (top, tall) = at.getValue(w.widgetId)
                val to = w.col + w.spanOn(g, page).second
                Bit(w.widgetId, top, tall, tall, w.col, to, !isPanelWidget(w.widgetId))
            }
            .sortedBy { it.top }
    val apps = spots.values.filter { it.page == page }
    val set = ArrayList<Bit>()
    for (b in bits) {
        if (close && !b.fixed) {
            val on = set.filter { it.beside(b) }.maxOfOrNull { it.foot } ?: (g.top(page) * dp)
            val under =
                apps
                    .filter { it.col in b.from until b.to && (it.row + 1) * dp <= b.top + 1f }
                    .maxOfOrNull { (it.row + 1) * dp } ?: 0f
            b.top = minOf(b.top, maxOf(on, under))
        }
        set.add(b)
    }
    val done = (onRows(set, page, g) ?: return this).mapNotNull { it.slot }.associateBy { it.widgetId }
    val made = copy(widgets = widgets.map { done[it.widgetId] ?: it }).normalize(g)
    // Only when everything really is where it was put, and nothing else moved.
    return made.takeIf { l ->
        l.spots == spots &&
            l.widgets.all { w -> w == (done[w.widgetId] ?: widgets.first { it.widgetId == w.widgetId }) }
    } ?: this
}
