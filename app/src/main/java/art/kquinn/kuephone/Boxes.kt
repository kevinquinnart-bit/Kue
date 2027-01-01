// v2026.12.25
package art.kquinn.kuephone

import kotlin.math.roundToInt

/*
 * The boxes on the home screen. Everything KuePhone draws on a page is in one: alone, or with others ([Tiles]), and
 * each is moved, sized, dressed and taken off by itself wherever it is. A thing has one number, on the page or in a
 * box, so what is its own (its look, its people, its apps) goes with it. Pure Kotlin, tested on a computer.
 */

/** A box's own room at its sides, and over and under what is in it. */
const val BOX_X = 12f
const val BOX_Y = 8f

/** The box [id] is in with other things; null when it is on the page by itself. */
fun Layout.boxOf(id: Int): Int? = inside.entries.firstOrNull { id in it.value.ids }?.key

/** Whether [id] is a box with several things in it. */
fun Layout.holdsMany(id: Int?): Boolean = id != null && id in inside

/** Where [id] is on the pages: its own place, or that of the box it is in. */
fun Layout.slotOf(id: Int): WidgetSlot? = (boxOf(id) ?: id).let { b -> widgets.firstOrNull { it.widgetId == b } }

/** Whether [id] is something small: a button, a reading, the battery or a person. */
fun Layout.small(id: Int): Boolean = panelWidgets[id] in Panels.BUTTONS

/** The least room [key] needs in a box to be read. */
fun Panels.leastIn(key: String?): Room =
    when (key) {
        Panels.WEATHER -> Room(200f, 78f)
        Panels.TIME -> Room(110f, 52f)
        Panels.DIARY -> Room(200f, 56f)
        Panels.TOOLS -> Room(180f, 40f)
        Panels.DIAL -> Room(150f, 100f)
        Panels.APPS -> Room(150f, 84f)
        Panels.PLAYING -> Room(180f, 48f)
        Panels.STATUS,
        Panels.COUNTDOWN -> Room(150f, 24f)
        in Panels.BUTTONS -> Room(56f, 36f)
        else -> Room(150f, 48f)
    }

/** The room [key] usually has in a box. */
fun Panels.usualIn(key: String?): Room =
    when (key) {
        Panels.WEATHER -> Room(336f, 100f)
        Panels.TIME -> Room(164f, 88f)
        Panels.DIARY -> Room(336f, 74f)
        Panels.TOOLS -> Room(336f, 48f)
        Panels.DIAL -> Room(336f, 200f)
        Panels.APPS -> Room(336f, 180f)
        Panels.PLAYING -> Room(336f, 60f)
        Panels.STATUS,
        Panels.COUNTDOWN -> Room(336f, 28f)
        in Panels.BUTTONS -> Room(80f, 40f)
        else -> Room(336f, 60f)
    }

private fun Layout.leastOf(id: Int): Room = Panels.leastIn(panelWidgets[id])

private fun Layout.usualOf(id: Int): Room = Panels.usualIn(panelWidgets[id])

/** The least height box [id] is made to give way to, its own room and the gap under it with it. */
fun Layout.leastBox(id: Int): Int {
    val key = panelWidgets[id].orEmpty()
    val t =
        inside[id]
            ?: return when {
                key == Panels.ROWS -> rowsLeast(styleFor(id))
                key == Panels.APPS && boxRowsFor(id) == 1 -> Panels.leastHeight(key) - 44
                else -> Panels.leastHeight(key)
            }
    return (t.least({ leastOf(it) }).h + BOX_Y * 2 + Phone.gapUnderDp).roundToInt()
}

/** The least width box [id] can be read at, its own room and the gap beside it with it; 0 for another app's widget. */
fun Layout.leastWide(id: Int): Float {
    val key = panelWidgets[id] ?: return 0f
    if (key in Panels.BUTTONS) return 0f
    return (inside[id]?.least({ leastOf(it) })?.w ?: Panels.leastIn(key).w) + BOX_X * 2 + Phone.widgetGapDp
}

