package art.kquinn.kuephone

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The pop-up sheets that rise from the bottom (Kevin, 7 December 2026: "Bottom up is better"). */
sealed class Sheet {
    /** An app's menu. [folderId] when it was held inside that folder; [fromDrawer] when held in All apps. */
    data class AppMenu(val key: String, val folderId: String? = null, val fromDrawer: Boolean = false) : Sheet()
    data class FolderView(val id: String) : Sheet()
    data class FolderMenu(val id: String) : Sheet()
    data class WidgetMenu(val widgetId: Int) : Sheet()
    data object HomeMenu : Sheet()
    data object WidgetPicker : Sheet()
    data class PickFolder(val key: String) : Sheet()
    /** Renaming an app ([key]) or a folder ([folderId]). */
    data class Rename(val key: String? = null, val folderId: String? = null) : Sheet()
}

/** Where the person is: the home screen, All apps over it, Settings, a sheet. */
object Nav {
    var drawer by mutableStateOf(false)
    var settings by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    /** Goes up each time Home is pressed while KuePhone is showing: the home screen goes back to its top. */
    var homePresses by mutableIntStateOf(0)
        private set
    /** Whether KuePhone is the phone's chosen home screen (read again each time it comes back). */
    var isHome by mutableStateOf(true)

    fun home() {
        drawer = false
        settings = false
        sheet = null
        homePresses++
    }
}

/** A cell's place, for working out where a dragged icon lands. */
data class CellPlace(val zone: Zone, val index: Int, val bounds: Rect)

/** One icon being dragged: what it is, whether it came out of All apps, and where the finger is (on the screen). */
class Drag(val item: Item, val fromDrawer: Boolean, start: Offset) {
    var at by mutableStateOf(start)
}

object Drags {
    var now by mutableStateOf<Drag?>(null)
        private set
    val cells = HashMap<String, CellPlace>()
    var homeArea: Rect = Rect.Zero
    var dockArea: Rect = Rect.Zero

    fun start(item: Item, fromDrawer: Boolean, at: Offset) {
        now = Drag(item, fromDrawer, at)
    }

    fun move(at: Offset) { now?.at = at }

    fun cancel() { now = null }

    /** The finger has lifted: the icon goes where it was let go. */
    fun drop() {
        val d = now ?: return
        now = null
        val at = d.at
        val id = d.item.id
        val newItem = if (d.fromDrawer) d.item else null
        if (d.fromDrawer) Nav.drawer = false
        val hit = cells.entries.firstOrNull { it.value.bounds.contains(at) }
        if (hit != null) {
            val (targetId, place) = hit
            if (targetId == id) return
            val b = place.bounds
            val middle = Rect(b.left + b.width * 0.22f, b.top + b.height * 0.12f, b.right - b.width * 0.22f, b.bottom - b.height * 0.25f)
            if (d.item is AppItem && middle.contains(at)) {
                Store.update { it.dropOnto(id, targetId, Store.newId(), newItem) }
                return
            }
            var index = place.index + if (at.x > b.center.x) 1 else 0
            val from = Store.layout.where(id)
            if (from != null && from.first == place.zone && from.second < index) index -= 1
            Store.update { it.move(id, place.zone, index, newItem) }
            return
        }
        when {
            dockArea.contains(at) -> Store.update { it.move(id, Zone.DOCK, Int.MAX_VALUE, newItem) }
            homeArea.contains(at) -> Store.update { it.move(id, Zone.HOME, Int.MAX_VALUE, newItem) }
        }
    }
}

/**
 * A tap, a hold, and a hold then drag, on one icon (every Kue launcher icon): a quick tap calls [onTap]; holding
 * still and letting go calls [onHold] (the menu); holding then moving calls [onDragStart], [onDrag] as the finger
 * moves (places on the screen), and [onDrop] when it lifts. A scroll that starts on the icon is left to the page.
 */
@Composable
fun Modifier.holdAndDrag(
    key: Any,
    onTap: () -> Unit,
    onHold: () -> Unit,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: (Offset) -> Unit = {},
    onDrop: () -> Unit = {},
): Modifier {
    val where = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val start by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    return this.onGloballyPositioned { where[0] = it }.pointerInput(key) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            var cancelled = false
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                val r = waitForUpOrCancellation()
                if (r == null) cancelled = true
                r
            }
            if (cancelled) return@awaitEachGesture
            if (up != null) {
                up.consume()
                tap()
                return@awaitEachGesture
            }
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            fun onScreen(p: Offset): Offset = where[0]?.takeIf { it.isAttached }?.localToRoot(p) ?: p
            var moved = false
            var total = Offset.Zero
            var lifted = false
            while (true) {
                val event = awaitPointerEvent()
                val c = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) { c.consume(); lifted = true; break }
                total += c.positionChange()
                c.consume()
                if (!moved && start != null && total.getDistance() > slop) {
                    moved = true
                    start?.invoke(onScreen(c.position))
                }
                if (moved) drag(onScreen(c.position))
            }
            when {
                moved && lifted -> drop()
                moved -> Drags.cancel()
                lifted -> hold()
            }
        }
    }
}

