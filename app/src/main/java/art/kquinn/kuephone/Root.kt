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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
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
    /** The card's "Most used" folder, opened. */
    data object MostUsed : Sheet()
    /** One health reading's last seven days ([key] as in [Health.ALL]), when KueHealth isn't on this phone. */
    data class HealthWeek(val key: String) : Sheet()
    /** The Kue card's panels: which show, their order, width, height, size and box; [open] one opened to start. */
    data class CardPanels(val open: String? = null) : Sheet()
    /** A folder's look: name, colour, icon, cover, and which apps are in it. */
    data class FolderStyle(val id: String) : Sheet()
    data class FolderPick(val id: String) : Sheet()
    data class WidgetMenu(val widgetId: Int) : Sheet()
    data object HomeMenu : Sheet()
    /** A part of the home screen menu, a tap in: "tidy" (sorting) or "pages". */
    data class HomeGroup(val which: String) : Sheet()
    /** Adding to the page showing: a Kue panel on its own, an app's widget or a website. */
    data object AddPanel : Sheet()
    data object WidgetPicker : Sheet()
    /** Choosing an app's pop-up widget (shown when its icon is swiped up). */
    data class ShutterPicker(val key: String) : Sheet()
    /** An app's pop-up widget, risen from its icon. */
    data class Shutter(val key: String, val widgetId: Int) : Sheet()
    data class PickFolder(val key: String) : Sheet()
    /** Renaming an app ([key]) or a folder ([folderId]). */
    data class Rename(val key: String? = null, val folderId: String? = null) : Sheet()
    /** Choosing what a gesture does. */
    data class Gesture(val name: String) : Sheet()
    /** Choosing the app a gesture opens. */
    data class GestureApp(val name: String) : Sheet()
    /** Sorting every app into folders: the question first. */
    data object SortAsk : Sheet()
    data object IconPacks : Sheet()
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
    /** The card's Settings: the phone's own settings, or KuePhone's (Kevin, 14 December 2026: "link to phone and app settings"). */
    data object SettingsPick : Sheet()
    /** Which calendars the Kue card shows (from the card's hold menu). */
    data object CardCalendars : Sheet()
    /** Putting a website on the home screen ([address] filled in when it came from search). */
    data class AddWeb(val address: String = "") : Sheet()
    /** Where the app [key] should be filed: the folder suggested, another, or left as it is; then the next in [queue]. */
    data class FileApp(val key: String, val queue: List<String> = emptyList()) : Sheet()
}

/** Where the person is: the home screen, All apps over it, Settings, a sheet. (Root.kt v32, 19 December 2026: a tap outside what is being sized finishes it; v31, 19 December 2026: the home menu's Tidy, Pages and Add; v30, 19 December 2026: no menu for a held panel, it is sized on the card; v28, 19 December 2026: the card's panels sheet; v27, 19 December 2026: a sheet for one health reading's week; v26, 14 December 2026: the card's Settings picks phone or KuePhone settings; v25, 13 December 2026: folder pictures show on the Light theme; v24, 13 December 2026, 00:35: one big and five small in a folder picture; v23, 12 December 2026, 23:38: clear gaps between the small icons in folder pictures; v22, 12 December 2026: two in the Kue card swap places when one is let go on the other; v21: the page overview; v20, 11 December 2026: new apps waiting to be filed outlast the Home press) */
object Nav {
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
    /** The page overview (pinch in, as in Microsoft Launcher): the pages small, with their own controls. */
    var overview by mutableStateOf(false)
    /** The widget whose size is being changed with handles, or null. */
    var resizing by mutableStateOf<Int?>(null)

    /**
     * New apps still to be asked about ("Where should X go?"). An app is put on from another app (the Play Store), so the
     * question used to be set while KuePhone was behind, and the Home press that brings KuePhone back closed it before it
     * was seen (Kevin, 11 December 2026: "New app suggest folder"). They now wait here and are asked when KuePhone shows.
     */
    var toFile by mutableStateOf<List<String>>(emptyList())

    /** Asks about the new apps waiting, after anything already being asked. */
    fun askToFile() {
        val q = toFile
        if (q.isEmpty()) return
        toFile = emptyList()
        sheet = when (val open = sheet) {
            is Sheet.FileApp -> open.copy(queue = open.queue + q.filter { it != open.key && it !in open.queue })
            else -> Sheet.FileApp(q[0], q.drop(1))
        }
    }