/** The room inside box [w], on a page [wide] dp wide. */
fun insideOf(w: WidgetSlot, wide: Float): Room =
    Room(
        (wide * w.widthPct / 100f - Phone.widgetGapDp - BOX_X * 2).coerceAtLeast(40f),
        (w.heightDp - BOX_Y * 2 - (if (w.page >= 0) Phone.gapUnderDp else 0)).coerceAtLeast(20f),
    )

/** How big [id] is now, in its box or by itself. */
fun Layout.roomOf(id: Int, wide: Float): Room {
    val w = slotOf(id) ?: return Panels.usualIn(panelWidgets[id])
    val has = insideOf(w, wide)
    return inside[w.widgetId]?.places(has.w, has.h)?.get(id)?.let { Room(it.w, it.h) }
        ?: Room(has.w + BOX_X * 2, has.h + BOX_Y * 2)
}

/** How tall a box is with [tall] dp in it. */
private fun outsideOf(tall: Float, page: Int): Int =
    (tall + BOX_Y * 2 + (if (page >= 0) Phone.gapUnderDp else 0)).roundToInt()

/** A number nothing here has. */
internal fun Layout.freshId(): Int =
    minOf(PANEL_WIDGET_START + 1, (panelWidgets.keys + widgets.map { it.widgetId }).minOrNull() ?: 0) - 1

/** Box [b] made [tall] dp high where it is, and the others on its page make way for it. */
fun Layout.withHeight(b: Int, tall: Int, g: GridSize?): Layout {
    val w = widgets.firstOrNull { it.widgetId == b } ?: return this
    if (w.heightDp == tall) return this
    val y = g?.takeIf { w.page >= 0 && w.row >= 0 }?.let { w.row * it.rowDp + (drawnOn(w.page, it)[b]?.sits ?: 0f) }
    val made =
        if (g == null || y == null) null
        else fitPanel(b, w.page, y, tall.toFloat(), w.col, w.spanOn(g, w.page).second, g, y, sized = true)
    return made
        ?: if (w.page >= 0 && tall > w.heightDp) this
        else copy(widgets = widgets.map { if (it.widgetId == b) it.copy(heightDp = tall) else it })
}

/** Box [b] with just [left] in it; one with nothing left goes. */
private fun Layout.leaving(b: Int, left: Tiles?): Layout =
    if (left == null)
        removeWidget(b).copy(inside = inside - b, panelWidgets = panelWidgets - b, panelStyles = panelStyles - b)
    else copy(inside = inside + (b to left))

/**
 * [id] out of the box it is in, which closes up round what is left: that stays as tall as it was, the box gets shorter
 * by any line that has gone, and what was up against its foot comes up with it. [id] has no place of its own yet.
 */
private fun Layout.lifted(id: Int, wide: Float, g: GridSize?): Layout {
    val b = boxOf(id) ?: return this
    val w = widgets.firstOrNull { it.widgetId == b } ?: return leaving(b, inside.getValue(b).without(id))
    val t = inside.getValue(b)
    val has = insideOf(w, wide)
    val was = t.places(has.w, has.h)
    val left = t.without(id) ?: return leftBy(b, g) { leaving(b, null) }
    val (rest, tall) = left.wideEnough(has.w, { leastOf(it) }).asTall({ was.getValue(it).h })
    return leaving(b, rest).withHeight(b, outsideOf(tall, w.page), g)
}

/** The same, and [id] a box of its own on that page, [pct] of its width and [tall] dp high, still to be placed. */
fun Layout.outOfBox(id: Int, pct: Int, tall: Int, wide: Float, g: GridSize?): Layout {
    val page = slotOf(id)?.page ?: return this
    if (boxOf(id) == null) return this
    return lifted(id, wide, g).let { it.copy(widgets = it.widgets + WidgetSlot(id, tall, pct, page)) }
}

/** What is in the box of [with], or [with] alone. */
fun Layout.tilesWith(with: Int): Tiles = inside[boxOf(with) ?: with] ?: Tiles.One(with)

/**
 * How the box of [with] would be with [id] in it too: where it fits best, or, held over it at [x], [y] of its inside,
 * just there. Null when it can't be: a box with several things in it doesn't go in another.
 */
