// v2027.1.1.2
package art.kquinn.kuephone

import android.app.role.RoleManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import art.kquinn.kuephone.KueSettings.surface
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The pop-up sheets that rise from the bottom. */
sealed class Sheet {
    /** An app's menu. [folderId] when it was held inside that folder; [fromDrawer] when held in All apps. */
    data class AppMenu(val key: String, val folderId: String? = null, val fromDrawer: Boolean = false) : Sheet()

    data class FolderView(val id: String) : Sheet()

    data class FolderMenu(val id: String) : Sheet()

    /** The card's "Most used" folder, opened. */
    data object MostUsed : Sheet()

    /** One health reading's last seven days ([key] as in [Health.ALL]), when KueHealth isn't on this phone. */
    data class HealthWeek(val key: String) : Sheet()

    /** The rows of apps: how many, and in what order. */
    data object AppRows : Sheet()

    /** A folder's look: name, colour, icon, cover, and which apps are in it. */
    data class FolderStyle(val id: String) : Sheet()

    data class FolderPick(val id: String) : Sheet()

    data class WidgetMenu(val widgetId: Int) : Sheet()

    /** Asked once when the rows of apps have gone from the home screen: are they wanted back ([Dashboard])? */
    data object DashboardBack : Sheet()

    data object HomeMenu : Sheet()

    /** The home screen's sorting, a tap in from its menu. */
    data object Tidy : Sheet()

    /** Adding to the page showing, or to the box of [with]. */
    data class AddPanel(val with: Int? = null, val tab: PanelsSheet.Tab = PanelsSheet.Tab.PANELS) : Sheet()

    /** The plain buttons, to tick on or off in the dock. */
    data object Buttons : Sheet()

    /** What app [key] shows in place of its own icon. */
    data class Cover(val key: String) : Sheet()

    /** Which AI the Ask AI button opens. */
    data object AiPick : Sheet()

    /** People's photos to put on the page showing, or in the dock. */
    data class People(val dock: Boolean) : Sheet()

    /** The Phone button: by phone or by another app; [always] sets what it does from now on. */
    data class CallWith(val always: Boolean) : Sheet()

    /** The people app [pkg] can ring. */
    data class CallPeople(val pkg: String) : Sheet()

    /** The ways to ring one person. */
    data class DialWays(val dial: Int) : Sheet()

    /** What is person [id]'s own: how they are called, and their ringtone. */
    data class Person(val id: Long, val name: String) : Sheet()

    /** What is behind the count on button [key]. */
    data class Waiting(val key: String) : Sheet()

    /** The ringtones, for the phone; or for when [person], called [name], rings. */
    data class Ringtone(val person: Long? = null, val name: String = "") : Sheet()

    data object WidgetPicker : Sheet()

    /** Choosing an app's pop-up widget (shown when its icon is swiped up). */
    data class ShutterPicker(val key: String) : Sheet()

    /** An app's pop-up widget, risen from its icon. */
    data class Shutter(val key: String, val widgetId: Int) : Sheet()

    data class PickFolder(val key: String) : Sheet()

    /** A few seconds before the app [key] opens; [go] opens it. */
    class Breath(val key: String, val go: () -> Unit) : Sheet()

    /** A folder that has gone, and was still there on [day], to put back or not. */
    data class FoldersBack(val day: String) : Sheet()

    /** Which folder the button [widgetId], on a page or in the dock, is to go in. */
    data class ButtonFolder(val widgetId: Int) : Sheet()

    /** Renaming an app ([key]) or a folder ([folderId]). */
    data class Rename(val key: String? = null, val folderId: String? = null) : Sheet()

    /** Choosing what a gesture does. */
    data class Gesture(val name: String) : Sheet()

    /** Choosing the app a gesture opens. */
    data class GestureApp(val name: String) : Sheet()

    /** Sorting every app into folders: the question first. */
    data object SortAsk : Sheet()

    data object IconPacks : Sheet()

    /** The clock on a resting phone. */
    data object Screensaver : Sheet()

    /** Voice: how it speaks, sends and reads out. */
    data object Voice : Sheet()

    data object VoiceHold : Sheet()

    /** Asks before a second page is made while the home screen is kept to one ([Pages.more]). */
    data object MorePages : Sheet()

    /** KuePhone's dialler, messages and spam checks. */
    data object CallsTexts : Sheet()

    data object SpamCalls : Sheet()

    /** Whether calls by WhatsApp stay in KuePhone, and what that needs. */
    data object StayCalls : Sheet()

    /** Recording calls: setting it up, one step at a time, and how it is done. */
    data object CallTape : Sheet()

    /** SOS: who is rung, and what is sent. */
    data object Sos : Sheet()

    /** The SIM cards, and the contacts on them. */
    data object Sim : Sheet()

    /** Hiding and showing apps in All apps, as a tick list. */
    data object HiddenApps : Sheet()

    /** Choosing and ordering the feed's cards. */
    data object FeedEdit : Sheet()

    /** Starting KuePhone again from the beginning: the question first. */
    data object ResetAsk : Sheet()

    /** A sticky note being written or changed ([index] -1 for a new one). */
    data class Note(val index: Int) : Sheet()

    /** The browser web searches open in. */
    data object SearchBrowser : Sheet()

    /** Profiles: switch to one, add one, or set one's time. */
    data object ProfilePick : Sheet()

    data object ProfileAdd : Sheet()

    data class ProfileEdit(val name: String) : Sheet()

    /** Apps whose notification dots are off. */
    data object NoDots : Sheet()

    /** The Kue card's week of weather, and where its weather is for. */
    data object Weather : Sheet()

    data object WeatherPlace : Sheet()

    data object SearchEngine : Sheet()

    /** What is on one day (yyyy-mm-dd), tapped in the diary panel's week. */
    data class DiaryDay(val day: String) : Sheet()

    /** The card's Settings: the phone's own settings, or KuePhone's. */
    data object SettingsPick : Sheet()

    /** Which calendars the Kue card shows (from the card's hold menu). */
    data object CardCalendars : Sheet()

    /** Putting a website on the home screen ([address] filled in when it came from search). */
    data class AddWeb(val address: String = "") : Sheet()

    /** Choosing who is on quick dial [id] (0: the card's; else a Quick dial panel's widget number). */
    data class DialEdit(val id: Int) : Sheet()

    /** Rows, columns and sizes changed with the home screen in view ([Arrange]); [dial]: that quick dial's instead. */
    data class Arrange(val dial: Int? = null) : Sheet()

    /** Everyone on quick dial [id], from its "+N". */
    data class DialAll(val id: Int) : Sheet()

    /** The dock's own menu (held on an empty part of it): add to it, and how it looks. */
    data object DockMenu : Sheet()

    /** Adding apps and folders to the dock. */
    data object DockAdd : Sheet()

    /** Choosing an apps and folders box's things and rows. */
    data class BoxEdit(val id: Int) : Sheet()

    /** What a bar of buttons has on it, and in what order. */
    data class BarEdit(val id: Int) : Sheet()

    /** Asked before the website or shortcut [key] is deleted from everywhere on the home screen. */
    data class DeletePin(val key: String) : Sheet()

    /** [name] ([person]), held on quick dial [id]. */
    data class DialHeld(val id: Int, val person: Long, val name: String) : Sheet()

    /**
     * Where the app [key] should be filed: the folder suggested, another, or left as it is; then the next in [queue].
     */
    data class FileApp(val key: String, val queue: List<String> = emptyList()) : Sheet()
}

/** Where the person is: the home screen, All apps over it, Settings, a sheet. */
object Nav {
    /** The Settings group to open at, once (the home screen menu's Look and feel opens "look"). */
    var settingsAt: String? = null
    /** The dock's second row showing (after a swipe up on the dock). */
    var dockOpen by mutableStateOf(false)
    /** Whether the feed page is the one showing. */
    var onFeed by mutableStateOf(false)
    var drawer by mutableStateOf(false)
    var settings by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    /** Goes up each time Home is pressed while KuePhone is showing: the home screen goes back to its top. */
    var homePresses by mutableIntStateOf(0)
        private set

