// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Sizing by hand, the same for everything: a box, something in one, or another app's widget. Held and let go, it gets
 * one frame. Any edge or corner is pulled; two fingers anywhere on the screen pinch it, wider and taller each by its
 * own spread; one finger in the middle carries it, into a box, out of one or to another page. In a box, the line
 * between two things moves for just those two, a grid is one size throughout, and its foot makes the box taller. The
 * page makes way as it is pulled, so what is seen is what it will be. A tap on something else picks that; one on
 * nothing finishes. In dp throughout.
 */
object Sizing {
    /** The frame's top left from where the box sits, and its size, while it is being changed. */
    var left by mutableFloatStateOf(0f)
        private set

    var top by mutableFloatStateOf(0f)
        private set

    var width by mutableFloatStateOf(0f)
        private set

    var height by mutableFloatStateOf(0f)
        private set

    /** What is in the box being changed, as it is now; null when it is one thing alone. */
    private var tiles by mutableStateOf<Tiles?>(null)

    /** The home screen as it would be if this were let go now, for the others on the page to show; null: as it is. */
    var shown by mutableStateOf<Layout?>(null)
        private set

    /** What is being carried by its middle, to anywhere on this page or, by the screen's edge, another. */
    private var carrying by mutableStateOf<Int?>(null)

    private var slot: WidgetSlot? = null
    private var onGrid = false
    /** In the dock, which grows upwards: its top edge is pulled, not its foot. */
    private val inDock: Boolean
        get() = slot?.page == Layout.DOCK_PAGE

    private var room = 0f
    /** How far from the top of its first row it sits, in dp: down in its rows, or (below 0) up into the room above. */
    private var sits = 0f

    /** Whether box [id] is being sized, or something in it is. */
    fun on(id: Int): Boolean = Nav.resizing?.let { it == id || Store.layout.boxOf(it) == id } == true

    /** What is in box [id] while it is being sized; null when it isn't. */
    fun tilesOf(id: Int): Tiles? = tiles?.takeIf { slot?.widgetId == id && on(id) }

    /** Starts from how [s] is now; [room] is the whole width it could have. */
    fun begin(s: WidgetSlot, onGrid: Boolean, room: Float, sits: Float = 0f) {
        // The page has been pulled wider under it: what it has been pulled to so far goes with it.
        if (widened && touched && s == slot && this.onGrid == onGrid && this.room > 0f) {
            val by = room / this.room
            left *= by
            width *= by
            this.room = room
            return
        }
        this.sits = sits
        slot = s
        this.onGrid = onGrid
        this.room = room
        left = 0f
        top = 0f
        width = room * s.widthPct / 100f
        height = s.heightDp.toFloat()
        tiles = Store.layout.inside[s.widgetId]
    }

    private fun colDp(): Float = room / (Store.grid?.cols ?: 1).coerceAtLeast(1)

    private fun rowDp(): Float = (Store.grid?.rowDp ?: 60f).coerceAtLeast(1f)

    /**
     * How far each edge may go, from where the widget sits: left, top, right, bottom. On the feed or in the dock only
     * the right and bottom move.
     */
    private fun limits(): Rect {
        val s = slot
        val g = Store.grid
        // In the dock the others on its line keep room to be seen.
        val mates =
            if (inDock && small())
                (Store.layout.widgets.count { it.page == Layout.DOCK_PAGE }.coerceAtMost(DOCK_LINE) - 1)
            else 0
        if (s == null || g == null || !onGrid)
            return Rect(
                0f,
                0f,
                room * (1f - 0.12f * mates),
                (if (inDock) Layout.DOCK_WIDGET_DP else Layout.WIDGET_MAX_DP).toFloat(),
            )
        return Rect(
            -s.col * colDp(),
            -(s.row - g.top(s.page)) * rowDp() - sits,
            room - s.col * colDp(),
            (g.end(s.page) - s.row) * rowDp() - sits,
        )
    }