fun Layout.fitIn(id: Int, with: Int, wide: Float, x: Float? = null, y: Float = 0f): Tiles.Fit? {
    if (holdsMany(id) || id == with) return null
    val w = slotOf(with) ?: return null
    val t = tilesWith(with).let { if (id in it.ids) it.without(id) else it } ?: return null
    val was = tilesWith(with)
    val has = insideOf(w, wide)
    // With it lifted out the rest keep their height, as they do when it goes.
    val (rest, tall) =
        if (t == was) t to has.h else was.places(has.w, has.h).let { p -> t.asTall({ p.getValue(it).h }) }
    val room = Room(has.w, tall)
    val among = if (x == null) null else aimedIn(rest, id, x, y, room)
    return rest.putBest(id, room, { leastOf(it) }, { usualOf(it) }, { small(it) }, among)
}

/** Where [id], held over [t] in a box with this much [room] at [x], [y] of it, would go in. */
fun Layout.aimedIn(t: Tiles, id: Int, x: Float, y: Float, room: Room): List<Way> =
    t.aimed(x, y, room, small(id)) { small(it) }

/** [id] in the box of [with], as [fit] has it. [with] by itself is a box from now on. The page makes way. */
fun Layout.intoBox(id: Int, with: Int, fit: Tiles.Fit, g: GridSize?, wide: Float = Store.wide): Layout {
    val b = boxOf(with) ?: if (holdsMany(with)) with else freshId()
    val from = boxOf(id)
    val l =
        when {
            from == b -> this
            // Out of the box it was in, which closes up.
            from != null -> lifted(id, wide, g)
            else -> leftBy(id, g) { copy(widgets = widgets.filter { it.widgetId != id }) }
        }
    val w = l.slotOf(with) ?: return this
    val made =
        l.copy(
            widgets = l.widgets.map { if (it.widgetId == w.widgetId) it.copy(widgetId = b) else it },
            panelWidgets = l.panelWidgets + (b to Panels.BOX),
            inside = l.inside + (b to fit.tiles),
        )
    return made.withHeight(b, outsideOf(fit.tall, w.page), g)
}

/** The box on page [page] that small things go in when they are put on it: the one with most in it. */
fun Layout.dashboardOn(page: Int): Int? =
    widgets
        .filter { it.page == page && it.widgetId in inside }
        .maxByOrNull { w -> inside.getValue(w.widgetId).ids.let { l -> l.size + if (l.any { small(it) }) 100 else 0 } }
        ?.widgetId

/**
 * [key] put on page [page], and its number. Something small goes in the box there that has several things in it, in
 * line with the other small ones; anything else, or with no such box, gets a box of its own. [with]: into this box
 * instead, whatever it is.
 */
fun Layout.adding(key: String, page: Int, g: GridSize?, wide: Float, with: Int? = null): Pair<Layout, Int> {
    val to = with ?: if (key in Panels.BUTTONS) dashboardOn(page) else null
    val id = freshId()
    // The battery comes with bars in it, as it is shown where it is picked.
    fun Layout.dressed(id: Int) = (if (key == Panels.BATTERY) withStyle(id) { it.copy(face = 3) } else this) to id
    if (to != null) {
        val l = copy(panelWidgets = panelWidgets + (id to key))
        val fit = l.fitIn(id, to, wide)
        if (fit != null) return l.intoBox(id, to, fit, g).dressed(id)
    }
    return addPanelFitting(key, page, g).let { it.dressed(it.panelWidgets.keys.min()) }
}

/** [id] and what is its own gone; what was beside it has its room. */
fun Layout.withoutTile(id: Int, wide: Float, g: GridSize?): Layout = lifted(id, wide, g).forgetting(setOf(id))

// The small ones in a grid

/** The small ones in the box of [id], in the order they are read in. */
fun Layout.smallWith(id: Int): List<Int> = tilesWith(id).inOrder { small(it) }

