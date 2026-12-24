// v2026.12.24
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.surface
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Sizing a widget or panel by hand. Held and let go, it gets one frame. Any edge or corner is pulled; two fingers
 * anywhere on the screen pinch it, wider and taller each by its own spread; one finger in the middle carries it, to
 * another page too. A tap away finishes. The whole screen takes the touches meanwhile, so the pages, icons and page
 * overview never get them. In dp throughout.
 */
object Sizing {
    /** The frame's top left from where the widget sits, and its size, while it is being changed. */
    var left by mutableFloatStateOf(0f)
        private set

    var top by mutableFloatStateOf(0f)
        private set

    var width by mutableFloatStateOf(0f)
        private set

    var height by mutableFloatStateOf(0f)
        private set

    /** The widget being carried by its middle, to anywhere on this page or, by the screen's edge, another. */
    private var carrying by mutableStateOf<Int?>(null)

    private var slot: WidgetSlot? = null
    private var onGrid = false
    /** In the dock, which grows upwards: its top edge is pulled, not its foot. */
    private val inDock: Boolean
        get() = slot?.page == Layout.DOCK_PAGE

    private var room = 0f
    /** How far from the top of its first row it sits, in dp: down in its rows, or (below 0) up into the room above. */
    private var sits = 0f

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

    private fun small(): Boolean = slot?.let { Store.layout.panelWidgets[it.widgetId] in Panels.BUTTONS } == true

    /** A button can be one place wide; anything else a quarter of the page. */
    private fun minW(): Float = if (small()) minOf(colDp(), room * 0.25f) else room * 0.25f

    private fun minPct(): Int = if (small()) 5 else Layout.WIDGET_MIN_PCT

