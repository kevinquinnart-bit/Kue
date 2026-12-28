// v2026.12.27.5
package art.kquinn.kuephone

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import art.kquinn.kuephone.KueSettings.surface
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * The home screen. Every page is one grid; each app, folder and widget keeps its own page, row and column. Pages (swipe
 * left and right), page dots, and the dock along the bottom. Swipe up, swipe down, double tap and the Home button do
 * what is chosen in Settings › KuePhone › Gestures; hold an empty spot for widgets, wallpaper, sorting and settings.
 */
object Home {
    /** How tall one icon with its name is, and the room between rows. */
    private fun cellHeight(): Dp = (8 + Phone.iconDp + if (Phone.labels) 34 else 0).dp

    private val ROW_GAP: Dp
        get() = Phone.rowGapDp.dp

    /** One row's height (dp) and the number of home pages, as last drawn. */
    var rowDp: Float = 0f
        private set

    var pageCount: Int = 1
        private set

    /** The room over a page's first row. */
    private val TOP_ROOM = 8.dp

    /**
     * How far in from the sides of a page its columns of icons start, in dp, where [across] of them share [wide] dp:
     * enough that the count on the last one stays clear of its box's edge. The same in the dashboard, in the dock and
     * on the pages, so their icons stand in line; only at the boxes' edge where so many icons need the room.
     */
    internal fun iconsIn(wide: Float, across: Int, iconDp: Int): Float {
        val edge = Phone.widgetGapDp / 2f
        return minOf(edge + 6f, (wide - across * (iconDp + 8f)) / 2f).coerceAtLeast(edge)
    }

    /** The room under a widget on a home page, before the row below. */
    private val GAP_UNDER: Dp
        get() = Phone.gapUnderDp.dp

    /** How far down the screen, within its bars, the dock starts, in px. */
    private var dockTop by mutableFloatStateOf(Float.NaN)

    /**
     * The band behind the dots line and the dock (dock look 3): a sheet risen from the foot of the screen, drawn like
     * the boxes over it and on down behind Android's own buttons ([foot], in px), so it has no edge but its top.
     */
    private fun Modifier.band(foot: Int): Modifier = drawBehind {
        if (Phone.dockStyle != 3 || dockTop.isNaN()) return@drawBehind
        val worn = Styles.dockStyle()
        val top = dockTop - dotsH().toPx()
        val round = Styles.dockBend(worn).dp.toPx()
        val hair = maxOf(worn.wide, 1).dp.toPx()
        // Its sides and foot are just off the screen.
        val at = Offset(-hair, top)
        val whole = Size(size.width + 2 * hair, size.height + foot + round + hair - top)
        val bend = CornerRadius(round)
        drawRoundRect(Styles.shade(worn), at, whole, bend)
        translate(at.x, at.y) {
            if (worn.fill == Paint.BOX) drawRoundRect(KueSettings.glow(K.look), size = whole, cornerRadius = bend)
            val from = Offset(hair / 2, hair / 2)
            val line = Size(whole.width - hair, whole.height - hair)
            val colour = Paint.of(worn.edge)
            if (worn.edge == Paint.BOX)
                drawRoundRect(KueSettings.hairline(K.look), from, line, bend, style = Stroke(hair))
            else if (colour != null) drawRoundRect(colour, from, line, bend, style = Stroke(hair))
        }
    }

    /** The one flat line above the dock: page dots and the All apps bar side by side. */
    private val DOTS = 9.dp

    /** Its height: nothing at all with one page, or with the dots off, so there is no gap. */
    private fun dotsH(): Dp =
        if (Phone.pageDots && Store.layout.pageCount + (if (Phone.feedShown) 1 else 0) > 1) DOTS else 0.dp

