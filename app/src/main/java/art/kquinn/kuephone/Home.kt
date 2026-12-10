package art.kquinn.kuephone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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

/**
 * The home screen (v2, 9 December 2026). Kevin: folders like his Microsoft Launcher home screen that "can extend to next
 * page". Widgets at the top of the first page, the grid of apps and folders under them flowing on to further pages
 * (swipe left and right), page dots, a playing-now strip, and the dock along the bottom. Swipe up, swipe down, double
 * tap and the Home button do what is chosen in Settings › KuePhone › Gestures; hold an empty spot for widgets,
 * wallpaper, sorting and settings.
 */
object Home {
    /** How tall one icon with its name is, and the room between rows. */
    private fun cellHeight(): Dp = (8 + Phone.iconDp + if (Phone.labels) 34 else 0).dp
    private val ROW_GAP = 10.dp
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
                val widgetsH = layout.widgets.fold(0.dp) { acc, w -> acc + (w.heightDp + 8).dp }
                val pageH = maxHeight - DOTS
                val firstRows = ((pageH - banner - widgetsH - 16.dp) / rowH).toInt().coerceAtLeast(0)
                val otherRows = ((pageH - 8.dp) / rowH).toInt().coerceAtLeast(1)
                val pages = Paging.split(layout.home.size, firstRows * columns, otherRows * columns)
                val pager = rememberPagerState { pages.size }
                LaunchedEffect(Nav.homePresses) { if (Nav.homePresses > 0) pager.animateScrollToPage(0) }
                // While an icon is dragged to the left or right edge, the pages turn.
                val widthPx = constraints.maxWidth.toFloat()
                val edge = with(LocalDensity.current) { 28.dp.toPx() }
                val dragging = Drags.now != null
                LaunchedEffect(dragging, pages.size) {
                    while (dragging) {
                        val x = Drags.now?.at?.x ?: break
                        val p = pager.currentPage
                        when {
                            x < edge && p > 0 -> { pager.animateScrollToPage(p - 1); delay(650) }
                            x > widthPx - edge && p < pages.size - 1 -> { pager.animateScrollToPage(p + 1); delay(650) }
                            else -> delay(80)
                        }
                    }
                }
                LaunchedEffect(pager.currentPage, pages) {
                    val r = pages.getOrNull(pager.currentPage)
                    Drags.pageEnd = if (r == null || r.isEmpty()) (r?.first ?: Int.MAX_VALUE) else r.last + 1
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
                                for (slot in layout.widgets) key(slot.widgetId) { WidgetBox(slot) }
                                if (layout.widgets.isEmpty() && layout.home.isEmpty() && Apps.loaded) {
                                    Words("Hold an empty spot for widgets and to sort your apps into folders. Swipe up for all your apps.", 14, K.Ink, modifier = Modifier.padding(24.dp))
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            val range = pages.getOrNull(p)
                            if (range != null && !range.isEmpty()) {
                                val from = range.first.coerceIn(0, layout.home.size)
                                val to = (range.last + 1).coerceIn(from, layout.home.size)
                                Grid(layout.home.subList(from, to), Zone.HOME, columns, Phone.labels, startIndex = from)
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
        val label = when (item) {
            is AppItem -> Apps.labelOf(item.key)
            is FolderItem -> item.name
        }
        val canDrag = inFolder == null && !Phone.layoutLocked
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
                        }
                    },
                    onDragStart = if (canDrag) { at: Offset -> Drags.start(item, fromDrawer, at) } else null,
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
                }
                val count = if (!Phone.dots) 0 else when (item) {
                    is AppItem -> countFor(item.key)
                    is FolderItem -> item.apps.sumOf { countFor(it) }
                }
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

    /** One Android widget, at its chosen height across the screen. Hold it for its menu. */
    @Composable
    private fun WidgetBox(slot: WidgetSlot) {
        val info = remember(slot.widgetId) { Widgets.info(slot.widgetId) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).height(slot.heightDp.dp)) {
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