/** How many the grid of [id] is across; 0 when the small ones of its box aren't all in one. */
fun Layout.gridOf(id: Int): Int {
    val t = tilesWith(id)
    val all = smallWith(id)
    return all.firstOrNull()?.let { t.at(t.pathTo(it)!!) as? Tiles.Grid }?.takeIf { it.all.size == all.size }?.cols ?: 0
}

/** Whether the box of [id] has nothing in it but small ones. */
fun Layout.onlySmall(id: Int): Boolean = tilesWith(id).ids.all { small(it) }

/** The narrowest one in a grid is to be, to have its sign and its number beside something bigger. */
private const val CELL = 72f

/**
 * All the small ones in the box of [id] in one grid, [across] to a line, at least as tall as they usually are: a box of
 * its own under that one ([own]), else in it, where most of them were while that is wide enough, or in a line to
 * itself. One that is by itself goes in with the box above it. The page makes way; the same when it can't.
 */
fun Layout.inGrid(id: Int, across: Int, own: Boolean, g: GridSize?, wide: Float = Store.wide): Layout {
    val b = boxOf(id) ?: id.takeIf { holdsMany(it) } ?: return this
    val w = widgets.firstOrNull { it.widgetId == b } ?: return this
    val t = inside.getValue(b)
    val all = smallWith(b)
    val grid = Tiles.grid(all, across) as? Tiles.Grid ?: return this
    val has = insideOf(w, wide)
    val was = t.places(has.w, has.h)
    val each = all.maxOf { usualOf(it).h }.coerceAtLeast(all.map { was.getValue(it).h }.sum() / all.size)
    val tall = grid.asTall({ each }).second
    val rest = all.fold(t as Tiles?) { x, k -> x?.without(k) }
    if (rest == null) {
        val l = copy(inside = inside + (b to grid)).withHeight(b, outsideOf(tall, w.page), g)
        return if (own) l else l.gridWith(b, grid, tall, g, wide) ?: l
    }
    // What stood beside them is only as tall as it has to be without them.
    fun beside(k: Int) =
        was.getValue(k).let { p -> all.any { was.getValue(it).y < p.foot && p.y < was.getValue(it).foot } }
    fun want(k: Int) = was.getValue(k).h.let { h -> if (beside(k)) minOf(h, usualOf(k).h) else h }
    if (own && w.page >= 0 && g != null) {
        val (left, h) = rest.wideEnough(has.w, { leastOf(it) }).asTall({ want(it) })
        val n = freshId()
        val l = copy(inside = inside + (b to left)).withHeight(b, outsideOf(h, w.page), g)
        val at = l.footOf(b, w.page, g)
        val made =
            l.copy(
                    widgets = l.widgets + WidgetSlot(n, outsideOf(tall, w.page), w.widthPct, w.page),
                    panelWidgets = l.panelWidgets + (n to Panels.BOX),
                    panelStyles = l.panelStyles + (l.panelStyles[b]?.let { mapOf(n to it) } ?: emptyMap()),
                    inside = l.inside + (n to grid),
                )
                .fitPanel(n, w.page, at, outsideOf(tall, w.page).toFloat(), w.col, w.spanOn(g, w.page).second, g)
        if (made != null) return made
    }
    val mark = Int.MIN_VALUE
    val where = t.together { small(it) }!!
    val held = t.at(where).ids
    var next = all.filter { it !in held }.fold(t as Tiles?) { x, k -> x?.without(k) }!!
    next = held.drop(1).fold(next as Tiles?) { x, k -> x?.without(k) }!!.swapped(held[0], mark)
    fun like(k: Int) = if (k == mark) grid.least({ Room(CELL, 1f) }) else leastOf(k)
    val inLine = next.wideEnough(has.w, { like(it) })
    val fits = inLine.places(has.w, has.h).all { (k, p) -> p.w >= like(k).w - 0.5f }
    val (made, h) =
        (if (fits) inLine else next.aLineTo(mark))
            .wideEnough(has.w, { if (it == mark) grid.least({ k -> leastOf(k) }) else leastOf(it) })
            .asTall({ if (it == mark) tall else want(it) })
    return copy(inside = inside + (b to made.holding(mark, grid))).withHeight(b, outsideOf(h, w.page), g)
}