    /** Whether KuePhone is the phone's chosen home screen (read again each time it comes back). */
    var isHome by mutableStateOf(true)
    /** Goes up each time KuePhone comes back to the front, so screens can read the phone's settings again. */
    var resumes by mutableIntStateOf(0)
    /** The home screen page showing, and a page asked for (the pager turns to it). */
    var page by mutableIntStateOf(0)
    var goToPage by mutableStateOf<Int?>(null)
    /** The page overview (pinch in): the pages small, with their own controls. */
    var overview by mutableStateOf(false)
    /** The widget whose size is being changed with handles, or null. */
    var resizing by mutableStateOf<Int?>(null)

    /**
     * New apps still to be asked about ("Where should X go?"). An app is put on from another app (the Play Store), and
     * the Home press that brings KuePhone back closes whatever is open. So they wait here and are asked when KuePhone
     * shows.
     */
    var toFile by mutableStateOf<List<String>>(emptyList())

    /** Asks about the new apps waiting, after anything already being asked. */
    fun askToFile() {
        val q = toFile
        if (q.isEmpty()) return
        toFile = emptyList()
        sheet =
            when (val open = sheet) {
                is Sheet.FileApp -> open.copy(queue = open.queue + q.filter { it != open.key && it !in open.queue })
                else -> Sheet.FileApp(q[0], q.drop(1))
            }
    }

    /** Whether anything is open over the home screen. */
    val anythingOpen: Boolean
        get() = drawer || settings || sheet != null || resizing != null

    fun home() {
        resizing = null
        dockOpen = false
        Pick.done()
        drawer = false
        settings = false
        sheet = null
        overview = false
        homePresses++
    }
}

/**
 * A place an icon can be dropped: an app or folder, an empty place ([gap]), or an empty cell [pad] places after the
 * page's last.
 */
data class CellPlace(
    val zone: Zone,
    val index: Int,
    val bounds: Rect,
    val pad: Int = 0,
    val gap: Boolean = false,
    val spot: Spot? = null,
)

/**
 * One icon being dragged: what it is, whether it came out of All apps (or out of the open folder [folderId]), and where
 * the finger is (on the screen).
 */
class Drag(val item: Item, val fromDrawer: Boolean, val start: Offset, val folderId: String? = null) {
    var at by mutableStateOf(start)
    /** The finger has been further than a little way from where it picked it up. */
    var away = false
}

/**
 * A widget or one of KuePhone's own things being dragged: its number and where the finger is. [box] is where it was on
 * the screen, so it is carried by the place it was picked up by.
 */
class WidgetDrag(
    val widgetId: Int,
    start: Offset,
    val box: Rect = Rect(start, 0f),
    val framed: Boolean = false,
) {
    /** The page it was picked up on. */
    val from: Int = if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
    var at by mutableStateOf(start)
    private val grab = start - box.topLeft
    val topLeft: Offset
        get() = at - grab
}

/**
 * Several apps and folders ticked to move together. Hold one and tap Select; tap others to tick them; then drag any
 * ticked one, or use the bar along the top.
 */
object Pick {
    val ids = mutableStateListOf<String>()
    val on: Boolean
        get() = ids.isNotEmpty()

    fun start(id: String) {
        ids.clear()
        ids.add(id)
    }

    fun flip(id: String) {
        if (id in ids) ids.remove(id) else ids.add(id)
    }

    fun done() {
        ids.clear()
    }
}

object Drags {
    var now by mutableStateOf<Drag?>(null)
        private set

    /** A widget being dragged, and every widget's page and place on the screen. */
    var widget by mutableStateOf<WidgetDrag?>(null)
        private set

    val widgetCells = HashMap<Int, Pair<Int, Rect>>()
    /** The touch something has taken, so that what it is inside doesn't take its hold as well. */
    var taken: PointerId? = null

    /** Each home page's grid on the screen. */
    val grids = HashMap<Int, Rect>()

    /**
     * The home screen as it would be if what is dragged were let go now, for the page to show meanwhile; null when it
     * would go nowhere.
     */
    var shown by mutableStateOf<Layout?>(null)
        private set

    /** The folder a button is held over, which it goes in if it is let go now. */
    var folder by mutableStateOf<String?>(null)
        private set

    /** What [shown] was worked out for, so it is only when where it would go changes. */
    private var aim: Any? = null
    private var aimIn: Layout? = null

    fun startWidget(widgetId: Int, at: Offset, box: Rect? = null, framed: Boolean = false) {
        Nav.resizing = null
        aim = null
        shown = null
        widget = WidgetDrag(widgetId, at, box ?: widgetCells[widgetId]?.second ?: Rect(at, 0f), framed)
    }

    /** Over the dock with most of itself: a tall one held by its foot and pushed to the bottom of the page isn't. */
    fun inDock(w: WidgetDrag): Boolean =
        dockArea.contains(w.at) && (w.topLeft.y + w.box.height / 2f > dockArea.top || Store.layout.small(w.widgetId))

    /** The home screen with [w] a box of its own, out of any it was in with others. */
    private fun apart(w: WidgetDrag): Layout {
        val l = Store.layout
        val g = Store.grid
        if (l.boxOf(w.widgetId) == null || g == null) return l
        val has = l.roomOf(w.widgetId, Store.wide)
        if (l.small(w.widgetId))
            return l.outOfBox(
                w.widgetId,
                Panels.buttonPct(g.cols),
                Panels.startHeight(l.panelWidgets[w.widgetId].orEmpty()),
                Store.wide,
                g,
            )
        val pct = (100f * has.w / Store.wide).roundToInt().let { if (it > 70) 100 else it.coerceAtLeast(25) }
        return l.outOfBox(w.widgetId, pct, (has.h + BOX_Y * 2).roundToInt() + Phone.gapUnderDp, Store.wide, g)
    }

    /** Where the dock's line of buttons is on the screen. */
    var dockLine = Rect.Zero

    /** The home screen with [w] let go in the dock where it is now. */
    fun inDockAt(w: WidgetDrag): Layout {
        val l = apart(w)
        val middle =
            if (l.widgets.any { it.widgetId == w.widgetId && it.page == Layout.DOCK_PAGE })
                w.topLeft.x + w.box.width / 2f
            else w.at.x
        val line = if (dockLine.width > 0f) dockLine else dockArea
        return l.leftBy(w.widgetId, Store.grid) {
            l.dropInDock(w.widgetId, (middle - line.left) / line.width.coerceAtLeast(1f) * 100f)
                ?: l.orderDock(w.widgetId, dockBefore(w))
        }
    }

    /**
     * The dock widget that [w], over the dock, would go just before: the first past the finger on its line, or on a
     * line below.
     */
    fun dockBefore(w: WidgetDrag): Int? =
        Store.layout.widgets
            .filter { it.page == Layout.DOCK_PAGE && it.widgetId != w.widgetId }
            .firstOrNull { o ->
                val b = widgetCells[o.widgetId]?.second ?: return@firstOrNull false
                w.at.y < b.top || w.at.y <= b.bottom && w.at.x < b.center.x
            }
            ?.widgetId

    /** For something of KuePhone's, [tall] dp high, the row under its top and how far down in it. */
    private fun settle(w: WidgetDrag, tall: Int, close: Boolean = false): Pair<Int, Int>? {
        val g = Store.grid ?: return null
        val b = grids[Nav.page]?.takeIf { it.height > 0f } ?: return null
        if (!isPanelWidget(w.widgetId)) return null
        return g.settle((w.topLeft.y - b.top) / (b.height / g.rows) * g.rowDp, tall.toFloat(), Nav.page, close)
    }

    /** The place on the page showing that what is dragged would take, by its own top left. Null off the grid. */
    private fun spotUnder(w: WidgetDrag, tall: Int): Spot? {
        val g = Store.grid ?: return null
        val b = grids[Nav.page] ?: return null
        if (Nav.onFeed || inDock(w) || b.width <= 0f || b.height <= 0f) return null
        return Spot(
            Nav.page,
            settle(w, tall, true)?.first ?: ((w.topLeft.y - b.top) / (b.height / g.rows)).roundToInt(),
            ((w.topLeft.x - b.left) / (b.width / g.cols)).roundToInt(),
        )
    }