    /** Whether anything is open over the home screen. */
    val anythingOpen: Boolean get() = drawer || settings || sheet != null || resizing != null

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

/** A cell's place, for working out where a dragged icon lands. */
/** A place an icon can be dropped: an app or folder, an empty place ([gap]), or an empty cell [pad] places after the page's last. */
data class CellPlace(val zone: Zone, val index: Int, val bounds: Rect, val pad: Int = 0, val gap: Boolean = false, val spot: Spot? = null)

/**
 * One icon being dragged: what it is, whether it came out of All apps (or out of the open folder [folderId]), and where
 * the finger is (on the screen).
 */
class Drag(val item: Item, val fromDrawer: Boolean, start: Offset, val folderId: String? = null) {
    var at by mutableStateOf(start)
}

/** A widget being dragged: Android's number for it and where the finger is. */
class WidgetDrag(val widgetId: Int, start: Offset) {
    var at by mutableStateOf(start)
}

/**
 * Several apps and folders ticked to move together (Kevin, 10 December 2026: "let folders be selected on masses for group
 * movement"). Hold one and tap Select; tap others to tick them; then drag any ticked one, or use the bar along the top.
 */
object Pick {
    val ids = androidx.compose.runtime.mutableStateListOf<String>()
    val on: Boolean get() = ids.isNotEmpty()
    fun start(id: String) { ids.clear(); ids.add(id) }
    fun flip(id: String) { if (id in ids) ids.remove(id) else ids.add(id) }
    fun done() { ids.clear() }
}

object Drags {
    var now by mutableStateOf<Drag?>(null)
        private set
    /** A widget being dragged, and every widget's page and place on the screen. */
    var widget by mutableStateOf<WidgetDrag?>(null)
        private set
    val widgetCells = HashMap<Int, Pair<Int, Rect>>()

    fun startWidget(widgetId: Int, at: Offset) { Nav.resizing = null; widget = WidgetDrag(widgetId, at) }
    fun moveWidget(at: Offset) { widget?.at = at }

    /**
     * The finger has lifted from a dragged widget: onto another widget it goes before it (top half) or after it; into
     * the dock it goes in the dock bar; anywhere else on a page it goes after that page's widgets.
     */
    fun dropWidget() {
        val w = widget ?: return
        widget = null
        val at = w.at
        val layout = Store.layout
        val slot = layout.widgets.firstOrNull { it.widgetId == w.widgetId } ?: return
        val hit = widgetCells.entries.firstOrNull { it.key != w.widgetId && it.value.second.contains(at) }
        val g = Store.grid
        // On a home page: its top left goes to the place under the finger (or, over another widget, that widget's top
        // left); what is under it moves to free places nearby.
        val place = cells.values.firstOrNull { it.zone == Zone.HOME && it.spot != null && it.bounds.contains(at) }?.spot
            ?: hit?.let { (id, v) -> layout.widgets.firstOrNull { it.widgetId == id }?.takeIf { v.first >= 0 && it.row >= 0 }?.let { Spot(it.page, it.row, it.col) } }
        if (place != null && g != null && !dockArea.contains(at)) {
            Store.update { it.placeWidgetAt(w.widgetId, place, g) }
            return
        }
        when {
            hit != null -> {
                val (page, b) = hit.value
                val onPage = layout.widgets.filter { it.page == page && it.widgetId != w.widgetId }
                val i = onPage.indexOfFirst { it.widgetId == hit.key }
                val before = if (at.y < b.center.y) hit.key else onPage.getOrNull(i + 1)?.widgetId
                Store.update { it.placeWidget(w.widgetId, page, before) }
                if (page == Layout.DOCK_PAGE && slot.heightDp > Layout.DOCK_WIDGET_DP) Store.update { it.sizeWidget(w.widgetId, Layout.DOCK_WIDGET_DP, slot.widthPct) }
            }
            dockArea.contains(at) -> {
                Store.update { it.placeWidget(w.widgetId, Layout.DOCK_PAGE, null) }
                if (slot.heightDp > Layout.DOCK_WIDGET_DP) Store.update { it.sizeWidget(w.widgetId, Layout.DOCK_WIDGET_DP, slot.widthPct) }
                Ui.say("Widget in the dock. Hold it, then Resize, to change its size.")
            }
            homeArea.contains(at) -> {
                if (Nav.onFeed) Store.update { it.placeWidget(w.widgetId, Layout.FEED_PAGE, null) }
                else if (g != null) Store.update { it.placeWidgetAt(w.widgetId, Spot(Nav.page, 0, 0), g) }
            }
        }
    }
    val cells = HashMap<String, CellPlace>()
    /** The Kue card's rows of apps on the screen, and each app or folder there (to drop into the card). */
    var cardArea: Rect = Rect.Zero
    val cardCells = HashMap<String, Rect>()
    /** Each of the card's rows on the screen (0 the first). */
    val cardRows = HashMap<Int, Rect>()
    var homeArea: Rect = Rect.Zero
    var dockArea: Rect = Rect.Zero
    /** Where an icon let go on an empty part of the page goes: just after the last item on the page showing. */
    var pageEnd: Int = Int.MAX_VALUE
    /** In an open folder: each app's place, and the folder sheet's own area. */
    val folderCells = HashMap<String, Rect>()
    var folderArea: Rect = Rect.Zero

