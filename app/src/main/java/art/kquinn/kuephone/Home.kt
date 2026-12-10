package art.kquinn.kuephone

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * The home screen (v3, 10 December 2026). Kevin: folders like his Microsoft Launcher home screen that "can extend to next
 * page". Widgets at the top of the first page, the grid of apps and folders under them flowing on to further pages
 * (swipe left and right), page dots, a playing-now strip, and the dock along the bottom. Swipe up, swipe down, double
 * tap and the Home button do what is chosen in Settings › KuePhone › Gestures; hold an empty spot for widgets,
 * wallpaper, sorting and settings.
 */
object Home {
    /** How tall one icon with its name is, and the room between rows. */
    private fun cellHeight(): Dp = (8 + Phone.iconDp + if (Phone.labels) 34 else 0).dp
    private val ROW_GAP: Dp get() = Phone.rowGapDp.dp
    private const val WIDGET_GAP = 8

    /** The pages as last drawn, for the home screen menu (Add page, Remove page). */
    var spans: List<Paging.Span> = emptyList()
        private set
    private val DOTS = 18.dp

    @Composable
    fun Screen() {
        val context = LocalContext.current
        val layout = Store.layout
        val far = with(LocalDensity.current) { 80.dp.toPx() }
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth()
                    .onGloballyPositioned { Drags.homeArea = it.boundsInRoot() }
                    // Swipe up and swipe down anywhere on the page.
                    .pointerInput(Unit) {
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
            ) {
                val columns = Phone.columns
                val rowH = cellHeight() + ROW_GAP
                val banner = if (!Nav.isHome && !Phone.homeBannerAway) 64.dp else 0.dp
                val pageH = maxHeight - DOTS
                // How many apps and folders fit on page n: fewer where widgets sit on it.
                val capacity = { n: Int ->
                    val w = Paging.widgetHeight(layout.widgets.filter { it.page == n }, WIDGET_GAP).dp
                    val top = if (n == 0) banner else 0.dp
                    ((pageH - top - w - 16.dp) / rowH).toInt().coerceAtLeast(0) * columns
                }
                val made = Paging.pages(layout.home, capacity).toMutableList()
                // Pages that hold only widgets still show.
                val widgetPages = (layout.widgets.maxOfOrNull { it.page } ?: 0) + 1
                while (made.size < widgetPages) made += Paging.Span(layout.home.size until layout.home.size, null)
                val pages: List<Paging.Span> = made
                spans = pages
                val pager = rememberPagerState { pages.size }
                LaunchedEffect(Nav.homePresses) { if (Nav.homePresses > 0) pager.animateScrollToPage(0) }
                LaunchedEffect(Nav.goToPage, pages.size) {
                    val want = Nav.goToPage ?: return@LaunchedEffect
                    if (want < pages.size) { pager.animateScrollToPage(want); Nav.goToPage = null }
                }
                LaunchedEffect(pager.currentPage) { Nav.page = pager.currentPage }
                // While an icon is dragged to the left or right edge, the pages turn; past the last page, a new one is made.
                val widthPx = constraints.maxWidth.toFloat()
                val edge = with(LocalDensity.current) { 28.dp.toPx() }
                val dragging = Drags.now != null && Drags.now?.folderId == null
                LaunchedEffect(dragging) {
                    while (dragging) {
                        val x = Drags.now?.at?.x ?: break
                        val p = pager.currentPage
                        val count = spans.size
                        when {
                            x < edge && p > 0 -> { pager.animateScrollToPage(p - 1); delay(650) }
                            x > widthPx - edge && p < count - 1 -> { pager.animateScrollToPage(p + 1); delay(650) }
                            x > widthPx - edge && p == count - 1 && !Phone.layoutLocked -> {
                                Store.update { it.addPage(Store.newId()) }
                                Nav.goToPage = p + 1
                                delay(900)
                            }
                            else -> delay(80)
                        }
                    }
                }
                LaunchedEffect(pager.currentPage, pages) {
                    val r = pages.getOrNull(pager.currentPage)?.range
                    Drags.pageEnd = if (r == null) Int.MAX_VALUE else if (r.isEmpty()) r.first else r.last + 1
                }
                Column(Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        // Every page stays ready, so an icon dragged across pages keeps its place.
                        beyondViewportPageCount = pages.size,
                        key = { it },
                    ) { p ->
                        Column(
                            Modifier.fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = { Actions.run(context, "double") },
                                        onLongPress = { Nav.sheet = Sheet.HomeMenu },
                                    )
                                }
                                .padding(top = 8.dp),
                        ) {
                            if (p == 0) {
                                if (banner > 0.dp) HomeBanner()
                                if (layout.widgets.isEmpty() && layout.home.isEmpty() && Apps.loaded) {
                                    Words("Hold an empty spot for widgets and to sort your apps into folders. Swipe up for all your apps.", 14, K.Ink, modifier = Modifier.padding(24.dp))
                                }
                            }
                            val onPage = layout.widgets.filter { it.page == p }
                            if (onPage.isNotEmpty()) WidgetArea(onPage)
                            Spacer(Modifier.height(8.dp))
                            val range = pages.getOrNull(p)?.range
                            if (range != null && !range.isEmpty()) {
                                val from = range.first.coerceIn(0, layout.home.size)
                                val to = (range.last + 1).coerceIn(from, layout.home.size)
                                Grid(layout.home.subList(from, to), Zone.HOME, columns, Phone.labels, startIndex = from)
                            } else if (p > 0 && onPage.isEmpty()) {
                                Words("An empty page. Drag apps or folders here, or hold an empty spot and tap Remove page.", 13, K.Soft, modifier = Modifier.padding(24.dp))
                            }
                        }
                    }
                    // The page dots: which page is showing, out of how many.
                    Row(Modifier.fillMaxWidth().height(DOTS), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        if (pages.size > 1) for (i in pages.indices) {
                            val on = i == pager.currentPage
                            Box(Modifier.padding(horizontal = 3.dp).size(if (on) 8.dp else 6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (on) 0.95f else 0.45f)))
                        }
                    }
                }
            }
            if (Phone.mediaStrip && Media.controller != null && Media.title.isNotEmpty()) MediaStrip()
            Dock(layout.dock)
        }
    }

    /** Until KuePhone is the phone's home screen: one line and one button that makes it so. */
    @Composable
    private fun HomeBanner() {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(K.Panel.copy(alpha = 0.92f)).border(1.dp, K.Edge, RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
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
    fun Grid(items: List<Item>, zone: Zone, columns: Int, labels: Boolean, startIndex: Int = 0) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
            items.chunked(columns).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEachIndexed { c, item ->
                        key(item.id) { Cell(item, zone, startIndex + r * columns + c, labels, Modifier.weight(1f).height(cellHeight())) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    /** What is playing, with back, play or pause, and skip. Tap the words to open the app. */
    @Composable
    private fun MediaStrip() {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(22.dp))
                .background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 6.dp),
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
            IconButton(KueSettings.Icons.BACK, "Back a track") { Media.previous() }
            IconButton(if (Media.playing) PhoneIcons.PAUSE else KueSettings.Icons.PLAY, if (Media.playing) "Pause" else "Play") { Media.playPause() }
            IconButton(KueSettings.Icons.CHEVRON, "Next track") { Media.next() }
        }
    }

    /** The dock: up to five, no names; swipe up on it for All apps. */
    @Composable
    private fun Dock(items: List<Item>) {
        var pulled by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 50.dp.toPx() }
        val strip = when (Phone.dockStyle) {
            1 -> Color.Transparent
            2 -> if (Phone.wallColour != 0L) Color(Phone.wallColour.toInt()).copy(alpha = 0.75f) else Color(0x99000000)
            else -> Color(0x99000000)
        }
        Column(
            Modifier.fillMaxWidth()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> pulled += d },
                    onDragStopped = { v -> if (pulled < -far || v < -1200f) Nav.drawer = true; pulled = 0f },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(width = 72.dp, height = 22.dp).clip(RoundedCornerShape(11.dp))
                    .clickable(role = Role.Button, onClickLabel = "All apps") { Nav.drawer = true },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(width = 40.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.85f))) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(RoundedCornerShape(26.dp))
                    .background(strip).heightIn(min = (Phone.iconDp + 20).dp)
                    .onGloballyPositioned { Drags.dockArea = it.boundsInRoot() }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { i, item -> key(item.id) { Cell(item, Zone.DOCK, i, labels = false, modifier = Modifier.weight(1f)) } }
                repeat(Layout.DOCK_MAX - items.size) { Spacer(Modifier.weight(1f)) }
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
        fromDrawer: Boolean = false, inFolder: String? = null, onOpened: () -> Unit = {},
    ) {
        val context = LocalContext.current
        val view = LocalView.current
        val size = Phone.iconDp.dp
        val dragging = Drags.now?.item?.id == item.id && !fromDrawer
        if (zone != null) DisposableEffect(item.id) { onDispose { Drags.cells.remove(item.id) } }
        if (item is PageBreak) return
        val label = when (item) {
            is AppItem -> Apps.labelOf(item.key)
            is FolderItem -> item.name
            is PageBreak -> ""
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
        Column(
            modifier
                .then(if (zone != null) Modifier.onGloballyPositioned { Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot()) } else Modifier)
                .then(if (inFolder != null && item is AppItem) Modifier.onGloballyPositioned { Drags.folderCells[item.key] = it.boundsInRoot() } else Modifier)
                .holdAndDrag(
                    key = item.id,
                    onTap = { from ->
                        val r = from?.let { android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
                        when {
                            item is AppItem -> { Apps.open(context, item.key, view, r); onOpened() }
                            cover != null -> Apps.open(context, cover.apps[0], view, r)
                            item is FolderItem -> Nav.sheet = Sheet.FolderView(item.id)
                        }
                    },
                    onHold = {
                        Nav.sheet = when (item) {
                            is AppItem -> Sheet.AppMenu(item.key, inFolder, fromDrawer)
                            is FolderItem -> Sheet.FolderMenu(item.id)
                            is PageBreak -> null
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
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                when (item) {
                    is AppItem -> AppIcon(item.key, size)
                    is FolderItem -> FolderIcon(item, size)
                    is PageBreak -> {}
                }
                val count = if (!Phone.dots) 0 else item.keysIn().sumOf { countFor(it) }
                if (count > 0) Badge(count, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp))
                if (fromDrawer && item is AppItem) Apps.byKey[item.key]?.takeIf { Phone.isNew(it) }?.let {
                    Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(K.KueBlue).border(2.dp, K.Page, CircleShape))
                }
                // A small bar under icons that hide a pop-up widget or open a folder with a swipe up.
                if (swipeUp != null) {
                    Box(Modifier.align(Alignment.BottomCenter).offset(y = 4.dp).size(width = 14.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.9f)))
                }
                if (item is AppItem && item.key in Phone.locked) {
                    Box(Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 4.dp).size(18.dp).clip(CircleShape).background(K.Page), contentAlignment = Alignment.Center) {
                        KueSettings.Icon(KueSettings.Icons.LOCK, 12.dp, K.Ink)
                    }
                }
            }
            if (labels) {
                Spacer(Modifier.height(4.dp))
                Label(label)
            }
        }
    }

    private fun countFor(key: String): Int {
        val pkg = Apps.byKey[key]?.pkg ?: return 0
        return Dots.counts[pkg] ?: 0
    }

    /** An icon's name: white with a soft shadow so it reads on any wallpaper; shrinks rather than being cut short. */
    @Composable
    fun Label(text: String) {
        BasicText(
            text,
            modifier = Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 2.dp),
            style = TextStyle(
                color = Color.White, fontFamily = K.Poppins, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                lineHeight = 14.sp, shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1.5f), 5f),
            ),
            maxLines = 2,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
        )
    }

    /** How many notifications an app has: a number in a small yellow circle, or just a dot. */
    @Composable
    fun Badge(count: Int, modifier: Modifier = Modifier) {
        if (Phone.dotStyle == 1) {
            Box(modifier.size(12.dp).clip(CircleShape).background(K.Accent).border(1.5.dp, K.Page, CircleShape))
            return
        }
        Box(
            modifier.heightIn(min = 20.dp).clip(CircleShape).background(K.Accent).border(1.5.dp, K.Page, CircleShape).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { BasicText(if (count > 99) "99+" else count.toString(), style = TextStyle(color = K.Dark, fontSize = 11.sp, fontFamily = K.Poppins, fontWeight = FontWeight.Bold)) }
    }

    /**
     * The widgets on one page, packed left to right: each takes its own share of the width (narrow ones sit side by side,
     * like the battery and date widgets on Kevin's Microsoft Launcher) and its own height.
     */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun WidgetArea(slots: List<WidgetSlot>) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            val rowWidthPx = constraints.maxWidth.toFloat()
            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WIDGET_GAP.dp)) {
                for (slot in slots) key(slot.widgetId) { WidgetBox(slot, rowWidthPx) }
            }
        }
    }

    /**
     * One Android widget at its chosen size. Hold it for its menu. In Resize (from the menu) it gets yellow handles:
     * drag the right edge for width, the bottom edge for height, the corner for both, then tap Done.
     */
    @Composable
    private fun WidgetBox(slot: WidgetSlot, rowWidthPx: Float) {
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
        BoxWithConstraints(Modifier.fillMaxWidth((shownPct / 100f).coerceIn(0.25f, 1f)).height(shownH.dp).padding(horizontal = 4.dp)) {
            val widthDp = maxWidth.value.toInt()
            if (info == null) {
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
                WidgetView(slot.widgetId, info, widthDp, slot.heightDp) { Nav.sheet = Sheet.WidgetMenu(slot.widgetId) }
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
                Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(K.Page.copy(alpha = 0.85f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Words(livePct.roundToInt().toString() + "% · " + liveH.roundToInt() + " high", 12)
                    }
                    Button("Done", main = true) { save(); Nav.resizing = null }
                }
            }
        }
    }

    /** An Android widget's own view, told its size, with a hold calling [onHold]. */
    @Composable
    fun WidgetView(widgetId: Int, info: android.appwidget.AppWidgetProviderInfo, widthDp: Int, heightDp: Int, onHold: (() -> Unit)?) {
        AndroidView(
            factory = { ctx -> Widgets.host.createView(ctx, widgetId, info).apply { setPadding(0, 0, 0, 0) } },
            modifier = Modifier.fillMaxSize(),
            update = { v ->
                (v as? KueWidgetView)?.onHold = onHold
                val size = "$widthDp x $heightDp"
                if (v.tag != size) {
                    v.tag = size
                    Widgets.tellSize(v, widthDp, heightDp)
                }
            },
        )
    }
}
