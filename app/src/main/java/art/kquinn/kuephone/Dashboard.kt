// v2026.12.24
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
 * The dashboard put back after it has been taken off: its boxes, how each was drawn, and its rows of apps and folders
 * in their order. [Store] keeps the home screen as it was the moment the dashboard went; for one that went before that
 * was kept, the newest of the phone's daily backups that has it does.
 */
object Dashboard {
    /** How many daily backups back it is looked for. */
    private const val BACK = 3

    /** How many times it is asked, when the question is put away with no answer. */
    private const val ASKS = 3

    /** The home screen a daily backup has, and the day that is from in words. */
    private var backup by mutableStateOf<Pair<Layout, String>?>(null)
    private var looked = false

    /** A dashboard put on again after it went: there, with nothing in its rows. */
    private fun bare(l: Layout): Boolean = KueCard.holdsApps(l) && l.cardItems.isEmpty()

    /** What it is put back from; null while it is there as it should be, or when it isn't known how it was. */
    private val was: Layout?
        get() {
            val l = Store.layout
            val bare = bare(l)
            if (l.hasCard() && !bare) return null
            val old = Store.withDashboard ?: backup?.first?.takeIf { !SimpleLayout.on }
            return old?.takeIf { !bare || it.cardItems.isNotEmpty() }
        }

    /** It has gone from the home screen, or its rows are empty, and it can be put back as it was. */
    val gone: Boolean
        get() = was != null

    /** What putting it back is called in a menu. */
    val putsBack: String
        get() = if (Store.layout.hasCard()) "Put the dashboard's rows back" else "Put the dashboard back"