    fun start(item: Item, fromDrawer: Boolean, at: Offset, folderId: String? = null) {
        dockWanted = false
        lookAtDock(at)
        now = Drag(item, fromDrawer, at, folderId)
        KueCard.stopMoving()
        // Every step of a drag goes in the report, so a drop that doesn't land can be traced (Kevin, 11 December 2026:
        // "I can't drag and drop apps to 2nd page. For the 3rd time of asking").
        Report.note(
            "drag start: " + (if (item is FolderItem) "folder" else "app") + " from " +
                (if (fromDrawer) "All apps" else if (folderId != null) "inside a folder" else if (item.id in Store.layout.cardItems) "the Kue card" else placeOf(item.id)) +
                ", showing page " + (if (Nav.onFeed) "feed" else (Nav.page + 1).toString()) + (if (Pick.on) ", " + Pick.ids.size + " ticked" else ""),
        )
    }

    fun move(at: Offset) { now?.at = at; lookAtDock(at); lookAtRows() }

    /**
     * One of the card's own apps or folders dragged over the card: the others in the row under the finger move along to
     * make room for it. Also looked at as a row slides under a finger held still.
     */
    fun lookAtRows(letGo: Boolean = false) {
        val d = now ?: return
        val mine = !d.fromDrawer && d.folderId == null && !(Pick.on && d.item.id in Pick.ids) && d.item.id in Store.layout.cardItems
        if (!mine || !Phone.cardApps || !cardShowing() || !cardArea.contains(d.at)) {
            KueCard.stopMoving()
            // An app from a page, the dock or All apps: the rows stay still, and a folder there takes it on its middle too.
            val on = if (d.item !is AppItem || d.folderId != null || Pick.on && d.item.id in Pick.ids || !Phone.cardApps || !cardShowing() || !cardArea.contains(d.at)) null
            else cardCells.entries.firstOrNull { (k, b) ->
                Store.layout.item(k) is FolderItem && b.contains(d.at) && (d.at.x - b.left) / b.width in CardMove.SIDE..1 - CardMove.SIDE
            }?.key
            KueCard.into = on
            return
        }
        val row = cardRows.entries.minByOrNull { kotlin.math.abs(it.value.center.y - d.at.y) } ?: return
        KueCard.makeRoom(d.item.id, row.key, d.at.x - row.value.left, app = d.item is AppItem, letGo = letGo)
    }

    /**
     * Whether the dock's hidden second row is open for the drag. With the Kue card's rows on the screen it opens only once
     * the finger goes below them: opening it as the drag started pushed the rows up from under the finger, so what was
     * let go went to the wrong row, or to none (Kevin, 16 December 2026, 23:19).
     */
    var dockWanted by mutableStateOf(false)
        private set

    private fun lookAtDock(at: Offset) {
        val foot = if (Phone.cardApps && cardShowing()) cardRows.values.maxOfOrNull { it.bottom } else null
        dockWanted = when {
            foot == null -> true
            dockWanted -> at.y >= dockArea.top
            else -> at.y > foot
        }
    }

    fun cancel() {
        if (now != null) Report.note("drag cut off before the finger lifted (the touch was taken away), showing page " + (if (Nav.onFeed) "feed" else (Nav.page + 1).toString()))
        now = null
        KueCard.stopMoving()
    }

    /** The finger has lifted: the icon goes where it was let go. */
    private fun intoDock(id: String, at: Int, newItem: Item?) {
        val next = Store.layout.placeInDock(id, at, newItem, Phone.dockMax)
        if (next == Store.layout) Ui.say("The dock is full. Take one out first, or add a second row in Settings.")
        else Store.update { next }
    }