    /** How long it is left alone before the frame goes. */
    internal var restMs = 3_500L
    private const val MIN_H = Layout.WIDGET_MIN_DP.toFloat()

    private fun small(): Boolean = slot?.let { Store.layout.small(it.widgetId) } == true

    /** The room in the box, and the least each thing in it can have. */
    private fun inside(): Room =
        slot?.let { insideOf(it.copy(widthPct = 100, heightDp = height.roundToInt()), width) } ?: Room(width, height)

    private val least: (Int) -> Room = { Panels.leastIn(Store.layout.panelWidgets[it]) }

    /** A button can be one place wide; anything else as narrow as what is in it can be, but no less than a quarter. */
    private fun minW(): Float =
        if (small()) minOf(colDp(), room * 0.25f)
        else maxOf(room * 0.25f, slot?.let { Store.layout.leastWide(it.widgetId) } ?: 0f)

    private fun minPct(): Int = if (small()) 5 else Layout.WIDGET_MIN_PCT

    /**
     * A box is as tall as what is in it needs at least. The rows of apps can be pulled in past that: their icons get
     * smaller to fit, as far as they still can be told apart.
     */
    private fun minH(): Float {
        val id = slot?.widgetId ?: return MIN_H
        if (id == KueCard.ID) return maxOf(MIN_H, rowsFloor(Store.layout.styleFor(id)).toFloat())
        return if (tiles != null) Store.layout.leastBox(id).toFloat() else MIN_H
    }

    /** A bar of buttons is a bar however it is pulled. */
    private fun maxH(): Float {
        val id = slot?.widgetId
        if (id == null || Store.layout.panelWidgets[id] != Panels.TOOLS) return Float.MAX_VALUE
        return maxOf(MIN_H, Bar.most(Store.layout.barFor(id)) + if (onGrid) Phone.gapUnderDp.toFloat() else 0f)
    }

    /** The room at the sides of the page has been pulled in by what is being sized. */
    private var widened = false

    /**
     * Pulled on past the edge of its page, by [d]: the page gives up its room at the sides, so this and every other box
     * on it go wider together and still line up.
     */
    private fun widen(d: Float) {
        if (!onGrid || d <= 0f || Phone.sideDp <= 0f) return
        widened = true
        Phone.pullSides(Phone.sideDp - d)
    }

    /** Each edge by [d], as far as it goes; what is left over at a side (0 or more) comes back. */
    private fun pullLeft(d: Float): Float {
        val r = left + width
        val least = minOf(limits().left, r - minW())
        val to = left + d
        left = to.coerceIn(least, r - minW())
        width = r - left
        return maxOf(0f, least - to)
    }

    private fun pullTop(d: Float) {
        val b = top + height
        top = (top + d).coerceIn(minOf(maxOf(limits().top, b - maxH()), b - minH()), b - minH())
        height = b - top
    }

    private fun pullRight(d: Float): Float {
        val most = maxOf(minW(), limits().right - left)
        val to = width + d
        width = to.coerceIn(minW(), most)
        return maxOf(0f, to - most)
    }

    private fun pullBottom(d: Float) {
        height = (height + d).coerceIn(minH(), maxOf(minH(), minOf(maxH(), limits().bottom - top)))
    }

    /** Where its top and foot were as the finger went down, and how far that has been pulled up or down since. */
    private var topWas = 0f
    private var heightWas = 0f
    private var pulled = 0f

    /**
     * Its foot, or its [upper] edge, pulled on by [d]. One of KuePhone's own at the end of its page grows the other way
     * instead, so it can always be pulled out again.
     */
    private fun pullEnd(d: Float, upper: Boolean) {
        pulled += d
        top = topWas
        height = heightWas
        if (upper) pullTop(pulled) else pullBottom(pulled)
        val more = (if (upper) -pulled else pulled) - (height - heightWas)
        if (more <= 0f || pulled == 0f || !onGrid || !isPanelWidget(slot?.widgetId ?: return)) return
        if (upper) pullBottom(more) else pullTop(-more)
    }

