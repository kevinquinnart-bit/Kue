// v2026.12.24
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
import kotlinx.coroutines.delay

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
        val top = dockTop - dotsH().toPx()
        val round = 24.dp.toPx()
        val hair = 1.dp.toPx()
        // Its sides and foot are just off the screen.
        val at = Offset(-hair, top)
        val whole = Size(size.width + 2 * hair, size.height + foot + round - top)
        val bend = CornerRadius(round)
        drawRoundRect(Styles.boxFill(), at, whole, bend)
        translate(at.x, at.y) {
            drawRoundRect(KueSettings.glow(K.look), size = whole, cornerRadius = bend)
            drawRoundRect(
                KueSettings.hairline(K.look),
                Offset(hair / 2, hair / 2),
                Size(whole.width - hair, whole.height - hair),
                bend,
                style = Stroke(hair),
            )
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
        val blurNow = Phone.blur && Build.VERSION.SDK_INT >= 31 && (Nav.drawer || Nav.sheet != null || Nav.settings)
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
                val labelRoom = if (Phone.labels) Phone.labelSp * 1.45f * LocalDensity.current.fontScale else 0f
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
                        layout.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE }
                    } == true
                LaunchedEffect(grid, waits) {
                    if (waits && Store.grid != null) return@LaunchedEffect
                    // The dock and the page change height one after the other: only where they settle counts, or an app
                    // in the last row would be moved for a height that is never seen.
                    if (Store.grid != null) repeat(2) { withFrameNanos {} }
                    val before = Store.layout
                    Store.grid = grid
                    Store.update { it }
                    Pages.refitted(before)
                }
                pageCount = layout.pageCount
                rowDp = rowH.value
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
                        turnTo(target)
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
                            for (i in 0 until total) {
                                val on = i == pager.currentPage
                                // Flat: the page showing is a short bar, and the home page's dot is blue when it isn't.
                                val colour =
                                    if (on) K.Accent else if (i == home) K.KueBlue else K.Ink.copy(alpha = 0.4f)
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
            Dock(layout.dock)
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
            if (Nav.resizing != null || KueCard.editing != null) return@awaitEachGesture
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
     * The card runs the first page with its apps, so the first page keeps no row for the search bar. That doesn't
     * depend on the Search panel: with a row kept when it is off, the full-page card wouldn't fit and would go to
     * page 2.
     */
    val cardOnFirst: Boolean
        get() =
            Phone.homeSearchBar &&
                Phone.cardApps &&
                Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page == 0 }

    /**
     * The search bar chosen in Settings has a row of its own on the first page: not with the card running that page,
     * nor with the bar of Search, Camera and Settings on it, or there would be two.
     */
    private val searchRow: Boolean
        get() =
            Phone.homeSearchBar &&
                !cardOnFirst &&
                Store.layout.widgets.none { it.page == 0 && Store.layout.panelWidgets[it.widgetId] == Panels.TOOLS }

    /** Search shows in the card: the card runs the first page and its Search panel is on. */
    val searchInCard: Boolean
        get() = cardOnFirst && Panels.TOOLS in Store.layout.panels

    /** The search bar (page 1, or inside the Kue card): opens search in All apps. */
    @Composable
    fun SearchBar(barH: Dp = 48.dp, inCard: Boolean = false) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = (Phone.widgetGapDp / 2f).dp, vertical = 6.dp)
                .height(barH)
                // Inside the Kue card it is a shade lighter than the card, so it reads as the place to type.
                .surface(
                    K.look,
                    RoundedCornerShape(24.dp),
                    if (inCard) K.Raised.copy(alpha = 0.7f) else Styles.boxFill(),
                )
                .clickable(role = Role.Button, onClickLabel = "Search") {
                    Drawer.searchFirst = true
                    Nav.drawer = true
                }
                .padding(start = 16.dp, end = if (inCard) 4.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
            Text(
                "Search apps, contacts and the web",
                color = K.Soft,
                fontSize = 13.sp,
                fontFamily = K.Poppins,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            // In the card: the camera at the end, its own tap.
            if (inCard)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(
                        role = Role.Button,
                        onClickLabel = "Camera",
                    ) {
                        KueCard.openCamera(context)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(KueCard.CAMERA, 28.dp, K.Ink, 2f)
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
        val kept = Store.layout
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
            val onPage = layout.widgets.filter { it.page == p && it.row >= 0 }.sortedBy { it.row }
            val drawn = layout.drawnOn(p, g, rowH.value)
            for (w in onPage) key("w" + w.widgetId) {
                val (rs, cs) = w.spanOn(g, p)
                val d = drawn[w.widgetId] ?: Drawn(0f, rowH.value * rs)
                WidgetBox(
                    w,
                    widthPx,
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

    /** Where the widget or panel being dragged would go if let go now, drawn on the page. */
    @Composable
    private fun Landing(p: Int, rowH: Dp, cellW: Dp) {
        val w = Drags.widget ?: return
        if (p != Nav.page) return
        // Worked out only as it passes from one place to the next.
        val to by remember(w, p) { derivedStateOf { Drags.aim(w) } }
        val drop = remember(w, to, Store.layout) { to?.let { Drags.landing(w, it.first) } } ?: return
        val whole = drop.whole
        val put = whole?.widgets?.firstOrNull { it.widgetId == drop.id }
        val grid = Store.grid
        if (whole != null && put != null && grid != null) {
            val d = whole.drawnOn(p, grid, rowH.value)[drop.id] ?: return
            Box(
                Modifier.zIndex(1f)
                    .offset(x = cellW * put.col, y = rowH * put.row + d.sits.dp)
                    .size(cellW * put.spanOn(grid, p).second, d.tall.dp)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(K.Accent.copy(alpha = 0.16f))
                    .border(2.dp, K.Accent.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            )
            return
        }
        val land = drop.land ?: return
        val tall =
            if (w.pull == null && isPanelWidget(w.widgetId))
                Store.layout.widgets
                    .firstOrNull { it.widgetId == w.widgetId }
                    ?.heightDp
                    ?.dp
                    ?.coerceAtMost(rowH * land.rows)
            else null
        Box(
            Modifier.zIndex(1f)
                .offset(x = cellW * land.spot.col, y = rowH * land.spot.row + drop.down.dp)
                .size(cellW * land.cols, tall ?: (rowH * land.rows))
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
                    if (d == null || d.item.id == id || KueCard.moving != null && Drags.cells[id] == null) false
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
        // The dock's strip: Kue dark blue to start with; clear; or the wallpaper's own colour.
        val strip =
            when (Phone.dockStyle) {
                1,
                3 -> Color.Transparent
                2 ->
                    if (Phone.wallColour != 0L) Color(Phone.wallColour.toInt()).copy(alpha = 0.75f)
                    else K.Page.copy(alpha = Phone.panelAlpha)
                // A box like those on the page; darker with boxes of its own in it, so they stand out.
                else ->
                    if (Store.layout.widgets.none { it.page == Layout.DOCK_PAGE }) Styles.boxFill()
                    else K.Page.copy(alpha = Phone.panelAlpha)
            }
        val across = Phone.dockColumns
        val iconDp = Phone.dockIconDp
        val hidesRow = hidesRowOf()
        // While something is dragged to the dock, both rows show so an app can be dropped into either.
        val dockWidgets = Store.layout.widgets.filter { it.page == Layout.DOCK_PAGE }
        // The strip's own edge is the same way in from the boxes in it all round, and its corners bend with theirs.
        val framed = (Phone.dockStyle == 0 || Phone.dockStyle == 2) && dockWidgets.isNotEmpty()
        val gap = Phone.widgetGapDp / 2f
        val room = if (framed) maxOf(if (pulls) 7f else 4f, gap) else 1f
        val side = (if (framed) room - gap else 0f).dp
        // Its own edges, or its boxes', on the same line down each side as the boxes on the page.
        val edge = (Phone.sideDp + if (Phone.dockStyle == 0 || Phone.dockStyle == 2) gap else 0f).dp
        val shape =
            if (!framed) RoundedCornerShape(24.dp)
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
                        if (Phone.dockStyle == 1 || Phone.dockStyle == 3) Modifier
                        else
                            Modifier.background(KueSettings.glow(K.look), shape)
                                .border(1.dp, KueSettings.hairline(K.look), shape)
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
                    .onGloballyPositioned { Drags.dockArea = it.boundsInRoot() }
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
     * lines its name has, the same as those beside it (0: as many as there is room for). [place]: how wide its place
     * is, which its count keeps to.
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
    ) {
        val context = LocalContext.current
        val view = LocalView.current
        // In a cell of fixed height (a set number of rows): the name gets one line and the icon shrinks if it must, so
        // the name always shows in full height.
        val fontScale = LocalDensity.current.fontScale
        val oneLine = Phone.labelSp * 1.45f * fontScale
        val twoLines = twoSp() * fontScale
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
                    if (d != null && zone == null && inFolder == null && !fromDrawer && KueCard.into == item.id) true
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
        val counted = Phone.dots && item.keysIn().any { countFor(it) > 0 }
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
                                Apps.open(context, item.key, view, r)
                                onOpened()
                            }
                            cover != null -> Apps.open(context, cover.apps[0], view, r)
                            item is FolderItem -> Nav.sheet = Sheet.FolderView(item.id)
                        }
                    },
                    onHold = {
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
                val count = if (!Phone.dots) 0 else item.keysIn().sumOf { countFor(it) }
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
                            .border(2.dp, if (ticked) K.Dark else K.Ink, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ticked) KueSettings.Icon(KueSettings.Icons.TICK, 14.dp, K.Dark, 2.6f)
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
                Label(label, lines)
            }
        }
    }

    internal fun countFor(key: String): Int {
        val pkg = Apps.byKey[key]?.pkg ?: return 0
        return Dots.countOf(pkg)
    }

    /** How tall a name of two lines is, in sp: its lines close together, so a row grows no more than it has to. */
    internal fun twoSp(): Int = 2 * (Phone.labelSp + 1)

    /**
     * Whether any of [names], beside each other in places [room] wide, is too long for one line, so all of them have
     * two. [row] says which row it is: it is remembered, so the row starts as it was, before the apps' names are read.
     */
    @Composable
    internal fun twoLines(row: String, names: List<String>, room: Dp): Boolean {
        val measurer = rememberTextMeasurer(0)
        val density = LocalDensity.current
        val size = Phone.labelSp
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

    /** An icon's name: white with a soft shadow so it reads on any wallpaper, on one line or two. */
    @Composable
    fun Label(text: String, lines: Int = 2) {
        // Every name the same size: the size chosen in Settings, and a name too long for its place ends in "…".
        val two = lines >= 2
        val boxH = with(LocalDensity.current) { (if (two) twoSp().toFloat() else Phone.labelSp * 1.45f).sp.toDp() }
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
                    // Dark names with no shadow on the light theme.
                    color = if (Phone.light) K.Ink else Color.White,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    fontSize = Phone.labelSp.sp,
                    lineHeight = (Phone.labelSp + if (two) 1 else 2).sp,
                    shadow = if (Phone.light) null else Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1.5f), 5f),
                    lineHeightStyle =
                        if (two)
                            LineHeightStyle(
                                LineHeightStyle.Alignment.Center,
                                LineHeightStyle.Trim.None,
                            )
                        else null,
                    // Between words; only a word too long for the place itself is split, with a hyphen.
                    hyphens = if (two && text.split(' ').any { it.length >= 10 }) Hyphens.Auto else Hyphens.Unspecified,
                ),
            maxLines = lines.coerceIn(1, 2),
            overflow = TextOverflow.Ellipsis,
        )
    }

    /** The dots' colour as chosen (Kue yellow to start with). */
    private fun dotColour(): Color = Color(Phone.DOT_COLOURS[Phone.dotColour].toInt())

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
                    TextStyle(color = K.Dark, fontSize = 12.sp, fontFamily = K.Poppins, fontWeight = FontWeight.Bold),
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
                for (slot in slots) key(slot.widgetId) { WidgetBox(slot, rowWidthPx) }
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
            if (w == null || slots.size > DOCK_LINE || slots.none { it.widgetId == w.widgetId } || !Drags.inDock(w))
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
                                wide = (whole * wides[n] / 100f).dp,
                            )
                        }
                    }
                }
            }
        }
    }

    /** Widget or panel [id] was held: its size handles, or, with the layout locked, its menu. */
    private fun held(id: Int) {
        if (Phone.layoutLocked) Nav.sheet = Sheet.WidgetMenu(id) else Nav.resizing = id
    }

    /** One widget or panel at its chosen size. Held and let go, it can be pulled and pinched to another ([Sizing]). */
    @Composable
    private fun WidgetBox(
        slot: WidgetSlot,
        rowWidthPx: Float,
        at: Modifier? = null,
        cellsW: Dp? = null,
        cellsH: Dp? = null,
        sits: Float = 0f,
        wide: Dp? = null,
    ) {
        val info = remember(slot.widgetId) { Widgets.info(slot.widgetId) }
        val density = LocalDensity.current.density
        val resizing = Nav.resizing == slot.widgetId
        val dragged = Drags.widget?.widgetId == slot.widgetId
        DisposableEffect(slot.widgetId) { onDispose { Drags.widgetCells.remove(slot.widgetId) } }
        // On a home page it fills the places it covers (its size snapped to rows and columns); while being resized it
        // follows the finger. On the feed and in the dock it is as wide and tall as set.
        val onGrid = at != null && cellsW != null && cellsH != null
        if (resizing)
            remember(slot, onGrid, rowWidthPx, sits) { Sizing.begin(slot, onGrid, rowWidthPx / density, sits) }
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
                            if (Store.layout.panelWidgets[slot.widgetId] in Panels.BUTTONS) 0.1f else 0.25f,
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
                .graphicsLayer { alpha = if (dragged) 0.3f else 1f }
                // Every box alike, the dashboard's too, so they keep one line down each side.
                .padding(horizontal = (Phone.widgetGapDp / 2f).dp)
        ) {
            val widthDp = maxWidth.value.toInt()
            if (slot.widgetId == KueCard.ID) {
                // KuePhone's own card: held still for its menu, held and moved to drag it, like any widget. With apps
                // in
                // it, it fills its page from the top row down (the apps that were on the page go into its rows once).
                val g = Store.grid
                val fill = Phone.cardApps && onGrid && slot.page >= 0 && g != null
                if (fill)
                    LaunchedEffect(
                        slot.page,
                        slot.row,
                        slot.heightDp,
                        g,
                        KueCard.fillPending,
                        KueCard.homePending,
                        Store.layout.widgets,
                    ) {
                        // The whole page, or what the other panels on it leave.
                        val room = Store.layout.cardRoom(g)
                        val top = room.first
                        val full = ((room.last - room.first + 1) * g.rowDp).toInt() - 2
                        if (KueCard.homePending) {
                            // Once: back to the first page with that page's apps in it (see Layout.cardHome).
                            KueCard.homePending = false
                            KueCard.fillPending = false
                            // The page it leaves goes, if nothing else is on it.
                            val from = slot.page
                            Store.update { l ->
                                l.cardHome(g).let { m ->
                                    if (from > 0 && m.pageIsEmpty(from)) m.removePageAt(from, g) else m
                                }
                            }
                            return@LaunchedEffect
                        }
                        if (KueCard.fillPending) {
                            KueCard.fillPending = false
                            Store.update { it.fillCard(slot.page) }
                        }
                        if (slot.row != top || slot.col != 0 || abs(slot.heightDp - full) > 2 || slot.widthPct != 100) {
                            Store.update {
                                it.sizeWidget(slot.widgetId, full, 100)
                                    .placeWidgetAt(slot.widgetId, Spot(slot.page, top, 0), g)
                            }
                        }
                    }
                KueCard.Card(
                    maxWidth.value,
                    maxHeight.value,
                    fill = fill,
                    onContentHeight = { h ->
                        // Always as tall as what it shows (plus the gap under it on a home page).
                        val want = h + if (onGrid) GAP_UNDER.value.toInt() else 0
                        if (!resizing && abs(want - slot.heightDp) > 2)
                            Store.update { it.sizeWidget(slot.widgetId, want, slot.widthPct) }
                    },
                    holdModifier =
                        Modifier.holdAndDrag(
                            key = "card" + slot.widgetId,
                            onTap = {},
                            // Held on a panel, or by it in its box: that panel is sized by hand on the card, or, with
                            // the layout locked, has its own menu; away from them all, the card's menu. While a panel
                            // is being sized the card doesn't move.
                            onHold = {
                                val p = KueCard.heldPanel()
                                when {
                                    Phone.layoutLocked ->
                                        Nav.sheet =
                                            if (p != null) Sheet.PanelMenu(p) else Sheet.WidgetMenu(slot.widgetId)
                                    // A dashboard with one panel in it is just that panel: no box in a box.
                                    Store.layout.panels.size == 1 && !Phone.cardApps -> {
                                        Store.update { it.freePanel(it.panels.first()) }
                                        Nav.resizing = Store.layout.panelWidgets.keys.minOrNull()
                                    }
                                    p != null -> KueCard.editing = p
                                    KueCard.editing != null -> KueCard.editing = null
                                    else -> Nav.sheet = Sheet.WidgetMenu(slot.widgetId)
                                }
                            },
                            onDragStart =
                                if (Phone.layoutLocked || KueCard.editing != null) null
                                else
                                    { at ->
                                        // The panel under the finger comes out of the dashboard. Held between panels,
                                        // the dashboard itself moves; one that runs its page with apps in it has no
                                        // room there to be held by, and moves from its menu.
                                        val p = if (Phone.cardApps) KueCard.heldPanel() else KueCard.pressedPanel
                                        if (p != null) Drags.startWidget(slot.widgetId, at, p, KueCard.boxOf(p))
                                        else Drags.startWidget(slot.widgetId, at)
                                    },
                            onDrag = { Drags.moveWidget(it) },
                            onDrop = { Drags.dropWidget() },
                        ),
                )
            } else if (isPanelWidget(slot.widgetId)) {
                // A Kue panel on its own: held and let go, its size handles; held and moved, dragged. With the layout
                // locked, a hold is its menu and nothing else.
                val kind = Store.layout.panelWidgets[slot.widgetId]
                if (kind == null)
                    Box(
                        Modifier.fillMaxSize().pointerInput(slot.widgetId) {
                            detectTapGestures(onLongPress = { Store.update { it.removePanelWidget(slot.widgetId) } })
                        }
                    )
                else
                    KueCard.Standalone(
                        kind,
                        widthDp,
                        Modifier.holdAndDrag(
                            key = "panel" + slot.widgetId,
                            onTap = {},
                            onHold = { held(slot.widgetId) },
                            onDragStart =
                                if (Phone.layoutLocked) null
                                else
                                    { at ->
                                        val b = Drags.widgetCells[slot.widgetId]?.second
                                        // The bar of three: the button under the finger comes out of it.
                                        if (kind == Panels.TOOLS && b != null) {
                                            val end = KueCard.BAR_END * density
                                            val lines =
                                                if (Phone.searchBar)
                                                    listOf(b.left, b.right - 2 * end, b.right - end, b.right)
                                                else (0..3).map { b.left + b.width * it / 3 }
                                            val n = if (at.x >= lines[2]) 2 else if (at.x >= lines[1]) 1 else 0
                                            Drags.startWidget(
                                                slot.widgetId,
                                                at,
                                                listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS)[n],
                                                Rect(
                                                    lines[n],
                                                    b.top,
                                                    lines[n + 1],
                                                    b.bottom,
                                                ),
                                            )
                                        } else Drags.startWidget(slot.widgetId, at)
                                    },
                            onDrag = { Drags.moveWidget(it) },
                            onDrop = { Drags.dropWidget() },
                        ),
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
                WidgetView(slot.widgetId, info, widthDp, slot.heightDp, drags = !Phone.layoutLocked) {
                    held(slot.widgetId)
                }
            }
            // While an app or folder is being dragged every other app's widget shows its outline and name, so a widget
            // that draws nothing (and so looks like empty space that won't take an icon) can be seen. KuePhone's own
            // panels always show themselves, so they need no name.
            if (Drags.now != null && !resizing && slot.widgetId != KueCard.ID && !isPanelWidget(slot.widgetId)) {
                Box(
                    Modifier.fillMaxSize().border(1.dp, K.Accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Words(
                        KueCard.widgetName(slot.widgetId, LocalContext.current),
                        12,
                        K.Accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (resizing) with(Sizing) { Frame() }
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

    /** One word over a widget being sized; [main] is yellow. */
    @Composable
    fun SizeWord(text: String, main: Boolean = false, onTap: () -> Unit) {
        Box(
            Modifier.heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onTap)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                color = if (main) K.Accent else K.Ink,
                fontSize = 15.sp,
                fontFamily = K.Poppins,
                fontWeight = if (main) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
            )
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
