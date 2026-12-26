// v2026.12.26
package art.kquinn.kuephone

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The rows of apps put back after they have been taken off, with the apps and folders that were there in their order;
 * and, from a home screen kept by an earlier version, the dashboard's other boxes that went with them. [Store] keeps
 * the home screen as it was the moment they went; for ones that went before that was kept, the newest of the phone's
 * daily backups that has them does.
 */
object Dashboard {
    /** How many daily backups back it is looked for. */
    private const val BACK = 3

    /** How many times it is asked, when the question is put away with no answer. */
    private const val ASKS = 3

    /** How often it has been asked about rows that went and were kept. */
    private const val WENT = "rowsAsked"

    /** The home screen a daily backup has, and the day that is from in words. */
    private var backup by mutableStateOf<Pair<Layout, String>?>(null)
    private var looked = false

    /** Put on again after they went: there, with nothing in them. */
    private fun bare(l: Layout): Boolean = KueCard.holdsApps(l) && l.cardItems.isEmpty()

    /** What it is put back from; null while it is there as it should be, or when it isn't known how it was. */
    private val was: Layout?
        get() {
            val l = Store.layout
            if (l.hasCard() && !bare(l)) return null
            val old = Store.withDashboard ?: backup?.first?.takeIf { !SimpleLayout.on }
            return old?.takeIf { it.cardItems.isNotEmpty() }
        }

    /** It has gone from the home screen, or its rows are empty, and it can be put back as it was. */
    val gone: Boolean
        get() = was != null

    /** What putting it back is called in a menu. */
    val putsBack: String
        get() = "Put your rows of apps back"

    /**
     * With no dashboard, or only an empty one, and nothing kept from when it went: finds it in the daily backups and
     * asks whether it is wanted back.
     */
    suspend fun look(context: Context) {
        val l = Store.layout
        if (SimpleLayout.on) return
        if (l.hasCard() && !bare(l)) {
            asked(context).let { if (it.contains(WENT)) it.edit().remove(WENT).apply() }
            return
        }
        if (Store.withDashboard != null) {
            // They went a moment or a day ago, and not from their own sheet: asked, in case that was not meant.
            if (Nav.sheet != null || Nav.drawer || Nav.settings || Setup.showing) return
            val p = asked(context)
            val n = p.getInt(WENT, 0)
            if (n >= ASKS) return
            p.edit().putInt(WENT, n + 1).apply()
            Nav.sheet = Sheet.DashboardBack
            return
        }
        if (!looked) {
            looked = true
            backup =
                withContext(Dispatchers.IO) {
                    Backups.list(context).take(BACK).firstNotNullOfOrNull { f ->
                        Backups.home(f)
                            ?.takeIf { it.hasCard() && it.cardItems.isNotEmpty() }
                            ?.let { it to Backups.day(f) }
                    }
                }
            backup?.let { Report.note("no dashboard; the backup from " + it.second + " has it") }
        }
        if (backup == null || Nav.sheet != null || Nav.drawer || Nav.settings || Setup.showing) return
        val p = asked(context)
        val n = p.getInt("dashboardAsked", 0)
        if (n >= ASKS) return
        p.edit().putInt("dashboardAsked", n + 1).apply()
        Nav.sheet = Sheet.DashboardBack
    }

    private fun asked(context: Context) = context.getSharedPreferences("kuecard", Context.MODE_PRIVATE)

    private fun answered(context: Context) =
        asked(context).edit().putInt("dashboardAsked", ASKS).putInt(WENT, ASKS).apply()

    /** They are taken off on purpose: not asked about. */
    fun meant(context: Context) = answered(context)

    /** KuePhone starts afresh: nothing from before is offered. */
    fun forget(context: Context) {
        looked = true
        backup = null
        Store.forget()
        answered(context)
    }

    /** What was in them, in words. */
    private fun holds(l: Layout): String = "your " + l.cardItems.size + " apps and folders, in their order"

    @Composable
    fun Ask() {
        val context = LocalContext.current
        val old = was
        if (old == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        Sheets.Frame(
            "Your rows of apps",
            { Sheets.Emblem(PhoneIcons.APPS) },
            if (Store.layout.hasCard()) "They are empty" else "Not on your home screen",
        ) {
            val back = Store.grid?.let { Store.layout.dashboardBack(old, it, Store.withDashboard != null) } ?: old
            KueSettings.Note("They come back as they were: " + holds(back) + ".", K.look)
            KueSettings.Do("Put them back", K.look, PhoneIcons.UNDO) {
                answered(context)
                putBack()
            }
            KueSettings.Do("Leave them off", K.look, KueSettings.Icons.CROSS) {
                answered(context)
                Nav.sheet = null
            }
        }
    }

    /** The dashboard back on the home screen as it was. It can be undone for a while. */
    fun putBack() {
        val old = was ?: return
        val g = Store.grid ?: return
        val now = Store.layout
        val home = Phone.homePage
        Nav.sheet = null
        Nav.settings = false
        Nav.resizing = null
        Phone.chooseCardApps(true)
        Store.update { it.dashboardBack(old, g, exact = Store.withDashboard != null) }
        Host.clearGone()
        val page = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }?.page ?: return
        // On a page of its own the ones after it have moved on by one.
        if (Store.layout.pageCount > now.pageCount && home > page) Phone.chooseHomePage(home + 1)
        Nav.goToPage = if (page == Layout.FEED_PAGE) -1 else page.takeIf { it >= 0 }
        Report.note("dashboard put back on page " + (page + 1) + ": " + holds(Store.layout))
        KueCard.offerUndo(
            "Put back",
            now,
            back = { Phone.chooseHomePage(home) },
        )
    }
}

