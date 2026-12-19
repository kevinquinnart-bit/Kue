package art.kquinn.kuephone

import android.os.Build
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The home screen (v47, 19 December 2026: sizing has a reset, a tick for Done, and ends with a tap outside; v46, 19 December 2026: Kue panels on a page on their own, held for their size handles; v45, 19 December 2026: holding a panel sizes it by hand on the card; v44, 19 December 2026: holding a panel opens that panel's menu; the first page keeps no row for the
 * search bar while the card runs it, Search panel on or off, so the card can't be pushed to page 2; the page the card leaves
 * when it goes back to page 1 goes if it is empty; v43, 19 December 2026: Search in the card goes with its own panel; v42, 18 December 2026: a folder in the card's rows is outlined when it would take the app; v41, 18 December 2026: no landing mark in the card's rows while they make room; v40, 16 December 2026, 23:19: an icon being dragged stays alive when its row slides away under it; the dock's
 * second row opens only for a drag going down to it, so nothing jumps up under the finger; pages don't
 * turn while the finger is over the card's rows; v39, 13 December 2026, 18:56: badges no longer cut off: a little less far out, and the dock no longer
 * trims what sticks up over its edge; v38, 13 December 2026, 17:08: the dock slimmer, its page dots and house smaller and closer; v37, 13 December 2026, 16:04: the count badge sits off the icon's corner, not over the icon; v36, 12 December 2026, 23:24: while dragging, the place under the finger lights up in Kue blue; v35, 12 December 2026, 23:10: the count badge a true circle sitting out on the icon's top-right corner; v34, 12 December 2026: the dock's edge matches the Kue card's panels; v33, 12 December 2026: an app held over another shows a yellow folder outline before it is let go; v32, 12 December 2026: the search bar has a thin Kue-blue edge; v31, 12 December 2026: the page overview (pinch in) and a chosen home page; v30, 12 December 2026: the search bar in the card carries the camera; v29, 12 December 2026: the search bar goes inside the Kue card when the card is on page 1; v28, 12 December 2026: columns fit card-size icons too; player strip swipes away and its arrows
 * only show when the playing app can use them. v27: page icons the size of the Kue card's; dock band shallower. v26: the Kue card runs edge to edge; search bar nearly full width. v25: no edge lines on the search bar, player strip and banner. v24: search bar at the foot; each page turned while dragging is logged). Every page is one grid; each app, folder and widget keeps its own page, row
 * and column, as in Microsoft Launcher (Kevin: "Yes rebuild"; see Places.kt). Pages (swipe left and right), page dots, a playing-now strip, and the dock along the bottom. Swipe up, swipe down, double
 * tap and the Home button do what is chosen in Settings › KuePhone › Gestures; hold an empty spot for widgets,
 * wallpaper, sorting and settings.
 */
object Home {
    /** How tall one icon with its name is, and the room between rows. */
    private fun cellHeight(): Dp = (8 + Phone.iconDp + if (Phone.labels) 34 else 0).dp
    private val ROW_GAP: Dp get() = Phone.rowGapDp.dp

    /** One row's height (dp) and the number of home pages, as last drawn. */
    var rowDp: Float = 0f
        private set
    var pageCount: Int = 1
        private set
    /** The room under a widget on a home page, before the row below. */
    private val GAP_UNDER = 8.dp

    /** The lighter band behind the dots line and the dock, edge to edge (dock look 3). */
    val band: Color get() = K.Ink.copy(alpha = 0.08f)

    /** The one flat line above the dock: page dots and the All apps bar side by side (Kevin: "make flat"). */
    private val DOTS = 14.dp

    @Composable
    fun Screen() {
        val context = LocalContext.current
        val layout = Store.layout
        val far = with(LocalDensity.current) { 80.dp.toPx() }
        val pinch = with(LocalDensity.current) { 60.dp.toPx() }
        val slop = with(LocalDensity.current) { 12.dp.toPx() }
        // Blur what is behind All apps, menus and settings (Android 12 and newer).
        val blurNow = Phone.blur && Build.VERSION.SDK_INT >= 31 && (Nav.drawer || Nav.sheet != null || Nav.settings)
        Column(Modifier.fillMaxSize().then(if (blurNow) Modifier.blur(18.dp) else Modifier).then(if (Phone.statusBar) Modifier.systemBarsPadding() else Modifier.navigationBarsPadding())) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth()
                    .onGloballyPositioned { Drags.homeArea = it.boundsInRoot() }
                    // Two fingers (swipe up or down, pinch in or out) and double tap then swipe, as in Microsoft Launcher.
                    .pointerInput(Unit) { multiGestures(context, far, pinch, slop) }
                    // Swipe up and swipe down anywhere on the page (not when the pages themselves go up and down).
                    .then(
                        if (Phone.verticalPages) Modifier else Modifier.pointerInput(Unit) {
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
                            ) { change, amount -> change.consume(); pulled += amount }
                        },
                    ),
            ) {
                // Columns too: as many as icons the size of the Kue card's fit across, at most the number chosen (Kevin,
                // 12 December 2026: "folders gone tiny again" - nine columns squeezed every icon to its column's width).
                val side0 = if (Phone.padding) 10.dp else 0.dp
                val columns = minOf(Phone.columns, ((maxWidth - side0 * 2) / (KueCard.iconDp + 8).dp).toInt()).coerceAtLeast(3)
                val banner = !Nav.isHome && !Phone.homeBannerAway
                val pageH = maxHeight - DOTS
                val side = if (Phone.padding) 10.dp else 0.dp
                // Every page is one grid of rows by columns (the rows share the page's height). On the first page the
                // search bar, and the "make KuePhone your home screen" banner, each take the top row.
                val gridH = pageH - 16.dp
                // Icons on the pages the same size as the Kue card's (Kevin, 11 December 2026: "should be same size as home
                // icons"): a page holds the rows chosen, or fewer when that many can't fit icons of that size.
                val labelRoom = if (Phone.labels) Phone.labelSp * 1.45f * LocalDensity.current.fontScale else 0f
                val fitRows = (gridH / (KueCard.iconDp + 7f + labelRoom).dp).toInt().coerceAtLeast(3)
                val rows = if (Phone.rows > 0) minOf(Phone.rows, fitRows) else (gridH / (cellHeight() + ROW_GAP)).toInt().coerceAtLeast(3)
                val rowH = gridH / rows
                val cellW = (maxWidth - side * 2) / columns
                // With the Kue card on page 1 the search bar is inside the card, at its foot, so no row of its own.
                val inCard = cardOnFirst
                val foot = Phone.homeSearchBar && Phone.searchAtBottom && !inCard
                val grid = GridSize(rows, columns, (if (Phone.homeSearchBar && !foot && !inCard) 1 else 0) + (if (banner) 1 else 0), rowH.value, if (foot) 1 else 0)
                LaunchedEffect(grid) {
                    Store.grid = grid
                    Store.update { it }
                }
                pageCount = layout.pageCount
                rowDp = rowH.value
                // The feed, when on, is the first page; home page n is then pager page n + 1.
                val feed = if (Phone.feedOn) 1 else 0
                val total = layout.pageCount + feed
                // The home page: the first to start, or the one chosen in the page overview.
                val home = feed + Phone.homePage.coerceIn(0, (layout.pageCount - 1).coerceAtLeast(0))
                val pager = rememberPagerState(initialPage = home) { total }
                // Reduce motion: pages jump rather than slide.
                suspend fun turnTo(n: Int) { if (Phone.reduceMotion) pager.scrollToPage(n) else pager.animateScrollToPage(n) }
                LaunchedEffect(Nav.homePresses) { if (Nav.homePresses > 0) turnTo(home) }
                LaunchedEffect(Nav.goToPage, total) {
                    val want = Nav.goToPage ?: return@LaunchedEffect
                    val target = if (want < 0) 0 else want + feed
                    if (target < total) { turnTo(target); Nav.goToPage = null }
                }
                LaunchedEffect(pager.currentPage, feed) {
                    Nav.page = (pager.currentPage - feed).coerceAtLeast(0)
                    Nav.onFeed = feed == 1 && pager.currentPage == 0
                }
                // While an icon is dragged to an edge, the pages turn; past the last page, a new one is made.
                val widthPx = constraints.maxWidth.toFloat()
                val heightPx = constraints.maxHeight.toFloat()
                // Kevin's report, 10 December 2026: every drag meant for page 1 was let go on page 2 (the 28 dp edge was too
                // thin to hit); then with a wide edge, icons dragged to the right-hand column "run to next page". Now the
                // page turns only when the finger rests in the outer twelfth of the screen (at least 36 dp) for half a second.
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
                        // Over the card's rows the row slides instead, so the first and last places can be reached (Kevin, 16
                        // December 2026, 23:19: dragged to the last place, the page turned and it was never put there).
                        val inRows = Drags.now?.let { Drags.overCardRows(it.at) } == true
                        val atEdge = !inRows && (pos < edge || pos > size - edge)
                        val now = System.currentTimeMillis()
                        if (!atEdge) since = 0L else if (since == 0L) since = now
                        if (!atEdge || now - since < 500) { delay(60); continue }
                        since = 0L
                        when {
                            // A widget may go onto the feed too; apps and folders stop at the first home page.
                            pos < edge && p > (if (widgetDrag) 0 else feed) -> {
                                Report.note("drag: page turned back to " + (p - feed) + " (finger at the left edge)")
                                pager.animateScrollToPage(p - 1); delay(650)
                            }
                            pos > size - edge && p < count - 1 -> {
                                Report.note("drag: page turned on to " + (p + 2 - feed) + " (finger at the right edge)")
                                pager.animateScrollToPage(p + 1); delay(650)
                            }
                            pos > size - edge && p == count - 1 && !Phone.layoutLocked -> {
                                Store.update { it.newPage() }
                                Nav.goToPage = p + 1 - feed
                                delay(900)
                            }
                            else -> delay(80)
                        }
                    }
                }
                val pageContent: @Composable (Int) -> Unit = { pi -> Box(Modifier.fillMaxSize()) {
                    if (feed == 1 && pi == 0) Feed.Page() else {
                        val p = pi - feed
                        Column(
                            Modifier.fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = { Actions.run(context, "double") },
                                        onLongPress = { Nav.sheet = Sheet.HomeMenu },
                                    )
                                }
                                .padding(top = 8.dp, start = side, end = side),
                        ) {
                            HomePage(p, grid, rowH, cellW, banner)
                        }
                    }
                    // In the overview a tap on a page goes to it; nothing on it opens.
                    if (Nav.overview) Box(
                        Modifier.matchParentSize().pointerInput(pi) {
                            detectTapGestures(onTap = { Nav.overview = false })
                        },
                    )
                } }
                Column(Modifier.fillMaxSize()) {
                    // The page overview (pinch in; Kevin's Microsoft Launcher screenshots, 12 December 2026): the pages drawn
                    // smaller with a white frame, the page's own controls above and the screen's below. The pages keep their
                    // full size underneath, so nothing on them moves.
                    androidx.activity.compose.BackHandler(enabled = Nav.overview) { Nav.overview = false }
                    val small by androidx.compose.animation.core.animateFloatAsState(if (Nav.overview) 0.64f else 1f, label = "overview")
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val frame = Modifier.fillMaxSize().graphicsLayer { scaleX = small; scaleY = small }
                            .then(if (Nav.overview) Modifier.border(3.dp, K.Ink, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)) else Modifier)
                        // Every page stays ready, so an icon dragged across pages keeps its place.
                        if (Phone.verticalPages) {
                            VerticalPager(state = pager, modifier = frame, beyondViewportPageCount = total, key = { it }) { pageContent(it) }
                        } else {
                            HorizontalPager(state = pager, modifier = frame, beyondViewportPageCount = total, key = { it }) { pageContent(it) }
                        }
                        if (Nav.overview) Overview(pager.currentPage - feed, Modifier.matchParentSize())
                    }
                    // One flat line of page dots: the feed's a small square, the first home page a little house (Kevin's
                    // screenshot, 10 December 2026: "home icon"; the yellow All apps bar beside them: "remove"). Tap it: All apps.
                    Row(
                        Modifier.fillMaxWidth().then(if (Phone.dockStyle == 3) Modifier.background(band) else Modifier).height(DOTS)
                            .clickable(role = Role.Button, onClickLabel = "All apps") { Nav.drawer = true },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (Phone.pageDots && total > 1) {
                            for (i in 0 until total) {
                                val on = i == pager.currentPage
                                val colour = if (on) K.Accent else K.Ink.copy(alpha = 0.5f)
                                // Bigger (Kevin, 10 December 2026: "Page dots and home too small").
                                // Smaller, so the dock is less tall (Kevin, 13 December 2026, 17:08).
                                if (i == home) Box(Modifier.padding(horizontal = 4.dp)) { KueSettings.Icon(KueSettings.Icons.HUB, if (on) 14.dp else 12.dp, colour, 2.4f) }
                                else {
                                    val shape = if (feed == 1 && i == 0) RoundedCornerShape(3.dp) else CircleShape
                                    Box(Modifier.padding(horizontal = 4.dp).size(if (on) 8.dp else 6.dp).clip(shape).background(colour))
                                }
                            }
                        }
                    }
                }
            }
            if (Media.stripShowing) MediaStrip()
            Dock(layout.dock)
        }
    }

    /**
     * Two-finger swipes, pinches, and double tap then swipe. Watches every touch before the page does; only takes the
     * touch (so the page doesn't move) once two fingers are down, or once a double tap turns into a swipe.
     */
    private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.multiGestures(context: android.content.Context, far: Float, pinch: Float, slop: Float) {
        var lastTap = 0L
        var lastTapAt = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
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
                    val c = Offset(pressed.map { it.position.x }.average().toFloat(), pressed.map { it.position.y }.average().toFloat())
                    val sp = pressed.map { (it.position - c).getDistance() }.average().toFloat()
                    if (startMid == null) { startMid = c; startSpan = sp }
                    mid = c
                    span = sp
                    ev.changes.forEach { it.consume() }
                } else if (most == 1) {
                    val first = pressed.firstOrNull { it.id == down.id } ?: pressed[0]
                    moved = first.position - down.position
                    if (doubleTap && kotlin.math.abs(moved.y) > slop) ev.changes.forEach { it.consume() }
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
                doubleTap && kotlin.math.abs(moved.y) > far * 0.6f -> {
                    lastTap = 0
                    Actions.run(context, if (moved.y < 0) "dtap_up" else "dtap_down")
                }
                ended - started < 300 && moved.getDistance() < slop -> { lastTap = ended; lastTapAt = down.position }
                else -> lastTap = 0
            }
        }
    }

    /**
     * The page overview's controls (Kevin's Microsoft Launcher screenshots, 12 December 2026). Above the page: "Home page"
     * when it is the home page, otherwise the house to make it so; the bin to take the page away. Below: Add widgets, Change
     * wallpaper, Add page and Settings. Icons and words, no boxes.
     */
    @Composable
    private fun Overview(p: Int, modifier: Modifier) {
        val context = LocalContext.current
        Column(modifier) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 24.dp, end = 24.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (p >= 0) {
                    if (p == Phone.homePage.coerceAtMost(Store.layout.pageCount - 1)) {
                        KueSettings.Icon(KueSettings.Icons.HUB, 24.dp, K.Accent, 2.2f)
                        Spacer(Modifier.width(10.dp))
                        Words("Home page", 17, K.Ink, bold = true)
                    } else OverviewAction(KueSettings.Icons.HUB, "Make this the home page") {
                        Phone.chooseHomePage(p)
                        Ui.say("Page " + (p + 1) + " is now the home page")
                    }
                    Spacer(Modifier.weight(1f))
                    if (Store.layout.pageCount > 1 && !Phone.layoutLocked) OverviewAction(PhoneIcons.CLEAR, "Remove page") {
                        val g = Store.grid
                        if (g != null) Store.update { it.removePageAt(p, g) }
                        if (Phone.homePage >= p && Phone.homePage > 0) Phone.chooseHomePage(Phone.homePage - 1)
                        Nav.goToPage = (p - 1).coerceAtLeast(0)
                        Ui.say("Page removed. Anything on it moved to the page before.")
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                OverviewAction(PhoneIcons.WIDGET, "Add widgets") { Nav.overview = false; Nav.sheet = Sheet.WidgetPicker }
                OverviewAction(PhoneIcons.WALLPAPER, "Change wallpaper") {
                    Nav.overview = false
                    runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SET_WALLPAPER), "Wallpaper").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                if (!Phone.layoutLocked) OverviewAction(KueSettings.Icons.PLUS, "Add page") {
                    val n = Store.layout.pageCount
                    Store.update { it.newPage() }
                    Nav.goToPage = n
                }
                OverviewAction(KueSettings.Icons.GEAR, "Settings") { Nav.overview = false; Nav.settings = true }
            }
        }
    }

    /** One overview control: a drawn icon with its word under it, no box. */
    @Composable
    private fun OverviewAction(icon: String, word: String, onClick: () -> Unit) {
        Column(
            Modifier.width(88.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = word, onClick = onClick).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KueSettings.Icon(icon, 28.dp, K.Ink, 2f)
            Spacer(Modifier.height(4.dp))
            Words(word, 12, K.Ink, center = true)
        }
    }

    /** Whether the search bar sits inside the Kue card (the card with its apps, on page 1). */
    /**
     * The card runs the first page with its apps, so the first page keeps no row for the search bar. Not hung on the Search
     * panel: switching that off made a row, the full-page card no longer fitted and went to page 2 (19 December 2026).
     */
    val cardOnFirst: Boolean get() = Phone.homeSearchBar && Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page == 0 }

    /** Search shows in the card: the card runs the first page and its Search panel is on. */
    val searchInCard: Boolean get() = cardOnFirst && Panels.TOOLS in Store.layout.panels

    /** The search bar (page 1, or inside the Kue card): opens search in All apps. */
    @Composable
    fun SearchBar(barH: Dp = 48.dp, inCard: Boolean = false) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).height(barH).clip(RoundedCornerShape(24.dp))
                // Inside the Kue card it is a shade lighter than the card, so it reads as the place to type.
                .background(if (inCard) K.Raised.copy(alpha = 0.7f) else K.Panel.copy(alpha = Phone.panelAlpha))
                // A thin Kue-blue edge round it (Kevin, 12 December 2026, 14:51: "needs border").
                .border(1.dp, K.KueBlue.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                .clickable(role = Role.Button, onClickLabel = "Search") { Drawer.searchFirst = true; Nav.drawer = true }
                .padding(start = 16.dp, end = if (inCard) 4.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
            androidx.compose.material3.Text("Search apps, contacts and the web", color = K.Soft, fontSize = 14.sp, fontFamily = K.Poppins, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            // In the card: the camera at the end, its own tap (Kevin, 12 December 2026).
            if (inCard) Box(
                Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Camera") { KueCard.openCamera(context) },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(KueCard.CAMERA, 28.dp, K.Ink, 2f) }
        }
    }

    /** Until KuePhone is the phone's home screen: one line and one button that makes it so. */
    @Composable
    private fun HomeBanner() {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(K.Panel.copy(alpha = 0.92f)).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words("Make KuePhone your home screen", 14, modifier = Modifier.weight(1f))
            Button("Choose", main = true, onClick = { Host.chooseHome() })
            Spacer(Modifier.width(6.dp))
            KueSettings.CloseButton(K.look, "Not now", 40.dp) { Phone.homeBannerAway = true }
        }
    }

    /** Apps and folders in rows of [columns], each with its place on the home screen recorded for dragging. */
    @Composable
    fun Grid(
        items: List<Item>, zone: Zone, columns: Int, labels: Boolean, startIndex: Int = 0, cellH: Dp = cellHeight(), fit: Boolean = false,
        slots: Int = 0,
    ) {
        // The page's empty cells after its last app or folder, up to [slots] cells in all: each takes a dropped icon
        // exactly there (Kevin, 10 December 2026: icons "snapping back to an order to left").
        val cells: List<Item?> = items + List((slots - items.size).coerceAtLeast(0)) { null }
        // Up to 12 across: an icon is never wider than its cell, so the icons shrink rather than overlap.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cellW = maxWidth / columns.coerceAtLeast(1)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (fit) 0.dp else ROW_GAP)) {
            cells.chunked(columns).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEachIndexed { c, item ->
                        val n = r * columns + c
                        if (item != null) key(item.id) { Cell(item, zone, startIndex + n, labels, Modifier.weight(1f).height(cellH), fitHeight = if (fit) cellH else null, fitWidth = cellW) }
                        else key("slot:" + (startIndex + items.size) + ":" + (n - items.size)) {
                            EmptyCell(startIndex + items.size, n - items.size, Modifier.weight(1f).height(cellH))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        }
    }

    /**
     * One home page: the search bar (and banner) on the top row of the first page, then every widget, app and folder
     * at its own place in the grid, and an empty cell in every free place to drop onto.
     */
    @Composable
    private fun HomePage(p: Int, g: GridSize, rowH: Dp, cellW: Dp, banner: Boolean) {
        val layout = Store.layout
        val widthPx = with(LocalDensity.current) { (cellW * g.cols).toPx() }
        Box(Modifier.fillMaxWidth().height(rowH * g.rows)) {
            if (p == 0) {
                var top = 0
                if (banner) {
                    Box(Modifier.offset(y = rowH * top).fillMaxWidth().height(rowH), contentAlignment = Alignment.Center) { HomeBanner() }
                    top++
                }
                // At the foot of the page, just above the page dots (Kevin, 11 December 2026: his arrow from the top down
                // to the dots), or at the top.
                if (Phone.homeSearchBar && !cardOnFirst) {
                    val row = if (g.bottomRows > 0) g.rows - 1 else top
                    Box(Modifier.offset(y = rowH * row).fillMaxWidth().height(rowH), contentAlignment = Alignment.Center) { SearchBar((rowH - 12.dp).coerceIn(36.dp, 48.dp)) }
                }
            }
            val occ = layout.occupancy(g)
            for (w in layout.widgets) if (w.page == p && w.row >= 0) key("w" + w.widgetId) {
                val (rs, cs) = w.spanOn(g, p)
                WidgetBox(w, widthPx, Modifier.offset(x = cellW * w.col, y = rowH * w.row), cellW * cs, rowH * rs)
            }
            layout.home.forEachIndexed { i, item ->
                val s = layout.spots[item.id]
                if (s != null && s.page == p) key(item.id) {
                    Cell(item, Zone.HOME, i, Phone.labels, Modifier.offset(x = cellW * s.col, y = rowH * s.row).size(cellW, rowH), iconDp = KueCard.iconDp, fitHeight = rowH, fitWidth = cellW, spot = s)
                }
            }
            for (r in 0 until g.rows) for (c in 0 until g.cols) if (occ.free(p, r, c)) key("slot:$p:$r:$c") {
                EmptyPlace(Spot(p, r, c), Modifier.offset(x = cellW * c, y = rowH * r).size(cellW, rowH))
            }
            if (p == 0 && layout.widgets.isEmpty() && layout.home.isEmpty() && Apps.loaded) {
                Words("Hold an empty spot for widgets and to sort your apps into folders. Swipe up for all your apps.", 14, K.Ink, modifier = Modifier.offset(y = rowH * g.topRows).padding(24.dp))
            }
        }
    }

    /** Whether what is being dragged would land on the place [id] if let go now. */
    @Composable
    private fun landingOn(id: String): Boolean {
        val v by remember(id) {
            androidx.compose.runtime.derivedStateOf {
                val d = Drags.now
                // In the card's rows the others move along instead, so the gap shows where it would land.
                if (d == null || d.item.id == id || KueCard.moving != null && Drags.cells[id] == null) false else (Drags.cells[id]?.bounds ?: Drags.cardCells[id])?.contains(d.at) == true
            }
        }
        return v
    }

    /** The place something dragged will land on, lit in Kue blue underneath (Kevin, 12 December 2026, 23:24: "highlight
     * below where it's going to be placed"). */
    private val landing: Modifier
        @Composable get() = Modifier.background(K.KueBlue.copy(alpha = 0.2f), RoundedCornerShape(14.dp)).border(1.5.dp, K.KueBlue.copy(alpha = 0.8f), RoundedCornerShape(14.dp))

    /** A free place on a home page: nothing drawn (an outline while something is dragged), but it takes a drop. */
    @Composable
    private fun EmptyPlace(spot: Spot, modifier: Modifier) {
        val id = "slot:" + spot.page + ":" + spot.row + ":" + spot.col
        DisposableEffect(id) { onDispose { Drags.cells.remove(id) } }
        Box(
            modifier.onGloballyPositioned { Drags.cells[id] = CellPlace(Zone.HOME, -1, it.boundsInRoot(), spot = spot) }
                .padding(6.dp).then(if (landingOn(id)) landing else if (Drags.now != null || Drags.widget != null) Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(14.dp)) else Modifier),
        )
    }

    /** An empty cell on a page: nothing drawn (an outline while something is dragged), but it takes a dropped icon. */
    @Composable
    private fun EmptyCell(at: Int, pad: Int, modifier: Modifier, zone: Zone = Zone.HOME) {
        val id = if (zone == Zone.DOCK) "dslot:$at" else "slot:$at:$pad"
        DisposableEffect(id) { onDispose { Drags.cells.remove(id) } }
        Box(
            modifier.onGloballyPositioned { Drags.cells[id] = CellPlace(zone, at, it.boundsInRoot(), pad = pad) }
                .padding(6.dp).then(if (landingOn(id)) landing else if (Drags.now != null) Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(14.dp)) else Modifier),
        )
    }

    /** What is playing, with back, play or pause, and skip. Tap the words to open the app. */
    @Composable
    private fun MediaStrip() {
        val context = LocalContext.current
        // Swipe it sideways to close it; it comes back when something else plays (Kevin, 12 December 2026: "it can't be
        // swiped closed").
        var slid by remember { mutableFloatStateOf(0f) }
        val away = with(LocalDensity.current) { 110.dp.toPx() }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationX = slid; alpha = 1f - (kotlin.math.abs(slid) / (away * 2.5f)).coerceIn(0f, 0.8f) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> slid += d },
                    onDragStopped = { v -> if (kotlin.math.abs(slid) > away || kotlin.math.abs(v) > 1500f) Media.dismiss(); slid = 0f },
                )
                .padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(22.dp))
                .background(K.Panel.copy(alpha = Phone.panelAlpha)).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val art = Media.art
            if (art != null) Image(art.asImageBitmap(), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
            else Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(K.Raised), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.MUSIC, 20.dp, K.Soft)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(role = Role.Button, onClickLabel = "Open the player") { Media.openApp(context) }) {
                Words(Media.title, 14, bold = true)
                if (Media.artist.isNotEmpty()) Words(Media.artist, 12, K.Soft)
            }
            // The arrows only when the playing app can do something with them: a track back or on, or else 10 seconds
            // back or on (a single video has no next track; Kevin, 12 December 2026: "< > do nothing").
            if (Media.canBack) IconButton(KueSettings.Icons.BACK, if (Media.skips) "Back a track" else "Back 10 seconds") { Media.previous() }
            IconButton(if (Media.playing) PhoneIcons.PAUSE else KueSettings.Icons.PLAY, if (Media.playing) "Pause" else "Play") { Media.playPause() }
            if (Media.canOn) IconButton(KueSettings.Icons.CHEVRON, if (Media.skips) "Next track" else "On 10 seconds") { Media.next() }
        }
    }

    /** The dock: up to five, no names; swipe up on it for All apps. */
    @Composable
    private fun Dock(items: List<Item>) {
        var pulled by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 50.dp.toPx() }
        // The dock's strip: Kue dark blue to start with; clear; or the wallpaper's own colour.
        val strip = when (Phone.dockStyle) {
            1, 3 -> Color.Transparent
            2 -> if (Phone.wallColour != 0L) Color(Phone.wallColour.toInt()).copy(alpha = 0.75f) else K.Page.copy(alpha = Phone.panelAlpha)
            else -> K.Page.copy(alpha = Phone.panelAlpha)
        }
        val across = Phone.dockColumns
        val iconDp = Phone.dockIconDp
        val hidesRow = Phone.dockRows == 2 && Phone.dockExpand
        // While something is dragged to the dock, both rows show so an app can be dropped into either.
        val showRows = if (hidesRow && !Nav.dockOpen && (Drags.now == null || !Drags.dockWanted)) 1 else Phone.dockRows
        Column(
            Modifier.fillMaxWidth().then(if (Phone.dockStyle == 3) Modifier.background(band) else Modifier)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> pulled += d },
                    onDragStopped = { v ->
                        val up = pulled < -far || v < -1200f
                        val down = pulled > far || v > 1200f
                        // Two rows with "swipe up to expand": the first swipe up shows the second row, the next opens All apps.
                        when {
                            up && hidesRow && !Nav.dockOpen -> Nav.dockOpen = true
                            up -> { Nav.dockOpen = false; Nav.drawer = true }
                            down -> Nav.dockOpen = false
                        }
                        pulled = 0f
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                // Shallower (Kevin, 11 December 2026: "reduce height", marked from the search bar down to the phone's buttons).
                // A panel like the Kue card's, its edge a Kue-blue line brighter at the top (Kevin's mock-up, 12 December 2026, 17:11).
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 0.dp, bottom = 2.dp)
                    // Its colour drawn in its shape without trimming to it, so a badge can stand up over the top edge.
                    .background(strip, RoundedCornerShape(22.dp)).then(if (Phone.dockStyle == 1 || Phone.dockStyle == 3) Modifier else Modifier.border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(K.KueBlue.copy(alpha = 0.75f), K.KueBlue.copy(alpha = 0.25f))), RoundedCornerShape(22.dp)))
                    .heightIn(min = (iconDp + 4).dp)
                    .onGloballyPositioned { Drags.dockArea = it.boundsInRoot() }.padding(vertical = 1.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Widgets put in the dock bar sit above its apps.
                val dockWidgets = Store.layout.widgets.filter { it.page == Layout.DOCK_PAGE }
                if (dockWidgets.isNotEmpty()) WidgetArea(dockWidgets)
                // One row, or two when chosen; an empty second row still shows so apps can be dropped into it.
                val rows: MutableList<List<Item>> = items.take(Phone.dockMax).chunked(across).toMutableList()
                while (rows.size < Phone.dockRows) rows.add(emptyList())
                while (rows.size > showRows) rows.removeAt(rows.size - 1)
                rows.forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth().heightIn(min = (iconDp + 4).dp), verticalAlignment = Alignment.CenterVertically) {
                        // Empty places and empty slots take drops too, so an app goes exactly where it is let go.
                        val slotH = (iconDp + 4).dp
                        row.forEachIndexed { c, item ->
                            key(item.id) {
                                Cell(item, Zone.DOCK, r * across + c, labels = Phone.dockNames, modifier = Modifier.weight(1f).then(if (item is Gap) Modifier.height(slotH) else Modifier), iconDp = iconDp)
                            }
                        }
                        for (c in row.size until across) EmptyCell(r * across + c, 0, Modifier.weight(1f).height(slotH), Zone.DOCK)
                    }
                }
            }
        }
    }

    /**
     * One app, shortcut or folder: its icon (with a count when it has notifications), its name under it, and tap,
     * hold, drag and swipe up. [zone] is null for All apps and folders, where it can't be dropped onto.
     */
    @Composable
    fun Cell(
        item: Item, zone: Zone?, index: Int, labels: Boolean, modifier: Modifier = Modifier,
        fromDrawer: Boolean = false, inFolder: String? = null, onOpened: () -> Unit = {}, iconDp: Int = Phone.iconDp,
        fitHeight: Dp? = null, fitWidth: Dp? = null, spot: Spot? = null,
    ) {
        val context = LocalContext.current
        val view = LocalView.current
        // In a cell of fixed height (a set number of rows): the name gets one line and the icon shrinks if it must, so
        // the name always shows in full height (Kevin, 10 December 2026: "Can't read the labels on the folders").
        val fontScale = LocalDensity.current.fontScale
        val oneLine = Phone.labelSp * 1.45f * fontScale
        val twoLines = Phone.labelSp * 2.5f * fontScale
        val gaps = if (fitHeight != null) 6f else 12f
        val lines = when {
            !labels -> 0
            fitHeight == null -> 2
            fitHeight.value >= iconDp + gaps + twoLines -> 2
            else -> 1
        }
        val labelH = when (lines) { 0 -> 0f; 1 -> oneLine; else -> twoLines }
        val tall = if (fitHeight == null) iconDp.toFloat() else minOf(iconDp.toFloat(), (fitHeight.value - gaps - labelH).coerceAtLeast(16f))
        val size = (if (fitWidth == null) tall else minOf(tall, (fitWidth.value - 8f).coerceAtLeast(16f))).dp
        val dragging = Drags.now?.item?.id == item.id && !fromDrawer
        // A row only keeps the icons in view; this one is held on to while it is dragged, or the row sliding along would
        // take it away with the finger still on it, and the drop with it (Kevin, 16 December 2026, 23:19).
        val keep = androidx.compose.ui.layout.LocalPinnableContainer.current
        if (dragging && keep != null) DisposableEffect(keep) {
            val held = keep.pin()
            onDispose { held.release() }
        }
        // An app held over the middle of another app or a folder: that one shows a yellow folder outline, so it is clear
        // letting go makes a folder of the two (or puts the app in the folder), as Microsoft Launcher does (Kevin, 12
        // December 2026, 15:15). The same middle the drop itself uses.
        val folderHere by remember(item.id) {
            androidx.compose.runtime.derivedStateOf {
                val d = Drags.now
                val b = Drags.cells[item.id]?.bounds
                // In the card's rows the rows themselves say which folder it is.
                if (d != null && zone == null && inFolder == null && !fromDrawer && KueCard.into == item.id) true
                else if (d == null || zone == null || d.item !is AppItem || d.item.id == item.id || b == null || (item !is AppItem && item !is FolderItem)) false
                else androidx.compose.ui.geometry.Rect(b.left + b.width * 0.22f, b.top + b.height * 0.12f, b.right - b.width * 0.22f, b.bottom - b.height * 0.25f).contains(d.at)
            }
        }
        if (zone != null) DisposableEffect(item.id) { onDispose { Drags.cells.remove(item.id) } }
        if (item is PageBreak) return
        // An empty place: nothing drawn (an outline while something is dragged), but an icon can be dropped into it.
        if (item is Gap) {
            Box(
                modifier.then(if (zone != null) Modifier.onGloballyPositioned { Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot(), gap = true) } else Modifier)
                    .padding(6.dp).then(if (landingOn(item.id)) landing else if (Drags.now != null) Modifier.border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(14.dp)) else Modifier),
            )
            return
        }
        val label = when (item) {
            is AppItem -> Apps.labelOf(item.key)
            is FolderItem -> item.name
            is PageBreak, is Gap -> ""
        }
        // Inside an open folder an app can be dragged too: to change the order, or out of the folder.
        if (inFolder != null && item is AppItem) DisposableEffect(item.key) { onDispose { Drags.folderCells.remove(item.key) } }
        val shutter = (item as? AppItem)?.let { Store.layout.shutters[it.key] }
        val cover = (item as? FolderItem)?.takeIf { it.cover && it.apps.isNotEmpty() }
        val swipeUp: (() -> Unit)? = when {
            shutter != null && item is AppItem -> { { Nav.sheet = Sheet.Shutter(item.key, shutter) } }
            cover != null -> { { Nav.sheet = Sheet.FolderView(cover.id) } }
            else -> null
        }
        // An icon with a count is drawn above its neighbours, so its count isn't hidden under the next icon (Kevin, 10
        // December 2026: "Notification numbers obscured when 6 or 7 on bottom app bar").
        val counted = Phone.dots && item.keysIn().any { countFor(it) > 0 }
        Column(
            modifier
                // Counted icons above uncounted ones; of two counted, the left one on top.
                .zIndex(if (counted) 1000f - index else 0f)
                // Lit underneath while something dragged would land here (the yellow folder outline shows instead when it
                // would make a folder).
                .then(if (landingOn(item.id) && !folderHere) landing else Modifier)
                .then(if (zone != null) Modifier.onGloballyPositioned { Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot(), spot = spot) } else Modifier)
                .then(if (inFolder != null && item is AppItem) Modifier.onGloballyPositioned { Drags.folderCells[item.key] = it.boundsInRoot() } else Modifier)
                .holdAndDrag(
                    key = item.id,
                    onTap = { from ->
                        val r = from?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
                        when {
                            // Ticking several to move together: a tap ticks or unticks.
                            Pick.on && zone != null -> Pick.flip(item.id)
                            item is AppItem -> { Apps.open(context, item.key, view, r); onOpened() }
                            cover != null -> Apps.open(context, cover.apps[0], view, r)
                            item is FolderItem -> Nav.sheet = Sheet.FolderView(item.id)
                        }
                    },
                    onHold = {
                        Nav.sheet = when (item) {
                            is AppItem -> Sheet.AppMenu(item.key, inFolder, fromDrawer)
                            is FolderItem -> Sheet.FolderMenu(item.id)
                            is PageBreak, is Gap -> null
                        }
                    },
                    onDragStart = when {
                        Phone.layoutLocked -> null
                        inFolder != null -> { at: Offset -> Drags.start(item, false, at, inFolder) }
                        else -> { at: Offset -> Drags.start(item, fromDrawer, at) }
                    },
                    onDrag = { Drags.move(it) },
                    onDrop = { Drags.drop() },
                    onSwipeUp = swipeUp,
                )
                .graphicsLayer { alpha = if (dragging) 0.25f else 1f }
                .padding(vertical = if (fitHeight != null) 2.dp else 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                // Drawn a little larger than the icon without making the cell any bigger, so nothing shifts.
                if (folderHere) Box(Modifier.matchParentSize().graphicsLayer { scaleX = 1.22f; scaleY = 1.22f }.border(2.dp, K.Accent, RoundedCornerShape(size * 0.3f)))
                when (item) {
                    is AppItem -> AppIcon(item.key, size)
                    is FolderItem -> FolderIcon(item, size)
                    is PageBreak, is Gap -> {}
                }
                val count = if (!Phone.dots) 0 else item.keysIn().sumOf { countFor(it) }
                // Inside the icon's own corner (Kevin, 10 December 2026: dock numbers "still covered": two counted folders
                // side by side, the right one was drawn over the left one's number, which stuck out past its icon).
                // Out on the icon's top-right corner, about half over it (Kevin, 12 December 2026, 23:10: "make round + off top R corner").
                // Further out (Kevin, 13 December 2026, 16:04: "obscured"): only its edge touches the icon's corner.
                // Not so far up that the row above or the dock's edge cuts it (Kevin, 13 December 2026, 18:56: "cut off").
                if (count > 0) Badge(count, Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-10).dp))
                if (fromDrawer && item is AppItem) Apps.byKey[item.key]?.takeIf { Phone.isNew(it) }?.let {
                    Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(K.KueBlue).border(2.dp, K.Page, CircleShape))
                }
                // A small bar under icons that hide a pop-up widget or open a folder with a swipe up.
                if (swipeUp != null) {
                    Box(Modifier.align(Alignment.BottomCenter).offset(y = 4.dp).size(width = 14.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.9f)))
                }
                if (Pick.on && zone != null) {
                    val ticked = item.id in Pick.ids
                    Box(
                        Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp).size(22.dp).clip(CircleShape)
                            .background(if (ticked) K.Accent else K.Page.copy(alpha = 0.8f)).border(2.dp, if (ticked) K.Dark else K.Ink, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (ticked) KueSettings.Icon(KueSettings.Icons.TICK, 14.dp, K.Dark, 2.6f) }
                }
                if (item is AppItem && item.key in Phone.locked) {
                    Box(Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 4.dp).size(18.dp).clip(CircleShape).background(K.Page), contentAlignment = Alignment.Center) {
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
        if (pkg in Phone.noDots) return 0
        return Dots.counts[pkg] ?: 0
    }

    /** An icon's name: white with a soft shadow so it reads on any wallpaper; shrinks rather than being cut short. */
    @Composable
    fun Label(text: String, lines: Int = 2) {
        // Every name the same size (Kevin, 10 December 2026: "Folder labels are irregular text sizes. Needs uniformity"):
        // the size chosen in Settings, and a name too long for its place ends in "…", as Microsoft Launcher does.
        val boxH = with(LocalDensity.current) { (Phone.labelSp * if (lines >= 2) 2.5f else 1.45f).sp.toDp() }
        BasicText(
            text,
            modifier = Modifier.fillMaxWidth().height(boxH).padding(horizontal = 2.dp),
            style = TextStyle(
                // Dark names with no shadow on the light theme.
                color = if (Phone.light) K.Ink else Color.White, fontFamily = K.Poppins, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                fontSize = Phone.labelSp.sp, lineHeight = (Phone.labelSp + 2).sp, shadow = if (Phone.light) null else Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1.5f), 5f),
            ),
            maxLines = lines.coerceIn(1, 2),
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }

    /** The dots' colour as chosen (Kue yellow to start with). */
    private fun dotColour(): Color = Color(Phone.DOT_COLOURS[Phone.dotColour].toInt())

    /** How many notifications an app has: a number in a small circle, or just a dot. */
    @Composable
    fun Badge(count: Int, modifier: Modifier = Modifier) {
        if (Phone.dotStyle == 1) {
            Box(modifier.size(12.dp).clip(CircleShape).background(dotColour()).border(1.5.dp, K.Page, CircleShape))
            return
        }
        // A true circle for 1 to 99 (a "1" was an upright oval); only "99+" is wider.
        Box(
            (if (count > 99) modifier.heightIn(min = 22.dp).padding(0.dp) else modifier.size(22.dp)).clip(CircleShape).background(dotColour())
                .border(1.5.dp, K.Page, CircleShape).then(if (count > 99) Modifier.padding(horizontal = 5.dp) else Modifier),
            contentAlignment = Alignment.Center,
        ) { BasicText(if (count > 99) "99+" else count.toString(), style = TextStyle(color = K.Dark, fontSize = 11.sp, fontFamily = K.Poppins, fontWeight = FontWeight.Bold)) }
    }

    /**
     * The widgets on one page, packed left to right: each takes its own share of the width (narrow ones sit side by side,
     * like the battery and date widgets on Kevin's Microsoft Launcher) and its own height.
     */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun WidgetArea(slots: List<WidgetSlot>) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = (Phone.widgetGapDp / 2f).dp)) {
            val rowWidthPx = constraints.maxWidth.toFloat()
            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Phone.widgetGapDp.dp)) {
                for (slot in slots) key(slot.widgetId) { WidgetBox(slot, rowWidthPx) }
            }
        }
    }

    /**
     * One Android widget at its chosen size. Hold it for its menu. In Resize (from the menu) it gets yellow handles:
     * drag the right edge for width, the bottom edge for height, the corner for both, then tap Done.
     */
    @Composable
    private fun WidgetBox(slot: WidgetSlot, rowWidthPx: Float, at: Modifier? = null, cellsW: Dp? = null, cellsH: Dp? = null) {
        val info = remember(slot.widgetId) { Widgets.info(slot.widgetId) }
        val density = LocalDensity.current.density
        val resizing = Nav.resizing == slot.widgetId
        var liveH by remember(slot.heightDp) { mutableFloatStateOf(slot.heightDp.toFloat()) }
        var livePct by remember(slot.widthPct) { mutableFloatStateOf(slot.widthPct.toFloat()) }
        val save = {
            // Widths snap to 5 per cent and heights to 4 dp, so widgets line up.
            val pct = ((livePct / 5f).roundToInt() * 5)
            val h = ((liveH / 4f).roundToInt() * 4)
            Store.update { it.sizeWidget(slot.widgetId, h, pct) }
        }
        val shownH = if (resizing) liveH else slot.heightDp.toFloat()
        val shownPct = if (resizing) livePct else slot.widthPct.toFloat()
        val dragged = Drags.widget?.widgetId == slot.widgetId
        DisposableEffect(slot.widgetId) { onDispose { Drags.widgetCells.remove(slot.widgetId) } }
        val density2 = LocalDensity.current
        // On a home page it fills the places it covers (its size snapped to rows and columns); while being resized it
        // follows the finger. On the feed and in the dock it is as wide and tall as set.
        val onGrid = at != null && cellsW != null && cellsH != null
        // On a home page a small gap under every widget, so it doesn't sit on the row below (Kevin, 10 December 2026).
        val sizing = if (onGrid) {
            (if (resizing) at!!.size(with(density2) { (rowWidthPx * shownPct / 100f).toDp() }, shownH.dp) else at!!.size(cellsW!!, cellsH!!)).padding(bottom = GAP_UNDER)
        } else Modifier.fillMaxWidth((shownPct / 100f).coerceIn(0.25f, 1f)).height(shownH.dp)
        // A widget just put on fits itself to what it draws, once it has drawn (Kevin: "always default to fit to content").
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
                // The Kue card on a home page has no room at its sides: it runs the width of the screen (Kevin, 11
                // December 2026: "maximising screen space").
                .padding(horizontal = if (slot.widgetId == KueCard.ID && onGrid) 0.dp else (Phone.widgetGapDp / 2f).dp),
        ) {
            val widthDp = maxWidth.value.toInt()
            if (slot.widgetId == KueCard.ID) {
                // KuePhone's own card: held still for its menu, held and moved to drag it, like any widget. With apps in
                // it, it fills its page from the top row down (the apps that were on the page go into its rows once).
                val g = Store.grid
                val fill = Phone.cardApps && onGrid && slot.page >= 0 && g != null
                if (fill && g != null) LaunchedEffect(slot.page, slot.row, slot.heightDp, g, KueCard.fillPending, KueCard.homePending) {
                    val top = g.top(slot.page)
                    val full = ((g.end(slot.page) - top) * g.rowDp).toInt() - 2
                    if (KueCard.homePending) {
                        // Once: back to the first page with that page's apps in it (see Layout.cardHome).
                        KueCard.homePending = false
                        KueCard.fillPending = false
                        // The page it leaves goes, if nothing else is on it.
                        val from = slot.page
                        Store.update { l -> l.cardHome(g).let { m -> if (from > 0 && m.pageIsEmpty(from)) m.removePageAt(from, g) else m } }
                        return@LaunchedEffect
                    }
                    if (KueCard.fillPending) { KueCard.fillPending = false; Store.update { it.fillCard(slot.page) } }
                    if (slot.row != top || slot.col != 0 || kotlin.math.abs(slot.heightDp - full) > 2 || slot.widthPct != 100) {
                        Store.update { it.sizeWidget(slot.widgetId, full, 100).placeWidgetAt(slot.widgetId, Spot(slot.page, top, 0), g) }
                    }
                }
                KueCard.Card(
                    fill = fill,
                    onContentHeight = { h ->
                        // Always as tall as what it shows (plus the gap under it on a home page).
                        val want = h + if (onGrid) GAP_UNDER.value.toInt() else 0
                        if (!resizing && kotlin.math.abs(want - slot.heightDp) > 2) Store.update { it.sizeWidget(slot.widgetId, want, slot.widthPct) }
                    },
                    holdModifier = Modifier.holdAndDrag(
                        key = "card" + slot.widgetId,
                        onTap = {},
                        // Held on a panel: that panel is sized by hand on the card (Kevin, 19 December 2026: "resized etc from
                        // press and hold ... can't really see a need for the pop up menu"); elsewhere, the card's menu. While
                        // a panel is being sized the card doesn't move.
                        onHold = {
                            val p = KueCard.pressedPanel
                            when {
                                p != null -> KueCard.editing = p
                                KueCard.editing != null -> KueCard.editing = null
                                else -> Nav.sheet = Sheet.WidgetMenu(slot.widgetId)
                            }
                        },
                        onDragStart = if (Phone.layoutLocked || KueCard.editing != null) null else { at -> Drags.startWidget(slot.widgetId, at) },
                        onDrag = { Drags.moveWidget(it) },
                        onDrop = { Drags.dropWidget() },
                    ),
                )
            } else if (isPanelWidget(slot.widgetId)) {
                // A Kue panel on its own (19 December 2026): held and let go, its size handles; held and moved, dragged.
                val kind = Store.layout.panelWidgets[slot.widgetId]
                if (kind == null) Box(Modifier.fillMaxSize().pointerInput(slot.widgetId) { detectTapGestures(onLongPress = { Store.update { it.removePanelWidget(slot.widgetId) } }) })
                else KueCard.Standalone(
                    kind, widthDp,
                    Modifier.holdAndDrag(
                        key = "panel" + slot.widgetId,
                        onTap = {},
                        onHold = { Nav.resizing = slot.widgetId },
                        onDragStart = if (Phone.layoutLocked) null else { at -> Drags.startWidget(slot.widgetId, at) },
                        onDrag = { Drags.moveWidget(it) },
                        onDrop = { Drags.dropWidget() },
                    ),
                    onContentHeight = { h ->
                        panelNatural[slot.widgetId] = h
                        // Just put on: as tall as what it shows.
                        if (slot.widgetId in Widgets.fitPending && !resizing) {
                            Widgets.fitPending -= slot.widgetId
                            Store.update { it.sizeWidget(slot.widgetId, h + 16 + if (onGrid) GAP_UNDER.value.toInt() else 0, slot.widthPct) }
                        }
                    },
                )
            } else if (info == null) {
                Column(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(K.Panel.copy(alpha = 0.9f)).border(1.dp, K.Edge, RoundedCornerShape(18.dp))
                        .pointerInput(slot.widgetId) { detectTapGestures(onLongPress = { Nav.sheet = Sheet.WidgetMenu(slot.widgetId) }) }.padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Words("This widget's app is no longer on the phone.", 14)
                    Spacer(Modifier.height(8.dp))
                    Button("Take it off") { Widgets.delete(slot.widgetId); Store.update { it.removeWidget(slot.widgetId) } }
                }
            } else {
                WidgetView(slot.widgetId, info, widthDp, slot.heightDp, drags = !Phone.layoutLocked) { Nav.sheet = Sheet.WidgetMenu(slot.widgetId) }
            }
            // While an app or folder is being dragged every widget shows its outline and name, so a widget that draws
            // nothing (and so looks like empty space that won't take an icon) can be seen.
            if (Drags.now != null && !resizing) {
                Box(Modifier.fillMaxSize().border(1.dp, K.Accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.TopStart) {
                    Words(
                        KueCard.widgetName(slot.widgetId, LocalContext.current),
                        11, K.Accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (resizing) {
                val handle = K.Accent
                Box(Modifier.fillMaxSize().border(3.dp, handle, RoundedCornerShape(16.dp)))
                // Right edge: width.
                Box(
                    Modifier.align(Alignment.CenterEnd).size(width = 26.dp, height = 64.dp).clip(RoundedCornerShape(13.dp)).background(handle)
                        .pointerInput(slot.widgetId) {
                            detectDragGestures(onDragEnd = { save() }) { c, d -> c.consume(); livePct = (livePct + d.x / rowWidthPx * 100f).coerceIn(25f, 100f) }
                        },
                    contentAlignment = Alignment.Center,
                ) { KueSettings.Icon("M9 8l-4 4 4 4M15 8l4 4-4 4", 18.dp, K.Dark, 2.2f) }
                // Bottom edge: height.
                Box(
                    Modifier.align(Alignment.BottomCenter).size(width = 64.dp, height = 26.dp).clip(RoundedCornerShape(13.dp)).background(handle)
                        .pointerInput(slot.widgetId) {
                            detectDragGestures(onDragEnd = { save() }) { c, d ->
                                c.consume()
                                liveH = (liveH + d.y / density).coerceIn(Layout.WIDGET_MIN_DP.toFloat(), Layout.WIDGET_MAX_DP.toFloat())
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { KueSettings.Icon("M8 9l4-4 4 4M8 15l4 4 4-4", 18.dp, K.Dark, 2.2f) }
                // Corner: both.
                Box(
                    Modifier.align(Alignment.BottomEnd).size(34.dp).clip(CircleShape).background(handle).border(2.dp, K.Dark, CircleShape)
                        .pointerInput(slot.widgetId) {
                            detectDragGestures(onDragEnd = { save() }) { c, d ->
                                c.consume()
                                livePct = (livePct + d.x / rowWidthPx * 100f).coerceIn(25f, 100f)
                                liveH = (liveH + d.y / density).coerceIn(Layout.WIDGET_MIN_DP.toFloat(), Layout.WIDGET_MAX_DP.toFloat())
                            }
                        },
                )
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(K.Page.copy(alpha = 0.85f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Words(livePct.roundToInt().toString() + "% · " + liveH.roundToInt() + " high", 12)
                    }
                    // Back to full width and as tall as what it shows (Kevin, 19 December 2026: "Need a reset").
                    RoundButton(PhoneIcons.UNDO, "Reset size") {
                        val gap = if (onGrid) GAP_UNDER.value.toInt() else 0
                        val h = when {
                            slot.widgetId == KueCard.ID -> KueCard.FULL_DP
                            isPanelWidget(slot.widgetId) -> panelNatural[slot.widgetId]?.let { it + 16 + gap }
                            else -> Widgets.contentHeightDp(slot.widgetId)?.let { it + gap }
                        } ?: slot.heightDp
                        liveH = h.toFloat(); livePct = 100f
                        Store.update { it.sizeWidget(slot.widgetId, h, 100) }
                    }
                    if (isPanelWidget(slot.widgetId)) RoundButton(KueSettings.Icons.CROSS, "Take off") { Nav.resizing = null; Store.update { it.removePanelWidget(slot.widgetId) } }
                    // Done is a tick (Kevin: "change done for a tick"); a tap outside the box does the same.
                    RoundButton(KueSettings.Icons.TICK, "Done") { save(); Nav.resizing = null }
                }
            }
        }
    }

    /** How tall each Kue panel on its own is by what it shows, in dp, for a reset. */
    private val panelNatural = HashMap<Int, Int>()

    /** A round Kue-yellow button over a widget being sized. */
    @Composable
    private fun RoundButton(path: String, label: String, onTap: () -> Unit) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(K.Accent).border(2.dp, K.Dark, CircleShape)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label) { onTap() },
            contentAlignment = Alignment.Center,
        ) { KueSettings.Icon(path, 20.dp, K.Dark, 2.4f) }
    }

    /**
     * An Android widget's own view, told its size. Held still and let go, [onHold] (its menu); held and moved, it is
     * dragged (when [drags]), to another place, page, the feed or the dock.
     */
    @Composable
    fun WidgetView(widgetId: Int, info: android.appwidget.AppWidgetProviderInfo, widthDp: Int, heightDp: Int, drags: Boolean = false, onHold: (() -> Unit)?) {
        AndroidView(
            factory = { ctx -> Widgets.host.createView(ctx, widgetId, info).apply { setPadding(0, 0, 0, 0) }.also { Widgets.views[widgetId] = java.lang.ref.WeakReference(it) } },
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
