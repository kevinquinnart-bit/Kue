// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {
    // 4 rows by 3 across, the search bar on the first row of page 1, rows 60 dp.
    private val g = GridSize(rows = 4, cols = 3, topRows = 1, rowDp = 60f)

    private fun apps(vararg keys: String) = keys.map { AppItem(it) }

    private val feedCard = WidgetSlot(KueCard.ID, 300, 100, Layout.FEED_PAGE)

    @Test
    fun theOldOrderIsLaidOutAsItLooked() {
        // An empty place stays empty and a page mark starts a new page.
        val old = Layout(home = listOf(AppItem("a"), Gap("g"), AppItem("b"), PageBreak("p"), AppItem("c")))
        val l = old.normalize(g)
        assertEquals(Spot(0, 1, 0), l.spots["app:a"])
        assertEquals(Spot(0, 1, 2), l.spots["app:b"])
        assertEquals(Spot(1, 0, 0), l.spots["app:c"])
        assertEquals(2, l.pageCount)
        assertTrue(l.gridded)
        // Fitting again changes nothing, and it is kept when saved.
        assertEquals(l, l.normalize(g))
        assertEquals(l, Layout.fromJson(l.toJson())!!.normalize(g))
    }

    @Test
    fun anAppGoesExactlyWhereItIsDroppedAndNothingElseMoves() {
        val l = Layout(home = apps("a", "b", "c")).normalize(g)
        val m = l.moveTo("app:c", Spot(1, 3, 2), g)
        assertEquals(Spot(1, 3, 2), m.spots["app:c"])
        assertEquals(l.spots["app:a"], m.spots["app:a"])
        assertEquals(l.spots["app:b"], m.spots["app:b"])
        assertEquals(2, m.pageCount)
        // Onto another app's place: the two swap.
        val s = m.moveTo("app:a", m.spots["app:b"]!!, g)
        assertEquals(m.spots["app:b"], s.spots["app:a"])
        assertEquals(m.spots["app:a"], s.spots["app:b"])
    }

    @Test
    fun aWidgetTakesItsPlacesAndOnlyWhatIsUnderItMoves() {
        val l = Layout(home = apps("a", "b", "c", "d")).normalize(g)
        // a b c on row 2, d on row 3: a widget 2 rows high and full width doesn't fit on page 1 around them, so it
        // goes on a new page and no app moves.
        val w = l.addWidget(WidgetSlot(7, 120, 100, 0)).normalize(g)
        val ws = w.widgets.first()
        assertEquals(1, ws.page)
        assertEquals(0, ws.row)
        assertEquals(l.spots, w.spots)
        // Now put it on row 2 on purpose: the apps there move, the rest stay.
        val p = w.placeWidgetAt(7, Spot(0, 1, 0), g)
        val occ = p.occupancy(g)
        for ((id, s) in p.spots) assertTrue(id + " under the widget", s.row !in 1..2 || s.page != 0)
        assertEquals(4, p.spots.size)
        assertNull(occ.firstArea(0, 3, 3))
    }

    @Test
    fun aWidgetTooBigForThePageItIsAddedToGoesOnANewPage() {
        val l = Layout(home = apps("a", "b", "c", "d", "e", "f", "g", "h", "i")).normalize(g)
        // Page 1 is full (3 rows under the search bar). A Kue card 3 rows high goes on a new page.
        val w = l.addWidget(WidgetSlot(KueCard.ID, 180, 100, 0)).normalize(g)
        assertEquals(1, w.widgets.first().page)
        assertEquals(l.spots, w.spots)
        assertEquals(2, w.pageCount)
    }

    @Test
    fun closeGapsPacksUpAndRemovingAPageKeepsItsApps() {
        val l = Layout(home = apps("a", "b")).normalize(g).moveTo("app:b", Spot(2, 3, 2), g)
        assertEquals(3, l.pageCount)
        val p = l.packUp(g)
        assertEquals(Spot(0, 1, 1), p.spots["app:b"])
        assertEquals(1, p.pageCount)
        val r = l.removePageAt(2, g)
        assertEquals(2, r.pageCount)
        assertEquals(1, r.spots["app:b"]!!.page)
    }

    @Test
    fun appsInTheCardLeaveTheGridAndComeBack() {
        // The card itself on the feed, so it takes no place on the pages; its apps only stay out of the grid while it
        // exists.
        val l = Layout(home = apps("a", "b", "c", "d"), widgets = listOf(feedCard)).normalize(g)
        // a b c on page 1's second row, d on its third. Page 1's apps go into the card, in reading order.
        val c = l.fillCard(0).normalize(g)
        assertEquals(listOf("app:a", "app:b", "app:c", "app:d"), c.cardItems)
        assertTrue(c.spots.isEmpty())
        assertEquals(4, c.home.size)
        // Kept when saved.
        assertEquals(c, Layout.fromJson(c.toJson())!!.normalize(g))
        // Dragged from the card to a place: out of the card, exactly there.
        val m = c.moveTo("app:b", Spot(1, 0, 0), g)
        assertEquals(Spot(1, 0, 0), m.spots["app:b"])
        assertEquals(listOf("app:a", "app:c", "app:d"), m.cardItems)
        // Out of the card from its menu: to a free place.
        val o = m.outOfCard("app:a").normalize(g)
        assertTrue(o.spots.containsKey("app:a"))
        assertEquals(listOf("app:c", "app:d"), o.cardItems)
    }

    @Test
    fun aWidgetTooTallForItsPageStaysOnIt() {
        // Page 1 has 3 rows under the search bar: a widget made 4 rows tall stays on page 1, 3 rows high.
        val l = Layout(home = apps("a")).normalize(g).addWidget(WidgetSlot(7, 120, 100, 0)).normalize(g)
        val big = l.sizeWidget(7, 240, 100).normalize(g)
        assertEquals(0, big.widgets.first().page)
        assertEquals(3 to 3, big.widgets.first().spanOn(g, 0))
        assertEquals(1, big.spots.values.map { it.page }.distinct().single())
    }

    @Test
    fun theCardComesHomeWithPageOnesAppsInIt() {
        val l = Layout(home = apps("a", "b")).normalize(g).addWidget(WidgetSlot(KueCard.ID, 120, 100, 3)).normalize(g)
        assertEquals(4, l.pageCount)
        val h = l.cardHome(g)
        val card = h.widgets.first()
        assertEquals(Spot(0, 1, 0), Spot(card.page, card.row, card.col))
        assertEquals(listOf("app:a", "app:b"), h.cardItems)
        assertEquals(1, h.pageCount)
    }

    @Test
    fun anAppDroppedOnTheCardGoesInWhereItIsLetGo() {
        val l = Layout(home = apps("a", "b", "c"), widgets = listOf(feedCard)).normalize(g).fillCard(0).normalize(g)
        assertEquals(listOf("app:a", "app:b", "app:c"), l.cardItems)
        // From All apps, onto b: in before b.
        val n = l.intoCard("app:z", AppItem("z"), "app:b").normalize(g)
        assertEquals(listOf("app:a", "app:z", "app:b", "app:c"), n.cardItems)
        assertTrue(n.home.any { it.id == "app:z" })
        // Moved within the card: c before a.
        assertEquals(listOf("app:c", "app:a", "app:z", "app:b"), n.intoCard("app:c", before = "app:a").cardItems)
    }

    @Test
    fun everyFolderKindHasItsOwnPicture() {
        // Each folder the sort makes gets a picture of its own; only Misc (and unknown names) use the four squares.
        val pictures = Categories.ORDER.associateWith { GroupIcons.forName(it) }
        assertEquals(GroupIcons.MISC, pictures["Misc"])
        assertEquals(Categories.ORDER.size, pictures.values.distinct().size)
    }

    @Test
    fun aGroupFillsFreePlacesFromWhereItIsDropped() {
        val l = Layout(home = apps("a", "b", "c")).normalize(g)
        val m = l.moveGroupTo(listOf("app:a", "app:c"), Spot(1, 0, 0), g)
        assertEquals(Spot(1, 0, 0), m.spots["app:a"])
        assertEquals(Spot(1, 0, 1), m.spots["app:c"])
        assertEquals(l.spots["app:b"], m.spots["app:b"])
    }

    private val tall = GridSize(rows = 8, cols = 4, rowDp = 80f)

    private fun Layout.slot(id: Int) = widgets.first { it.widgetId == id }

    @Test
    fun aPanelThatGrowsStaysOnItsPage() {
        val l =
            Layout(pageCount = 4)
                .addPanelFitting(Panels.TIME, 0, tall)
                .normalize(tall)
                .addPanelFitting(Panels.DIAL, 0, tall)
                .normalize(tall)
        assertEquals(Spot(0, 2, 0), l.slot(-1002).let { Spot(it.page, it.row, it.col) })
        val big = l.sizeWidget(-1002, 900, 100).normalize(tall)
        assertEquals(0, big.slot(-1002).page)
        assertEquals(2, big.slot(-1002).row)
        assertEquals(6 to 4, big.slot(-1002).spanOn(tall, 0))
        assertEquals(l.slot(-1001), big.slot(-1001))
        assertEquals(4, big.pageCount)
    }

    /**
     * No room: what is there is made shorter, and the new panel too, down to what can be read; only then another page.
     */
    @Test
    fun panelsMakeRoomForAnother() {
        val full =
            Layout().addPanelFitting(Panels.TIME, 0, tall).normalize(tall).sizeWidget(-1001, 640, 100).normalize(tall)
        assertEquals(8, full.slot(-1001).spanOn(tall, 0).first)
        val two = full.addPanelFitting(Panels.DIAL, 0, tall).normalize(tall)
        assertEquals(1, two.pageCount)
        assertEquals(5 to 3, two.slot(-1001).spanOn(tall, 0).first to two.slot(-1002).spanOn(tall, 0).first)
        var l = two
        for (k in listOf(Panels.WEATHER, Panels.DIARY)) l = l.addPanelFitting(k, 0, tall).normalize(tall)
        assertEquals(1, l.pageCount)
        assertTrue(l.widgets.all { it.page == 0 && it.row >= 0 })
        assertEquals(8, l.widgets.sumOf { it.spanOn(tall, 0).first })
        // Apps never move for a panel: a page full of them sends it to a page of its own, taken away with it.
        val apps = Layout(home = (1..32).map { AppItem("k$it") }).normalize(tall)
        val on = apps.addPanelFitting(Panels.DIAL, 0, tall).normalize(tall)
        assertEquals(apps.spots, on.spots)
        assertEquals(1, on.slot(-1001).page)
        assertEquals(1, on.takeOff(-1001).pageCount)
    }
}