    /** Which page (1 = first home page) and place an item is on now, for the report. */
    /**
     * Whether the Kue card is on the page showing. A page swiped away keeps the last place it was seen on screen, so
     * without this a drop on page 2 landed in the card on page 1, which had been drawn there (Kevin, 10 December 2026:
     * "Can't drag and drop apps to 2nd page again now").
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
     * up (Kevin, 10 December 2026: folders on page 2 "won't move" back to page 1; the cause wasn't provable without this).
     */
    fun drop() {
        val d = now ?: return
        val before = placeOf(d.item.id)
        val under = cells.entries.firstOrNull { onShowingPage(it.value) && it.value.bounds.contains(d.at) }?.let { (k, v) ->
            (if (k.startsWith("slot:") || k.startsWith("dslot:")) "empty place" else "an icon") + " " +
                (v.spot?.let { s -> "page " + (s.page + 1) + " row " + (s.row + 1) + " column " + (s.col + 1) } ?: (v.zone.toString() + " " + v.index))
        } ?: if (dockArea.contains(d.at)) "the dock, no cell" else if (homeArea.contains(d.at)) "the page, no cell" else "outside"
        val group = if (Pick.on && d.item.id in Pick.ids) Pick.ids.size else 0
        val seen = cells.values.count { it.spot != null && it.spot.page == Nav.page }
        val hidden = cells.values.count { it.spot != null && it.spot.page == Nav.page && !homeArea.contains(it.bounds.center) }
        Report.note("drop at x " + d.at.x.toInt() + " y " + d.at.y.toInt() + ": places known on this page " + seen + " (" + hidden + " of them off the screen)" +
            (if (Phone.cardApps && cardShowing() && cardArea.contains(d.at)) ", over the Kue card" else ""))
        val was = Store.layout
        dropIt()
        // From All apps: if apps that were on the home screen came out of their folder but landed nowhere, put it back.
        if (d.fromDrawer && d.item.keysIn().any { was.contains(it) && !Store.layout.contains(it) }) {
            Store.update { was }
            Report.note("drop from All apps landed nowhere: put back as it was")
        }
        Report.note(
            "drop " + (if (d.item is FolderItem) "folder" else "app") + (if (group > 1) " with $group ticked" else "") + ": from " + before +
                ", onto " + under + ", showing page " + (if (Nav.onFeed) "feed" else (Nav.page + 1).toString()) + " → " + placeOf(d.item.id),
        )
    }