    /** Over the middle of a box: which, and where in its inside, in dp. */
    private data class Into(val with: Int, val x: Float, val y: Float)

    /**
     * The box [w] is held over, when it would go in it: over its middle, as with an app and a folder. Over its top or
     * foot it goes above or below; something big has to be nearer the middle, so it can still be put between two.
     */
    private fun into(w: WidgetDrag): Into? {
        val l = Store.layout
        val g = Store.grid ?: return null
        val b = grids[Nav.page]?.takeIf { it.height > 0f && it.width > 0f } ?: return null
        val kind = l.panelWidgets[w.widgetId]
        if (kind == null || kind == Panels.BOX || kind == Panels.ROWS || Nav.onFeed || inDock(w)) return null
        val dp = b.height / (g.rows * g.rowDp)
        val x = (w.at.x - b.left) / dp
        val y = (w.at.y - b.top) / dp
        val colW = b.width / dp / g.cols
        val drawn = l.drawnOn(Nav.page, g)
        for (o in l.widgets) {
            if (o.page != Nav.page || o.widgetId == w.widgetId || !isPanelWidget(o.widgetId)) continue
            val other = l.panelWidgets[o.widgetId]
            if (other == null || other == Panels.ROWS || other == Panels.TOOLS) continue
            val d = drawn[o.widgetId] ?: continue
            val top = o.row * g.rowDp + d.sits
            val tall = d.tall - Phone.gapUnderDp
            val left = o.col * colW
            if (x < left || x > left + o.spanOn(g, o.page).second * colW || y < top || y > top + tall) continue
            val edge =
                if (l.boxOf(w.widgetId) == o.widgetId) 0f
                else if (kind in Panels.BUTTONS) minOf(14f, tall * 0.2f) else tall * 0.3f
            if (y < top + edge || y > top + tall - edge) return null
            return Into(o.widgetId, x - left - Phone.widgetGapDp / 2f - BOX_X, y - top - BOX_Y)
        }
        return null
    }

    /** [w] let go on the page at [to]: the home screen then, or null when the page has no place for it at all. */
    private fun onPage(w: WidgetDrag, to: Spot): Layout? {
        val g = Store.grid ?: return null
        val id = w.widgetId
        // What was together there stays so without it, wherever it goes.
        val l =
            apart(w).let { l ->
                val from = l.widgets.firstOrNull { it.widgetId == id }?.page
                if (l.small(id) || from != to.page || l.together(from, g)) l.liftedFrom(id, g) else l
            }
        val slot = l.widgets.firstOrNull { it.widgetId == id } ?: return null
        val (rs, cs) = slot.onRows().spanOn(g, to.page)
        val at = settle(w, slot.heightDp)
        // It goes where it is let go and the others make way.
        fun making(): Layout? =
            if (at == null) null
            else
                l.fitPanel(
                    id,
                    to.page,
                    at.first * g.rowDp + at.second,
                    slot.heightDp.toFloat(),
                    to.col.coerceIn(0, g.cols - cs),
                    cs,
                    g,
                    if (slot.page != to.page || slot.row < 0) null
                    else slot.row * g.rowDp + (l.drawnOn(to.page, g)[id]?.sits ?: 0f),
                )
        if (!l.small(id))
            making()?.let {
                return it
            }
        // A small one: just where it is let go; if that takes a row that isn't free, as near as it can sit without it.
        for (close in listOf(false, true)) {
            val (row, down) = settle(w, slot.heightDp, close) ?: break
            val rows = slot.copy(down = down, over = 0).spanOn(g, to.page).first
            val land = l.landing(id, to.copy(row = row), rows, cs, g)
            if (land != null && land.spot.row == row && land.rows == rows) return l.place(id, land, g, down)
        }
        val land = l.landing(id, to, rs, cs, g)
        // Nowhere free: the boxes make way for a small one too.
        return if (land != null) l.place(id, land, g) else making()
    }

    /**
     * The folder [w] is over, when it is a button: anywhere on one in the dock, where its row takes nothing else of
     * KuePhone's, and over the middle of one on a page or in the rows of apps, as with an app.
     */
    private fun folderUnder(w: WidgetDrag): String? {
        val l = Store.layout
        if (!l.small(w.widgetId)) return null
        fun middle(b: Rect) = Rect(b.left + b.width * 0.2f, b.top, b.right - b.width * 0.2f, b.bottom - b.height * 0.2f)
        return cells.entries
            .firstOrNull { (id, p) ->
                onShowingPage(p) &&
                    l.folder(id) != null &&
                    (if (p.zone == Zone.DOCK) p.bounds else middle(p.bounds)).contains(w.at)
            }
            ?.key
            ?: if (!cardShowing()) null
            else cardCells.entries.firstOrNull { (id, b) -> l.folder(id) != null && middle(b).contains(w.at) }?.key
    }

    /** What the page shows for where [widget] is now. */
    fun look() {
        val w = widget ?: return
        val l = Store.layout
        folder = folderUnder(w)
        if (folder != null) {
            aim = folder
            aimIn = l
            shown = null
            return
        }
        val on = into(w)
        val tall = l.widgets.firstOrNull { it.widgetId == w.widgetId }?.heightDp ?: 84
        val spot = if (on == null) spotUnder(w, tall) else null
        // Where in a box counts by what it is beside; on a page, by the row and a third of its height.
        val now: Any? =
            when {
                on != null -> {
                    val rest = l.tilesWith(on.with).let { if (w.widgetId in it.ids) it.without(w.widgetId) else it }
                    val has = l.slotOf(on.with)?.let { insideOf(it, Store.wide) }
                    if (rest == null || has == null) null else on.with to l.aimedIn(rest, w.widgetId, on.x, on.y, has)
                }
                spot != null -> spot to ((settle(w, tall)?.second ?: 0) / 3)
                else -> null
            }
        if (now == aim && l === aimIn) return
        aim = now
        aimIn = l
        shown =
            when {
                on != null ->
                    l.fitIn(w.widgetId, on.with, Store.wide, on.x, on.y)?.let {
                        l.intoBox(w.widgetId, on.with, it, Store.grid)
                    }
                spot != null -> onPage(w, spot)
                // Out of its box, and nowhere yet.
                else -> null
            }?.tidyBoxes(alone = true)
    }

    fun moveWidget(at: Offset) {
        widget?.at = at
        look()
    }