    /** Bigger or smaller by [dx] and [dy]: to the right and down, and what won't go there, to the left and up. */
    private fun pinch(dx: Float, dy: Float) {
        val over = pullRight(dx)
        // Both sides of the page at once, so half each.
        if (onGrid && over > 0f) widen(pullLeft(-over) / 2f)
        val h = height
        pullBottom(dy)
        if (onGrid) (dy - (height - h)).let { if (it > 0f) pullTop(-it) }
    }

    // Something in a box with others

    /** Its box as the finger went down, and how far it has been pulled since: by which side across, and up or down. */
    private var from: Tiles? = null
    private var fromHeight = 0f
    private var fromInside = Room(0f, 0f)
    private var acrossBy: Side? = null
    private var downBy: Side? = null
    private var pulledX = 0f
    private var pulledY = 0f

    /** A new touch on something in a box, by the sides given. */
    private fun grip(across: Side?, down: Side?) {
        from = tiles
        fromHeight = height
        fromInside = inside()
        acrossBy = across
        downBy = down
        pulledX = 0f
        pulledY = 0f
    }

    /**
     * [id] pulled on by [dx] and [dy]. The line at each side pulled moves, and only the two beside it change; what is
     * under it can give no more, and the box gets taller. At the box's own edge, the box is what is pulled, and all it
     * gains is [id]'s.
     */
    private fun pullTile(id: Int, dx: Float, dy: Float) {
        val start = from ?: return
        var t = start
        // All of a grid is one size, so its edge goes further than that of one in the middle of it.
        val byX = dx * (acrossBy?.let { start.reach(id, it) } ?: 1f)
        val byY = dy * (downBy?.let { start.reach(id, it) } ?: 1f)
        pulledX += byX
        pulledY += byY
        acrossBy?.let { side ->
            val line = start.lineBy(id, side)
            if (line != null) t = t.lineMoved(id, line.first, line.second, pulledX, fromInside, least).first
            else if (side == Side.LEFT) widen(pullLeft(byX)) else widen(pullRight(byX))
        }
        downBy?.let { side ->
            val line = start.lineBy(id, side)
            if (line != null) {
                val (made, over) = t.lineMoved(id, line.first, line.second, pulledY, fromInside, least)
                t = made
                if (side == Side.UNDER) pullBottom(fromHeight + maxOf(0f, over) - height)
            } else {
                // Back no further than what is in line with it can go.
                val least = -start.spare(id, fromInside.h, false, least)
                if (side == Side.UNDER) pullBottom(fromHeight + maxOf(pulledY, least) - height)
                else pullTop(-(fromHeight + maxOf(-pulledY, least) - height))
            }
            t = t.grown(id, height - fromHeight, fromInside.h, false)
        }
        tiles = t
    }

    /** The nearest whole columns to where it is: the first, and how many. The side that isn't pulled stays put. */
    private fun columns(s: WidgetSlot, g: GridSize): Pair<Int, Int> {
        val cols = (width / colDp()).roundToInt().coerceIn(1, g.cols)
        val right = (s.col + (left + width) / colDp()).roundToInt()
        return (if (left < 0f || left > 0f) right - cols else s.col).coerceIn(0, g.cols - cols) to cols
    }