/** The grid that is all of box [b] in with the box above it, or else the one under it; null when there is neither. */
private fun Layout.gridWith(b: Int, grid: Tiles.Grid, tall: Float, g: GridSize?, wide: Float): Layout? {
    val me = widgets.first { it.widgetId == b }
    val others = widgets.filter { w ->
        w.widgetId != b &&
            w.page == me.page &&
            panelWidgets[w.widgetId].let { it != null && it != Panels.ROWS } &&
            !onlySmall(w.widgetId)
    }
    val to = others.filter { it.row <= me.row }.maxByOrNull { it.row } ?: others.minByOrNull { it.row } ?: return null
    val on = if (holdsMany(to.widgetId)) to.widgetId else freshId()
    val t = tilesWith(to.widgetId)
    val has = insideOf(to, wide)
    val was = t.places(has.w, has.h)
    val mark = Int.MIN_VALUE
    val (made, h) = Tiles.column(t, Tiles.One(mark)).asTall({ if (it == mark) tall else was.getValue(it).h })
    return leftBy(b, g) { removeWidget(b).forgetting(setOf(b)) }
        .let { l ->
            l.copy(
                widgets = l.widgets.map { if (it.widgetId == to.widgetId) it.copy(widgetId = on) else it },
                panelWidgets = l.panelWidgets + (on to Panels.BOX),
                inside = l.inside + (on to made.holding(mark, grid)),
            )
        }
        .withHeight(on, outsideOf(h, to.page), g)
}

/** A home screen from before there were grids: small ones together in its boxes are each lot one. */
fun Layout.evened(): Layout =
    if (grids) this else copy(grids = true, inside = inside.mapValues { (_, t) -> t.evened { small(it) } })

/** What the things [ids] had of their own let go of. */
internal fun Layout.forgetting(ids: Set<Int>): Layout =
    copy(
        panelWidgets = panelWidgets - ids,
        inside = inside - ids,
        dials = dials - ids,
        dialAcross = dialAcross - ids,
        dialPhoto = dialPhoto - ids,
        dialName = dialName - ids,
        dialNext = (dialNext - ids).filterValues { it !in ids },
        boxes = boxes - ids,
        boxRows = boxRows - ids,
        panelStyles = panelStyles - ids,
        bars = bars - ids,
    )

/**
 * Nothing in two places, no box without a place, nothing in one that isn't known; and a box with one thing left in it
 * is just that thing, in its place. [alone]: such a box stays one, while the finger is still on what came out of it.
 */
fun Layout.tidyBoxes(alone: Boolean = false): Layout {
    if (inside.isEmpty()) return this
    val own = widgets.map { it.widgetId }.toSet()
    var l = this
    val seen = HashSet<Int>()
    for ((b, t) in inside) {
        if (b !in own) {
            l = l.copy(inside = l.inside - b, panelWidgets = l.panelWidgets - b)
            continue
        }
        val gone = t.ids.filter { it in own || it !in panelWidgets || !seen.add(it) }
        if (gone.isNotEmpty()) l = l.leaving(b, gone.fold(t as Tiles?) { x, id -> x?.without(id) })
        val last = l.inside[b]
        if (!alone && last is Tiles.One)
            l =
                l.copy(
                    widgets = l.widgets.map { if (it.widgetId == b) it.copy(widgetId = last.id) else it },
                    inside = l.inside - b,
                    panelWidgets = l.panelWidgets - b,
                    panelStyles = l.panelStyles - b,
                )
    }
    return l
}

// The dashboard as it was

/** The four readings the health square starts with. */
val READINGS = listOf("steps", "sleep", "heart", "calories")

/**
 * A home screen from when the dashboard was a thing of its own: each of its boxes a box like any other, where it was,
 * its health square four readings, its buttons in with them, and its rows of apps a box at the foot. Nothing else on
 * the page moves. [readings]: the ones its health square showed. The same when there is nothing of that left.
 */