    private fun dropIt() {
        val d = now ?: return
        lookAtRows(letGo = true)
        val moving = KueCard.moving
        val into = KueCard.into
        now = null
        KueCard.stopMoving()
        val at = d.at
        val id = d.item.id
        // Inside an open folder: drop on another app to change the order; let go outside the folder to take it out.
        val fid = d.folderId
        if (fid != null && d.item is AppItem) {
            val key = d.item.key
            if (folderArea.contains(at)) {
                val hit = folderCells.entries.firstOrNull { it.value.contains(at) }?.key
                val apps = Store.layout.folder(fid)?.apps ?: return
                if (hit != null && hit != key) Store.update { it.folderMove(fid, key, apps.indexOf(hit)) }
                return
            }
            Nav.sheet = null
            // It gets its own icon and the folder keeps it, so every app has a folder (Kevin, 16 December 2026). Take out,
            // in the app's hold menu, takes it out of the folder.
            val folder = Store.layout.folder(fid)?.name.orEmpty()
            if (Store.layout.hasIcon(key)) Ui.say(Apps.labelOf(key) + " already has its own icon")
            else {
                Store.update { it.besideFolder(key, fid) }
                Ui.say(Apps.labelOf(key) + " is on the home screen, and still in " + folder)
            }
            return
        }
        // From All apps, an app already on the home screen is moved from where it is (Kevin, 11 December 2026: "Cant drag
        // and drop from apps list at all now": with every app sorted into folders, a drop of one already there was
        // refused everywhere, as a second copy). One in a folder gets its own icon and stays in the folder; a whole group
        // dragged as a folder takes its apps out of the folders they are in.
        var newItem = if (d.fromDrawer) d.item else null
        when (val n = newItem) {
            is AppItem -> if (Store.layout.hasIcon(n.key)) newItem = null
            is FolderItem -> Store.update { l -> n.apps.fold(l) { acc, k -> acc.unfiled(k) }.tidyFolders() }
            else -> {}
        }
        if (d.fromDrawer) Nav.drawer = false
        // Let go over the Kue card's rows of apps: into the card, before the one under the finger (Kevin, 10 December
        // 2026: "I can't drag and drop any apps into the desktop now", with the card filling page 1).
        if (Phone.cardApps && cardShowing() && cardArea.contains(at)) {
            val group = if (!d.fromDrawer && Pick.on && id in Pick.ids) Pick.ids.toList() else listOf(id)
            // On the middle of a folder there: into it, and the rows stay as they were.
            val folder = into?.let { Store.layout.folder(it) }
            if (folder != null) {
                Store.update { it.dropOnto(id, folder.id, Store.newId(), newItem) }
                Ui.say(Apps.labelOf((d.item as AppItem).key) + " is in " + folder.name)
                return
            }
            val shown = KueCard.shownRows
            val inCard = group.any { it in Store.layout.cardItems }
            // The rows have already made room for it (Kevin, 18 December 2026): it goes where the gap is.
            val made = moving?.takeIf { group.size == 1 && it.id == id }?.made(shown) { it }
            // Let go where it was picked up: nothing moves.
            if (made == shown || made == null && group.size == 1 && cardCells[id]?.contains(at) == true) return
            // Moving one already in the card by hand: the rows stay just as they show, in his own order from now on, said
            // in a line. One from outside joins rows that sort themselves where its use puts it.
            if (inCard && Phone.cardOrder != CardRows.OWN) {
                Store.update { it.keepRows(shown) }
                Phone.chooseCardOrder(CardRows.OWN)
                Ui.say("The rows now keep your own order. Settings, Kue card, sorts them again.")
            }
            if (made != null) {
                // With one long row showing, each keeps the row it will be back in when there are two.
                if (made.size > 1) Store.update { it.keepRows(made) }
                else Store.update { it.intoCard(id, before = made[0].getOrNull(made[0].indexOf(id) + 1)) }
                KueCard.reveal = id
                return
            }
            val hit = cardCells.entries.firstOrNull { it.key !in group && it.value.contains(at) }
            val side = hit?.value?.let { (at.x - it.left) / it.width.coerceAtLeast(1f) } ?: 0f
            val row = shown.indexOfFirst { hit != null && hit.key in it }.takeIf { it >= 0 }
                ?: cardRows.entries.minByOrNull { kotlin.math.abs(it.value.center.y - at.y) }?.key
            val before = when {
                // Not on one: before the next one along, so over the Most used folder it goes first; past the last, the end.
                hit == null -> row?.let { r -> shown.getOrNull(r) }.orEmpty().filter { it !in group }
                    .firstOrNull { k -> cardCells[k]?.let { it.width > 0f && it.center.x > at.x } == true }
                side > 0.5f -> row?.let { r -> shown.getOrNull(r)?.let { l -> l.drop(l.indexOf(hit.key) + 1).firstOrNull { it !in group } } }
                else -> hit.key
            }
            Store.update { l -> group.fold(l) { acc, g -> acc.intoCard(g, if (g == id) newItem else null, before, row.takeIf { shown.size > 1 }) } }
            KueCard.reveal = id
            if (!inCard && Phone.cardOrder != CardRows.OWN) Ui.say("In the card. Its rows sort themselves: " + CardRows.NAMES[Phone.cardOrder].lowercase())
            Pick.done()
            return
        }
        // A ticked one dragged: every ticked app and folder goes there together.
        if (!d.fromDrawer && Pick.on && id in Pick.ids) {
            val group = Pick.ids.toList()
            val spot = cells.entries.firstOrNull { it.key !in group && onShowingPage(it.value) && it.value.bounds.contains(at) }?.value
            val g = Store.grid
            when {
                spot?.spot != null && g != null -> Store.update { it.moveGroupTo(group, spot.spot, g) }
                spot != null && spot.zone == Zone.DOCK || dockArea.contains(at) -> {
                    val next = Store.layout.moveGroup(group, Zone.DOCK, spot?.index ?: Int.MAX_VALUE, Phone.dockMax)
                    if (next == Store.layout) Ui.say("The dock hasn't room for all " + group.size)
                    Store.update { next }
                }
                homeArea.contains(at) && g != null -> Store.update { it.moveGroupTo(group, Spot(Nav.page, 0, 0), g) }
            }
            Pick.done()
            return
        }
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
            // The same in the dock (Kevin: "allow free movement").
            if (place.zone == Zone.DOCK && (place.gap || targetId.startsWith("dslot:"))) {
                intoDock(id, place.index, newItem)
                return
            }
            val b = place.bounds
            val middle = Rect(b.left + b.width * 0.22f, b.top + b.height * 0.12f, b.right - b.width * 0.22f, b.bottom - b.height * 0.25f)
            if (d.item is AppItem && middle.contains(at)) {
                Store.update { it.dropOnto(id, targetId, Store.newId(), newItem) }
                return
            }
            val index = place.index + if (at.x > b.center.x) 1 else 0
            if (place.zone == Zone.HOME) {
                // Onto the edge of an app or folder: they swap places (from the dock or All apps, the one there moves
                // to the nearest free place on the page).
                if (place.spot != null && g != null) Store.update { it.moveTo(id, place.spot, g, newItem) }
                return
            }
            // Beside something in the dock: in at that place; where it came from is left empty, so nothing shifts.
            intoDock(id, index, newItem)
            return
        }
        when {
            dockArea.contains(at) -> {
                val dock = Store.layout.dock
                intoDock(id, dock.indexOfFirst { it is Gap }.takeIf { it >= 0 } ?: dock.size, newItem)
            }
            // Let go on a page but not on a place (on the search bar): from All apps or the dock it goes to the first
            // free place on that page; from the home screen it stays where it was.
            homeArea.contains(at) && newItem != null || homeArea.contains(at) && Store.layout.where(id)?.first == Zone.DOCK -> {
                val g = Store.grid ?: return
                val free = Store.layout.occupancy(g).firstFree(Nav.page) ?: Spot(Nav.page, g.rows - 1, g.cols - 1)
                Store.update { it.moveTo(id, free, g, newItem) }
            }
        }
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
    return this.onGloballyPositioned { where[0] = it }.pointerInput(key) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            // 0 still waiting, 1 tapped, 2 left to the page, 3 swiped up.
            var outcome = 0
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (outcome == 0) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    if (c == null) { outcome = 2; break }
                    if (!c.pressed) { c.consume(); outcome = 1; break }
                    val moved = c.position - down.position
                    if (swipe != null && moved.y < -slop * 1.5f && kotlin.math.abs(moved.y) > kotlin.math.abs(moved.x)) {
                        c.consume()
                        outcome = 3
                        break
                    }
                    if (moved.getDistance() > slop) { outcome = 2; break }
                    // The page (scroll, pager) took the touch.
                    val after = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                    if (after.changes.any { it.id == down.id && it.isConsumed }) { outcome = 2; break }
                    if (after.changes.any { it.id == down.id && !it.pressed }) { outcome = 1; break }
                }
            }
            fun bounds(): Rect? = where[0]?.takeIf { it.isAttached }?.let { c ->
                val o = c.localToWindow(Offset.Zero)
                Rect(o.x, o.y, o.x + c.size.width, o.y + c.size.height)
            }
            when (outcome) {
                1 -> { tap(bounds()); return@awaitEachGesture }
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
            var total = Offset.Zero
            var lifted = false
            try {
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
            } catch (e: kotlinx.coroutines.CancellationException) {
                // The icon itself went from the screen under the finger: the drag ends, so nothing is left hanging there.
                if (moved) Drags.cancel()
                throw e
            }
            when {
                moved && lifted -> drop()
                moved -> Drags.cancel()
                lifted -> hold()
            }
        }
    }
}