    /**
     * The finger has lifted from something dragged: it goes where the page has been showing it; into the dock when it
     * is over that; onto another app's widget on the feed, before it (top half) or after it.
     */
    fun dropWidget() {
        val w = widget ?: return
        look()
        val made = shown
        val into = folder
        widget = null
        shown = null
        folder = null
        aim = null
        if (into != null) {
            FolderButtons.put(w.widgetId, into)
            return
        }
        val at = w.at
        val layout = Store.layout
        val slot = layout.slotOf(w.widgetId) ?: return
        // Let go where it was picked up: its frame, to size it, as when it is held and let go.
        // (On another page it was meant to move, however little the finger went; and one in its frame always moves.)
        val hair =
            (grids[Nav.page]?.let { b -> Store.grid?.let { g -> b.height / g.rows / g.rowDp.coerceAtLeast(1f) } }
                ?: 2f) * 10f
        val here = w.from == (if (Nav.onFeed) Layout.FEED_PAGE else Nav.page)
        val stayed =
            if (w.framed) made == null && !inDock(w)
            else (w.topLeft - w.box.topLeft).getDistance() < minOf(hair, minOf(w.box.width, w.box.height) * 0.3f)
        if (here && stayed) {
            Nav.resizing = w.widgetId
            return
        }
        if (made != null) {
            val was = layout.boxOf(w.widgetId)
            Store.update { made }
            Where.pushed(layout)
            val into = Store.layout.boxOf(w.widgetId)
            Report.note(
                "let go: " +
                    (layout.panelWidgets[w.widgetId] ?: "a widget") +
                    (if (was != null) " from a box" else " from page " + (slot.page + 1)) +
                    (if (into != null) " into a box" else " to page " + (Nav.page + 1))
            )
            // Its frame comes up, so it can be sized straight away.
            Nav.resizing = w.widgetId
            return
        }
        // In the dock: where the finger is among the others there. One already there keeps its size; let go where it
        // was, its frame comes up.
        if (inDock(w)) {
            val put = inDockAt(w)
            Store.update { put }
            if (Store.layout.widgets == layout.widgets || slot.page != Layout.DOCK_PAGE || w.framed)
                Nav.resizing = w.widgetId
            return
        }
        if (!Nav.onFeed) {
            if (grids[Nav.page]?.contains(at) == true)
                Ui.say(
                    "No room on this page. Make something shorter first, or drag it to the screen's edge " +
                        "for the next page."
                )
            return
        }
        val l = apart(w)
        val hit =
            widgetCells.entries.firstOrNull {
                it.key != w.widgetId && it.value.second.contains(at) && l.boxOf(it.key) == null
            }
        val g = Store.grid
        if (hit == null) {
            Store.update { l.leftBy(w.widgetId, g) { l.placeWidget(w.widgetId, Layout.FEED_PAGE, null) } }
            return
        }
        val (page, b) = hit.value
        val onPage = l.widgets.filter { it.page == page && it.widgetId != w.widgetId }
        val i = onPage.indexOfFirst { it.widgetId == hit.key }
        val before = if (at.y < b.center.y) hit.key else onPage.getOrNull(i + 1)?.widgetId
        Store.update { l.leftBy(w.widgetId, g) { l.placeWidget(w.widgetId, page, before) } }
    }

    val cells = HashMap<String, CellPlace>()
    /** The Kue card's rows of apps on the screen, and each app or folder there (to drop into the card). */
    var cardArea: Rect = Rect.Zero
    val cardCells = HashMap<String, Rect>()
    /** Each of the card's rows on the screen (0 the first). */
    val cardRows = HashMap<Int, Rect>()
    var homeArea: Rect = Rect.Zero
    var dockArea: Rect = Rect.Zero
    /** Where what the dock holds starts, under the blank at its head. */
    var dockInside = 0f
    /** In an open folder: each app's place, and the folder sheet's own area. */
    val folderCells = HashMap<String, Rect>()
    var folderArea: Rect = Rect.Zero

    fun start(item: Item, fromDrawer: Boolean, at: Offset, folderId: String? = null) {
        dockWanted = false
        lookAtDock(at)
        now = Drag(item, fromDrawer, at, folderId)
        RowsView.stopMoving()
        // Every step of a drag goes in the report, so a drop that doesn't land can be traced.
        Report.note(
            "drag start: " +
                (if (item is FolderItem) "folder" else "app") +
                " from " +
                (if (fromDrawer) "All apps"
                else if (folderId != null) "inside a folder"
                else if (item.id in Store.layout.cardItems) "the rows of apps" else placeOf(item.id)) +
                ", showing page " +
                (if (Nav.onFeed) "feed" else (Nav.page + 1).toString()) +
                (if (Pick.on) ", " + Pick.ids.size + " ticked" else "")
        )
    }

    fun move(at: Offset) {
        now?.let {
            it.at = at
            if ((at - it.start).getDistance() > (cells[it.item.id]?.bounds?.width ?: 0f) * CardMove.SIDE) it.away = true
        }
        lookAtDock(at)
        lookAtRows()
    }

    /**
     * One of the card's own apps or folders dragged over the card: the others in the row under the finger move along to
     * make room for it. Also looked at as a row slides under a finger held still.
     */
    fun lookAtRows(letGo: Boolean = false) {
        val d = now ?: return
        val mine =
            !d.fromDrawer &&
                d.folderId == null &&
                !(Pick.on && d.item.id in Pick.ids) &&
                d.item.id in Store.layout.cardItems
        if (!mine || !cardShowing() || !cardArea.contains(d.at)) {
            RowsView.stopMoving()
            // An app from a page, the dock or All apps: the rows stay still, and a folder there takes it on its middle
            // too.
            val on =
                if (
                    d.item !is AppItem ||
                        d.folderId != null ||
                        Pick.on && d.item.id in Pick.ids ||
                        !cardShowing() ||
                        !cardArea.contains(d.at)
                )
                    null
                else
                    cardCells.entries
                        .firstOrNull { (k, b) ->
                            Store.layout.item(k) is FolderItem &&
                                b.contains(d.at) &&
                                (d.at.x - b.left) / b.width in CardMove.SIDE..1 - CardMove.SIDE
                        }
                        ?.key
            RowsView.into = on
            return
        }
        val row = cardRows.entries.minByOrNull { abs(it.value.center.y - d.at.y) } ?: return
        RowsView.makeRoom(d.item.id, row.key, d.at.x - row.value.left, app = d.item is AppItem, letGo = letGo)
    }

    /**
     * Whether the dock's hidden second row is open for the drag. With the Kue card's rows on the screen it opens only
     * once the finger goes below them: opened as the drag starts, it would push the rows up from under the finger, and
     * what is let go would land in the wrong row, or in none. It shuts again as the finger goes up off what it holds.
     */
    var dockWanted by mutableStateOf(false)
        private set

    private fun lookAtDock(at: Offset) {
        val foot = if (cardShowing()) cardRows.values.maxOfOrNull { it.bottom } else null
        dockWanted =
            when {
                foot == null -> true
                dockWanted -> at.y >= dockInside
                else -> at.y > foot
            }
    }

    /**
     * A finger has come down with none on the screen before it: the touch is nobody's yet, and nothing is being
     * dragged, whatever became of the last one.
     */
    fun fresh() {
        taken = null
        if (now == null && widget == null && RowsView.moving == null && RowsView.into == null) return
        Report.note("something was still being dragged with no finger on the screen: let go of")
        cancel()
    }

    fun cancel() {
        if (now != null)
            Report.note(
                "drag cut off before the finger lifted (the touch was taken away), showing page " +
                    (if (Nav.onFeed) "feed" else (Nav.page + 1).toString())
            )
        now = null
        widget = null
        shown = null
        folder = null
        aim = null
        RowsView.stopMoving()
    }

    /** The finger has lifted: the icon goes where it was let go. */
    private fun intoDock(id: String, at: Int, newItem: Item?) {
        val next = Store.layout.placeInDock(id, at, newItem, Phone.dockMax)
        if (next == Store.layout) Ui.say("The dock is full. Take one out first, or add a second row in Settings.")
        else {
            Store.update { next }
            Where.inDock(id)
        }
    }

    /**
     * Where in the rows of apps a finger at [at] is, on them or nearest to them, with [group] being moved: the row
     * (null with one long row), and what comes next there (null: it is at the end).
     */
    internal fun inRows(at: Offset, group: Collection<String>): Pair<Int?, String?> {
        val shown = RowsView.shownRows
        val hit = cardCells.entries.firstOrNull { it.key !in group && it.value.contains(at) }
        val side = hit?.value?.let { (at.x - it.left) / it.width.coerceAtLeast(1f) } ?: 0f
        val row =
            shown.indexOfFirst { hit != null && hit.key in it }.takeIf { it >= 0 }
                ?: cardRows.entries.minByOrNull { abs(it.value.center.y - at.y) }?.key
        val there = row?.let { shown.getOrNull(it) }.orEmpty()
        val next =
            when {
                // Not on one: before the next one along, so over the Most used folder it goes first; past the last, the
                // end.
                hit == null ->
                    there
                        .filter { it !in group }
                        .firstOrNull { k -> cardCells[k]?.let { it.width > 0f && it.center.x > at.x } == true }
                side > 0.5f -> there.drop(there.indexOf(hit.key) + 1).firstOrNull { it !in group }
                else -> hit.key
            }
        return row.takeIf { shown.size > 1 } to next
    }

    /**
     * Whether the Kue card is on the page showing. A page swiped away keeps the last place it was seen on screen, so
     * without this a drop on page 2 would land in the card on page 1.
     */
    private fun cardShowing(): Boolean {
        val card = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return false
        return if (card.page == Layout.FEED_PAGE) Nav.onFeed else !Nav.onFeed && card.page == Nav.page
    }

