// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.ui.geometry.Offset

/**
 * Where an app's icon or a folder is, and bringing it into view there. Whatever is moved is seen where it went: its
 * page is turned to, its row of apps slides to it or the dock opens; and when that isn't where it was let go, it is
 * said.
 */
object Where {
    /** Where the icon [id] is, in words that follow a name, or null when it has no place of its own. */
    fun words(id: String): String? {
        val l = Store.layout
        val spot = l.spots[id]
        return when {
            id in l.cardItems -> "in your rows of apps"
            l.dock.any { it.id == id } -> "in the dock"
            spot != null -> "on page " + (spot.page + 1)
            l.where(id) != null -> "on the home screen"
            else -> null
        }
    }

    private fun name(item: Item): String =
        when (item) {
            is FolderItem -> item.name
            is AppItem -> Apps.labelOf(item.key)
            else -> ""
        }

    /** Whether place [n] of the dock is put away until the dock is swiped up. */
    private fun tucked(n: Int): Boolean {
        if (Nav.dockOpen) return false
        val second = n >= Phone.dockColumns
        val over = Store.layout.widgets.any { it.page == Layout.DOCK_PAGE }
        return second && Phone.dockRows == 2 && Phone.dockExpand || Phone.dockFolded && (second || over)
    }

    /** Brings the icon [id] into view, wherever it is. */
    fun show(id: String) {
        val l = Store.layout
        val docked = l.dock.indexOfFirst { it.id == id }
        val page =
            if (id in l.cardItems) l.widgets.firstOrNull { it.widgetId == KueCard.ID }?.page else l.spots[id]?.page
        when {
            docked >= 0 -> if (tucked(docked)) Nav.dockOpen = true
            page == null -> return
            else -> {
                if (id in l.cardItems) RowsView.reveal = id
                if (page == Layout.FEED_PAGE) Nav.goToPage = -1
                else if (page >= 0 && (Nav.onFeed || page != Nav.page)) Nav.goToPage = page
            }
        }
    }

    /** [id] has been put in the dock: opened when it went where the dock is put away, so it is seen to be there. */
    fun inDock(id: String) {
        val l = Store.layout
        val n = l.dock.indexOfFirst { it.id == id }
        if (n < 0 || !tucked(n)) return
        Nav.dockOpen = true
        Ui.say(name(l.dock[n]) + " is in the dock. Swipe up on the dock to see it again.")
    }

    /**
     * [item] onto the page showing, from the dock, All apps or another page: at the free place nearest [at], or the
     * first. A page with none takes it in its rows of apps; with no rows either it goes to the next page with room.
     */
    fun put(item: Item, at: Offset? = null) {
        val g = Store.grid ?: return
        val id = item.id
        val was = Store.layout
        val new = item.takeIf { was.where(id) == null }
        // The feed takes none: page 1 has them.
        val page = if (Nav.onFeed) 0 else Nav.page
        val occ = was.occupancy(g)
        val b = Drags.grids[page]?.takeIf { it.width > 0f && it.height > 0f }
        val free =
            if (at == null || b == null || Nav.onFeed) occ.firstFree(page)
            else
                occ.nearestFree(
                    page,
                    ((at.y - b.top) / (b.height / g.rows)).toInt(),
                    ((at.x - b.left) / (b.width / g.cols)).toInt(),
                )
        when {
            free != null -> Store.update { it.moveTo(id, free, g, new) }
            was.widgets.any { it.widgetId == KueCard.ID && it.page == page } -> {
                val (row, before) = at?.let { Drags.inRows(it, listOf(id)) } ?: (null to null)
                Store.update { it.intoCard(id, new, before, row) }
            }
            Phone.onePage -> {
                Pages.more("Put " + name(item) + " on another page?") { further(item, new, page, g) }
                return
            }
            else -> {
                further(item, new, page, g)
                return
            }
        }
        show(id)
        if (id in Store.layout.cardItems) Ui.say("This page is full, so " + name(item) + " is in your rows of apps.")
        else if (Nav.onFeed) Ui.say(name(item) + " is " + words(id) + ".")
    }