    /**
     * The home screen with the box as it is now, at the nearest whole columns, and the others on its page making way;
     * null when it isn't one of KuePhone's on a page.
     */
    private fun made(): Layout? {
        val s = slot ?: return null
        val g = Store.grid
        if (!onGrid || g == null || !isPanelWidget(s.widgetId)) return null
        val (col, cols) = columns(s, g)
        val from = s.row * g.rowDp + sits + top
        // Pulled to within a hair of the foot of the page, it goes to it.
        val foot = g.end(s.page) * g.rowDp
        val pulled = if (foot - (from + height) < 14f) foot - from else height
        val tall = barDp(s, pulled)
        // Pulled by its top, its foot is what stays.
        val y = if (top != 0f) from + pulled - tall else from
        val l =
            tiles?.let { t -> Store.layout.copy(inside = Store.layout.inside + (s.widgetId to t)) }
                ?: if (s.widgetId == KueCard.ID) Store.layout.rowsPulled(tall) else Store.layout
        val made = l.fitPanel(s.widgetId, s.page, y, tall, col, cols, g, s.row * g.rowDp + sits, sized = true)
        return if (s.widgetId == KueCard.ID && tall > s.heightDp) made?.rowsFilled() else made
    }

    /** A bar of buttons stops at the heights its signs fill, so there is never more bar with no more on it. */
    private fun barDp(s: WidgetSlot, tall: Float): Float {
        if (Store.layout.panelWidgets[s.widgetId] != Panels.TOOLS) return tall
        val gap = Phone.gapUnderDp.toFloat()
        return Store.layout.barFor(s.widgetId).filled(width - gap - 6f, tall - gap) + gap
    }

    /** Kept, at the nearest whole columns (and row, for where it starts). */
    private fun save() {
        if (widened) {
            widened = false
            Phone.keepSides()
        }
        val s = slot ?: return
        val g = Store.grid
        val fits = made()
        val was = Store.layout
        shown = null
        if (fits != null && g != null) {
            Store.update { fits }
            Where.pushed(was)
            val now = Store.layout.widgets.firstOrNull { it.widgetId == s.widgetId } ?: return
            begin(now, onGrid, room, Store.layout.drawnOn(now.page, g)[now.widgetId]?.sits ?: 0f)
            return
        }
        val h = (height / 4f).roundToInt() * 4
        val next =
            if (onGrid && g != null) {
                val (col, cols) = columns(s, g)
                s.onRows()
                    .copy(
                        row =
                            (s.row + (top / rowDp()).roundToInt()).coerceIn(
                                g.top(s.page),
                                maxOf(g.top(s.page), g.end(s.page) - 1),
                            ),
                        col = col,
                        heightDp = h.coerceIn(Layout.WIDGET_MIN_DP, Layout.WIDGET_MAX_DP),
                        widthPct = (100f * cols / g.cols).roundToInt().coerceIn(minPct(), 100),
                    )
            } else
                s.copy(
                    heightDp = h.coerceIn(Layout.WIDGET_MIN_DP, Layout.WIDGET_MAX_DP),
                    widthPct = ((width / room * 20f).roundToInt() * 5).coerceIn(minPct(), 100),
                )
        Store.update { l ->
            l.copy(
                    widgets = l.widgets.map { if (it.widgetId == s.widgetId) next else it },
                    inside = tiles?.let { l.inside + (s.widgetId to it) } ?: l.inside,
                )
                .let { if (next.page == Layout.DOCK_PAGE) it.shareDock(s.widgetId).levelDock(s.widgetId) else it }
                .let { if (s.widgetId == KueCard.ID) it.rowsPulled(next.heightDp.toFloat()) else it }
                .let { if (s.widgetId == KueCard.ID && next.heightDp > s.heightDp) it.rowsFilled() else it }
        }
        Where.pushed(was)
        Store.layout.widgets.firstOrNull { it.widgetId == s.widgetId }?.let { begin(it, onGrid, room, sits) }
    }

    /** What is under the finger at [p]: the smallest of them there, of those on the screen. */
    private fun under(p: Offset): Int? {
        val page = if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
        return Drags.widgetCells.entries
            .filter { (_, v) -> (v.first == page || v.first == Layout.DOCK_PAGE) && v.second.contains(p) }
            .minByOrNull { (_, v) -> v.second.width * v.second.height }
            ?.key
            ?.takeIf { Store.layout.slotOf(it) != null }
    }

    /** Let go of after a change: it stays as it is, and the frame goes by itself unless it is touched again. */
    private var rests by mutableIntStateOf(0)
    private var touched by mutableStateOf(false)

