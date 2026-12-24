// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Taking a home page away: from a hold on the page, on its dots or on a panel that fills it. It goes at once, with no
 * question and nothing left over the screen. Until something else is changed, the same menu has it to put back.
 */
object Pages {
    /** A new page right after the one showing, and to it. */
    fun add() = more("Add another page?") { put() }

    /** What is waiting for a yes to another page. */
    private var waits: (() -> Unit)? = null
    internal var asks = ""
        private set

    /**
     * Does [go], which makes a page: at once, or, while the home screen is kept to one page, after a yes to [question].
     */
    fun more(question: String, go: () -> Unit) {
        if (!Phone.onePage) {
            go()
            return
        }
        waits = go
        asks = question
        Nav.sheet = Sheet.MorePages
    }

    /** The question: yes lets there be more pages from now on. */
    @Composable
    fun Ask() =
        Sheets.Frame(
            asks,
            { Sheets.Emblem(PhoneIcons.PAGE_ADD) },
            "Your home screen is kept to one page. Swipe sideways to get to a second.",
        ) {
            KueSettings.Do("Add a page", K.look, KueSettings.Icons.PLUS) {
                val go = waits
                waits = null
                Nav.sheet = null
                Phone.chooseOnePage(false)
                go?.invoke()
            }
            KueSettings.Do("Keep one page", K.look, KueSettings.Icons.TICK) {
                waits = null
                Nav.sheet = null
            }
        }

    private fun put() {
        Nav.sheet = null
        val at = if (Nav.onFeed) -1 else Nav.page
        val home = Phone.homePage
        Store.update { it.pageAfter(at) }
        if (home > at) Phone.chooseHomePage(home + 1)
        Nav.goToPage = at + 1
        Ui.say("New page. Hold it to put things on it.")
    }

    /** Page [page] to go. */
    fun ask(page: Int) {
        val l = Store.layout
        Nav.overview = false
        when {
            l.pageCount <= 1 || page !in 0 until l.pageCount -> Nav.sheet = null
            Phone.layoutLocked -> {
                Nav.sheet = null
                Ui.say("The layout is locked. Hold an empty space and switch the lock off first.")
            }
            else -> {
                Nav.sheet = null
                remove(page)
            }
        }
    }

    /** The last page taken away: the home screen before and after, and the other apps' widgets that were on it. */
    private class Gone(val was: Layout, val now: Layout, val page: Int, val home: Int, val widgets: List<Int>)

    private var last by mutableStateOf<Gone?>(null)

    /** The page that can be put back, counted from 1, or null: nothing has been changed since it went. */
    val putBackNumber: Int?
        get() = last?.takeIf { Store.layout == it.now }?.let { it.page + 1 }

    /**
     * The home screen, [before], has just been fitted to a page a little taller or shorter: that alone is no change
     * (with one page left there are no dots, so the page has their room).
     */
    fun refitted(before: Layout) {
        last?.takeIf { it.now == before }?.let { last = Gone(it.was, Store.layout, it.page, it.home, it.widgets) }
    }

    fun putBack() {
        val g = last ?: return
        if (Store.layout != g.now) return
        last = null
        Nav.sheet = null
        Store.update { g.was }
        Phone.chooseHomePage(g.home)
        Nav.goToPage = g.page
    }

    /** Its widgets are let go of once it can't come back. */
    private fun forget() {
        for (id in last?.widgets.orEmpty()) if (Store.layout.widgets.none { it.widgetId == id }) Widgets.delete(id)
        last = null
    }

    private fun remove(page: Int) {
        val g = Store.grid ?: return
        forget()
        val was = Store.layout
        val home = Phone.homePage
        Store.update { it.clearPage(page).removePageAt(page, g) }
        if (Store.layout.pageCount >= was.pageCount) {
            Store.update { was }
            return
        }
        if (home >= page && home > 0) Phone.chooseHomePage(home - 1)
        Nav.goToPage = (page - 1).coerceAtLeast(0)
        Report.note("page " + (page + 1) + " removed")
        last =
            Gone(
                was,
                Store.layout,
                page,
                home,
                was.widgets
                    .map { it.widgetId }
                    .filter { id -> id > 0 && Store.layout.widgets.none { it.widgetId == id } },
            )
    }
}

/**
 * Page [page] with nothing left on it: its apps and folders off the home screen (still in All apps), its panels and
 * widgets gone.
 */
fun Layout.clearPage(page: Int): Layout {
    val card = widgets.any { it.widgetId == KueCard.ID && it.page == page }
    val off = spots.filterValues { it.page == page }.keys + (if (card) cardItems else emptyList())
    var l =
        copy(
            home = home.filter { it.id !in off },
            spots = spots - off,
            cardItems = if (card) emptyList() else cardItems,
        )
    for (w in widgets.filter { it.page == page }) l =
        if (isPanelWidget(w.widgetId)) l.removePanelWidget(w.widgetId) else l.removeWidget(w.widgetId)
    return l
}