    /** [item] on the next page with room after [page], or before it, or on a new one. */
    private fun further(item: Item, new: Item?, page: Int, g: GridSize) {
        val l = Store.layout
        val occ = l.occupancy(g)
        val spot =
            ((page until l.pageCount) + (0 until page)).firstNotNullOfOrNull { occ.firstFree(it) }
                ?: Spot(l.pageCount, g.top(l.pageCount), 0)
        Store.update { it.moveTo(item.id, spot, g, new) }
        show(item.id)
        Ui.say("That page is full, so " + name(item) + " is " + words(item.id) + ".")
    }

    /**
     * [item] let go on the edge of icon [there], at [spot] on the page showing: they change places. From somewhere else
     * to a page with room, the one there moves to the nearest free place instead; from All apps to a page with none, it
     * is the new one that goes elsewhere. So nothing leaves the page without being asked to, but for a page swapped
     * for another, and that is said.
     */
    fun change(item: Item, there: String, spot: Spot, at: Offset) {
        val g = Store.grid ?: return
        val l = Store.layout
        val from = l.spots[item.id]
        val fresh = l.where(item.id) == null
        val room = from?.page == spot.page || l.occupancy(g).firstFree(spot.page) != null
        when {
            room -> Store.update { it.moveTo(item.id, spot, g, item.takeIf { fresh }) }
            fresh -> put(item, at)
            else -> {
                Store.update { if (from != null) it.moveTo(item.id, spot, g) else it.changePlaces(item.id, there, g) }
                val other = Store.layout.item(there) ?: return
                Ui.say(name(other) + " is " + words(there) + " now.")
            }
        }
    }

    /** Of [ids], put on the page showing together, how many had to go on to another and which, or null. */
    fun elsewhere(ids: Collection<String>): String? {
        val l = Store.layout
        val on = ids.filter { l.spots[it].let { s -> s != null && s.page != Nav.page } }
        val one = on.firstOrNull() ?: return null
        return on.size.toString() + " of them " + (if (on.size == 1) "is " else "are ") + words(one)
    }

    /** Several [ids] moved together to the page showing, where the page hadn't room for them all: said. */
    fun together(ids: Collection<String>) {
        elsewhere(ids)?.let { Ui.say("This page is full, so $it.") }
    }

    /** Icons that were on the page showing in [was] and have been pushed off it by something else: said. */
    fun pushed(was: Layout) {
        val page = Nav.page
        val l = Store.layout
        if (Nav.onFeed || l.pageCount < was.pageCount) return
        val gone = was.spots.filter { (id, s) -> s.page == page && l.spots[id].let { it != null && it.page != page } }
        val one = gone.keys.firstOrNull() ?: return
        val name = l.item(one)?.let { name(it) } ?: return
        Ui.say(
            if (gone.size == 1) "This page is full, so $name is " + words(one) + "."
            else "This page is full, so " + gone.size + " icons are on other pages: $name is " + words(one) + "."
        )
    }

    /** Every folder and where it is, for the problem report. */
    fun folders(): String =
        (Store.layout.dock + Store.layout.home).filterIsInstance<FolderItem>().joinToString("; ") { f ->
            f.name + " (" + f.apps.size + ") " + place(f.id)
        }

    private fun place(id: String): String {
        val l = Store.layout
        val docked = l.dock.indexOfFirst { it.id == id }
        val row = RowsView.shownRows.indexOfFirst { id in it }
        val s = l.spots[id]
        return when {
            docked >= 0 -> "dock " + (docked + 1)
            row >= 0 -> "rows " + (row + 1) + "/" + (RowsView.shownRows[row].indexOf(id) + 1)
            id in l.cardItems -> "rows, not shown"
            s != null -> "page " + (s.page + 1) + " row " + (s.row + 1) + " col " + (s.col + 1)
            else -> "no place"
        }
    }
}

/**
 * The icon [id], from the dock or the rows of apps, where icon [with] is on a page, and that where [id] was: for a page
 * with no free place, so nothing leaves it for one that isn't showing.
 */
fun Layout.changePlaces(id: String, with: String, g: GridSize): Layout {
    val spot = spots[with] ?: return this
    val one = item(id) ?: return this
    val other = item(with) ?: return this
    val l =
        when {
            dock.any { it.id == id } ->
                copy(
                    home = home.map { if (it.id == with) one else it },
                    dock = dock.map { if (it.id == id) other else it },
                )
            id in cardItems -> copy(cardItems = cardItems.map { if (it == id) with else it })
            else -> return this
        }
    return l.copy(spots = l.spots - with + (id to spot)).normalize(g)
}