    @Composable
    fun Screen() {
        val context = LocalContext.current
        val layout = Store.layout
        val far = with(LocalDensity.current) { 80.dp.toPx() }
        val pinch = with(LocalDensity.current) { 60.dp.toPx() }
        val slop = with(LocalDensity.current) { 12.dp.toPx() }
        // Blur what is behind All apps, menus and settings (Android 12 and newer).
        // (Not behind a sheet whose changes are seen on the page.)
        val blurNow =
            Phone.blur &&
                Build.VERSION.SDK_INT >= 31 &&
                (Nav.drawer || Nav.sheet != null && !Arrange.on || Nav.settings)
        KueCard.KeepReadings()
        val focus =
            animateFloatAsState(
                if (blurNow) 18f else 0f,
                tween(if (blurNow) KueMotion.OPEN else KueMotion.CLOSE),
                label = "focus",
            )
        Column(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val by = focus.value.dp.toPx()
                    renderEffect = if (by > 0.5f) BlurEffect(by, by, TileMode.Clamp) else null
                }
                .then(if (Phone.statusBar) Modifier.systemBarsPadding() else Modifier.navigationBarsPadding())
                .band(WindowInsets.navigationBars.getBottom(LocalDensity.current))
        ) {
            BoxWithConstraints(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { Drags.homeArea = it.boundsInRoot() }
                    // Two fingers (swipe up or down, pinch in or out) and double tap then swipe.
                    .pointerInput(Unit) { multiGestures(context, far, pinch, slop) }
                    // Swipe up and swipe down anywhere on the page (not when the pages themselves go up and down).
                    .then(
                        if (Phone.verticalPages) Modifier
                        else
                            Modifier.pointerInput(Unit) {
                                var pulled = 0f
                                detectVerticalDragGestures(
                                    onDragStart = { pulled = 0f },
                                    onDragEnd = {
                                        when {
                                            pulled < -far -> Actions.run(context, "up")
                                            pulled > far -> Actions.run(context, "down")
                                        }
                                        pulled = 0f
                                    },
                                ) { change, amount ->
                                    change.consume()
                                    pulled += amount
                                }
                            }
                    )
            ) {
                // (By the room at the sides as switched in Settings, not as pulled, so pulling a box wider never moves
                // an app.)
                // Columns too: as many as icons the size of the Kue card's fit across, at most the number chosen.
                val side0 = if (Phone.padding) 10.dp else 0.dp
                val columns =
                    minOf(Phone.columns, ((maxWidth - side0 * 2) / (KueCard.iconDp + 8).dp).toInt()).coerceAtLeast(3)
                val banner = !Nav.isHome && !Phone.homeBannerAway
                val pageH = maxHeight - dotsH()
                val side = Phone.sideDp.dp
                // Every page is one grid of rows by columns (the rows share the page's height). On the first page the
                // search bar, and the "make KuePhone your home screen" banner, each take the top row.
                // The same room over the first box as it always has, and under the last one just the gap between boxes.
                val gridH = pageH - TOP_ROOM
                // Icons on the pages the same size as the Kue card's: a page holds the rows chosen, or fewer when that
                // many can't fit icons of that size.
                val letters = LocalDensity.current.fontScale
                val labelRoom = if (Phone.labels) Phone.labelSp * 1.45f * letters else 0f
                // The dock pulled down gives the page more height, not more rows, so nothing on it changes place.
                val restH = gridH - (if (dockTucked()) Phone.dockAwayDp else 0f).dp
                val fitRows = (restH / (KueCard.iconDp + 7f + labelRoom).dp).toInt().coerceAtLeast(3)
                val rows =
                    if (Nav.dockOpen && layout.fitRows > 0) layout.fitRows
                    else if (Phone.rows > 0) minOf(Phone.rows, fitRows)
                    else (restH / (cellHeight() + ROW_GAP)).toInt().coerceAtLeast(3)
                val rowH = gridH / rows
                val cellW = (maxWidth - side * 2) / columns
                // Page 1 with a search bar in or among its boxes has no row for another.
                val foot = searchRow && Phone.searchAtBottom
                val grid =
                    GridSize(
                        rows,
                        columns,
                        (if (searchRow && !foot) 1 else 0) + (if (banner) 1 else 0),
                        rowH.value,
                        if (foot) 1 else 0,
                    )
                // While something in the dock is being sized the page waits, then is fitted once to what is left.
                val waits =
                    Nav.resizing?.let { id ->
                        id == Styles.DOCK || layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE }
                    } == true
                LaunchedEffect(grid, waits) {
                    if (waits && Store.grid != null) return@LaunchedEffect
                    // The dock and the page change height one after the other: only where they settle counts, or an app
                    // in the last row would be moved for a height that is never seen.
                    if (Store.grid != null) repeat(2) { withFrameNanos {} }
                    val before = Store.layout
                    Store.grid = grid
                    Store.wide = (cellW * columns).value
                    Store.letters = letters
                    Store.update { it }
                    Pages.refitted(before)
                }
                pageCount = layout.pageCount
                rowDp = rowH.value
                SideEffect {
                    Store.wide = (cellW * columns).value
                    Store.letters = letters
                }
                // The feed, when on, is the first page; home page n is then pager page n + 1.
                val feed = if (Phone.feedShown) 1 else 0
                val total = layout.pageCount + feed
                // The home page: the first to start, or the one chosen in the page overview.
                val home = feed + Phone.homePage.coerceIn(0, (layout.pageCount - 1).coerceAtLeast(0))
                val pager = rememberPagerState(initialPage = home) { total }
                // Reduce motion: pages jump rather than slide.
                suspend fun turnTo(n: Int) {
                    if (Phone.reduceMotion) pager.scrollToPage(n) else pager.animateScrollToPage(n)
                }
                LaunchedEffect(Nav.homePresses) { if (Nav.homePresses > 0) turnTo(home) }
                LaunchedEffect(Nav.goToPage, total) {
                    val want = Nav.goToPage ?: return@LaunchedEffect
                    val target = if (want < 0) 0 else want + feed
                    if (target < total) {
                        try {
                            turnTo(target)
                        } catch (e: CancellationException) {
                            // A finger took the page on the way: it is where that has it, and this is done with.
                            if (!isActive) throw e
                        }
                        Nav.goToPage = null
                    }
                }
                LaunchedEffect(pager.currentPage, feed) {
                    Nav.page = (pager.currentPage - feed).coerceAtLeast(0)
                    Nav.onFeed = feed == 1 && pager.currentPage == 0
                }
                // While an icon is dragged to an edge, the pages turn; past the last page, a new one is made.
                val widthPx = constraints.maxWidth.toFloat()
                val heightPx = constraints.maxHeight.toFloat()
                // The page turns when the finger rests in the outer twelfth of the screen (at least 36 dp) for half a
                // second: a thinner edge is hard to hit, and a wider one would catch icons meant for the last column.
                val edge = with(LocalDensity.current) { maxOf(36.dp.toPx(), constraints.maxWidth / 12f) }
                val widgetDrag = Drags.widget != null
                val dragging = (Drags.now != null && Drags.now?.folderId == null) || widgetDrag
                LaunchedEffect(dragging) {
                    var since = 0L
                    while (dragging) {
                        val at = Drags.now?.at ?: Drags.widget?.at ?: break
                        val pos = if (Phone.verticalPages) at.y - Drags.homeArea.top else at.x
                        val size = if (Phone.verticalPages) heightPx else widthPx
                        val p = pager.currentPage
                        val count = layout.pageCount + feed
                        // Over the card's rows the row slides instead, so the first and last places can be reached.
                        val inRows = Drags.now?.let { Drags.overCardRows(it.at) } == true
                        val atEdge = !inRows && (pos < edge || pos > size - edge)
                        val now = System.currentTimeMillis()
                        if (!atEdge) since = 0L else if (since == 0L) since = now
                        if (!atEdge || now - since < 500) {
                            delay(60)
                            continue
                        }
                        since = 0L
                        when {
                            // A widget may go onto the feed too; apps and folders stop at the first home page.
                            pos < edge && p > (if (widgetDrag) 0 else feed) -> {
                                Report.note("drag: page turned back to " + (p - feed) + " (finger at the left edge)")
                                pager.animateScrollToPage(p - 1)
                                delay(650)
                            }
                            pos > size - edge && p < count - 1 -> {
                                Report.note("drag: page turned on to " + (p + 2 - feed) + " (finger at the right edge)")
                                pager.animateScrollToPage(p + 1)
                                delay(650)
                            }
                            pos > size - edge && p == count - 1 && !Phone.layoutLocked && !Phone.onePage -> {
                                Store.update { it.newPage() }
                                Nav.goToPage = p + 1 - feed
                                delay(900)
                            }
                            else -> delay(80)
                        }
                    }
                }
                val pageContent: @Composable (Int) -> Unit = { pi ->
                    Box(Modifier.fillMaxSize()) {
                        if (feed == 1 && pi == 0) Feed.Page()
                        else {
                            val p = pi - feed
                            Column(
                                Modifier.fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onDoubleTap = { Actions.run(context, "double") },
                                            onLongPress = { Nav.sheet = Sheet.HomeMenu },
                                        )
                                    }
                                    .padding(top = TOP_ROOM, start = side, end = side)
                            ) {
                                HomePage(p, grid, rowH, cellW, banner)
                            }
                        }
                        // In the overview a tap on a page goes to it; nothing on it opens.
                        if (Nav.overview)
                            Box(
                                Modifier.matchParentSize().pointerInput(pi) {
                                    detectTapGestures(onTap = { Nav.overview = false })
                                }
                            )
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    // The page overview: the pages drawn smaller with a white frame, the page's own controls above and
                    // the screen's below. The pages keep their full size underneath, so nothing on them moves.
                    BackHandler(enabled = Nav.overview) { Nav.overview = false }
                    val small by
                        animateFloatAsState(
                            if (Nav.overview) 0.64f else 1f,
                            tween(KueMotion.SLIDE, easing = KueMotion.glide),
                            label = "overview",
                        )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val frame =
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    scaleX = small
                                    scaleY = small
                                }
                                .then(
                                    if (Nav.overview)
                                        Modifier.border(3.dp, K.Ink, RoundedCornerShape(16.dp))
                                            .clip(RoundedCornerShape(16.dp))
                                    else Modifier
                                )
                        // Every page stays ready, so an icon dragged across pages keeps its place.
                        if (Phone.verticalPages) {
                            VerticalPager(
                                state = pager,
                                modifier = frame,
                                beyondViewportPageCount = total,
                                key = { it },
                            ) {
                                pageContent(it)
                            }
                        } else {
                            HorizontalPager(
                                state = pager,
                                modifier = frame,
                                beyondViewportPageCount = total,
                                key = { it },
                            ) {
                                pageContent(it)
                            }
                        }
                        if (Nav.overview) Overview(pager.currentPage - feed, Modifier.matchParentSize())
                    }
                    // One flat line of page dots: the feed's a small square. Tap it: All apps.
                    if (dotsH() > 0.dp)
                        Row(
                            Modifier.fillMaxWidth()
                                .height(DOTS)
                                // Held: the home screen's menu, on a page too full to hold an empty place of.
                                .combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = "All apps",
                                    onLongClickLabel = "Home screen",
                                    onLongClick = { Nav.sheet = Sheet.HomeMenu },
                                ) {
                                    Nav.drawer = true
                                },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // On the dock's band they are what can be seen on it.
                            val band = Styles.dockStyle()
                            val inks =
                                if (Phone.dockStyle != 3 || !Paint.bright(band.fill) || band.solid < 50) null
                                else Paint.of(band.fill)?.let { Inks.plain(it) }
                            for (i in 0 until total) {
                                val on = i == pager.currentPage
                                // Flat: the page showing is a short bar, and the home page's dot is blue when it isn't.
                                val colour =
                                    if (on) inks?.sign ?: K.Accent
                                    else if (i == home && inks == null) K.KueBlue
                                    else (inks?.words ?: K.Ink).copy(alpha = 0.4f)
                                Box(
                                    Modifier.padding(horizontal = 4.dp)
                                        .size(if (on) 18.dp else 5.dp, 5.dp)
                                        .clip(if (feed == 1 && i == 0 && !on) RoundedCornerShape(1.dp) else CircleShape)
                                        .background(colour)
                                )
                            }
                        }
                }
            }
            Styles.Inked(Styles.dockStyle(), Wear.BOX) { Dock(layout.dock) }
        }
    }

    /**
     * Two-finger swipes, pinches, and double tap then swipe. Watches every touch before the page does; only takes the
     * touch (so the page doesn't move) once two fingers are down, or once a double tap turns into a swipe.
     */
    private suspend fun PointerInputScope.multiGestures(
        context: Context,
        far: Float,
        pinch: Float,
        slop: Float,
    ) {
        var lastTap = 0L
        var lastTapAt = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // A pinch on something being sized is its own, never the page overview.
            if (Nav.resizing != null) return@awaitEachGesture
            val started = System.currentTimeMillis()
            val doubleTap = started - lastTap < 350 && (down.position - lastTapAt).getDistance() < 120f
            var most = 1
            var startMid: Offset? = null
            var startSpan = 0f
            var mid = Offset.Zero
            var span = 0f
            var moved = Offset.Zero
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = ev.changes.filter { it.pressed }
                if (pressed.isEmpty()) break
                if (pressed.size >= 2) {
                    most = maxOf(most, pressed.size)
                    val c =
                        Offset(
                            pressed.map { it.position.x }.average().toFloat(),
                            pressed.map { it.position.y }.average().toFloat(),
                        )
                    val sp = pressed.map { (it.position - c).getDistance() }.average().toFloat()
                    if (startMid == null) {
                        startMid = c
                        startSpan = sp
                    }
                    mid = c
                    span = sp
                    ev.changes.forEach { it.consume() }
                } else if (most == 1) {
                    val first = pressed.firstOrNull { it.id == down.id } ?: pressed[0]
                    moved = first.position - down.position
                    if (doubleTap && abs(moved.y) > slop) ev.changes.forEach { it.consume() }
                }
            }
            val ended = System.currentTimeMillis()
            val sm = startMid
            when {
                most >= 2 && sm != null -> {
                    lastTap = 0
                    val dy = mid.y - sm.y
                    val ds = span - startSpan
                    when {
                        ds < -pinch -> Actions.run(context, "pinch_in")
                        ds > pinch -> Actions.run(context, "pinch_out")
                        dy < -far -> Actions.run(context, "two_up")
                        dy > far -> Actions.run(context, "two_down")
                    }
                }
                doubleTap && abs(moved.y) > far * 0.6f -> {
                    lastTap = 0
                    Actions.run(context, if (moved.y < 0) "dtap_up" else "dtap_down")
                }
                ended - started < 300 && moved.getDistance() < slop -> {
                    lastTap = ended
                    lastTapAt = down.position
                }
                else -> lastTap = 0
            }
        }
    }

    /**
     * The page overview's controls. Above the page: "Home page" when it is the home page, otherwise the house to make
     * it so; the bin to take the page away. Below: Add widgets, Change wallpaper, Add page and Settings. Icons and
     * words, no boxes.
     */
    @Composable
    private fun Overview(p: Int, modifier: Modifier) {
        val context = LocalContext.current
        Column(modifier) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, start = 24.dp, end = 24.dp).height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (p >= 0) {
                    if (p == Phone.homePage.coerceAtMost(Store.layout.pageCount - 1)) {
                        KueSettings.Icon(KueSettings.Icons.HUB, 24.dp, K.Accent, 2.2f)
                        Spacer(Modifier.width(10.dp))
                        Words("Home page", 17, K.Ink, bold = true)
                    } else
                        OverviewAction(KueSettings.Icons.HUB, "Make this the home page") {
                            Phone.chooseHomePage(p)
                            Ui.say("Page " + (p + 1) + " is now the home page")
                        }
                    Spacer(Modifier.weight(1f))
                    if (Store.layout.pageCount > 1)
                        OverviewAction(KueSettings.Icons.BIN, "Remove page") { Pages.ask(p) }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                OverviewAction(PhoneIcons.WIDGET, "Add widgets") {
                    Nav.overview = false
                    Nav.sheet = Sheet.WidgetPicker
                }
                OverviewAction(PhoneIcons.WALLPAPER, "Change wallpaper") {
                    Nav.overview = false
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                    Intent(Intent.ACTION_SET_WALLPAPER),
                                    "Wallpaper",
                                )
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                if (!Phone.layoutLocked)
                    OverviewAction(KueSettings.Icons.PLUS, "Add page") {
                        Pages.more("Add another page?") {
                            val n = Store.layout.pageCount
                            Store.update { it.newPage() }
                            Nav.goToPage = n
                        }
                    }
                OverviewAction(KueSettings.Icons.GEAR, "Settings") {
                    Nav.overview = false
                    Nav.settings = true
                }
            }
        }
    }

    /** One overview control: a drawn icon with its word under it, no box. */
    @Composable
    private fun OverviewAction(icon: String, word: String, onClick: () -> Unit) {
        Column(
            Modifier.width(88.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = word, onClick = onClick)
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KueSettings.Icon(icon, 28.dp, K.Ink, 2f)
            Spacer(Modifier.height(4.dp))
            Words(word, 12, K.Ink, centre = true)
        }
    }

    /**
     * The search bar chosen in Settings has a row of its own on the first page: not with the rows of apps on that page,
     * nor with the bar of Search, Camera and Settings on it, or there would be two.
     */
    private val searchRow: Boolean
        get() =
            Phone.homeSearchBar &&
                Store.layout.let { l ->
                    l.widgets.none { it.page == 0 && it.widgetId == KueCard.ID } &&
                        l.panelWidgets.none { (id, k) -> k == Panels.TOOLS && l.slotOf(id)?.page == 0 }
                }

    /** The search bar on page 1: opens search in All apps. Held, it is dressed like any other bar. */
    @Composable
    fun SearchBar(barH: Dp = 48.dp) {
        val worn = Store.layout.styleFor(Styles.SEARCH)
        val shape = if (worn.shape == 0) RoundedCornerShape(24.dp) else Styles.shapeOf(worn)
        Row(
            with(Styles) {
                    Modifier.fillMaxWidth()
                        .padding(horizontal = (Phone.widgetGapDp / 2f).dp, vertical = 6.dp)
                        .height(barH)
                        .dressed(worn, Wear.BAR, shape = shape)
                }
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = "Search",
                    onLongClickLabel = "Style",
                    onLongClick = { Styles.dress(Styles.SEARCH) },
                ) {
                    Drawer.searchFirst = true
                    Nav.drawer = true
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Styles.Inked(worn, Wear.BAR) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, LocalInks.current?.sign ?: Pen.soft)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Search apps, contacts and the web",
                    color = Pen.soft,
                    fontSize = 13.sp,
                    fontFamily = K.Poppins,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }

    /** Until KuePhone is the phone's home screen: one line and one button that makes it so. */
    @Composable
    private fun HomeBanner() {
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = (Phone.widgetGapDp / 2f).dp, vertical = 4.dp)
                .surface(K.look, fill = Styles.boxFill())
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words("Make KuePhone your home screen", 15, modifier = Modifier.weight(1f))
            Button("Choose", main = true, onClick = { Host.chooseHome() })
            Spacer(Modifier.width(6.dp))
            KueSettings.CloseButton(K.look, "Not now", 40.dp) { Phone.homeBannerAway = true }
        }
    }

    /** Apps and folders in rows of [columns], each with its place on the home screen recorded for dragging. */
    @Composable
    fun Grid(
        items: List<Item>,
        zone: Zone,
        columns: Int,
        labels: Boolean,
        startIndex: Int = 0,
        cellH: Dp = cellHeight(),
        fit: Boolean = false,
        slots: Int = 0,
    ) {
        // The page's empty cells after its last app or folder, up to [slots] cells in all: each takes a dropped icon
        // exactly there.
        val cells: List<Item?> = items + List((slots - items.size).coerceAtLeast(0)) { null }
        // Up to 12 across: an icon is never wider than its cell, so the icons shrink rather than overlap.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cellW = maxWidth / columns.coerceAtLeast(1)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (fit) 0.dp else ROW_GAP)) {
                cells.chunked(columns).forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEachIndexed { c, item ->
                            val n = r * columns + c
                            if (item != null)
                                key(item.id) {
                                    Cell(
                                        item,
                                        zone,
                                        startIndex + n,
                                        labels,
                                        Modifier.weight(1f).height(cellH),
                                        fitHeight = if (fit) cellH else null,
                                        fitWidth = cellW,
                                    )
                                }
                            else
                                key("slot:" + (startIndex + items.size) + ":" + (n - items.size)) {
                                    EmptyCell(
                                        startIndex + items.size,
                                        n - items.size,
                                        Modifier.weight(1f).height(cellH),
                                    )
                                }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    /**
     * One home page: the search bar (and banner) on the top row of the first page, then every widget, app and folder at
     * its own place in the grid, and an empty cell in every free place to drop onto.
     */
    @Composable
    private fun HomePage(p: Int, g: GridSize, rowH: Dp, cellW: Dp, banner: Boolean) {
        // While something is dragged or pulled the page shows how it would be, so nothing is a surprise.
        val now = Store.layout
        val lifted = Drags.widget?.widgetId
        val kept = Drags.shown ?: Sizing.shown ?: now
        val layout = remember(kept, g) { if (kept.fitDp > 0f && kept.fitRows > 0) kept.refit(g) else kept }
        val widthPx = with(LocalDensity.current) { (cellW * g.cols).toPx() }
        Box(
            Modifier.fillMaxWidth().height(rowH * g.rows).onGloballyPositioned { c ->
                Drags.grids[p] =
                    c.positionInRoot().let {
                        Rect(
                            it.x + (c.size.width - widthPx) / 2f,
                            it.y,
                            it.x + (c.size.width + widthPx) / 2f,
                            it.y + c.size.height,
                        )
                    }
            }
        ) {
            if (p == 0) {
                var top = 0
                if (banner) {
                    Box(
                        Modifier.offset(y = rowH * top).fillMaxWidth().height(rowH),
                        contentAlignment = Alignment.Center,
                    ) {
                        HomeBanner()
                    }
                    top++
                }
                // At the foot of the page, just above the page dots, or at the top.
                if (searchRow) {
                    val row = if (g.bottomRows > 0) g.rows - 1 else top
                    Box(
                        Modifier.offset(y = rowH * row).fillMaxWidth().height(rowH),
                        contentAlignment = Alignment.Center,
                    ) {
                        SearchBar((rowH - 12.dp).coerceIn(36.dp, 48.dp))
                    }
                }
            }
            val occ = layout.occupancy(g)
            // A name too long for one line has two, and so do all on the page, where its rows are tall enough.
            val named =
                layout.home
                    .filter { layout.spots[it.id]?.page == p }
                    .map { if (it is FolderItem) it.name else if (it is AppItem) Apps.labelOf(it.key) else "" }
            val inset = iconsIn((cellW * g.cols).value, g.cols, KueCard.iconDp).dp
            val iconW = (cellW * g.cols - inset * 2) / g.cols
            val names =
                if (
                    Phone.labels &&
                        twoLines("p$p", named, iconW) &&
                        rowH.value >= KueCard.iconDp + 2f + twoSp() * LocalDensity.current.fontScale
                )
                    2
                else 0
            // A Kue panel shorter than its rows leaves room under it; a widget that starts on the row straight after is
            // drawn up into that room, so the two sit together.
            val drawn = layout.drawnOn(p, g, rowH.value)
            val was = if (kept === now) drawn else now.drawnOn(p, g, rowH.value)
            // The one dragged stays where it was, unseen, as the finger is still on it; the one pulled is drawn from
            // where it was, by how far it has been pulled.
            fun stays(id: Int) = id == lifted || kept !== now && Sizing.on(id)
            val onPage =
                (layout.widgets.filter { !stays(it.widgetId) } + now.widgets.filter { stays(it.widgetId) })
                    .filter { it.page == p && it.row >= 0 }
                    .sortedBy { it.row }
            for (w in onPage) key("w" + w.widgetId) {
                val (rs, cs) = w.spanOn(g, p)
                val d = (if (stays(w.widgetId)) was else drawn)[w.widgetId] ?: Drawn(0f, rowH.value * rs)
                WidgetBox(
                    w,
                    widthPx,
                    if (stays(w.widgetId)) now else layout,
                    Modifier.offset(x = cellW * w.col, y = rowH * w.row + d.sits.dp),
                    cellW * cs,
                    d.tall.dp,
                    d.sits,
                )
            }
            layout.home.forEachIndexed { i, item ->
                val s = layout.spots[item.id]
                if (s != null && s.page == p)
                    key(item.id) {
                        Cell(
                            item,
                            Zone.HOME,
                            i,
                            Phone.labels,
                            Modifier.offset(x = inset + iconW * s.col, y = rowH * s.row).size(iconW, rowH),
                            iconDp = KueCard.iconDp,
                            fitHeight = rowH,
                            fitWidth = cellW,
                            place = iconW,
                            spot = s,
                            names = names,
                        )
                    }
            }
            for (r in 0 until g.rows) for (c in 0 until g.cols) if (occ.free(p, r, c))
                key("slot:$p:$r:$c") {
                    EmptyPlace(Spot(p, r, c), Modifier.offset(x = inset + iconW * c, y = rowH * r).size(iconW, rowH))
                }
            Landing(p, rowH, cellW)
            if (p == 0 && layout.widgets.isEmpty() && layout.home.isEmpty() && Apps.loaded) {
                Words(
                    "Hold an empty spot for widgets and to sort your apps into folders. Swipe up for all your apps.",
                    15,
                    K.Ink,
                    modifier = Modifier.offset(y = rowH * g.topRows).padding(24.dp),
                )
            }
        }
    }

    /** Where what is being dragged would go if let go now, marked on the page; in a box, the box marks it. */
    @Composable
    private fun Landing(p: Int, rowH: Dp, cellW: Dp) {
        val id = Drags.widget?.widgetId ?: return
        val layout = Drags.shown ?: return
        val g = Store.grid ?: return
        val w = layout.widgets.firstOrNull { it.widgetId == id && it.page == p && it.row >= 0 } ?: return
        val d = layout.drawnOn(p, g, rowH.value)[id] ?: return
        Box(
            Modifier.zIndex(1f)
                .offset(x = cellW * w.col, y = rowH * w.row + d.sits.dp)
                .size(cellW * w.spanOn(g, p).second, d.tall.dp)
                .padding(4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(K.Accent.copy(alpha = 0.16f))
                .border(2.dp, K.Accent.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
        )
    }

    /** Whether what is being dragged would land on the place [id] if let go now. */
    @Composable
    private fun landingOn(id: String): Boolean {
        val v by
            remember(id) {
                derivedStateOf {
                    val d = Drags.now
                    // In the card's rows the others move along instead, so the gap shows where it would land.
                    if (d == null || d.item.id == id || RowsView.moving != null && Drags.cells[id] == null) false
                    else (Drags.cells[id]?.bounds ?: Drags.cardCells[id])?.contains(d.at) == true
                }
            }
        return v
    }

    /** The place something dragged will land on, lit in Kue blue underneath. */
    private val landing: Modifier
        @Composable
        get() =
            Modifier.background(K.KueBlue.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                .border(1.5.dp, K.KueBlue.copy(alpha = 0.8f), RoundedCornerShape(12.dp))

    /** A free place on a home page: nothing drawn (an outline while something is dragged), but it takes a drop. */
    @Composable
    private fun EmptyPlace(spot: Spot, modifier: Modifier) {
        val id = "slot:" + spot.page + ":" + spot.row + ":" + spot.col
        DisposableEffect(id) { onDispose { Drags.cells.remove(id) } }
        Box(
            modifier
                .onGloballyPositioned { Drags.cells[id] = CellPlace(Zone.HOME, -1, it.boundsInRoot(), spot = spot) }
                .padding(6.dp)
                .then(
                    if (landingOn(id)) landing
                    else if (Drags.now != null || Drags.widget != null)
                        Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    else Modifier
                )
        )
    }

    /** An empty cell on a page: nothing drawn (an outline while something is dragged), but it takes a dropped icon. */
    @Composable
    private fun EmptyCell(at: Int, pad: Int, modifier: Modifier, zone: Zone = Zone.HOME) {
        val id = if (zone == Zone.DOCK) "dslot:$at" else "slot:$at:$pad"
        DisposableEffect(id) { onDispose { Drags.cells.remove(id) } }
        Box(
            modifier
                .onGloballyPositioned { Drags.cells[id] = CellPlace(zone, at, it.boundsInRoot(), pad = pad) }
                .padding(6.dp)
                .then(
                    if (landingOn(id)) landing
                    else if (Drags.now != null)
                        Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    else Modifier
                )
        )
    }

    /** An empty place in the dock pulled up: tap it to put something there. */
    @Composable
    private fun BoxScope.DockPlus() {
        if (Drags.now == null && Drags.widget == null)
            Box(
                Modifier.align(Alignment.Center)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(K.Ink.copy(alpha = 0.08f))
                    .clickable(role = Role.Button, onClickLabel = "Add to the dock") { Nav.sheet = Sheet.DockAdd },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.PLUS, 18.dp, K.Soft, 2f)
            }
    }

    /** How many lines the dock has when none is pulled down: its widgets and buttons, then its rows of apps. */
    private fun dockLines(): Int {
        val l = Store.layout
        val has = l.widgets.any { it.page == Layout.DOCK_PAGE }
        val rows =
            if (has && l.dock.all { it is Gap }) (if (Phone.dockRows == 2 && Nav.dockOpen) 1 else 0)
            else if (Phone.dockRows == 2 && (!Phone.dockExpand || Nav.dockOpen)) 2 else 1
        return (if (has) 1 else 0) + rows
    }

    /** Two rows of apps, the second put away until it is pulled up. */
    private fun hidesRowOf(): Boolean = Phone.dockRows == 2 && Phone.dockExpand

    /**
     * Whether the second row has anything in it. Empty, it still comes up when two rows are chosen, its places marked
     * with a plus to add to.
     */
    private fun secondRowUsed(): Boolean = Store.layout.dock.drop(Phone.dockColumns).any { it !is Gap }

    /** Whether it is pulled down to its top line. While something is dragged to it, all of it shows. */
    private fun dockTucked(): Boolean =
        Phone.dockFolded && !Nav.dockOpen && dockLines() > 1 && (Drags.now == null || !Drags.dockWanted)

    /** The dock: up to five, no names; swipe up on it for All apps. */
    @Composable
    private fun Dock(items: List<Item>) {
        var pulled by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 50.dp.toPx() }
        // Less to pull down than up: the dock is close to the foot of the screen.
        val near = with(LocalDensity.current) { 22.dp.toPx() }
        val density = LocalDensity.current.density
        val tucked = dockTucked()
        val lines = dockLines()
        val pulls = tucked || hidesRowOf() || lines > 1
        // The height of its apps' rows, for when they are put away.
        val rowsTall = remember { HashMap<Int, Int>() }
        // A box of its own, unless it is on the band that runs to the edges of the screen ([band]).
        val worn = Styles.dockStyle()
        val seen = Phone.dockStyle != 3 && (worn.fill != Paint.NONE || worn.edge != Paint.NONE)
        val strip =
            when {
                !seen -> Color.Transparent
                // Darker with boxes of its own in it, so they stand out.
                worn.fill == Paint.BOX && Store.layout.widgets.any { it.page == Layout.DOCK_PAGE } ->
                    K.Page.copy(alpha = Phone.panelAlpha * worn.solid / 100f)
                else -> Styles.shade(worn)
            }
        val across = Phone.dockColumns
        // As big as there is room for side by side.
        val iconDp =
            minOf(
                Phone.dockIconDp,
                ((LocalConfiguration.current.screenWidthDp - Phone.sideDp * 2) / across - 4f).toInt(),
            )
        val hidesRow = hidesRowOf()
        // While something is dragged to the dock, both rows show so an app can be dropped into either.
        val dockWidgets = Store.layout.widgets.filter { it.page == Layout.DOCK_PAGE }
        // The strip's own edge is the same way in from the boxes in it all round, and its corners bend with theirs.
        val framed = seen && dockWidgets.isNotEmpty()
        val gap = Phone.widgetGapDp / 2f
        val room = if (framed) maxOf(if (pulls) 7f else 4f, gap) else 1f
        val side = (if (framed) room - gap else 0f).dp
        // Its own edges, or its boxes', on the same line down each side as the boxes on the page.
        val edge = (Phone.sideDp + if (seen) gap else 0f).dp
        val shape =
            if (!framed || worn.shape != 0) RoundedCornerShape(Styles.dockBend(worn).dp)
            else {
                val bends =
                    Store.layout
                        .dockBends(items.all { it is Gap }) { w ->
                            if (dockWidgets.any { it.widgetId == Nav.resizing }) Sizing.height
                            else if (Store.layout.dockAllButtons()) dockWidgets.maxOf { it.heightDp }.toFloat()
                            else w.heightDp.toFloat()
                        }
                        .map { if (it < 0f) 22.dp else (it + room).dp }
                RoundedCornerShape(topStart = bends[0], topEnd = bends[1], bottomEnd = bends[2], bottomStart = bends[3])
            }
        val showRows =
            if (Phone.dockRows == 2 && Phone.dockExpand && !Nav.dockOpen && (Drags.now == null || !Drags.dockWanted)) 1
            else Phone.dockRows
        Column(
            Modifier.fillMaxWidth()
                .onGloballyPositioned { dockTop = it.positionInParent().y }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> pulled += d },
                    onDragStopped = { v ->
                        val up = pulled < -far * 0.7f || v < -1200f
                        val down = pulled > near || v > 800f
                        // Two rows, the second hidden: the first swipe up shows it, the next opens All apps.
                        when {
                            up && tucked -> {
                                Phone.foldDock(false)
                                // Only an empty row was put away.
                                if (Store.layout.widgets.none { w -> w.page == Layout.DOCK_PAGE } && !secondRowUsed())
                                    Nav.drawer = true
                            }
                            up && hidesRow && !Nav.dockOpen -> Nav.dockOpen = true
                            up -> {
                                Nav.dockOpen = false
                                Nav.drawer = true
                            }
                            down && Nav.dockOpen -> Nav.dockOpen = false
                            // Pulled down with more than one line: only the top one stays.
                            down && !tucked && lines > 1 -> {
                                val gone =
                                    rowsTall
                                        .filterKeys {
                                            it > 0 || Store.layout.widgets.any { w -> w.page == Layout.DOCK_PAGE }
                                        }
                                        .values
                                Phone.foldDock(true, gone.sumOf { it.toDouble() }.toFloat() / density + gone.size * 6f)
                            }
                        }
                        pulled = 0f
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                // Shallower, its edge that of every box.
                Modifier.fillMaxWidth()
                    .padding(start = edge, end = edge, top = 0.dp, bottom = 2.dp)
                    // Its colour drawn in its shape without trimming to it, so a badge can stand up over the top edge.
                    .background(strip, shape)
                    .then(
                        if (!seen) Modifier
                        else
                            Modifier.background(
                                    KueSettings.glow(K.look),
                                    shape,
                                    if (worn.fill == Paint.BOX || worn.fill == Paint.WALL) 1f else 0f,
                                )
                                .then(Styles.edged(worn, shape))
                    )
                    // A small bar at its top edge when there is more of it to pull up or put away.
                    .drawWithContent {
                        drawContent()
                        if (pulls)
                            drawRoundRect(
                                K.Ink.copy(alpha = 0.5f),
                                Offset(size.width / 2 - 17.dp.toPx(), 2.5.dp.toPx()),
                                Size(34.dp.toPx(), 3.dp.toPx()),
                                CornerRadius(1.5.dp.toPx()),
                            )
                    }
                    .heightIn(min = (iconDp + 4).dp)
                    .onGloballyPositioned {
                        Drags.dockArea = it.boundsInRoot()
                        Sizing.dockSeen = Drags.dockArea
                    }
                    // Held on an empty part of the dock: its menu, to add to it and set it out. A hold on an app or
                    // folder there is that one's own.
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = { p ->
                                val at =
                                    Offset(
                                        Drags.dockArea.left + p.x,
                                        Drags.dockArea.top + p.y,
                                    )
                                val onOne =
                                    Drags.cells.any { (k, c) ->
                                        c.zone == Zone.DOCK &&
                                            !k.startsWith("dslot:") &&
                                            !c.gap &&
                                            c.bounds.contains(at)
                                    }
                                if (!onOne && Drags.now == null) Nav.sheet = Sheet.DockMenu
                            }
                        )
                    }
                    .padding(top = if (pulls) 8.dp else room.dp, bottom = room.dp)
                    .onGloballyPositioned { Drags.dockInside = it.boundsInRoot().top },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Widgets put in the dock bar sit above its apps.
                if (dockWidgets.isNotEmpty()) {
                    if (Store.layout.dockAllButtons()) DockButtons(dockWidgets, side) else WidgetArea(dockWidgets, side)
                }
                // One row, or two when chosen; an empty second row still shows so apps can be dropped into it.
                val rows: MutableList<List<Item>> = items.take(Phone.dockMax).chunked(across).toMutableList()
                while (rows.size < Phone.dockRows) rows.add(emptyList())
                while (rows.size > showRows) rows.removeAt(rows.size - 1)
                // Only buttons in the dock: no empty line under them.
                if (dockWidgets.isNotEmpty() && items.all { it is Gap }) {
                    if (Nav.dockOpen && Phone.dockRows == 2) while (rows.size > 1) rows.removeAt(rows.size - 1)
                    else rows.clear()
                }
                // Pulled down: only its top line.
                if (tucked) while (rows.size > (if (dockWidgets.isNotEmpty()) 0 else 1)) rows.removeAt(rows.size - 1)
                rowsTall.keys.retainAll(rows.indices.toSet())
                // Its icons in line with those on the page over it.
                val wide = LocalConfiguration.current.screenWidthDp - Phone.sideDp * 2
                val inset = ((iconsIn(wide, across, iconDp) + Phone.sideDp).dp - edge).coerceAtLeast(0.dp)
                val place = (wide.dp + (Phone.sideDp.dp - edge - inset) * 2) / across
                rows.forEachIndexed { r, row ->
                    val names =
                        if (!Phone.dockNames) 0
                        else if (
                            twoLines(
                                "d$r",
                                row.map {
                                    if (it is FolderItem) it.name else if (it is AppItem) Apps.labelOf(it.key) else ""
                                },
                                place,
                            )
                        )
                            2
                        else 1
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = inset)
                            .onSizeChanged { rowsTall[r] = it.height }
                            .heightIn(min = (iconDp + 4).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Empty places and empty slots take drops too, so an app goes exactly where it is let go.
                        val slotH = (iconDp + 4).dp
                        row.forEachIndexed { c, item ->
                            key(item.id) {
                                if (item is Gap && Nav.dockOpen)
                                    Box(Modifier.weight(1f).height(slotH)) {
                                        Cell(
                                            item,
                                            Zone.DOCK,
                                            r * across + c,
                                            labels = false,
                                            modifier = Modifier.fillMaxSize(),
                                            iconDp = iconDp,
                                        )
                                        DockPlus()
                                    }
                                else
                                    Cell(
                                        item,
                                        Zone.DOCK,
                                        r * across + c,
                                        labels = Phone.dockNames,
                                        modifier =
                                            Modifier.weight(1f)
                                                .then(if (item is Gap) Modifier.height(slotH) else Modifier),
                                        iconDp = iconDp,
                                        place = place,
                                        names = names,
                                    )
                            }
                        }
                        for (c in row.size until across) Box(Modifier.weight(1f).height(slotH)) {
                            EmptyCell(r * across + c, 0, Modifier.fillMaxSize(), Zone.DOCK)
                            if (Nav.dockOpen) DockPlus()
                        }
                    }
                }
            }
        }
    }

    /**
     * One app, shortcut or folder: its icon (with a count when it has notifications), its name under it, and tap, hold,
     * drag and swipe up. [zone] is null for All apps and folders, where it can't be dropped onto. [names]: how many
     * lines its name has, the same as those beside it (0: as many as there is room for), and [letters] how many times
     * their usual size. [place]: how wide its place is, which its count keeps to.
     */
    @Composable
    fun Cell(
        item: Item,
        zone: Zone?,
        index: Int,
        labels: Boolean,
        modifier: Modifier = Modifier,
        fromDrawer: Boolean = false,
        inFolder: String? = null,
        onOpened: () -> Unit = {},
        iconDp: Int = Phone.iconDp,
        fitHeight: Dp? = null,
        fitWidth: Dp? = null,
        place: Dp? = fitWidth,
        spot: Spot? = null,
        names: Int = 0,
        letters: Float = 1f,
    ) {
        val context = LocalContext.current
        val view = LocalView.current
        // In a cell of fixed height (a set number of rows): the name gets one line and the icon shrinks if it must, so
        // the name always shows in full height.
        val fontScale = LocalDensity.current.fontScale
        val oneLine = nameDp(1, letters, fontScale)
        val twoLines = nameDp(2, letters, fontScale)
        val lines =
            when {
                !labels -> 0
                names > 0 -> names
                fitHeight == null -> if (zone == Zone.DOCK) 1 else 2
                fitHeight.value >= iconDp + 6f + twoLines -> 2
                else -> 1
            }
        // A second line has the room under the name too.
        val gaps = if (fitHeight == null) 12f else if (lines == 2) 4f else 6f
        val labelH =
            when (lines) {
                0 -> 0f
                1 -> oneLine
                else -> twoLines
            }
        val tall =
            if (fitHeight == null) iconDp.toFloat()
            else minOf(iconDp.toFloat(), (fitHeight.value - gaps - labelH).coerceAtLeast(16f))
        val size = (if (fitWidth == null) tall else minOf(tall, (fitWidth.value - 8f).coerceAtLeast(16f))).dp
        val dragging = Drags.now?.item?.id == item.id && !fromDrawer
        // A row only keeps the icons in view; this one is held on to while it is dragged, or the row sliding along
        // would take it away with the finger still on it, and the drop with it.
        val keep = LocalPinnableContainer.current
        if (dragging && keep != null)
            DisposableEffect(keep) {
                val held = keep.pin()
                onDispose { held.release() }
            }
        // An app held over the middle of another app or a folder: that one shows a yellow folder outline, so it is
        // clear letting go makes a folder of the two (or puts the app in the folder). The same middle the drop itself
        // uses.
        val folderHere by
            remember(item.id) {
                derivedStateOf {
                    val d = Drags.now
                    val b = Drags.cells[item.id]?.bounds
                    // In the card's rows the rows themselves say which folder it is.
                    if (d != null && zone == null && inFolder == null && !fromDrawer && RowsView.into == item.id) true
                    // A button over a folder.
                    else if (Drags.folder == item.id && inFolder == null && !fromDrawer) true
                    else if (
                        d == null ||
                            zone == null ||
                            d.item !is AppItem ||
                            d.item.id == item.id ||
                            b == null ||
                            (item !is AppItem && item !is FolderItem)
                    )
                        false
                    else
                        Rect(
                                b.left + b.width * 0.22f,
                                b.top + b.height * 0.12f,
                                b.right - b.width * 0.22f,
                                b.bottom - b.height * 0.25f,
                            )
                            .contains(d.at)
                }
            }
        if (zone != null) DisposableEffect(item.id) { onDispose { Drags.cells.remove(item.id) } }
        if (item is PageBreak) return
        // An empty place: nothing drawn (an outline while something is dragged), but an icon can be dropped into it.
        if (item is Gap) {
            Box(
                modifier
                    .then(
                        if (zone != null)
                            Modifier.onGloballyPositioned {
                                Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot(), gap = true)
                            }
                        else Modifier
                    )
                    .padding(6.dp)
                    .then(
                        if (landingOn(item.id)) landing
                        else if (Drags.now != null)
                            Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        else Modifier
                    )
            )
            return
        }
        val label =
            when (item) {
                is AppItem -> Apps.labelOf(item.key)
                is FolderItem -> item.name
                is PageBreak,
                is Gap -> ""
            }
        // Inside an open folder an app can be dragged too: to change the order, or out of the folder.
        if (inFolder != null && item is AppItem)
            DisposableEffect(item.key) { onDispose { Drags.folderCells.remove(item.key) } }
        val shutter = (item as? AppItem)?.let { Store.layout.shutters[it.key] }
        val cover = (item as? FolderItem)?.takeIf { it.cover && it.apps.isNotEmpty() }
        val swipeUp: (() -> Unit)? =
            when {
                shutter != null -> {
                    { Nav.sheet = Sheet.Shutter(item.key, shutter) }
                }
                cover != null -> {
                    { Nav.sheet = Sheet.FolderView(cover.id) }
                }
                else -> null
            }
        // An icon with a count is drawn above its neighbours, so its count isn't hidden under the next icon.
        val count = if (!Phone.dots) 0 else waitingIn(item.keysIn())
        val counted = count > 0
        Column(
            modifier
                // Counted icons above uncounted ones; of two counted, the left one on top.
                .zIndex(if (counted) 1000f - index else 0f)
                // Lit underneath while something dragged would land here (the yellow folder outline shows instead when
                // it would make a folder).
                .then(if (landingOn(item.id) && !folderHere) landing else Modifier)
                .then(
                    if (zone != null)
                        Modifier.onGloballyPositioned {
                            Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot(), spot = spot)
                        }
                    else Modifier
                )
                .then(
                    if (inFolder != null && item is AppItem)
                        Modifier.onGloballyPositioned { Drags.folderCells[item.key] = it.boundsInRoot() }
                    else Modifier
                )
                .holdAndDrag(
                    key = item.id,
                    onTap = { from ->
                        val r = from?.let {
                            android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
                        }
                        when {
                            // Ticking several to move together: a tap ticks or unticks.
                            Pick.on && zone != null -> Pick.flip(item.id)
                            item is AppItem -> {
                                // What a button opens can be a pop-up of its own, so the folder is put away first.
                                val button = isButton(item.key)
                                if (button) onOpened()
                                Apps.open(context, item.key, view, r)
                                if (!button) onOpened()
                            }
                            cover != null -> Apps.open(context, cover.apps[0], view, r)
                            item is FolderItem -> Nav.sheet = Sheet.FolderView(item.id)
                        }
                    },
                    onHold = {
                        Report.note(
                            "held: " + (if (item is FolderItem) "folder " else "app ") + (Where.words(item.id) ?: "")
                        )
                        Nav.sheet =
                            when (item) {
                                is AppItem -> Sheet.AppMenu(item.key, inFolder, fromDrawer)
                                is FolderItem -> Sheet.FolderMenu(item.id)
                                is PageBreak,
                                is Gap -> null
                            }
                    },
                    onDragStart =
                        when {
                            Phone.layoutLocked -> null
                            inFolder != null -> { at: Offset ->
                                Drags.start(item, false, at, inFolder)
                            }
                            else -> { at: Offset ->
                                Drags.start(item, fromDrawer, at)
                            }
                        },
                    onDrag = { Drags.move(it) },
                    onDrop = { Drags.drop() },
                    onSwipeUp = swipeUp,
                )
                .graphicsLayer { alpha = if (dragging) 0.25f else 1f }
                .padding(
                    top = if (fitHeight != null) 2.dp else 4.dp,
                    bottom = if (fitHeight == null) 4.dp else if (lines == 2) 0.dp else 2.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                // Drawn a little larger than the icon without making the cell any bigger, so nothing shifts.
                if (folderHere)
                    Box(
                        Modifier.matchParentSize()
                            .graphicsLayer {
                                scaleX = 1.22f
                                scaleY = 1.22f
                            }
                            .border(2.dp, K.Accent, RoundedCornerShape(size * 0.3f))
                    )
                when (item) {
                    is AppItem -> AppIcon(item.key, size)
                    is FolderItem -> FolderIcon(item, size)
                    is PageBreak,
                    is Gap -> {}
                }
                // On the icon's own corner, only its edge touching it, and not so far up or out that the row above, the
                // dock's edge or the end of its own row cuts it. On a page whose names have two lines the rows are
                // close, so it stands no higher than its own row, clear of the names over it.
                val out = if (place == null) 11.dp else ((place - size) / 2).coerceIn(0.dp, 11.dp)
                val up = if (zone == Zone.HOME && fitHeight != null && lines == 2) 2.dp else 10.dp
                if (count > 0) Badge(count, Modifier.align(Alignment.TopEnd).offset(x = out, y = -up))
                if (fromDrawer && item is AppItem)
                    Apps.byKey[item.key]?.takeIf { Phone.isNew(it) }
                        ?.let {
                            Box(Modifier.align(Alignment.BottomEnd).size(12.dp).ringed(K.KueBlue, 2.dp))
                        }
                // A small bar under icons that hide a pop-up widget or open a folder with a swipe up.
                if (swipeUp != null) {
                    Box(
                        Modifier.align(Alignment.BottomCenter)
                            .offset(y = 4.dp)
                            .size(width = 14.dp, height = 3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White.copy(alpha = 0.9f))
                    )
                }
                if (Pick.on && zone != null) {
                    val ticked = item.id in Pick.ids
                    Box(
                        Modifier.align(Alignment.TopStart)
                            .offset(x = (-6).dp, y = (-6).dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (ticked) K.Accent else K.Page.copy(alpha = 0.8f))
                            .border(2.dp, if (ticked) K.OnAccent else K.Ink, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ticked) KueSettings.Icon(KueSettings.Icons.TICK, 14.dp, K.OnAccent, 2.6f)
                    }
                }
                if (item is AppItem && item.key in Phone.locked) {
                    Box(
                        Modifier.align(Alignment.BottomStart)
                            .offset(x = (-4).dp, y = 4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(K.Page),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(KueSettings.Icons.LOCK, 12.dp, K.Ink)
                    }
                }
            }
            if (labels) {
                Spacer(Modifier.height(if (fitHeight != null) 2.dp else 4.dp))
                val own = if (zone == Zone.HOME) Paint.of(Store.layout.styleFor(Styles.PAGE).text) else null
                Label(label, lines, letters, own, place)
            }
        }
    }

    /** How many are waiting in [keys]. What an app and a button that opens it both tell of counts once. */
    @Composable
    private fun waitingIn(keys: List<String>): Int {
        val told = HashSet<String>()
        var more = 0
        for (k in keys) {
            if (!isButton(k)) Apps.byKey[k]?.pkg?.let { told += it }
            else key(k) { if (k == Voice.READ) more += Functions.waiting(k) else told += Functions.tells(k) }
        }
        return more + told.sumOf { Dots.countOf(it) }
    }

    internal fun countFor(key: String): Int {
        val pkg = Apps.byKey[key]?.pkg ?: return 0
        return Dots.countOf(pkg)
    }

    /**
     * How tall a name of two lines is, in sp, [by] times its usual size: its lines close together, so a row grows no
     * more than it has to.
     */
    internal fun twoSp(by: Float = 1f): Float = 2 * (Phone.labelSp * by + 1f)

    /** The room under those for the tails of their letters, in dp, with letters [by] times as big as usual. */
    internal fun tails(by: Float): Float = 4f + (by - 1f).coerceAtLeast(0f) * 12f

    /**
     * Whether any of [names], beside each other in places [room] wide, is too long for one line, so all of them have
     * two. [row] says which row it is: it is remembered, so the row starts as it was, before the apps' names are read.
     * [by]: how many times their usual size they are.
     */
    @Composable
    internal fun twoLines(row: String, names: List<String>, room: Dp, by: Float = 1f): Boolean {
        val measurer = rememberTextMeasurer(0)
        val density = LocalDensity.current
        val size = Phone.labelSp * by
        val long =
            remember(names, room, density, size) {
                val px = with(density) { (room - 4.dp).toPx() }
                val style = TextStyle(fontFamily = K.Poppins, fontWeight = FontWeight.Normal, fontSize = size.sp)
                names.any {
                    it.length > 3 && measurer.measure(it, style, softWrap = false, maxLines = 1).size.width > px
                }
            }
        if (!Apps.loaded) return long || row in Phone.twoLined
        LaunchedEffect(row, long) { Phone.keepTwoLined(row, long) }
        return long
    }

    /**
     * An icon's name, on one line or two: white with a soft shadow so it reads on any wallpaper, in what its box calls
     * for, or in a colour of its [own]. [by]: how many times its usual size it is; [room]: how wide its place is.
     */
    @Composable
    fun Label(text: String, lines: Int = 2, by: Float = 1f, own: Color? = null, room: Dp? = null) {
        // Every name beside it the same size, and one too long for its place ends in "…". Only for a word that would be
        // split are the letters made smaller, and for a very long one only in a narrow place: it takes a hyphen.
        val two = lines >= 2
        val usual = Phone.labelSp * by
        val whole = if (room == null) emptyList() else text.split(' ').filter { room <= 60.dp || it.length < HYPHENED }
        val word = (whole.map { Styles.wide(it) }.maxOrNull() ?: 0f) * usual * LocalDensity.current.fontScale
        val size = if (word == 0f) usual else usual * ((room!!.value - 5f) / word).coerceIn(0.7f, 1f)
        val boxH = with(LocalDensity.current) { (if (two) twoSp(by) else usual * 1.45f).sp.toDp() }
        // Dark names with no shadow on the light theme.
        val colour = own ?: LocalInks.current?.words ?: if (Phone.light) K.Ink else Color.White
        val lit = colour.luminance() > 0.4f && !Pen.filled
        BasicText(
            text,
            // Two lines are measured at their own height: a hair short of it and the second would go.
            modifier =
                Modifier.fillMaxWidth()
                    .height(boxH)
                    .then(if (two) Modifier.wrapContentHeight(Alignment.Top, unbounded = true) else Modifier)
                    .padding(horizontal = 2.dp),
            style =
                TextStyle(
                    color = colour,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    fontSize = size.sp,
                    lineHeight = (size + if (two) 1 else 2).sp,
                    shadow = if (lit) Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1.5f), 5f) else null,
                    lineHeightStyle =
                        if (two)
                            LineHeightStyle(
                                LineHeightStyle.Alignment.Center,
                                LineHeightStyle.Trim.None,
                            )
                        else null,
                    // Between words; only a word too long for the place itself is split, with a hyphen.
                    hyphens =
                        if (two && text.split(' ').any { it.length >= HYPHENED }) Hyphens.Auto else Hyphens.Unspecified,
                ),
            maxLines = lines.coerceIn(1, 2),
            overflow = TextOverflow.Ellipsis,
        )
    }

    /** How long a word is, in letters, to be split with a hyphen where it is too long for its place. */
    private const val HYPHENED = 10

    /** The dots' colour as chosen (Kue yellow to start with). */
    private fun dotColour(): Color = Paint.of(Phone.dotColour) ?: K.Accent

    /** How many notifications an app has: a number in a small circle, or just a dot. */
    @Composable
    fun Badge(count: Int, modifier: Modifier = Modifier) {
        if (Phone.dotStyle == 1) {
            Box(modifier.size(12.dp).ringed(dotColour(), 1.5.dp))
            return
        }
        // A true circle for 1 to 99; only "99+" is wider.
        Box(
            (if (count > 99) modifier.heightIn(min = 22.dp) else modifier.size(22.dp))
                .ringed(dotColour(), 1.5.dp)
                .then(if (count > 99) Modifier.padding(horizontal = 4.dp) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                if (count > 99) "99+" else count.toString(),
                style =
                    TextStyle(
                        color = if (dotColour().luminance() > 0.2f) K.Dark else Color.White,
                        fontSize = 12.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.Bold,
                    ),
            )
        }
    }

    /** A round spot of [colour] with a ring [wide] in the page's colour laid under it, so none of it shows outside. */
    private fun Modifier.ringed(colour: Color, wide: Dp): Modifier =
        background(K.Page, CircleShape).padding(wide).background(colour, CircleShape)

    /** The widgets on one page, packed left to right: each takes its own share of the width and its own height. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun WidgetArea(slots: List<WidgetSlot>, side: Dp = 0.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = side)) {
            val rowWidthPx = constraints.maxWidth.toFloat()
            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Phone.widgetGapDp.dp)) {
                for (slot in slots) key(slot.widgetId) { WidgetBox(slot, rowWidthPx, Store.layout) }
            }
        }
    }

    /**
     * The dock's buttons and people, up to six to a line, always side by side: more than the line holds and they share
     * it. While one is moved along, the others make way.
     */
    @Composable
    private fun DockButtons(slots: List<WidgetSlot>, side: Dp) {
        val w = Drags.widget
        val order =
            if (
                w == null ||
                    slots.size > DOCK_LINE ||
                    slots.none { it.widgetId == w.widgetId } ||
                    !Drags.inDock(w) ||
                    Drags.folder != null
            )
                slots
            else Drags.inDockAt(w).widgets.filter { it.page == Layout.DOCK_PAGE }
        BoxWithConstraints(
            Modifier.fillMaxWidth().padding(horizontal = side).onGloballyPositioned {
                Drags.dockLine = it.boundsInRoot()
            }
        ) {
            val room = constraints.maxWidth.toFloat()
            val whole = maxWidth.value
            Column(verticalArrangement = Arrangement.spacedBy(Phone.widgetGapDp.dp)) {
                for (line in order.chunked(DOCK_LINE)) Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    // The one being sized is as wide as it is pulled, and the others have the rest.
                    val held = line.firstOrNull { it.widgetId == Nav.resizing }
                    val rest = if (held == null) 1f else ((whole - Sizing.width) / whole).coerceAtLeast(0.01f)
                    val sum = line.filter { it !== held }.sumOf { it.widthPct } / 100f
                    // A hair short of full (three at 33) is full, so both ends are the same way in.
                    val by = if (sum > rest || held == null && sum > 0.955f) rest / sum else 1f
                    // One height along the line, and they follow the one being pulled.
                    val tall = if (held != null) Sizing.height.roundToInt() else line.maxOf { it.heightDp }
                    val wides = line.map { if (it === held) Sizing.width / whole * 100f else it.widthPct * by }
                    // Sized from its right edge, it keeps its left one.
                    val starts = dockPlaces(wides, line.map { it.col })
                    for ((n, slot) in line.withIndex()) key(slot.widgetId) {
                        Box(Modifier.offset(x = (whole * starts[n] / 100f).dp)) {
                            WidgetBox(
                                if (slot === held) slot else slot.copy(heightDp = tall),
                                room,
                                Store.layout,
                                wide = (whole * wides[n] / 100f).dp,
                            )
                        }
                    }
                }
            }
        }
    }

    /** One widget or panel at its chosen size. Held and let go, it can be pulled and pinched to another ([Sizing]). */
    @Composable
    private fun WidgetBox(
        slot: WidgetSlot,
        rowWidthPx: Float,
        layout: Layout,
        at: Modifier? = null,
        cellsW: Dp? = null,
        cellsH: Dp? = null,
        sits: Float = 0f,
        wide: Dp? = null,
    ) {
        val info = remember(slot.widgetId) { Widgets.info(slot.widgetId) }
        val density = LocalDensity.current.density
        // It, or something in it, is being sized.
        val resizing = Sizing.on(slot.widgetId)
        val dragged = Drags.widget?.widgetId == slot.widgetId
        DisposableEffect(slot.widgetId) { onDispose { Drags.widgetCells.remove(slot.widgetId) } }
        // On a home page it fills the places it covers (its size snapped to rows and columns); while being resized it
        // follows the finger. On the feed and in the dock it is as wide and tall as set.
        val onGrid = at != null && cellsW != null && cellsH != null
        if (resizing)
            remember(slot, onGrid, rowWidthPx, sits, Store.layout.inside[slot.widgetId]) {
                Sizing.begin(slot, onGrid, rowWidthPx / density, sits)
            }
        // On a home page a small gap under every widget, so it doesn't sit on the row below.
        val sizing =
            if (onGrid) {
                (if (resizing)
                        at.zIndex(2f).offset(Sizing.left.dp, Sizing.top.dp).size(Sizing.width.dp, Sizing.height.dp)
                    else at.size(cellsW, cellsH))
                    .padding(bottom = GAP_UNDER)
            } else if (resizing) Modifier.width(Sizing.width.dp).height(Sizing.height.dp)
            else if (wide != null) Modifier.width(wide).height(slot.heightDp.dp)
            else
                Modifier.fillMaxWidth(
                        (slot.widthPct / 100f).coerceIn(
                            if (layout.small(slot.widgetId)) 0.1f else 0.25f,
                            1f,
                        )
                    )
                    .height(slot.heightDp.dp)
        // A widget just put on fits itself to what it draws, once it has drawn.
        LaunchedEffect(slot.widgetId, slot.widgetId in Widgets.fitPending) {
            if (slot.widgetId !in Widgets.fitPending || slot.widgetId < 0) return@LaunchedEffect
            delay(1800)
            Widgets.fitPending -= slot.widgetId
            val h = Widgets.contentHeightDp(slot.widgetId) ?: return@LaunchedEffect
            Store.update { it.sizeWidget(slot.widgetId, h + if (onGrid) GAP_UNDER.value.toInt() else 0, slot.widthPct) }
        }
        BoxWithConstraints(
            sizing
                .onGloballyPositioned { Drags.widgetCells[slot.widgetId] = slot.page to it.boundsInRoot() }
                .graphicsLayer { alpha = if (dragged) (if (Drags.shown == null) 0.3f else 0f) else 1f }
                // Every box alike, the dashboard's too, so they keep one line down each side.
                .padding(horizontal = (Phone.widgetGapDp / 2f).dp)
        ) {
            val widthDp = maxWidth.value.toInt()
            if (isPanelWidget(slot.widgetId)) {
                // One of KuePhone's own: held and let go, its frame; held and moved, dragged. With the layout locked, a
                // hold is its menu and nothing else.
                val kind = layout.panelWidgets[slot.widgetId]
                if (kind == null)
                    Box(
                        Modifier.fillMaxSize().pointerInput(slot.widgetId) {
                            detectTapGestures(onLongPress = { Store.update { it.removePanelWidget(slot.widgetId) } })
                        }
                    )
                else if (kind == Panels.BOX) BoxView.Show(slot.widgetId, slot, layout, BoxView.held(slot.widgetId))
                else
                    KueCard.Standalone(
                        kind,
                        widthDp,
                        BoxView.held(slot.widgetId),
                        onContentHeight = { h ->
                            panelNatural[slot.widgetId] = h
                            // Just put on: as tall as what it shows.
                            if (slot.widgetId in Widgets.fitPending && !resizing) {
                                Widgets.fitPending -= slot.widgetId
                                Store.update {
                                    it.sizeWidget(
                                        slot.widgetId,
                                        h +
                                            (if (kind == Panels.TOOLS) 0 else 16) +
                                            if (onGrid) GAP_UNDER.value.toInt() else 0,
                                        slot.widthPct,
                                    )
                                }
                            }
                        },
                        id = slot.widgetId,
                    )
            } else if (info == null) {
                Column(
                    Modifier.fillMaxSize()
                        .surface(K.look, fill = Styles.boxFill())
                        .pointerInput(slot.widgetId) {
                            detectTapGestures(onLongPress = { Nav.sheet = Sheet.WidgetMenu(slot.widgetId) })
                        }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Words("This widget's app is no longer on the phone.", 15)
                    Spacer(Modifier.height(8.dp))
                    Button("Take it off") {
                        Widgets.delete(slot.widgetId)
                        Store.update { it.removeWidget(slot.widgetId) }
                    }
                }
            } else {
                val worn = layout.styleFor(slot.widgetId)
                val boxed = worn.boxed(Wear.BOX, false)
                // Clear of its border, and of its corners when there is a box behind it.
                val room = if (!boxed) 0 else maxOf(worn.wide, 1) + if (worn.fill == Paint.NONE) 0 else 4
                Box(
                    if (!boxed && worn.shape == 0) Modifier.fillMaxSize()
                    else with(Styles) { Modifier.fillMaxSize().dressed(worn, Wear.BOX) }.padding(room.dp)
                ) {
                    WidgetView(
                        slot.widgetId,
                        info,
                        widthDp - room * 2,
                        slot.heightDp - room * 2,
                        drags = !Phone.layoutLocked,
                    ) {
                        if (Phone.layoutLocked) Nav.sheet = Sheet.WidgetMenu(slot.widgetId)
                        else Nav.resizing = slot.widgetId
                    }
                }
            }
            // While an app or folder is being dragged every other app's widget shows its outline and name, so a widget
            // that draws nothing (and so looks like empty space that won't take an icon) can be seen. KuePhone's own
            // panels always show themselves, so they need no name.
            if (Drags.now != null && !resizing && !isPanelWidget(slot.widgetId)) {
                Box(
                    Modifier.fillMaxSize().border(1.dp, K.Accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Words(
                        KueCard.titleOf(slot.widgetId, LocalContext.current),
                        12,
                        K.Accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (Nav.resizing == slot.widgetId) with(Sizing) { Frame() }
        }
    }

    /** [id] as tall as what it shows, the full width. */
    fun fit(id: Int) {
        val slot = Store.layout.widgets.firstOrNull { it.widgetId == id } ?: return
        val g = Store.grid
        val gap = if (slot.page >= 0) GAP_UNDER.value.toInt() else 0
        val h =
            (if (isPanelWidget(id))
                    panelNatural[id]?.let { it + if (Store.layout.panelWidgets[id] == Panels.TOOLS) 0 else 16 }
                else Widgets.contentHeightDp(id))
                ?.let { it + gap } ?: slot.heightDp
        // The other panels on the page make way for it.
        if (g != null && slot.page >= 0 && isPanelWidget(id)) {
            val y = slot.row * g.rowDp + (Store.layout.drawnOn(slot.page, g)[id]?.sits ?: 0f)
            Store.layout.fitPanel(id, slot.page, y, h.toFloat(), 0, g.cols, g, y, sized = true)?.let { made ->
                Store.update { made }
                return
            }
        }
        Store.update { l ->
            l.copy(widgets = l.widgets.map { if (it.widgetId == id && slot.page >= 0) it.copy(col = 0) else it })
                .sizeWidget(id, h, 100)
        }
    }

    /** How tall each Kue panel on its own is by what it shows, in dp, for a reset. */
    private val panelNatural = HashMap<Int, Int>()

    /**
     * An Android widget's own view, told its size. Held still and let go, [onHold] (its menu); held and moved, it is
     * dragged (when [drags]), to another place, page, the feed or the dock.
     */
    @Composable
    fun WidgetView(
        widgetId: Int,
        info: AppWidgetProviderInfo,
        widthDp: Int,
        heightDp: Int,
        drags: Boolean = false,
        onHold: (() -> Unit)?,
    ) {
        AndroidView(
            factory = { ctx ->
                Widgets.host
                    .createView(ctx, widgetId, info)
                    .apply { setPadding(0, 0, 0, 0) }
                    .also { Widgets.views[widgetId] = WeakReference(it) }
            },
            modifier = Modifier.fillMaxSize(),
            update = { v ->
                (v as? KueWidgetView)?.let { k ->
                    k.onHold = onHold
                    k.onDragStart = if (drags) { x, y -> Drags.startWidget(widgetId, Offset(x, y)) } else null
                    k.onDrag = { x, y -> Drags.moveWidget(Offset(x, y)) }
                    k.onDrop = { Drags.dropWidget() }
                }
                val size = "$widthDp x $heightDp"
                if (v.tag != size) {
                    v.tag = size
                    Widgets.tellSize(v, widthDp, heightDp)
                }
            },
        )
    }
}