    /** Whether the finger at [at] is over the card's rows of apps, which slide sideways themselves during a drag. */
    fun overCardRows(at: Offset): Boolean = cardShowing() && cardRows.values.any { at.y in it.top..it.bottom }

    /** A home place counts only on the page showing (for the same reason); the dock and others always count. */
    private fun onShowingPage(p: CellPlace): Boolean = p.spot == null || (!Nav.onFeed && p.spot.page == Nav.page)

    private fun placeOf(id: String): String {
        val w = Store.layout.where(id) ?: return "nowhere"
        if (w.first == Zone.DOCK) return "dock place " + (w.second + 1)
        val s = Store.layout.spots[id] ?: return "home, no place yet"
        return "page " + (s.page + 1) + " row " + (s.row + 1) + " column " + (s.col + 1)
    }

    /**
     * Every drop written to the report: where it started, what was under the finger, the page showing, where it ended
     * up.
     */
    fun drop() {
        val d = now ?: return
        val before = placeOf(d.item.id)
        val under =
            cells.entries
                .firstOrNull { onShowingPage(it.value) && it.value.bounds.contains(d.at) }
                ?.let { (k, v) ->
                    (if (k.startsWith("slot:") || k.startsWith("dslot:")) "empty place" else "an icon") +
                        " " +
                        (v.spot?.let { s -> "page " + (s.page + 1) + " row " + (s.row + 1) + " column " + (s.col + 1) }
                            ?: (v.zone.toString() + " " + v.index))
                }
                ?: if (dockArea.contains(d.at)) "the dock, no cell"
                else if (homeArea.contains(d.at)) "the page, no cell" else "outside"
        val group = if (Pick.on && d.item.id in Pick.ids) Pick.ids.size else 0
        val seen = cells.values.count { it.spot != null && it.spot.page == Nav.page }
        val hidden =
            cells.values.count { it.spot != null && it.spot.page == Nav.page && !homeArea.contains(it.bounds.center) }
        Report.note(
            "drop at x " +
                d.at.x.toInt() +
                " y " +
                d.at.y.toInt() +
                ": places known on this page " +
                seen +
                " (" +
                hidden +
                " of them off the screen)" +
                (if (cardShowing() && cardArea.contains(d.at)) ", over the rows of apps" else "")
        )
        val was = Store.layout
        dropIt()
        // From All apps: if apps that were on the home screen came out of their folder but landed nowhere, put it back.
        if (d.fromDrawer && d.item.keysIn().any { was.contains(it) && !Store.layout.contains(it) }) {
            Store.update { was }
            Report.note("drop from All apps landed nowhere: put back as it was")
        }
        Report.note(
            "drop " +
                (if (d.item is FolderItem) "folder" else "app") +
                (if (group > 1) " with $group ticked" else "") +
                ": from " +
                before +
                ", onto " +
                under +
                ", showing page " +
                (if (Nav.onFeed) "feed" else (Nav.page + 1).toString()) +
                " → " +
                placeOf(d.item.id)
        )
    }

    private fun dropIt() {
        val d = now ?: return
        lookAtRows(letGo = true)
        val moving = RowsView.moving
        val into = RowsView.into
        now = null
        RowsView.stopMoving()
        val at = d.at
        val id = d.item.id
        // Inside an open folder: drop on another app to change the order; let go outside the folder to take it out.
        val fid = d.folderId
        if (fid != null && d.item is AppItem) {
            val key = d.item.key
            if (folderArea.contains(at)) {
                val hit = folderCells.entries.firstOrNull { it.value.contains(at) }?.key
                val apps = Store.layout.folder(fid)?.apps ?: return
                if (hit != null && hit != key) {
                    val f = Store.layout.folder(fid)
                    Store.update { it.folderMove(fid, key, apps.indexOf(hit)) }
                    if (f != null && f.order != FolderOrder.OWN) Ui.say(f.name + " now keeps your own order")
                }
                return
            }
            Nav.sheet = null
            if (isButton(key)) {
                FolderButtons.takeOut(key, dock = dockArea.contains(at))
                return
            }
            // It gets its own icon and the folder keeps it, so every app has a folder. Take out, in the app's hold
            // menu, takes it out of the folder.
            val folder = Store.layout.folder(fid)?.name.orEmpty()
            if (Store.layout.hasIcon(key)) Ui.say(Apps.labelOf(key) + " already has its own icon")
            else {
                Store.update { it.besideFolder(key, fid) }
                Ui.say(Apps.labelOf(key) + " is on the home screen, and still in " + folder)
            }
            return
        }
        // From All apps, an app already on the home screen is moved from where it is. One in a folder gets its own icon
        // and stays in the folder; a whole group dragged as a folder takes its apps out of the folders they are in.
        var newItem = if (d.fromDrawer) d.item else null
        when (val n = newItem) {
            is AppItem -> if (Store.layout.hasIcon(n.key)) newItem = null
            is FolderItem -> Store.update { l -> n.apps.fold(l) { acc, k -> acc.unfiled(k) }.tidyFolders() }
            else -> {}
        }
        if (d.fromDrawer) Nav.drawer = false
        // Let go over the Kue card's rows of apps: into the card, before the one under the finger.
        if (cardShowing() && cardArea.contains(at)) {
            val group = if (!d.fromDrawer && Pick.on && id in Pick.ids) Pick.ids.toList() else listOf(id)
            // On the middle of a folder there: into it, and the rows stay as they were.
            val folder = into?.let { Store.layout.folder(it) }
            if (folder != null) {
                Store.update { it.dropOnto(id, folder.id, Store.newId(), newItem) }
                Ui.say(Apps.labelOf((d.item as AppItem).key) + " is in " + folder.name)
                return
            }
            val shown = RowsView.shownRows
            val inCard = group.any { it in Store.layout.cardItems }
            // The rows have already made room for it: it goes where the gap is.
            val made = moving?.takeIf { group.size == 1 && it.id == id }?.made(shown) { it }
            // Let go where it was picked up: nothing moves.
            if (made == shown || made == null && group.size == 1 && cardCells[id]?.contains(at) == true) return
            // Moving one already in the card by hand: the rows stay just as they show, in their own order from now on,
            // said in a line. One from outside joins rows that sort themselves where its use puts it.
            if (inCard && Phone.cardOrder != CardRows.OWN) {
                Store.update { it.keepRows(shown) }
                Phone.chooseCardOrder(CardRows.OWN)
                Ui.say("The rows now keep your own order. Hold one and pick a Row order to sort them again.")
            }
            if (made != null) {
                // With one long row showing, each keeps the row it will be back in when there are two.
                if (made.size > 1) Store.update { it.keepRows(made) }
                else Store.update { it.intoCard(id, before = made[0].getOrNull(made[0].indexOf(id) + 1)) }
                RowsView.reveal = id
                return
            }
            val (row, before) = inRows(at, group)
            Store.update { l ->
                group.fold(l) { acc, g -> acc.intoCard(g, if (g == id) newItem else null, before, row) }
            }
            RowsView.reveal = id
            if (!inCard && Phone.cardOrder != CardRows.OWN)
                Ui.say("In the rows, which sort themselves: " + CardRows.NAMES[Phone.cardOrder].lowercase())
            Pick.done()
            return
        }
        // A ticked one dragged: every ticked app and folder goes there together.
        if (!d.fromDrawer && Pick.on && id in Pick.ids) {
            val group = Pick.ids.toList()
            val spot =
                cells.entries
                    .firstOrNull { it.key !in group && onShowingPage(it.value) && it.value.bounds.contains(at) }
                    ?.value
            val g = Store.grid
            when {
                spot?.spot != null && g != null -> Store.update { it.moveGroupTo(group, spot.spot, g) }
                spot != null && spot.zone == Zone.DOCK || dockArea.contains(at) -> {
                    val next = Store.layout.moveGroup(group, Zone.DOCK, spot?.index ?: Int.MAX_VALUE, Phone.dockMax)
                    if (next == Store.layout) Ui.say("The dock hasn't room for all " + group.size)
                    Store.update { next }
                    Where.inDock(group.last())
                }
                homeArea.contains(at) && g != null -> Store.update { it.moveGroupTo(group, Spot(Nav.page, 0, 0), g) }
            }
            Where.together(group)
            Pick.done()
            return
        }
        // Put down where it was picked up in the dock, whose second row has come up under the finger: nothing moves.
        val docked = Store.layout.dock.any { it.id == id }
        if (docked && !d.fromDrawer && !d.away) return
        val hit = cells.entries.firstOrNull { onShowingPage(it.value) && it.value.bounds.contains(at) }
        if (hit != null) {
            val (targetId, place) = hit
            if (targetId == id) return
            val g = Store.grid
            // A free place on a page: it goes exactly there, and nothing else moves.
            if (place.zone == Zone.HOME && targetId.startsWith("slot:") && place.spot != null && g != null) {
                Store.update { it.moveTo(id, place.spot, g, newItem) }
                return
            }
            // The same in the dock.
            if (place.zone == Zone.DOCK && (place.gap || targetId.startsWith("dslot:"))) {
                intoDock(id, place.index, newItem)
                return
            }
            val b = place.bounds
            val middle =
                Rect(
                    b.left + b.width * 0.22f,
                    b.top + b.height * 0.12f,
                    b.right - b.width * 0.22f,
                    b.bottom - b.height * 0.25f,
                )
            if (d.item is AppItem && middle.contains(at)) {
                Store.update { it.dropOnto(id, targetId, Store.newId(), newItem) }
                return
            }
            val index = place.index + if (at.x > b.center.x) 1 else 0
            if (place.zone == Zone.HOME) {
                // Onto the edge of an app or folder: they change places.
                if (place.spot != null) Where.change(d.item, targetId, place.spot, at)
                return
            }
            // Beside something in the dock: in at that place; where it came from is left empty, so nothing shifts.
            intoDock(id, index, newItem)
            return
        }
        when {
            // In the dock but on no place there: its first empty one; what is in the dock already stays where it was.
            dockArea.contains(at) ->
                if (!docked) {
                    val dock = Store.layout.dock
                    intoDock(id, dock.indexOfFirst { it is Gap }.takeIf { it >= 0 } ?: dock.size, newItem)
                }
            // On a page but on no place (a box): from anywhere else it comes to this page; what is here stays.
            homeArea.contains(at) && !here(id) -> Where.put(d.item, at)
        }
    }