    /** The bar of Search, Camera and Settings is a bar however it is pulled. */
    private fun maxH(): Float =
        if (slot?.let { Store.layout.panelWidgets[it.widgetId] } == Panels.TOOLS)
            maxOf(MIN_H, KueCard.BAR_MOST + if (onGrid) Phone.gapUnderDp.toFloat() else 0f)
        else Float.MAX_VALUE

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
        top = (top + d).coerceIn(minOf(maxOf(limits().top, b - maxH()), b - MIN_H), b - MIN_H)
        height = b - top
    }

    private fun pullRight(d: Float): Float {
        val most = maxOf(minW(), limits().right - left)
        val to = width + d
        width = to.coerceIn(minW(), most)
        return maxOf(0f, to - most)
    }

    private fun pullBottom(d: Float) {
        height = (height + d).coerceIn(MIN_H, maxOf(MIN_H, minOf(maxH(), limits().bottom - top)))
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

    /** Kept, at the nearest whole columns (and row, for where it starts). */
    private fun save() {
        if (widened) {
            widened = false
            Phone.keepSides()
        }
        val s = slot ?: return
        val g = Store.grid
        val h = (height / 4f).roundToInt() * 4
        // A Kue panel keeps the size it is pulled to, and the other panels on the page make way.
        if (onGrid && g != null && isPanelWidget(s.widgetId)) {
            val cols = (width / colDp()).roundToInt().coerceIn(1, g.cols)
            val col = (s.col + (left / colDp()).roundToInt()).coerceIn(0, g.cols - cols)
            val y = s.row * g.rowDp + sits + top
            // Pulled to within a hair of the foot of the page, it goes to it.
            val foot = g.end(s.page) * g.rowDp
            val tall = if (foot - (y + height) < 14f) foot - y else height
            Store.layout
                .fitPanel(s.widgetId, s.page, y, tall, col, cols, g, s.row * g.rowDp + sits, sized = true)
                ?.let { made ->
                    Store.update { made }
                    val now = Store.layout.widgets.firstOrNull { it.widgetId == s.widgetId } ?: return
                    begin(now, onGrid, room, Store.layout.drawnOn(now.page, g)[now.widgetId]?.sits ?: 0f)
                    return
                }
        }
        val next =
            if (onGrid && g != null) {
                val cols = (width / colDp()).roundToInt().coerceIn(1, g.cols)
                val pct = (100f * cols / g.cols).roundToInt()
                // A Kue panel goes just where its top is; anything else to the nearest row.
                val still = abs(top) < 0.5f && s.down == 0
                var row =
                    if (still) s.row
                    else
                        (s.row + (top / rowDp()).roundToInt()).coerceIn(
                            g.top(s.page),
                            maxOf(g.top(s.page), g.end(s.page) - 1),
                        )
                var down = 0
                if (!still && isPanelWidget(s.widgetId) && !Store.layout.cardFills(s.page)) {
                    val y = s.row * g.rowDp + sits + top
                    val col = (s.col + (left / colDp()).roundToInt()).coerceIn(0, g.cols - cols)
                    val others =
                        Store.layout
                            .copy(widgets = Store.layout.widgets.filter { it.widgetId != s.widgetId })
                            .occupancy(g)
                    for ((r, d) in
                        listOf(
                            g.settle(y, h.toFloat(), s.page),
                            g.settle(y, h.toFloat(), s.page, true),
                            row + 1 to 0,
                        )) {
                        if (
                            others.areaFree(
                                s.page,
                                r,
                                col,
                                s.copy(heightDp = h, down = d).spanOn(g, s.page).first,
                                cols,
                            )
                        ) {
                            row = r
                            down = d
                            break
                        }
                    }
                }
                s.copy(
                    row = row,
                    down = down,
                    col = (s.col + (left / colDp()).roundToInt()).coerceIn(0, g.cols - cols),
                    heightDp = h.coerceIn(Layout.WIDGET_MIN_DP, Layout.WIDGET_MAX_DP),
                    widthPct = pct.coerceIn(minPct(), 100),
                )
            } else
                s.copy(
                    heightDp = h.coerceIn(Layout.WIDGET_MIN_DP, Layout.WIDGET_MAX_DP),
                    widthPct = ((width / room * 20f).roundToInt() * 5).coerceIn(minPct(), 100),
                )
        Store.update { l ->
            val sized =
                l.copy(widgets = l.widgets.map { if (it.widgetId == s.widgetId) next else it }).let {
                    if (next.page == Layout.DOCK_PAGE) it.shareDock(s.widgetId).levelDock(s.widgetId) else it
                }
            val card =
                sized.widgets.firstOrNull {
                    it.widgetId == KueCard.ID && it.page == next.page && it.widgetId != next.widgetId
                }
            if (card == null || g == null || !onGrid || !Phone.cardApps) sized
            else {
                val free = sized.cardRoom(g)
                // As much as the dashboard can spare; any more and the panel stops at it.
                if (free.last - free.first + 1 < sized.leastCardRows(g)) sized
                else
                    sized.copy(
                        widgets =
                            sized.widgets.map {
                                if (it.widgetId == KueCard.ID)
                                    it.copy(
                                        row = free.first,
                                        heightDp = ((free.last - free.first + 1) * g.rowDp).toInt() - 2,
                                    )
                                else it
                            }
                    )
            }
        }
        Store.layout.widgets.firstOrNull { it.widgetId == s.widgetId }?.let { begin(it, onGrid, room, sits) }
    }

    /** Let go of after a change: it stays as it is, and the frame goes by itself unless it is touched again. */
    private var rests by mutableIntStateOf(0)
    private var touched by mutableStateOf(false)

    /** The touches, over the whole home screen, and the words at its foot. */
    @Composable
    fun Layer() {
        val id = Nav.resizing ?: carrying ?: return
        if (Nav.sheet != null || Nav.settings || Nav.drawer) return
        LaunchedEffect(id) {
            rests = 0
            touched = false
        }
        // With the layout locked it is only dressed: its choices put away, or a touch away from them, is the end of it.
        if (Phone.layoutLocked && Styles.open != id) {
            LaunchedEffect(id) { if (Nav.resizing == id) Nav.resizing = null }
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
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed && it.previousPressed }
                            if (pressed.size >= 2) {
                                if (carried) {
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                pinched = true
                                val (one, two) = pressed
                                val now = one.position - two.position
                                val was = one.previousPosition - two.previousPosition
                                pinch((abs(now.x) - abs(was.x)) / density, (abs(now.y) - abs(was.y)) / density)
                            } else if (pressed.size == 1 && !pinched && on) {
                                val d = pressed[0].positionChange()
                                far += d
                                if (moved || far.getDistance() > viewConfiguration.touchSlop) {
                                    val go = if (moved) d else far
                                    moved = true
                                    val dx = go.x / density
                                    val dy = go.y / density
                                    if (l && onGrid) widen(pullLeft(dx)) else if (r) widen(pullRight(dx))
                                    if (t && inDock) pullBottom(-dy)
                                    else if (t && onGrid) pullTop(dy) else if (f) pullBottom(dy)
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
                    } else if (!on) {
                        if (Styles.open != null) Styles.open = null else Nav.resizing = null
                    }
                }
            }
        )
        if (carrying != null) return
        // Out of the way of what is being changed: at the top when it sits low on the page.
        val low =
            Drags.widgetCells[id]?.second?.let { it.center.y > LocalWindowInfo.current.containerSize.height * 0.55f } ==
                true
        DisposableEffect(id) { onDispose { Styles.open = null } }
        if (Styles.open == id) {
            Box(
                Modifier.fillMaxSize().navigationBarsPadding().statusBarsPadding().padding(12.dp),
                contentAlignment = if (low) Alignment.TopCenter else Alignment.BottomCenter,
            ) {
                Box(with(KueMotion) { Modifier.arrives(low) }) { Styles.Choices(id) }
            }
            return
        }
        val context = LocalContext.current
        // The bar goes to the top when it would lie over what is being sized, and always for the dock.
        val bar = with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this) + 90.dp.toPx() }
        val under =
            Store.layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE } ||
                (Drags.widgetCells[id]?.second?.bottom ?: 0f) > LocalWindowInfo.current.containerSize.height - bar
        FootBar(top = under) {
            if (isPanelWidget(id) && Store.layout.panelWidgets[id] != Panels.TOOLS)
                Foot(KueSettings.Icons.LOOK, "Style") { Styles.open = id }
            if (Store.layout.panelWidgets[id] == Panels.TOOLS)
                Foot(PhoneIcons.PALETTE, if (Phone.searchBar) "3 buttons" else "One bar") {
                    Phone.chooseSearchBar(!Phone.searchBar)
                }
            if (Store.layout.panelWidgets[id] == Panels.TOOLS)
                Foot(PhoneIcons.HALF, "Split up") {
                    Nav.resizing = null
                    Store.update { it.splitTools(id, Store.grid) }
                }
            // Quick dial: the sizes with the page seen small above them, how each would look (its Fit is in there).
            if (Store.layout.panelWidgets[id] == Panels.DIAL)
                Foot(PhoneIcons.RESIZE, "Size") {
                    Nav.resizing = null
                    Nav.sheet = Sheet.Arrange(id)
                }
            else if (Store.layout.panelWidgets[id] !in Panels.BUTTONS) Foot(PhoneIcons.RESIZE, "Fit") { Home.fit(id) }
            when (Store.layout.panelWidgets[id]) {
                Panels.APPS ->
                    Foot(PhoneIcons.APPS, "Choose") {
                        Nav.resizing = null
                        Nav.sheet = Sheet.BoxEdit(id)
                    }
                Panels.DIAL ->
                    Foot(PhoneIcons.CONTACT, "People") {
                        Nav.resizing = null
                        Nav.sheet = Sheet.DialEdit(id)
                    }
                else ->
                    Functions.behind(Store.layout.panelWidgets[id])?.let { b ->
                        Foot(b.icon, b.short) {
                            Nav.resizing = null
                            Nav.sheet = b.sheet
                        }
                    }
            }
            Foot(KueSettings.Icons.MORE, "More") {
                Nav.resizing = null
                Nav.sheet = Sheet.WidgetMenu(id)
            }
            Foot(KueSettings.Icons.BIN, "Remove") {
                Nav.resizing = null
                Sheets.takeOff(id, KueCard.titleOf(id, context))
            }
        }
    }

    /** The frame: a thin yellow line, a dot on each corner and a short bar on each edge. */
    @Composable
    fun BoxScope.Frame() {
        // While it is being dressed it is seen as it will be.
        if (Styles.open != null) return
        val long = if (small()) 18 else 40
        val dot = if (small()) 14 else 18
        Box(Modifier.matchParentSize().border(2.dp, K.Accent, RoundedCornerShape(16.dp)))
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
            Box(Modifier.align(a).size(w.dp, h.dp).clip(RoundedCornerShape(3.dp)).background(K.Accent))
        }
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
                    .shadow(14.dp, RoundedCornerShape(24.dp))
                    .surface(K.look, RoundedCornerShape(24.dp), K.Sheet)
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