/** Whether KuePhone is the phone's chosen home screen. */
fun isDefaultHome(context: Context): Boolean = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        context.getSystemService(android.app.role.RoleManager::class.java)?.isRoleHeld(android.app.role.RoleManager.ROLE_HOME) == true
    } else {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
    }
}.getOrDefault(false)

/** Pulls the phone's notifications down, as a swipe down on the status bar does. */
fun pullDownNotifications(context: Context) {
    runCatching {
        @Suppress("WrongConstant")
        val bar = context.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
    }.onFailure {
        Report.note("couldn't pull the notifications down: " + (it.cause?.message ?: it.message))
        Ui.say("This phone didn't let KuePhone pull the notifications down")
    }
}

object Ui {
    /** A short line saying what just happened, shown for a moment. */
    var told by mutableStateOf("")
        private set

    fun say(text: String) { told = text }

    @Composable
    fun App(onAddWidget: (android.appwidget.AppWidgetProviderInfo) -> Unit, onChooseHome: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        LaunchedEffect(told) { if (told.isNotEmpty()) { delay(2500); told = "" } }
        // KuePhone is the home screen: Back never leaves it. Anything open over it closes first (below).
        BackHandler(enabled = true) { }
        BackHandler(enabled = Nav.drawer && Nav.sheet == null && !Nav.settings) { Nav.drawer = false }
        BackHandler(enabled = Nav.settings && Nav.sheet == null) { Nav.settings = false }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Behind the home screen: the wallpaper as it is, a little darker, or the Kue dark blue.
                when (Phone.background) {
                    1 -> Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                    2 -> Box(Modifier.fillMaxSize().background(K.Page))
                }
                Home.Screen(onChooseHome)
                Drawer.Panel()
                if (Nav.settings) {
                    Box(Modifier.fillMaxSize().background(K.Page)) {
                        // Words in Settings can be held to select and copy (Kevin, 6 December 2026: text grab in every Kue
                        // app until it is finished). Not on the home screen, where a hold moves icons.
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                                SettingsPage.Show(onBack = { Nav.settings = false }, onChooseHome = onChooseHome)
                            }
                        }
                    }
                }
                Sheets.Show(onAddWidget)
                DragLayer()
                // What just happened, what the update is doing, and a newer KuePhone waiting: along the top.
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val line = told.ifEmpty { Updates.doing }
                    if (line.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) { Words(line, 14) }
                    }
                    Updates.offer?.let { latest ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words("KuePhone " + latest.name + " is ready", 14, modifier = Modifier.weight(1f))
                            Button("Update", main = true) { Updates.offer = null; scope.launch { say(Updates.updateByHand(context) { Updates.doing = it }); Updates.doing = "" } }
                            Spacer(Modifier.width(8.dp))
                            Button("Not now") { Updates.putOff = latest.code; Updates.offer = null }
                        }
                    }
                }
            }
        }
    }

    /** The icon being dragged, under the finger, a little bigger and lifted. */
    @Composable
    private fun DragLayer() {
        val d = Drags.now ?: return
        val size = Phone.iconDp.dp
        val half = with(LocalDensity.current) { (size * 1.15f / 2).toPx() }
        Box(
            Modifier.offset { IntOffset((d.at.x - half).roundToInt(), (d.at.y - half * 1.6f).roundToInt()) }
                .graphicsLayer { scaleX = 1.15f; scaleY = 1.15f; alpha = 0.95f }
                .shadow(12.dp, RoundedCornerShape(size * 0.28f)),
        ) {
            when (val item = d.item) {
                is AppItem -> AppIcon(item.key, size)
                is FolderItem -> FolderIcon(item, size)
            }
        }
    }
}

/** An app's own icon, read off the main thread and kept; a soft square until it is ready. */
@Composable
fun AppIcon(key: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val known = Apps.byKey[key]
    val bmp = androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, key, px, known) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Apps.icon(context, key, px) }
    }.value
    if (bmp != null) Image(bmp, contentDescription = null, modifier = modifier.size(size))
    else Box(modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(K.Raised.copy(alpha = 0.6f)))
}

/** A folder's icon: a dark rounded square with its first four apps small inside, as on Kevin's phone. */
@Composable
fun FolderIcon(folder: FolderItem, size: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        Modifier.size(size).clip(shape).background(Color(0xD90A0F1A)).border(1.dp, K.Edge, shape).padding(size * 0.1f),
        contentAlignment = Alignment.Center,
    ) {
        val mini = size * 0.36f
        Column(verticalArrangement = Arrangement.spacedBy(size * 0.06f)) {
            for (row in folder.apps.take(4).chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.06f)) {
                    for (k in row) AppIcon(k, mini)
                    if (row.size == 1) Spacer(Modifier.size(mini))
                }
            }
        }
    }
}