/**
 * What only the activity can do (Android's yes/no pages and file pickers), handed to the screens. MainActivity fills
 * these in when it starts.
 */
object Host {
    /** Puts a widget on the home screen, or as the pop-up widget of the app [forKey]. */
    var addWidget: (android.appwidget.AppWidgetProviderInfo, String?) -> Unit = { _, _ -> }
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
    /** Sorts every app into folders (keeping the old home screen for Undo). */
    var sortApps: () -> Unit = {}
    /** Asks for the yes to read the calendar, for the feed. */
    var askCalendar: () -> Unit = {}
    /** Shows or hides the status bar and lets the screen turn, as set. */
    var applyWindow: () -> Unit = {}
    /** Sets today's Bing picture as the wallpaper now. */
    var wallpaperNow: () -> Unit = {}
    /** Starts KuePhone again from the beginning (asked first). */
    var reset: () -> Unit = {}
    /** Opens the phone's page for choosing another home screen app. */
    var switchLauncher: () -> Unit = {}
    /** Asks Android for one permission (location, physical activity…); the screen looks again after the answer. */
    var ask: (String) -> Unit = {}
    /** Puts back a backup kept on the phone (see Backups). */
    var restoreKept: (java.io.File) -> Unit = {}
    /** Asks for the yes to show notices (the update notice), or opens the phone's notice settings for KuePhone. */
    var askNotices: () -> Unit = {}
    /** Asks Health Connect for the yes to read today's steps. */
    var askSteps: () -> Unit = {}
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
    fun App() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        LaunchedEffect(told) { if (told.isNotEmpty()) { delay(2500); told = "" } }
        // KuePhone is the home screen: Back never leaves it. Anything open over it closes first (below).
        BackHandler(enabled = true) { }
        BackHandler(enabled = Nav.drawer && Nav.sheet == null && !Nav.settings) { Nav.drawer = false }
        BackHandler(enabled = Nav.settings && Nav.sheet == null) { Nav.settings = false }
        BackHandler(enabled = Nav.resizing != null && Nav.sheet == null) { Nav.resizing = null }
        BackHandler(enabled = Pick.on && Nav.sheet == null && !Nav.drawer && !Nav.settings) { Pick.done() }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    // A widget, panel or card panel being sized: a touch outside it finishes the sizing, and does
                    // nothing else (Kevin, 19 December 2026: "enable done as tap outside of box").
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (Nav.sheet != null) return@awaitEachGesture
                        val box = Nav.resizing?.let { Drags.widgetCells[it]?.second } ?: KueCard.editing?.let { KueCard.editBounds }
                        if (box == null || box.contains(down.position)) return@awaitEachGesture
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            ev.changes.forEach { it.consume() }
                            if (ev.changes.none { it.pressed }) break
                        }
                        Nav.resizing = null
                        KueCard.editing = null
                    }
                },
            ) {
                // Behind the home screen: the wallpaper as it is, a little darker, or the Kue dark blue.
                when (Phone.background) {
                    1 -> Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                    2 -> Box(Modifier.fillMaxSize().background(K.Page))
                }
                Home.Screen()
                Drawer.Panel()
                if (Nav.settings) {
                    Box(Modifier.fillMaxSize().background(K.Page)) {
                        // Words in Settings can be held to select and copy (Kevin, 6 December 2026: text grab in every Kue
                        // app until it is finished). Not on the home screen, where a hold moves icons.
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                                SettingsPage.Show(onBack = { Nav.settings = false })
                            }
                        }
                    }
                }
                Sheets.Show()
                DragLayer()
                // What just happened, what the update is doing, and a newer KuePhone waiting: along the top.
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (Pick.on && !Nav.drawer && !Nav.settings) PickBar()
                    val line = told.ifEmpty { Updates.doing }
                    if (line.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) { Words(line, 14) }
                    }
                    // A newer KuePhone, drawn as KueSounds draws it (Kevin, 13 December 2026).
                    UpdateOffer()
                }
            }
        }
    }

    /**
     * Along the top while apps and folders are ticked: how many, and what to do with them together. Move here puts
     * them at the end of the page showing; New page puts them on a new last page; One folder gathers their apps.
     */
    @Composable
    private fun PickBar() {
        val n = Pick.ids.size
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Panel).border(2.dp, K.Accent, RoundedCornerShape(18.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Words(if (n == 1) "1 ticked. Tap more apps and folders to tick them, or drag to move." else "$n ticked. Drag any ticked one to move them all, or:", 14)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button("Move here", main = true, modifier = Modifier.weight(1f)) {
                    val g = Store.grid
                    if (g != null) Store.update { it.moveGroupTo(Pick.ids.toList(), Spot(if (Nav.onFeed) 0 else Nav.page, 0, 0), g) }
                    say("Moved $n to this page")
                    Pick.done()
                }
                Button("New page", modifier = Modifier.weight(1f)) {
                    val pages = Store.layout.pageCount
                    val g = Store.grid
                    if (g != null) Store.update { it.newPage().moveGroupTo(Pick.ids.toList(), Spot(pages, 0, 0), g) }
                    Nav.goToPage = pages
                    say("Moved $n to a new page")
                    Pick.done()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button("One folder", modifier = Modifier.weight(1f)) {
                    val id = Store.newId()
                    val next = Store.layout.groupFolder(Pick.ids.toList(), id, "Folder")
                    if (next == Store.layout) say("Tick at least two apps for a folder")
                    else { Store.update { next }; Pick.done(); Nav.sheet = Sheet.FolderStyle(id) }
                }
                Button("Done", modifier = Modifier.weight(1f)) { Pick.done() }
            }
        }
    }

    /** The icon being dragged, under the finger, a little bigger and lifted. */
    @Composable
    private fun DragLayer() {
        Drags.widget?.let { w ->
            val context = LocalContext.current
            val name = remember(w.widgetId) { runCatching { Widgets.info(w.widgetId)?.loadLabel(context.packageManager)?.toString() }.getOrNull() ?: "Widget" }
            val half = with(LocalDensity.current) { 80.dp.toPx() }
            Box(
                Modifier.offset { IntOffset((w.at.x - half).roundToInt(), (w.at.y - half * 0.6f).roundToInt()) }
                    .size(width = 160.dp, height = 96.dp).shadow(12.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp)).background(K.Panel.copy(alpha = 0.95f)).border(2.dp, K.Accent, RoundedCornerShape(18.dp)).padding(10.dp),
                contentAlignment = Alignment.Center,
            ) { Words(name, 13, center = true) }
        }
        val d = Drags.now ?: return
        // Moving several: the count beside the icon.
        val many = if (Pick.on && d.item.id in Pick.ids) Pick.ids.size else 0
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
                is PageBreak, is Gap -> {}
            }
            if (many > 1) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-8).dp).size(24.dp).clip(CircleShape).background(K.Accent),
                contentAlignment = Alignment.Center,
            ) { Words(many.toString(), 12, K.Dark, bold = true) }
        }
    }
}