    /** The touches, over the whole home screen, and the words at its foot. */
    @Composable
    fun Layer() {
        val id = Nav.resizing ?: carrying ?: return
        val box = Store.layout.boxOf(id)
        if (Nav.sheet != null || Nav.settings || Nav.drawer) return
        LaunchedEffect(id) {
            rests = 0
            touched = false
        }
        // With the layout locked it is only dressed: its choices put away, or a touch away from them, is the end of it.
        // And so with what isn't a thing on a page.
        if ((Phone.layoutLocked || Styles.fixed(id)) && Styles.open != id) {
            LaunchedEffect(id) { if (Nav.resizing == id) Nav.resizing = null }
            return
        }
        DisposableEffect(id) { onDispose { Styles.open = null } }
        if (StyleCard.dockSizes) {
            DockIcons()
            return
        }
        LaunchedEffect(id, rests, touched, Styles.open) {
            if (rests > 0 && !touched && Styles.open == null) {
                delay(restMs)
                if (Nav.resizing == id) Nav.resizing = null
            }
        }
        Box(
            Modifier.fillMaxSize().pointerInput(id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (Phone.layoutLocked) {
                        Nav.resizing = null
                        return@awaitEachGesture
                    }
                    // With its looks being chosen a touch anywhere else is the end of it.
                    if (Styles.open != null) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.none { it.pressed }) break
                        }
                        Styles.close()
                        return@awaitEachGesture
                    }
                    touched = true
                    val b = Drags.widgetCells[id]?.second
                    if (b == null) {
                        Nav.resizing = null
                        return@awaitEachGesture
                    }
                    val p = down.position
                    val on = b.inflate(24.dp.toPx()).contains(p)
                    val ex = minOf(40.dp.toPx(), b.width / 3f)
                    val ey = minOf(40.dp.toPx(), b.height / 3f)
                    val l = on && p.x < b.left + ex
                    val r = on && p.x > b.right - ex
                    val t = on && p.y < b.top + ey
                    val f = on && !inDock && p.y > b.bottom - ey
                    var pinched = false
                    var moved = false
                    var far = Offset.Zero
                    var carried = false
                    topWas = top
                    heightWas = height
                    pulled = 0f
                    if (box != null)
                        grip(
                            if (l) Side.LEFT else if (r) Side.RIGHT else null,
                            if (t) Side.OVER else if (f) Side.UNDER else null,
                        )
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed && it.previousPressed }
                            if (pressed.size >= 2) {
                                if (carried) {
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                if (!pinched && box != null) {
                                    // Wider by whichever line there is beside it, taller by its foot.
                                    val by = listOf(Side.RIGHT, Side.LEFT).firstOrNull { tiles?.lineBy(id, it) != null }
                                    grip(by, Side.UNDER)
                                }
                                pinched = true
                                val (one, two) = pressed
                                val now = one.position - two.position
                                val was = one.previousPosition - two.previousPosition
                                val wider = (abs(now.x) - abs(was.x)) / density
                                val taller = (abs(now.y) - abs(was.y)) / density
                                if (box != null) pullTile(id, if (acrossBy == Side.LEFT) -wider else wider, taller)
                                else pinch(wider, taller)
                                shown = made()
                            } else if (pressed.size == 1 && !pinched && on) {
                                val d = pressed[0].positionChange()
                                far += d
                                // An edge goes with the finger at once; what is carried first has to be meant.
                                val slop =
                                    viewConfiguration.touchSlop.let {
                                        if (l || r || t || f) minOf(it, 4.dp.toPx()) else it
                                    }
                                if (moved || far.getDistance() > slop) {
                                    val go = if (moved) d else far
                                    moved = true
                                    val dx = go.x / density
                                    val dy = go.y / density
                                    if (box != null) pullTile(id, dx, dy)
                                    else {
                                        if (l && onGrid) widen(pullLeft(dx)) else if (r) widen(pullRight(dx))
                                        if (t && inDock) pullBottom(-dy)
                                        else if (t && onGrid) pullEnd(dy, upper = true)
                                        else if (f) pullEnd(dy, upper = false)
                                    }
                                    if (l || r || t || f) shown = made()
                                    if (!l && !r && !t && !f) {
                                        if (!carried) {
                                            carried = true
                                            carrying = id
                                            Styles.open = null
                                            Drags.startWidget(id, p, box = b, framed = true)
                                        }
                                        Drags.moveWidget(pressed[0].position)
                                    }
                                }
                            }
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.none { it.pressed }) break
                        }
                    } catch (e: CancellationException) {
                        touched = false
                        shown = null
                        if (widened) {
                            widened = false
                            Phone.keepSides()
                        }
                        if (carried) {
                            Drags.cancel()
                            carrying = null
                        }
                        throw e
                    }
                    touched = false
                    if (carried) {
                        rests++
                        Drags.dropWidget()
                        if (Nav.resizing == null && Store.layout.widgets.any { it.widgetId == id }) Nav.resizing = id
                        carrying = null
                    } else if (pinched || moved) {
                        save()
                        rests++
                    } else {
                        // A tap on something else picks that, in the same box or another; on nothing, it is done.
                        val other = under(p)
                        if (!on || other != null && other != id && Store.layout.boxOf(other) == id) Nav.resizing = other
                    }
                }
            }
        )
        if (carrying != null) return
        // Out of the way of what is being changed: at the top when it sits low on the page.
        val low =
            id == Styles.DOCK ||
                id == Styles.SEARCH && Phone.searchAtBottom ||
                Drags.widgetCells[id]?.second?.let {
                    it.center.y > LocalWindowInfo.current.containerSize.height * 0.55f
                } == true
        if (Styles.open == id) {
            val dp = LocalDensity.current.density
            val foot = WindowInsets.navigationBars.getBottom(LocalDensity.current)
            val room = LocalWindowInfo.current.containerSize.height - foot
            var tall by remember { mutableIntStateOf((250 * dp).roundToInt()) }
            Box(Modifier.fillMaxSize().navigationBarsPadding().statusBarsPadding().padding(12.dp)) {
                val on = Grids.on
                // A grid goes about the page as it is chosen: the choices are at the end that hides less of it.
                val at = if (on) Grids.reach(id) else null
                val top =
                    if (at == null) low
                    else maxOf(0f, at.second - (room - tall - 12 * dp)) > maxOf(0f, tall + 40 * dp - at.first)
                Box(
                    Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
                        .onSizeChanged { tall = it.height }
                        .then(with(KueMotion) { Modifier.arrives(top) })
                ) {
                    if (on) Grids.Choices(id) else StyleCard.Show(id)
                }
            }
            return
        }
        if (Grids.on) LaunchedEffect(Unit) { Grids.done() }
        val context = LocalContext.current
        // The bar goes to the top when it would lie over what is being sized, and always for the dock.
        val bar = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this) + 90.dp.toPx() }
        val under =
            Store.layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE } ||
                (Drags.widgetCells[id]?.second?.bottom ?: 0f) > LocalWindowInfo.current.containerSize.height - bar
        val key = Store.layout.panelWidgets[id]
        fun open(sheet: Sheet) {
            Nav.resizing = null
            Nav.sheet = sheet
        }
        val docked = Store.layout.slotOf(id)?.page == Layout.DOCK_PAGE
        val behind = Functions.behind(key)
        FootBar(top = under) {
            // Into the same box, beside it; one alone is a box from then on.
            if (key != null && key != Panels.ROWS && key != Panels.TOOLS && !docked)
                Foot(KueSettings.Icons.PLUS, "Add") { Nav.sheet = Sheet.AddPanel(box ?: id) }
            if (key == Panels.TOOLS) Foot(PhoneIcons.APPS, "Buttons") { open(Sheet.BarEdit(id)) }
            Foot(KueSettings.Icons.LOOK, "Style") {
                Grids.done()
                Styles.open = id
            }
            when (key) {
                Panels.APPS -> Foot(PhoneIcons.APPS, "Choose") { open(Sheet.BoxEdit(id)) }
                Panels.ROWS -> Foot(PhoneIcons.APPS, "Rows") { open(Sheet.AppRows) }
                // The sizes of its photos, with the page seen small above them. Its people are behind its own pencil.
                Panels.DIAL -> Foot(PhoneIcons.RESIZE, "Photos") { open(Sheet.Arrange(id)) }
                Panels.WEATHER -> Foot(PhoneIcons.PIN, "Place") { open(Sheet.WeatherPlace) }
                Panels.DIARY -> Foot(KueSettings.Icons.CALENDAR, "Calendars") { open(Sheet.CardCalendars) }
                null -> Foot(PhoneIcons.RESIZE, "Fit") { Home.fit(id) }
                else -> behind?.let { b -> Foot(b.icon, b.short) { open(b.sheet) } }
            }
            // One in a box with something of its own to choose has no room for this as well: it can be dragged there.
            if (key != null && isButton(key) && (box == null || behind == null))
                Foot(PhoneIcons.FOLDER, "Folder") { open(Sheet.ButtonFolder(id)) }
            if (Grids.can(id)) Foot(PhoneIcons.GRID, "Grid") { Grids.open(id) }
            if (box != null) Foot(PhoneIcons.WIDGET, "Box") { Nav.resizing = box }
            // The rows of apps hold most of what is on the home screen: they are taken off in their own sheet.
            if (key != Panels.ROWS)
                Foot(KueSettings.Icons.BIN, "Remove") {
                    Nav.resizing = null
                    Sheets.takeOff(id, KueCard.titleOf(id, context))
                }
        }
    }

    /**
     * The dock's icons made bigger or smaller: its top edge pulled up or down, or two fingers on it. A touch away from
     * it is the end of it.
     */
    @Composable
    private fun DockIcons() {
        val dp = LocalDensity.current.density
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val on = Drags.dockArea.inflate(24.dp.toPx()).contains(down.position)
                    val from = Phone.dockIconPct
                    val rows = if (Phone.dockRows == 2 && (!Phone.dockExpand || Nav.dockOpen)) 2 else 1
                    var up = 0f
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed && it.previousPressed }
                            if (pressed.size >= 2) {
                                val (one, two) = pressed
                                up +=
                                    (one.position - two.position).getDistance() -
                                        (one.previousPosition - two.previousPosition).getDistance()
                            } else if (pressed.size == 1) up -= pressed[0].positionChange().y
                            if (on)
                                Phone.sizeDockIcons(
                                    from + (up / dp / rows / Phone.iconDp * 100f).roundToInt(),
                                    keep = false,
                                )
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.none { it.pressed }) break
                        }
                    } finally {
                        if (on) Phone.sizeDockIcons(Phone.dockIconPct)
                    }
                    if (!on) Styles.close()
                }
            }
        )
        val b = dockSeen
        if (b.width > 0f)
            Box(
                Modifier.offset { IntOffset(b.left.roundToInt(), b.top.roundToInt()) }
                    .size((b.width / dp).dp, (b.height / dp).dp)
                    .border(2.dp, K.Accent, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.size(40.dp, 6.dp).clip(RoundedCornerShape(3.dp)).background(K.Accent))
            }
        Box(
            Modifier.fillMaxSize().statusBarsPadding().padding(12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            StyleCard.Show(Styles.DOCK)
        }
    }

    /** Where the dock is on the screen, as it is pulled. */
    internal var dockSeen by mutableStateOf(Rect.Zero)

    /** The frame: a thin yellow line, a dot on each corner and a short bar on each edge. */
    @Composable
    fun BoxScope.Frame() {
        // While it is being dressed it is seen as it will be.
        if (Styles.open != null) return
        val tile = Nav.resizing != slot?.widgetId
        // Something small has no room for a dot on each corner as well.
        val has = Nav.resizing?.takeIf { tile }?.let { Store.layout.roomOf(it, Store.wide) }
        val tiny = has != null && (has.w < 90f || has.h < 64f)
        val long = if (tiny || small()) 18 else 40
        val dot = if (small()) 14 else 18
        Box(Modifier.matchParentSize().border(2.dp, K.Accent, RoundedCornerShape(if (tile) 12.dp else 16.dp)))
        val every = onGrid
        for ((a, w, h) in
            listOf(
                Triple(Alignment.CenterEnd, 6, long),
                Triple(Alignment.BottomCenter, long, 6),
                Triple(Alignment.CenterStart, 6, long),
                Triple(Alignment.TopCenter, long, 6),
            )) {
            if (
                !every && a != Alignment.CenterEnd && a != (if (inDock) Alignment.TopCenter else Alignment.BottomCenter)
            )
                continue
            // Astride its edge in a box, clear of what is in it.
            val out = if (tile) 3 else 0
            val x = if (a == Alignment.CenterEnd) out else if (a == Alignment.CenterStart) -out else 0
            val y = if (a == Alignment.BottomCenter) out else if (a == Alignment.TopCenter) -out else 0
            Box(
                Modifier.align(a)
                    .offset(x.dp, y.dp)
                    .size(w.dp, h.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(K.Accent)
            )
        }
        if (tiny) return
        for ((a, x, y) in
            listOf(
                Triple(Alignment.BottomEnd, 2, 2),
                Triple(Alignment.BottomStart, -2, 2),
                Triple(Alignment.TopEnd, 2, -2),
                Triple(Alignment.TopStart, -2, -2),
            )) {
            if (!every && a != (if (inDock) Alignment.TopEnd else Alignment.BottomEnd)) continue
            Box(
                Modifier.align(a)
                    .offset(x.dp, y.dp)
                    .size(dot.dp)
                    .background(K.Page, CircleShape)
                    .padding(3.dp)
                    .background(K.Accent, CircleShape)
            )
        }
    }

    /** Where the words at the foot are, so a touch on them isn't one away from what is being sized. */
    var footBounds: Rect? = null
        private set

    /**
     * What can be done, in one bar floating at the foot of the screen: a sign over its word, each the same width, so it
     * fits any phone.
     */
    @Composable
    fun FootBar(top: Boolean = false, words: @Composable RowScope.() -> Unit) {
        DisposableEffect(Unit) { onDispose { footBounds = null } }
        Box(
            Modifier.fillMaxSize().navigationBarsPadding().statusBarsPadding().padding(12.dp),
            contentAlignment = if (top) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            Row(
                Modifier.widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { footBounds = it.boundsInRoot() }
                    .then(with(KueMotion) { Modifier.arrives(top) })
                    .popped()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                words()
            }
        }
    }

    /** One thing in the bar: its sign over its word; [main] (Done) in yellow words too. */
    @Composable
    fun RowScope.Foot(icon: String, text: String, main: Boolean = false, onTap: () -> Unit) {
        Column(
            Modifier.weight(1f)
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = text, onClick = onTap)
                .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            KueSettings.Icon(icon, 22.dp, K.Accent, if (main) 2.4f else 1.8f, filled = icon == KueSettings.Icons.MORE)
            // One line always, and every word the same size: what "Remove" needs in its share of the bar.
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val most = minOf(12f, maxWidth.value / 4.2f / LocalDensity.current.fontScale).coerceAtLeast(8f)
                BasicText(
                    text,
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = most.sp, stepSize = 0.5.sp),
                    style =
                        TextStyle(
                            color = if (main) K.Accent else K.Ink,
                            fontFamily = K.Poppins,
                            fontWeight = if (main) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                        ),
                )
            }
        }
    }
}