    /** Whether the icon [id] is on the page showing, in its rows of apps or in a place of its own. */
    private fun here(id: String): Boolean {
        val l = Store.layout
        return if (id in l.cardItems) cardShowing() else !Nav.onFeed && l.spots[id]?.page == Nav.page
    }
}

/**
 * A tap, a hold, a hold then drag, and a swipe up, on one icon (every Kue launcher icon): a quick tap calls [onTap];
 * holding still and letting go calls [onHold] (the menu); holding then moving calls [onDragStart], [onDrag] as the
 * finger moves (places on the screen), and [onDrop] when it lifts. With [onSwipeUp], a quick swipe up on the icon calls
 * it (pop-up widgets, folder covers); without it, a swipe that starts on the icon is left to the page.
 */
@Composable
fun Modifier.holdAndDrag(
    key: Any,
    onTap: (Rect?) -> Unit,
    onHold: () -> Unit,
    onDragStart: ((Offset) -> Unit)? = null,
    onDrag: (Offset) -> Unit = {},
    onDrop: () -> Unit = {},
    onSwipeUp: (() -> Unit)? = null,
): Modifier {
    val where = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val start by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val swipe by rememberUpdatedState(onSwipeUp)
    val haptic = LocalHapticFeedback.current
    return this.onGloballyPositioned { where[0] = it }
        .pointerInput(key) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // One of the things inside has this touch, and its hold is its own (an app in the rows, a photo on
                // quick dial).
                if (Drags.taken == down.id) return@awaitEachGesture
                Drags.taken = down.id
                down.consume()
                // 0 still waiting, 1 tapped, 2 left to the page, 3 swiped up.
                var outcome = 0
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (outcome == 0) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id }
                        if (c == null) {
                            outcome = 2
                            break
                        }
                        if (!c.pressed) {
                            c.consume()
                            outcome = 1
                            break
                        }
                        val moved = c.position - down.position
                        if (swipe != null && moved.y < -slop * 1.5f && abs(moved.y) > abs(moved.x)) {
                            c.consume()
                            outcome = 3
                            break
                        }
                        if (moved.getDistance() > slop) {
                            outcome = 2
                            break
                        }
                        // The page (scroll, pager) took the touch.
                        val after = awaitPointerEvent(PointerEventPass.Final)
                        if (after.changes.any { it.id == down.id && it.isConsumed }) {
                            outcome = 2
                            break
                        }
                        if (after.changes.any { it.id == down.id && !it.pressed }) {
                            outcome = 1
                            break
                        }
                    }
                }
                fun bounds(): Rect? =
                    where[0]
                        ?.takeIf { it.isAttached }
                        ?.let { c ->
                            val o = c.localToWindow(Offset.Zero)
                            Rect(o.x, o.y, o.x + c.size.width, o.y + c.size.height)
                        }
                when (outcome) {
                    1 -> {
                        tap(bounds())
                        return@awaitEachGesture
                    }
                    2 -> return@awaitEachGesture
                    3 -> {
                        // Keep the rest of the swipe so the page doesn't also take it.
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            c.consume()
                            if (!c.pressed) break
                        }
                        swipe?.invoke()
                        return@awaitEachGesture
                    }
                }
                if (Phone.buzz) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                fun onScreen(p: Offset): Offset = where[0]?.takeIf { it.isAttached }?.localToRoot(p) ?: p
                var moved = false
                // Pulled with the layout locked, and told so.
                var stuck = false
                var total = Offset.Zero
                var lifted = false
                try {
                    while (true) {
                        // Taken before anything inside sees it: held, a button in there isn't pressed as it lifts.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) {
                            c.consume()
                            lifted = true
                            break
                        }
                        total += c.positionChange()
                        c.consume()
                        if (!moved && !stuck && total.getDistance() > slop) {
                            // From where it was picked up, so it stays under the finger just there.
                            val from = onScreen(c.position - total)
                            moved = start != null
                            if (moved) start?.invoke(from) else stuck = LayoutLock.pulled(from)
                        }
                        if (moved) drag(onScreen(c.position))
                    }
                } catch (e: CancellationException) {
                    // The icon itself went from the screen under the finger: the drag ends, so nothing is left hanging
                    // there.
                    if (moved) Drags.cancel()
                    throw e
                }
                when {
                    moved && lifted -> drop()
                    moved -> Drags.cancel()
                    lifted && !stuck -> hold()
                }
            }
        }
}

/** Held, this is held by itself: what it is in leaves the touch alone. */
fun Modifier.ownHold(): Modifier =
    pointerInput(Unit) { awaitEachGesture { Drags.taken = awaitFirstDown(requireUnconsumed = false).id } }

/**
 * What only the activity can do (Android's yes/no pages and file pickers), handed to the screens. MainActivity fills
 * these in when it starts.
 */