/** An app's (or a shortcut's) icon, read off the main thread and kept; a soft square until it is ready. */
@Composable
fun AppIcon(key: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val known = Apps.byKey[key]
    val round = Apps.iconRound
    val bmp = androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, key, px, known, round) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Apps.icon(context, key, px) }
    }.value
    if (bmp != null) Image(bmp, contentDescription = null, modifier = modifier.size(size))
    else Box(modifier.size(size).clip(IconLook.composeShape(Phone.iconShape)).background(K.Raised.copy(alpha = 0.6f)))
}

/** The colours a folder can be (0 is the standard dark). */
/** Folder colours: Kue's own first (0 is the standard Kue dark blue), then the Kue apps' colours, then the wallpaper's (-1). */
val FOLDER_COLOURS = listOf(
    0L, 0xFF5CCEFFL, 0xFFFFD23FL, 0xFF263A63L, 0xFF2F6FEDL, 0xFF1D9E75L, 0xFFEF9F27L, 0xFF9B4DDBL, 0xFFE5527AL, 0xFFE24B4AL, 0xFF5F6B7AL, -1L,
)

/** A folder's background: its own colour, the wallpaper's colour (-1), or the standard Kue dark blue. */
fun folderColour(f: FolderItem): Color = when {
    f.colour == -1L && Phone.wallColour != 0L -> Color(Phone.wallColour.toInt()).copy(alpha = 0.85f)
    f.colour != 0L && f.colour != -1L -> Color(f.colour.toInt()).copy(alpha = 0.88f)
    else -> K.Panel.copy(alpha = 0.9f)
}