/** Whether the rows of apps are anywhere: on a page, the feed or in the dock. */
fun Layout.hasCard(): Boolean = widgets.any { it.widgetId == KueCard.ID }

/** Whether going from this to [next] loses the rows of apps, with something in them. */
internal fun Layout.losesDashboard(next: Layout): Boolean =
    hasCard() && panels.isEmpty() && !next.hasCard() && cardItems.isNotEmpty()

/**
 * The rows of apps put back as [was] had them: on their page, and in them the apps and folders that were there, then
 * anything else loose on that page, which is where they went without them. The boxes [was]'s own dashboard had come
 * too, when nothing that was in them is on the home screen now. [exact]: [was] is the home screen from the moment they
 * went, so whatever went with them comes back too.
 */
fun Layout.dashboardBack(was: Layout, g: GridSize, exact: Boolean = false): Layout {
    val old = was.asBoxes(g, Store.wide)
    val slot = old.widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return this
    val back = if (exact) withLost(was) else this
    val here = back.home.filter { it is AppItem || it is FolderItem }.map { it.id }.toSet()
    val page = slot.page.coerceIn(0, back.pageCount - 1)
    val kept = was.cardItems.filter { it in here }
    val loose =
        back.spots
            .filter { (id, s) -> s.page == page && id in here }
            .entries
            .sortedWith(compareBy({ it.value.row }, { it.value.col }))
            .map { it.key }
    val ids = (kept + back.cardItems.filter { it in here } + loose).distinct()
    val split = if (was.cardSplit < 0) -1 else was.cardItems.take(was.cardSplit).count { it in here }
    // What each of the old boxes had in it, where none of that is here.
    val kinds = back.panelWidgets.values.toSet()
    val boxes =
        if (was.panels.isEmpty()) emptyList()
        else
            old.widgets.filter { w ->
                w.page == slot.page &&
                    w.widgetId !in was.panelWidgets &&
                    w.widgetId != KueCard.ID &&
                    old.tilesWith(w.widgetId).ids.none { old.panelWidgets[it] in kinds }
            }
    val rows =
        back.copy(
            widgets = back.widgets.filter { it.widgetId != KueCard.ID },
            spots = back.spots - ids.toSet(),
            cardItems = ids,
            cardSplit = split,
            panels = emptyList(),
            panelLooks = emptyMap(),
            panelWidgets = back.panelWidgets + (KueCard.ID to Panels.ROWS),
        )
    fun Layout.with(on: Int): Layout? {
        // The rows first: with none on the pages, what is in them would be put on one.
        var l = seat(slot.copy(page = on), g) ?: return null
        for (w in boxes.sortedBy { it.row }) {
            val (m, id) = l.taking(w, old)
            l = m.seat(w.copy(widgetId = id, page = on), g) ?: return null
        }
        return l
    }
    if (slot.page < 0) return rows.addWidget(slot)
    return rows.with(page) ?: rows.pageAfter(page - 1).with(page) ?: rows.addWidget(slot.copy(page = page, row = -1))
}

/** What is in box [w] of [old] known here too, under new numbers; and the box's own. */
private fun Layout.taking(w: WidgetSlot, old: Layout): Pair<Layout, Int> {
    var next = freshId()
    val new = (old.tilesWith(w.widgetId).ids + w.widgetId).distinct().associateWith { next-- }
    val l =
        copy(
            panelWidgets = panelWidgets + new.map { (was, id) -> id to old.panelWidgets.getValue(was) },
            panelStyles =
                panelStyles +
                    new.filterKeys { it in old.panelStyles }.map { (was, id) -> id to old.panelStyles.getValue(was) },
            bars = bars + new.filterKeys { it in old.bars }.map { (was, id) -> id to old.bars.getValue(was) },
            dials = dials + new.filterKeys { it in old.dials }.map { (was, id) -> id to old.dials.getValue(was) },
        )
    val box = new.getValue(w.widgetId)
    val t = old.inside[w.widgetId] ?: return l to box
    return l.copy(inside = l.inside + (box to new.entries.fold(t) { x, (was, id) -> x.swapped(was, id) })) to box
}

/** Box [w] put where it says on its page, and the others there make way; null when they can't. */
private fun Layout.seat(w: WidgetSlot, g: GridSize): Layout? =
    copy(widgets = widgets + w.onRows().copy(row = -1, col = -1))
        .fitPanel(
            w.widgetId,
            w.page,
            w.row.coerceAtLeast(0) * g.rowDp + w.down,
            w.heightDp.toFloat(),
            w.col.coerceAtLeast(0),
            w.spanOn(g, w.page).second,
            g,
        )

/**
 * The apps and folders of [was]'s rows that have gone from the home screen since, there again: an app with no icon of
 * its own now, and a folder with those of its apps that are in no other.
 */
private fun Layout.withLost(was: Layout): Layout {
    var l = this
    for (item in was.home) {
        if (item.id !in was.cardItems || l.item(item.id) != null) continue
        if (item is AppItem) l = l.addApp(item.key)
        if (item is FolderItem) {
            val apps = item.apps.filter { l.folderOf(it) == null }
            if (apps.isNotEmpty()) l = l.copy(home = l.home + item.copy(apps = apps))
        }
    }
    return l
}

/**
 * This home screen with the other apps' widgets that [now] has: Android numbers them afresh on every phone, so only
 * those there now can show. One that was here too goes back to its place; KuePhone's own panels and the dashboard are
 * as they are here.
 */
internal fun Layout.withWidgetsOf(now: Layout): Layout =
    copy(
        widgets =
            widgets.filter { it.widgetId < 0 } +
                now.widgets
                    .filter { it.widgetId >= 0 }
                    .map { n -> widgets.firstOrNull { it.widgetId == n.widgetId } ?: n },
        shutters = now.shutters,
    )