object Host {
    /** Puts a widget on the home screen, or as the pop-up widget of the app [forKey]. */
    var addWidget: (AppWidgetProviderInfo, String?) -> Unit = { _, _ -> }
    var chooseHome: () -> Unit = {}
    /** Saves the home screen and settings to a file the person picks. */
    var backup: () -> Unit = {}
    /** Puts them back from such a file. */
    var restore: () -> Unit = {}
    /** Asks for the yes to read contacts, for search. */
    var askContacts: () -> Unit = {}
    /** Picks a contact for quick dial (then asks once for the yes to ring straight away). */
    var pickContact: () -> Unit = {}
    /** Puts every app that is in no folder into the one it fits, now. */
    var fileAll: () -> Unit = {}
    /** Clears apps no longer on the phone off the home screen (an old layout was put back). */
    var clearGone: () -> Unit = {}
    /** Looks for apps not dealt with yet (another home screen profile is showing now). */
    var settleApps: () -> Unit = {}
    /** Sorts every app into folders (keeping the home screen as it is for Undo). */
    var sortApps: () -> Unit = {}
    /** Asks for the yes to read the calendar, for the feed. */
    var askCalendar: () -> Unit = {}
    /** Shows or hides the status bar and lets the screen turn, as set. */
    var applyWindow: () -> Unit = {}
    /** Sets today's painting as the wallpaper now; another one when told to. */
    var wallpaperNow: (another: Boolean) -> Unit = {}
    /** Starts KuePhone again from the beginning (asked first). */
    var reset: () -> Unit = {}
    /** Opens the phone's page for choosing another home screen app. */
    var switchLauncher: () -> Unit = {}
    /** Asks Android for one permission (location, physical activity…); the screen looks again after the answer. */
    var ask: (String) -> Unit = {}
    /** The same for some that go together (exact location is only given along with rough). */
    var askAll: (List<String>) -> Unit = {}
    /** Puts back a backup kept on the phone (see Backups). */
    var restoreKept: (File) -> Unit = {}
    /** Asks for the yes to show notices (the update notice), or opens the phone's notice settings for KuePhone. */
    var askNotices: () -> Unit = {}
    /** Asks Health Connect for the yes to read today's steps. */
    var askSteps: () -> Unit = {}
}

/** Whether KuePhone is the phone's chosen home screen. */
fun isDefaultHome(context: Context): Boolean = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    } else {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ==
            context.packageName
    }
}
    .getOrDefault(false)

/** Pulls the phone's notifications down, as a swipe down on the status bar does. */
fun pullDownNotifications(context: Context) {
    runCatching {
        @Suppress("WrongConstant") val bar = context.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
    }
        .onFailure {
            Report.note("couldn't pull the notifications down: " + (it.cause?.message ?: it.message))
            Ui.say("This phone didn't let KuePhone pull the notifications down")
        }
}

object Ui {
    /** A short line saying what just happened, shown for a moment. */
    var told by mutableStateOf("")
        private set

    fun say(text: String) {
        told = text
    }