/**
 * A folder's icon, as chosen for it: its first four apps small (as on Kevin's phone), its first nine, or its first app
 * large with the others peeking, on the folder's colour.
 */
@Composable
fun FolderIcon(folder: FolderItem, size: androidx.compose.ui.unit.Dp) {
    // Shaped like the app icons when chosen (Kevin, 10 December 2026: "the folder actually shaped like the icon").
    val shape = IconLook.composeShape(if (Phone.folderLikeIcons && Phone.iconShape != 0) Phone.iconShape else Phone.folderShape)
    val picture = if (folder.look == 3) GroupIcons.forNameOrNull(folder.name) else null
    if (picture != null) {
        // The group's own picture on the folder's colour, as big as an app icon and in the app icons' shape, so the folder
        // reads like an app (Kevin: "a front cover of the sector group icon").
        val iconShape = IconLook.composeShape(if (Phone.iconShape != 0) Phone.iconShape else Phone.folderShape)
        val fill = if (folder.colour == 0L) K.Raised else folderColour(folder)
        Box(Modifier.size(size).clip(iconShape).background(fill), contentAlignment = Alignment.Center) {
            // White on a coloured folder; on the plain folder colour, the theme's ink, so it shows on Light too.
            KueSettings.Icon(picture, size * 0.56f, if (folder.colour == 0L) K.Ink else Color.White, 2f)
        }
        return
    }
    Box(
        Modifier.size(size).clip(shape).background(folderColour(folder)).border(1.dp, K.Edge, shape).padding(size * 0.08f),
        contentAlignment = Alignment.Center,
    ) {
        when (folder.look) {
            2 -> {
                // The big one a little smaller, so the two small ones keep a clear gap from it instead of butting into it
                // (Kevin, 12 December 2026, 21:38: "give gaps").
                // One big and five small on a three-by-three grid with even gaps (Kevin, 13 December 2026, 00:35: "1 big +
                // 5 small"): the big one over the top-left four places, two small down the right, three along the bottom.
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