fun Layout.asBoxes(g: GridSize, wide: Float, readings: List<String> = READINGS): Layout {
    val l = healthApart(readings)
    val card = l.widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return l
    if (l.panels.isEmpty() && l.panelWidgets[KueCard.ID] == Panels.ROWS) return l
    val apps = Phone.cardApps
    var next = l.freshId()
    val kinds = LinkedHashMap<Int, String>()
    fun made(key: String): Int = next--.also { kinds[it] = key }
    val set = HashMap<Int, Float>()
    fun tile(key: String): Tiles =
        if (key != Panels.HEALTH) Tiles.One(made(key))
        else Tiles.grid(readings.ifEmpty { listOf("steps") }.map { made(Panels.READING + it) }, 2)!!

    // Its boxes, with the phone's signs over them and the countdown under them if it showed those; the buttons that
    // had one to themselves put aside for the one with the time in it.
    fun alone(key: String, shown: Boolean) =
        if (shown) listOf(Panels.Box(listOf(Panels.Line(listOf(key))), false)) else emptyList()
    val all =
        alone(Panels.STATUS, Phone.cardStatus && !Phone.statusBar) +
            Panels.boxes(l.panels) { l.look(it) } +
            alone(Panels.COUNTDOWN, Phone.cardCountdown && Phone.countdowns.isNotEmpty())
    val main =
        all.firstOrNull { Panels.TIME in it.keys } ?: all.maxByOrNull { it.keys.size }?.takeIf { it.keys.size > 1 }
    val loose = all.filter { b -> b !== main && main != null && b.keys.all { it in Panels.BUTTONS } }
    val boxes = ArrayList<Pair<Tiles, Float>>()
    var dash = -1
    for (b in all.filter { it !in loose }) {
        val lines =
            b.lines.map { line ->
                val parts = line.keys.map { tile(it) }
                val t = Tiles.split(true, parts, line.keys.map { l.look(it).asks.toFloat() })!!
                val hand = line.keys.maxOf { l.look(it).height }.toFloat()
                for (id in t.ids) set[id] = hand
                t
            }
        val t = Tiles.split(false, lines, lines.map { 1f })!!
        val w = wide - Phone.widgetGapDp - BOX_X * 2
        val whole = t.wideEnough(w, { Panels.leastIn(kinds[it]) })
        // As tall as each usually is, or was pulled to; readings share their line's.
        fun want(id: Int) = maxOf(Panels.usualIn(kinds[id]).h, if (kinds[id] in Panels.BUTTONS) 0f else set[id] ?: 0f)
        if (b === main) dash = boxes.size
        boxes += whole.asTall({ want(it) })
    }
    // The battery and any other button, in line with the readings.
    if (dash >= 0)
        for (key in loose.flatMap { it.keys }) {
            val id = made(key)
            val (t, h) = boxes[dash]
            val fit =
                t.putBest(
                    id,
                    Room(wide - Phone.widgetGapDp - BOX_X * 2, h),
                    { Panels.leastIn(kinds[it]) },
                    { Panels.usualIn(kinds[it]) },
                    { kinds[it] in Panels.BUTTONS },
                )
            boxes[dash] = fit.tiles to fit.tall
        }
    val styles = kinds.filterValues { it == Panels.BATTERY }.mapValues { PanelStyle(face = 3) }
    fun slots(of: List<Pair<Tiles, Float>>): Layout {
        val inside = LinkedHashMap<Int, Tiles>()
        val own = LinkedHashMap<Int, String>()
        val put = of.map { (t, h) ->
            val id =
                if (t is Tiles.One) t.id
                else
                    (minOf(next, l.freshId()) - 1 - own.size).also {
                        inside[it] = t
                        own[it] = Panels.BOX
                    }
            // The bar has no room round it.
            val bar = t is Tiles.One && kinds[t.id] == Panels.TOOLS
            val tall = outsideOf(if (bar) h - BOX_Y * 2 else h, card.page)
            WidgetSlot(id, tall, card.widthPct, card.page, card.row, card.col)
        }
        val rows =
            if (apps) listOf(card.onRows().copy(heightDp = shelfDp().roundToInt() + Phone.gapUnderDp)) else emptyList()
        val at = l.widgets.indexOf(card)
        val dial = kinds.entries.firstOrNull { it.value == Panels.DIAL }?.key
        if (apps) own[KueCard.ID] = Panels.ROWS
        return l.copy(
                widgets = l.widgets.take(at) + put + rows + l.widgets.drop(at + 1),
                panels = emptyList(),
                panelLooks = emptyMap(),
                panelWidgets = l.panelWidgets + kinds + own,
                panelStyles = l.panelStyles + styles,
                inside = l.inside + inside,
            )
            .let { m ->
                if (dial == null) m
                else
                    m.withDial(dial, l.dialFor(0))
                        .copy(
                            dialAcross = m.dialAcross + (dial to l.acrossFor(0)),
                            dialPhoto = m.dialPhoto + (dial to l.photoStepFor(0)),
                            dialName = m.dialName + listOfNotNull(l.nameFor(0)?.let { dial to it }),
                        )
            }
    }
    if (card.page < 0 || card.row < 0) return slots(boxes)
    // Down the rows it had, all of them when it held the apps.
    val occ = l.occupancy(g, setOf("w:" + card.widgetId))
    var end = card.row
    while (end < g.end(card.page) && occ.areaFree(card.page, end, 0, 1, g.cols)) end++
    val top = card.row * g.rowDp
    val foot = maxOf(end, card.row + 1) * g.rowDp
    // All of them in one box, on a page with too few rows for a box each.
    val one =
        Tiles.split(false, boxes.map { it.first }, boxes.map { it.second })!! to
            boxes.map { it.second }.sum() + Tiles.GAP * (boxes.size - 1)
    for (of in listOf(boxes, listOf(one))) {
        val s = slots(of)
        val mine = s.widgets.filter { w -> l.widgets.none { it.widgetId == w.widgetId } || w.widgetId == KueCard.ID }
        val tall = shared(mine, foot - top, s, apps)
        var y = top
        val at = mine.mapIndexed { i, w -> (w.widgetId to (y to tall[i])).also { y += tall[i] } }.toMap()
        s.laidAt(card.page, g, at)?.let {
            return it
        }
    }
    return slots(boxes)
}