    @Composable
    fun App() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        LaunchedEffect(told) {
            if (told.isNotEmpty()) {
                delay(2500)
                told = ""
            }
        }
        // KuePhone is the home screen: Back never leaves it. Anything open over it closes first (below).
        BackHandler(enabled = true) {}
        BackHandler(enabled = Nav.drawer && Nav.sheet == null && !Nav.settings) { Nav.drawer = false }
        BackHandler(enabled = Nav.settings && Nav.sheet == null) { Nav.settings = false }
        BackHandler(enabled = Nav.resizing != null && Nav.sheet == null) { Nav.resizing = null }
        BackHandler(enabled = Pick.on && Nav.sheet == null && !Nav.drawer && !Nav.settings) { Pick.done() }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        Drags.fresh()
                    }
                }
            ) {
                // Behind the home screen: the wallpaper as it is, a little darker, or the Kue dark blue.
                when (Phone.background) {
                    1 -> Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                    2 -> Box(Modifier.fillMaxSize().background(K.Page))
                }
                // Drawn smaller, above the panel, while its rows and sizes are being changed.
                var whole by remember { mutableFloatStateOf(0f) }
                val small by animateFloatAsState(Arrange.scale(whole), label = "arrange")
                Box(
                    Modifier.fillMaxSize()
                        .onGloballyPositioned { whole = it.size.height.toFloat() }
                        .graphicsLayer {
                            scaleX = small
                            scaleY = small
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                        .then(
                            if (Arrange.on)
                                Modifier.clip(RoundedCornerShape(24.dp)).border(2.dp, K.Edge, RoundedCornerShape(24.dp))
                            else Modifier
                        )
                ) {
                    Home.Screen()
                }
                KueCard.UndoBar()
                Gaps.Bar()
                Sizing.Layer()
                Drawer.Panel()
                LayoutLock.Bar()
                KueMotion.Rise(Nav.settings, { Nav.settings = false }, Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().background(K.Page)) {
                        // Words in Settings can be held to select and copy. Not on the home screen, where a hold moves
                        // icons.
                        SelectionContainer {
                            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                                SettingsPage.Show(onBack = { Nav.settings = false })
                            }
                        }
                    }
                }
                // Setting up KuePhone, over everything but the sheets it opens (quick dial's people, the weather
                // place).
                Setup.Show()
                Sheets.Show()
                DragLayer()
                AppCall.Back()
                Voice.Panel()
                Calls.Check()
                Sos.Panel()
                // What just happened, what the update is doing, and a newer KuePhone waiting: along the top.
                Column(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (Pick.on && !Nav.drawer && !Nav.settings)
                        Box(with(KueMotion) { Modifier.arrives(top = true) }) { PickBar() }
                    val line = told.ifEmpty { Updates.doing }
                    val last = remember { arrayOf(line) }
                    if (line.isNotEmpty()) last[0] = line
                    AnimatedVisibility(
                        line.isNotEmpty(),
                        enter =
                            slideInVertically(tween(KueMotion.DROP, easing = KueMotion.spring)) { -it } +
                                fadeIn(tween(KueMotion.SWAP)),
                        exit =
                            slideOutVertically(tween(KueMotion.CLOSE, easing = KueMotion.away)) { -it } +
                                fadeOut(tween(KueMotion.CLOSE)),
                    ) {
                        Box(
                            Modifier.fillMaxWidth()
                                .popped(RoundedCornerShape(16.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Words(last[0], 15)
                        }
                    }
                    // A newer KuePhone, drawn as KueSounds draws it.
                    UpdateOffer()
                }
            }
        }
    }

    /**
     * Along the top while apps and folders are ticked: how many, and what to do with them together. Move here puts them
     * at the end of the page showing; New page puts them on a new last page; One folder gathers their apps.
     */
    @Composable
    private fun PickBar() {
        val n = Pick.ids.size
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(K.Panel)
                .border(2.dp, K.Accent, RoundedCornerShape(16.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Words(
                if (n == 1) "1 ticked. Tap more apps and folders to tick them, or drag to move."
                else "$n ticked. Drag any ticked one to move them all, or:",
                15,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button("Move here", main = true, modifier = Modifier.weight(1f)) {
                    val g = Store.grid
                    if (g != null)
                        Store.update {
                            it.moveGroupTo(Pick.ids.toList(), Spot(if (Nav.onFeed) 0 else Nav.page, 0, 0), g)
                        }
                    say("Moved $n to this page")
                    Pick.done()
                }
                Button("New page", modifier = Modifier.weight(1f)) {
                    val pages = Store.layout.pageCount
                    val g = Store.grid
                    Pages.more("Add another page?") {
                        if (g != null)
                            Store.update { it.newPage().moveGroupTo(Pick.ids.toList(), Spot(pages, 0, 0), g) }
                        Nav.goToPage = pages
                        say("Moved $n to a new page")
                        Pick.done()
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button("One folder", modifier = Modifier.weight(1f)) {
                    val id = Store.newId()
                    val next = Store.layout.groupFolder(Pick.ids.toList(), id, "Folder")
                    if (next == Store.layout) say("Tick at least two apps for a folder")
                    else {
                        Store.update { next }
                        Pick.done()
                        Nav.sheet = Sheet.FolderStyle(id)
                    }
                }
                Button("Done", modifier = Modifier.weight(1f)) { Pick.done() }
            }
        }
    }

    /** The icon being dragged, under the finger, a little bigger and lifted. */
    @Composable
    private fun DragLayer() {
        Drags.widget?.let { w ->
            // The way to the next page and the last: a mark at each edge that turns.
            if (!Phone.verticalPages)
                for (next in listOf(false, true)) if (
                    if (next) Nav.page < Store.layout.pageCount - 1 || !Phone.layoutLocked
                    else Nav.page > 0 || Phone.feedShown
                )
                    Box(Modifier.zIndex(1f).fillMaxSize()) {
                        Box(
                            Modifier.align(if (next) Alignment.CenterEnd else Alignment.CenterStart)
                                .size(30.dp, 96.dp)
                                .clip(
                                    if (next) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                                    else RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                                )
                                .background(K.Accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            KueSettings.Icon(
                                if (next) KueSettings.Icons.CHEVRON else KueSettings.Icons.BACK,
                                24.dp,
                                K.OnAccent,
                                2.6f,
                            )
                        }
                    }
            // Another page under it: where it would go there.
            LaunchedEffect(w, Nav.page, Nav.onFeed) { Drags.look() }
            val context = LocalContext.current
            val key = Store.layout.panelWidgets[w.widgetId]
            val name =
                remember(w) {
                    if (key != null) Panels.name(key)
                    else
                        runCatching { Widgets.info(w.widgetId)?.loadLabel(context.packageManager) }.getOrNull()
                            ?: "Widget"
                }
            // Carried by where it was picked up, the size it is, and looking as it does.
            val size =
                with(LocalDensity.current) {
                    DpSize(
                        w.box.width.toDp().coerceAtLeast(48.dp),
                        w.box.height.toDp().coerceIn(32.dp, 420.dp),
                    )
                }
            Box(
                Modifier.offset { IntOffset(w.topLeft.x.roundToInt(), w.topLeft.y.roundToInt()) }
                    .size(size)
                    .graphicsLayer {
                        alpha = 0.92f
                        // Over a folder it is small, by the finger, so the folder it goes in is seen.
                        if (Drags.folder != null) {
                            transformOrigin =
                                TransformOrigin(
                                    (w.at.x - w.topLeft.x) / w.box.width.coerceAtLeast(1f),
                                    (w.at.y - w.topLeft.y) / w.box.height.coerceAtLeast(1f),
                                )
                            scaleX = 0.5f
                            scaleY = 0.5f
                        }
                    }
                    .shadow(12.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(K.Raised)
                    .border(2.dp, K.Accent, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (key == null) Words(name, 15, bold = true, centre = true)
                else {
                    val rim = if (key in Panels.BUTTONS || key == Panels.BOX || key == Panels.ROWS) 0 else 8
                    Box(Modifier.fillMaxSize().padding(rim.dp)) {
                        KueCard.Standalone(
                            key,
                            size.width.value.toInt() - rim * 2,
                            Modifier,
                            id = w.widgetId,
                            inBox = true,
                            still = true,
                        )
                    }
                }
            }
        }
        val d = Drags.now ?: return
        // Moving several: the count beside the icon.
        val many = if (Pick.on && d.item.id in Pick.ids) Pick.ids.size else 0
        val size = Phone.iconDp.dp
        val half = with(LocalDensity.current) { (size * 1.15f / 2).toPx() }
        Box(
            Modifier.offset { IntOffset((d.at.x - half).roundToInt(), (d.at.y - half * 1.6f).roundToInt()) }
                .graphicsLayer {
                    scaleX = 1.15f
                    scaleY = 1.15f
                    alpha = 0.95f
                }
                .shadow(12.dp, RoundedCornerShape(size * 0.28f))
        ) {
            when (val item = d.item) {
                is AppItem -> AppIcon(item.key, size)
                is FolderItem -> FolderIcon(item, size)
                is PageBreak,
                is Gap -> {}
            }
            if (many > 1)
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = 8.dp, y = (-8).dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(K.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Words(many.toString(), 12, K.OnAccent, bold = true)
                }
        }
    }
}

/** An app's (or a shortcut's or button's) icon, read off the main thread and kept; a soft square until it is ready. */
@Composable
fun AppIcon(key: String, size: Dp, modifier: Modifier = Modifier) {
    Store.layout.covers[key]?.let {
        Covers.Face(key, it, size, modifier)
        return
    }
    if (isButton(key)) {
        FolderButtons.Icon(key, size, modifier)
        return
    }
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val known = Apps.byKey[key]
    val round = Apps.iconRound
    val bmp =
        produceState<ImageBitmap?>(null, key, px, known, round) {
                value = withContext(Dispatchers.IO) { Apps.icon(context, key, px) }
            }
            .value
    if (bmp != null) Image(bmp, contentDescription = null, modifier = modifier.size(size))
    else Box(modifier.size(size).clip(IconLook.composeShape(Phone.iconShape)).background(K.Raised.copy(alpha = 0.6f)))
}

/** A folder's background: its own colour, the wallpaper's colour (-1), the standard Kue dark blue, or none. */
fun folderColour(f: FolderItem): Color =
    when {
        f.colour == Paint.NONE -> Color.Transparent
        f.colour == Paint.WALL && Phone.wallColour != 0L -> Color(Phone.wallColour.toInt()).copy(alpha = 0.85f)
        Paint.bright(f.colour) && f.colour != Paint.WALL -> Color(f.colour.toInt()).copy(alpha = 0.88f)
        // A shade lighter than the box it may be in.
        else -> K.Raised.copy(alpha = 0.6f)
    }

/**
 * A folder's icon, as chosen for it: its first four apps small, its first nine, or its first app large with the others
 * peeking, on the folder's colour.
 */
@Composable
fun FolderIcon(folder: FolderItem, size: Dp) {
    // Shaped like the app icons when chosen, or in a shape of its own.
    val own = folder.shape.takeIf { it in 1 until IconLook.SHAPES.size }
    val shape =
        IconLook.composeShape(
            own ?: if (Phone.folderLikeIcons && Phone.iconShape != 0) Phone.iconShape else Phone.folderShape
        )
    val edge = Paint.of(folder.edge)
    val line = if (edge == null) Modifier else Modifier.border((size.value / 24f).coerceIn(1f, 3f).dp, edge, shape)
    val picture = if (folder.look == 3) GroupIcons.forNameOrNull(folder.name) else null
    if (picture != null) {
        // The group's own picture on the folder's colour, as big as an app icon and in the app icons' shape, so the
        // folder reads like an app.
        val iconShape = IconLook.composeShape(own ?: if (Phone.iconShape != 0) Phone.iconShape else Phone.folderShape)
        val fill = if (folder.colour == 0L) K.Raised else folderColour(folder)
        // White on a coloured folder; on the plain folder colour, the theme's ink, so it shows on Light too.
        val ink = if (!Paint.bright(folder.colour)) K.Ink else if (fill.luminance() > 0.75f) K.Dark else Color.White
        Box(Modifier.size(size).clip(iconShape).background(fill).then(line), contentAlignment = Alignment.Center) {
            KueSettings.Icon(picture, size * 0.56f, ink, 2f)
        }
        return
    }
    Box(
        Modifier.size(size)
            .then(
                if (folder.colour == Paint.NONE) Modifier.clip(shape)
                else Modifier.surface(K.look, shape, folderColour(folder))
            )
            .then(line)
            .padding(size * 0.08f),
        contentAlignment = Alignment.Center,
    ) {
        when (folder.look) {
            2 -> {
                // The big one a little smaller, so the two small ones keep a clear gap from it instead of butting into
                // it. One big and five small on a three-by-three grid with even gaps: the big one over the top-left
                // four places, two small down the right, three along the bottom.
                val cell = size * 0.24f
                val step = size * 0.30f
                AppIcon(folder.apps.firstOrNull() ?: "", size * 0.54f, Modifier.align(Alignment.TopStart))
                val small = folder.apps.drop(1).take(5)
                val places = listOf(2 to 0, 2 to 1, 0 to 2, 1 to 2, 2 to 2)
                small.forEachIndexed { i, k ->
                    val (c, r) = places[i]
                    AppIcon(k, cell, Modifier.align(Alignment.TopStart).offset(x = step * c, y = step * r))
                }
            }
            else -> {
                val per = if (folder.look == 1) 3 else 2
                val mini = if (per == 3) size * 0.22f else size * 0.34f
                val gap = if (per == 3) size * 0.05f else size * 0.08f
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (row in folder.apps.take(per * per).chunked(per)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (k in row) AppIcon(k, mini)
                            repeat(per - row.size) { Spacer(Modifier.size(mini)) }
                        }
                    }
                }
            }
        }
    }
}
