package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * The home screen (Kevin, 9 December 2026, from his Microsoft Launcher screens: "the quickest way for me to find what
 * I need"): widgets at the top, the grid of apps and folders under them, the dock along the bottom. Swipe up for All
 * apps, swipe down for the notifications, hold an empty spot for widgets, wallpaper and settings.
 */
object Home {
    @Composable
    fun Screen(onChooseHome: () -> Unit) {
        val context = LocalContext.current
        val layout = Store.layout
        val scroll = rememberScrollState()
        LaunchedEffect(Nav.homePresses) { scroll.animateScrollTo(0) }
        val far = with(LocalDensity.current) { 90.dp.toPx() }
        // Swipe up past the end opens All apps; swipe down past the top pulls the notifications down (or opens search).
        val swipes = remember {
            object : NestedScrollConnection {
                var pulled = 0f
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput) pulled += available.y
                    return Offset.Zero
                }
                override suspend fun onPreFling(available: Velocity): Velocity {
                    val p = pulled
                    pulled = 0f
                    when {
                        p < -far -> Nav.drawer = true
                        p > far -> if (Phone.swipeDown == 1) { Drawer.searchFirst = true; Nav.drawer = true } else pullDownNotifications(context)
                    }
                    return Velocity.Zero
                }
            }
        }
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .nestedScroll(swipes)
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { Nav.sheet = Sheet.HomeMenu }) }
                    .onGloballyPositioned { Drags.homeArea = it.boundsInRoot() }
                    .verticalScroll(scroll)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                if (!Nav.isHome && !Phone.homeBannerAway) HomeBanner(onChooseHome)
                for (slot in layout.widgets) key(slot.widgetId) { WidgetBox(slot) }
                if (layout.widgets.isEmpty() && layout.home.isEmpty() && Apps.loaded) {
                    Words("Hold an empty spot for widgets. Swipe up for all your apps.", 14, K.Ink, modifier = Modifier.padding(24.dp))
                }
                Spacer(Modifier.height(8.dp))
                Grid(layout.home, Zone.HOME, Phone.columns, Phone.labels)
            }
            Dock(layout.dock)
        }
    }

    /** Until KuePhone is the phone's home screen: one line and one button that makes it so. */
    @Composable
    private fun HomeBanner(onChooseHome: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(K.Panel.copy(alpha = 0.92f)).border(1.dp, K.Edge, RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words("Make KuePhone your home screen", 14, modifier = Modifier.weight(1f))
            Button("Choose", main = true, onClick = onChooseHome)
            Spacer(Modifier.width(6.dp))
            KueSettings.CloseButton(K.look, "Not now", 40.dp) { Phone.homeBannerAway = true }
        }
    }

    /** Apps and folders in rows of [columns], each with its place recorded for dragging. */
    @Composable
    fun Grid(items: List<Item>, zone: Zone, columns: Int, labels: Boolean) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEachIndexed { c, item ->
                        key(item.id) { Cell(item, zone, r * columns + c, labels, Modifier.weight(1f)) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    /** The dock: up to five, no names, on a soft dark strip; swipe up on it for All apps. */
    @Composable
    private fun Dock(items: List<Item>) {
        var pulled by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 50.dp.toPx() }
        Column(
            Modifier.fillMaxWidth()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> pulled += d },
                    onDragStopped = { v -> if (pulled < -far || v < -1200f) Nav.drawer = true; pulled = 0f },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The handle: a tap opens All apps too.
            Box(
                Modifier.size(width = 72.dp, height = 22.dp).clip(RoundedCornerShape(11.dp))
                    .clickable(role = Role.Button, onClickLabel = "All apps") { Nav.drawer = true },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(width = 40.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.85f))) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(RoundedCornerShape(26.dp))
                    .background(Color(0x99000000)).heightIn(min = (Phone.iconDp + 20).dp)
                    .onGloballyPositioned { Drags.dockArea = it.boundsInRoot() }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { i, item -> key(item.id) { Cell(item, Zone.DOCK, i, labels = false, modifier = Modifier.weight(1f)) } }
                repeat(Layout.DOCK_MAX - items.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    /**
     * One app or folder: its icon (with a count when it has notifications), its name under it, and tap, hold and drag.
     * [zone] is null for All apps and folders, where it can't be dropped onto.
     */
    @Composable
    fun Cell(item: Item, zone: Zone?, index: Int, labels: Boolean, modifier: Modifier = Modifier, fromDrawer: Boolean = false, inFolder: String? = null, onOpened: () -> Unit = {}) {
        val context = LocalContext.current
        val size = Phone.iconDp.dp
        val dragging = Drags.now?.item?.id == item.id && !fromDrawer
        if (zone != null) DisposableEffect(item.id) { onDispose { Drags.cells.remove(item.id) } }
        val label = when (item) {
            is AppItem -> Apps.byKey[item.key]?.label ?: ""
            is FolderItem -> item.name
        }
        val canDrag = inFolder == null
        Column(
            modifier
                .then(if (zone != null) Modifier.onGloballyPositioned { Drags.cells[item.id] = CellPlace(zone, index, it.boundsInRoot()) } else Modifier)
                .holdAndDrag(
                    key = item.id,
                    onTap = {
                        when (item) {
                            is AppItem -> Apps.byKey[item.key]?.let { Apps.open(context, it); onOpened() }
                            is FolderItem -> Nav.sheet = Sheet.FolderView(item.id)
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
                    is AppItem -> Apps.byKey[item.key]?.pkg?.let { Dots.counts[it] } ?: 0
                    is FolderItem -> item.apps.sumOf { k -> Apps.byKey[k]?.pkg?.let { Dots.counts[it] } ?: 0 }
                }
                if (count > 0) Badge(count, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp))
                if (fromDrawer && item is AppItem) Apps.byKey[item.key]?.takeIf { Phone.isNew(it) }?.let {
                    Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(K.KueBlue).border(2.dp, K.Page, CircleShape))
                }
            }
            if (labels) {
                Spacer(Modifier.height(4.dp))
                Label(label)
            }
        }
    }

    /** An icon's name: white with a soft shadow so it reads on any wallpaper; shrinks rather than being cut short. */
    @Composable
    fun Label(text: String) {
        BasicText(
            text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            style = TextStyle(
                color = Color.White, fontFamily = K.Poppins, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center,
                lineHeight = 14.sp, shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1.5f), 5f),
            ),
            maxLines = 2,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
        )
    }

    /** How many notifications an app has, in a small yellow circle. */
    @Composable
    fun Badge(count: Int, modifier: Modifier = Modifier) {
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
                AndroidView(
                    factory = { ctx -> Widgets.host.createView(ctx, slot.widgetId, info).apply { setPadding(0, 0, 0, 0) } },
                    modifier = Modifier.fillMaxSize(),
                    update = { v ->
                        (v as? KueWidgetView)?.onHold = { Nav.sheet = Sheet.WidgetMenu(slot.widgetId) }
                        val size = "$widthDp x ${slot.heightDp}"
                        if (v.tag != size) {
                            v.tag = size
                            Widgets.tellSize(v, widthDp, slot.heightDp)
                        }
                    },
                )
            }
        }
    }
}