/** How tall each of [set] is down [room] dp: as it would be, more when [all] of it is theirs, less if need be. */
private fun shared(set: List<WidgetSlot>, room: Float, l: Layout, all: Boolean): List<Float> {
    val want = set.map { it.heightDp.toFloat() }
    val spare = room - want.sum()
    fun bar(w: WidgetSlot) = l.panelWidgets[w.widgetId] == Panels.TOOLS
    if (spare >= 0) {
        if (!all) return want
        val grow = set.indices.filter { !bar(set[it]) }
        val sum = grow.map { want[it] }.sum().coerceAtLeast(1f)
        return want.mapIndexed { i, h -> if (i in grow) h + spare * h / sum else h }
    }
    val least = set.mapIndexed { i, w -> minOf(want[i], if (bar(w)) want[i] else l.leastBox(w.widgetId).toFloat()) }
    val give = want.sum() - least.sum()
    if (give >= -spare) return want.mapIndexed { i, h -> h + spare * (h - least[i]) / give }
    return want.map { it * room / want.sum() }
}

/** A health square on a page of its own: four readings in a box, each its own. */
private fun Layout.healthApart(readings: List<String>): Layout {
    var l = this
    for ((id, key) in panelWidgets) {
        if (key != Panels.HEALTH) continue
        val keys = readings.ifEmpty { listOf("steps") }
        val from = l.freshId()
        val ids = keys.indices.map { from - it }
        l = l.copy(panelWidgets = l.panelWidgets + ids.zip(keys.map { Panels.READING + it }))
        l =
            if (ids.size == 1)
                l.copy(
                    widgets = l.widgets.map { if (it.widgetId == id) it.copy(widgetId = ids[0]) else it },
                    panelWidgets = l.panelWidgets - id,
                )
            else
                l.copy(
                    panelWidgets = l.panelWidgets + (id to Panels.BOX),
                    inside = l.inside + (id to Tiles.grid(ids, 2)!!),
                )
    }
    return l
}