    /**
     * With no dashboard, or only an empty one, and nothing kept from when it went: finds it in the daily backups and
     * asks whether it is wanted back.
     */
    suspend fun look(context: Context) {
        val l = Store.layout
        if (SimpleLayout.on || l.hasCard() && !bare(l) || Store.withDashboard != null) return
        if (!looked) {
            looked = true
            backup =
                withContext(Dispatchers.IO) {
                    Backups.list(context).take(BACK).firstNotNullOfOrNull { f ->
                        Backups.home(f)
                            ?.takeIf { it.hasCard() && (!bare(l) || it.cardItems.isNotEmpty()) }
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

    private fun answered(context: Context) = asked(context).edit().putInt("dashboardAsked", ASKS).apply()

    /** KuePhone starts afresh: nothing from before is offered. */
    fun forget(context: Context) {
        looked = true
        backup = null
        Store.forget()
        answered(context)
    }

    /** What it had, in words: its panels, and how much was in its rows. */
    private fun holds(l: Layout): String {
        val n = l.cardItems.size
        return (l.panels.map { Panels.name(it) } +
                if (n == 0) emptyList() else listOf("your rows of $n apps and folders"))
            .joinToString(", ")
    }

    @Composable
    fun Ask() {
        val context = LocalContext.current
        val old = was
        if (old == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        Sheets.Frame(
            "Your dashboard",
            { Sheets.Emblem(KueSettings.Icons.KUE) },
            if (Store.layout.hasCard()) "Its rows are empty" else "Not on your home screen",
        ) {
            val back = Store.grid?.let { Store.layout.dashboardBack(old, it, Store.withDashboard != null) } ?: old
            KueSettings.Note("It comes back as it was: " + holds(back) + ".", K.look)
            KueSettings.Do("Put it back", K.look, PhoneIcons.UNDO) {
                answered(context)
                putBack()
            }
            KueSettings.Do("Leave it off", K.look, KueSettings.Icons.CROSS) {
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
        if (old.cardItems.isNotEmpty()) Phone.chooseCardApps(true)
        Store.update { it.dashboardBack(old, g, exact = Store.withDashboard != null) }
        Host.clearGone()
        val page = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }?.page ?: return
        // On a page of its own the ones after it have moved on by one.
        if (Store.layout.pageCount > now.pageCount && home > page) Phone.chooseHomePage(home + 1)
        Nav.goToPage = if (page == Layout.FEED_PAGE) -1 else page.takeIf { it >= 0 }
        Report.note("dashboard put back on page " + (page + 1) + ": " + holds(Store.layout))
        KueCard.offerUndo(
            "Dashboard put back",
            now,
            back = { Phone.chooseHomePage(home) },
        )
    }
}

/** Whether the dashboard is anywhere: on a page, the feed or in the dock. */
fun Layout.hasCard(): Boolean = widgets.any { it.widgetId == KueCard.ID }

/**
 * Whether going from this to [next] loses the dashboard: it goes, and not because each of its panels has been given a
 * box of its own.
 */
internal fun Layout.losesDashboard(next: Layout): Boolean =
    hasCard() && !next.hasCard() && (cardItems.isNotEmpty() || panels.any { it !in next.panelWidgets.values })

/** The bar of three, taken apart. */
private val BAR = setOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS)

/**
 * The dashboard put back as [was] had it: on its page, and in its rows the apps and folders that were there, then
 * anything else loose on that page, which is where they went without it. Its panels and how each is drawn are still
 * known here, as they were last; those of [was] are for when they aren't. A panel that has a box of its own by now
 * isn't put in it a second time. [exact]: [was] is the home screen from the moment it went, so whatever went with it
 * comes back too.
 */
fun Layout.dashboardBack(was: Layout, g: GridSize, exact: Boolean = false): Layout {
    val slot = was.widgets.firstOrNull { it.widgetId == KueCard.ID } ?: return this
    val back = if (exact) withLost(was) else this
    val here = back.home.filter { it is AppItem || it is FolderItem }.map { it.id }.toSet()
    val rows = slot.page >= 0 && was.cardItems.isNotEmpty()
    val page = slot.page.coerceAtMost(back.pageCount - 1)
    val kept = if (rows) was.cardItems.filter { it in here } else emptyList()
    val loose =
        if (!rows) emptyList()
        else
            back.spots
                .filter { (id, s) -> s.page == page && id in here }
                .entries
                .sortedWith(compareBy({ it.value.row }, { it.value.col }))
                .map { it.key }
    val ids = (kept + back.cardItems.filter { it in here } + loose).distinct()
    val own =
        back.widgets.mapNotNull { w ->
            back.panelWidgets[w.widgetId]?.takeIf { it != was.panelWidgets[w.widgetId] }
        }
    val l =
        back.copy(
            widgets = back.widgets.filter { it.widgetId != KueCard.ID },
            spots = back.spots - ids.toSet(),
            cardItems = ids,
            cardSplit = if (was.cardSplit < 0) -1 else was.cardItems.take(was.cardSplit).count { it in here },
            panels =
                back.panels
                    .ifEmpty { was.panels }
                    .filter { it !in own && (it != Panels.TOOLS || !own.containsAll(BAR)) },
            panelLooks = was.panelLooks + back.panelLooks,
            dial = back.dial.ifEmpty { was.dial },
        )
    return if (slot.page < 0) l.addWidget(slot) else l.seat(slot, page, g)
}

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
 * The dashboard [slot] put on page [page], in the free rows round where it was; with apps in it, the boxes under it go
 * down to the foot of the page first. Where there are too few rows it has a page of its own there, and the pages from
 * there on move along by one. Nothing is ever sent to another page to let it in.
 */
private fun Layout.seat(slot: WidgetSlot, page: Int, g: GridSize): Layout {
    val rows = cardItems.isNotEmpty()
    val low = if (rows) sunk(page, slot.row, g) else this
    val all = (g.end(page) - g.top(page)).coerceAtLeast(1)
    val least = if (rows) leastCardRows(g) else slot.spanOn(g, page).first
    val runs = low.clearRows(page, g).filter { it.count() >= least.coerceAtMost(all) }
    val run =
        runs.firstOrNull { slot.row in it }
            ?: runs.maxByOrNull { it.count() }
            ?: return pageAfter(page - 1).seat(slot, page, g)
    val card =
        if (rows)
            slot.copy(page = page, col = 0, down = 0, widthPct = 100, heightDp = (run.count() * g.rowDp).toInt() - 2)
        else slot.copy(page = page, down = 0)
    val row = if (rows) run.first else slot.row.coerceIn(run.first, run.last - least + 1)
    return low.copy(widgets = listOf(card.copy(row = row)) + low.widgets)
        .placeWidgetAt(KueCard.ID, Spot(page, row, card.col.coerceAtLeast(0)), g)
}

/** The rows of page [p] with no widget on them, in runs. */
internal fun Layout.clearRows(p: Int, g: GridSize, but: Set<String> = emptySet()): List<IntRange> {
    val occ = copy(spots = emptyMap()).occupancy(g, but)
    val runs = ArrayList<IntRange>()
    for (r in g.top(p) until g.end(p)) if (occ.areaFree(p, r, 0, 1, g.cols)) {
        val last = runs.lastOrNull()
        if (last != null && last.last == r - 1) runs[runs.lastIndex] = last.first..r else runs += r..r
    }
    return runs
}

/** The Kue panels on page [p] from row [from] down, each as low on the page as nothing is in the way. */
private fun Layout.sunk(p: Int, from: Int, g: GridSize): Layout {
    var l = this
    val there = widgets.filter { it.page == p && it.row >= from.coerceAtLeast(0) && isPanelWidget(it.widgetId) }
    for (id in there.sortedByDescending { it.row }.map { it.widgetId }) {
        val w = l.widgets.first { it.widgetId == id }
        val occ = l.occupancy(g, setOf("w:$id"))
        val (rs, cs) = w.spanOn(g, p)
        var r = w.row
        while (r + rs < g.end(p) && occ.areaFree(p, r + 1, w.col, rs, cs)) r++
        if (r != w.row)
            l = l.copy(widgets = l.widgets.map { if (it.widgetId == id) it.copy(row = r, down = 0) else it })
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
