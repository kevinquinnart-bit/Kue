// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * Kue panels up and down a page in dp, not whole rows. A panel still belongs to rows of the grid, for the apps and
 * folders around it, but where its top and foot are is measured: [WidgetSlot.down] is how far its top is below its
 * first row, or, below 0, up in what the panel above leaves of the row before.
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
    for (w in there) {
        val (rs, cs) = w.spanOn(g, p)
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
                w.down > 0 ->
                    minOf(w.down.toFloat(), (rs * dp - w.heightDp).coerceAtLeast(0f)).let {
                        Drawn(it, minOf(w.heightDp.toFloat(), rs * dp))
                    }
                else ->
                    (if (w.down < 0) maxOf(w.down.toFloat(), -room) else -room).let {
                        Drawn(it, minOf(w.heightDp.toFloat(), rs * dp - it))
                    }
            }
    }
    if (cardFills(p)) there.firstOrNull { it.widgetId == KueCard.ID }?.let { fillRound(it, there, p, g, dp, out) }
    return out
}

/**
 * The dashboard with apps in it has all of its page but what the others there really take: what is under it sits at the
 * foot of the page, and it runs from the foot of what is over it down to that.
 */
private fun Layout.fillRound(
    card: WidgetSlot,
    there: List<WidgetSlot>,
    p: Int,
    g: GridSize,
    dp: Float,
    out: HashMap<Int, Drawn>,
) {
    val end = card.row + card.spanOn(g, p).first
    val tops = HashMap<WidgetSlot, Float>()
    for (w in there.filter { it.row >= end }.sortedByDescending { it.row + it.spanOn(g, p).first }) {
        val own = out[w.widgetId] ?: continue
        val to = w.col + w.spanOn(g, p).second
        val floor =
            tops.filterKeys { b -> b.col < to && w.col < b.col + b.spanOn(g, p).second }.values.minOrNull()
                ?: (g.end(p) * dp)
        val top = if (isPanelWidget(w.widgetId)) floor - own.tall else w.row * dp + own.sits
        tops[w] = top
        out[w.widgetId] = Drawn(top - w.row * dp, own.tall)
    }
    val from =
        there
            .filter { it.row < card.row }
            .maxOfOrNull { w ->
                val d = out[w.widgetId] ?: Drawn(0f, 0f)
                w.row * dp + d.sits + d.tall
            } ?: (g.top(p) * dp)
    val to = tops.values.minOrNull() ?: (g.end(p) * dp)
    if (to - from > dp) out[card.widgetId] = Drawn(from - card.row * dp, to - from)
}

private class Bit(
    val id: Int,
    var top: Float,
    var tall: Float,
    val least: Float,
    val from: Int,
    val to: Int,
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
 * once it is more than half over it; [sized] (its edge pulled), the panels keep their order.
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
    if (page < 0 || cardFills(page) || g.rowDp < 1f) return null
    val dp = g.rowDp
    val start = g.top(page) * dp
    val end = g.end(page) * dp
    fun least(w: WidgetSlot) = Panels.leastHeight(panelWidgets[w.widgetId].orEmpty()).toFloat()
    val drawn = copy(widgets = widgets.filter { it.widgetId != id }).drawnOn(page, g)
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
    val most = end - start
    val it =
        Bit(id, y, tall.coerceIn(minOf(least(me), most), most), minOf(least(me), tall, most), col, col + cols, false)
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
    for (r in rows) r.slot?.let { w ->
        done[w.widgetId] =
            if (w.widgetId != id) w
            else
                w.copy(
                    col = col,
                    widthPct =
                        if (me.spanOn(g, page).second == cols) me.widthPct else (100f * cols / g.cols).roundToInt(),
                )
    }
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

/** A widget back on rows: which it covers, and (for a Kue panel) how it is kept. */
private class OnRows(val bit: Bit, val from: Int, val to: Int, val slot: WidgetSlot?)

/**
 * Things measured in dp put back on to rows: a row belongs to the panel higher up in it, and the next starts part of
 * the way up into it.
 */
private fun Layout.onRows(set: List<Bit>, page: Int, g: GridSize): List<OnRows>? {
    val dp = g.rowDp
    val rows = ArrayList<OnRows>()
    for (b in set.sortedBy { s -> s.top }) {
        val w = widgets.first { s -> s.widgetId == b.id }
        val clear = rows.filter { r -> r.bit.beside(b) }.maxOfOrNull { r -> r.to } ?: g.top(page)
        if (b.fixed) {
            if (clear > w.row) return null
            rows.add(OnRows(b, w.row, w.row + w.spanOn(g, page).first, null))
            continue
        }
        val h = floor(b.tall + 0.5f).toInt()
        val row = maxOf(floor(b.top / dp + 0.02f).toInt(), clear)
        var down = (b.top - row * dp).roundToInt()
        // 0 would let it slide up against the panel above.
        if (down == 0 && row == clear && row > g.top(page)) down = 1
        val n = ceil((h + down) / dp - 0.04f).toInt()
        if (n < 1 || row + n > g.end(page)) return null
        rows.add(OnRows(b, row, row + n, w.copy(page = page, row = row, down = down, heightDp = h)))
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
    fun WidgetSlot.scaled() = copy(heightDp = (heightDp * by).roundToInt(), down = (down * by).roundToInt())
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
fun Layout.pullTogether(page: Int, g: GridSize): Layout {
    if (page < 0 || cardFills(page) || g.rowDp < 1f) return this
    val dp = g.rowDp
    val drawn = drawnOn(page, g)
    val bits =
        widgets
            .filter { it.widgetId in drawn }
            .map { w ->
                val d = drawn.getValue(w.widgetId)
                val panel = isPanelWidget(w.widgetId)
                Bit(
                    w.widgetId,
                    w.row * dp + (if (panel) d.sits else 0f),
                    d.tall,
                    d.tall,
                    w.col,
                    w.col + w.spanOn(g, page).second,
                    !panel,
                )
            }
            .sortedBy { it.top }
    val apps = spots.values.filter { it.page == page }
    val set = ArrayList<Bit>()
    for (b in bits) {
        if (!b.fixed) {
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
