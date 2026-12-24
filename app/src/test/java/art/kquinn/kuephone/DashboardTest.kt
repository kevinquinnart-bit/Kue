// v2026.12.24
package art.kquinn.kuephone

import java.util.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The rows of apps taken off the home screen, and put back as they were; and an earlier version's dashboard. */
class DashboardTest {
    private val g = GridSize(rows = 8, cols = 6, rowDp = 75.7f)
    private val foot = -1001

    @Before fun rowsOfApps() = Phone.chooseCardApps(true)

    @After fun noRows() = Phone.chooseCardApps(false)

    /** A page run by an earlier version's dashboard, 23 folders in its rows, the search bar under it; more after. */
    private fun old(): Layout {
        val folders = (1..23).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        val more = (1..8).map { AppItem("m$it") }
        return Layout(
            widgets = listOf(WidgetSlot(KueCard.ID, 528, 100, 0, 0, 0), WidgetSlot(foot, 48, 100, 0, 7, 0)),
            panelWidgets = mapOf(foot to Panels.TOOLS),
            panels = listOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH, Panels.DIARY),
            home = folders + more,
            cardItems = folders.map { it.id }.reversed(),
            cardSplit = 12,
            spots = more.mapIndexed { n, m -> m.id to Spot(1 + n / 6, 0, n % 6) }.toMap(),
            pageCount = 5,
            gridded = true,
        )
    }

    /** The same as this version has it. */
    private fun page(): Layout = old().asBoxes(g, 360f).normalize(g)

    private fun Layout.away(on: GridSize = g): Layout = takeOff(KueCard.ID).normalize(on)

    private fun Layout.rows() = widgets.first { it.widgetId == KueCard.ID }

    @Test
    fun takenOffTheyGoOnThePageAndPutBackTheyAreAsTheyWere() {
        val was = page()
        // The first page keeps its last row for a search bar while they are away.
        for (now in listOf(g, g.copy(bottomRows = 1))) {
            val away = was.away(now)
            assertFalse(away.hasCard())
            assertTrue(away.cardItems.isEmpty())
            assertEquals(23, away.spots.values.count { it.page <= 1 } - 6)
            val back = away.dashboardBack(was, now).normalize(now)
            assertTrue(back.cardItems.containsAll(was.cardItems))
            assertEquals(was.cardItems, back.cardItems.take(23))
            assertEquals(12, back.cardSplit)
            assertEquals(5, back.pageCount)
            assertEquals(0, back.rows().page)
            assertEquals(was.inside, back.inside)
            assertEquals(was.panelWidgets, back.panelWidgets)
        }
    }

    @Test
    fun whatHasChangedSinceStaysAsItIs() {
        val was = page()
        // Since then: one folder in the dock, one gone, and a new app on the page.
        val off = was.away()
        val away =
            off.copy(
                    home = off.home.filter { it.id != "f1" && it.id != "f2" } + AppItem("new"),
                    dock = listOf(off.folder("f1")!!),
                    spots = off.spots - "f1" - "f2",
                )
                .normalize(g, mapOf("app:new" to 0))
        val back = away.dashboardBack(was, g).normalize(g)
        assertEquals(was.cardItems - listOf("f1", "f2"), back.cardItems.take(21))
        assertEquals(listOf("f1"), back.dock.map { it.id })
        assertTrue(back.contains("new"))
    }

    /** One kept from an earlier version: its other boxes come with it, unless what was in them is here already. */
    @Test
    fun anOlderDashboardComesBackInItsBoxes() {
        val was = old()
        val bare = was.copy(panels = emptyList()).removeWidget(KueCard.ID).normalize(g)
        val back = bare.dashboardBack(was, g).normalize(g)
        val on = back.panelWidgets.values.toSet()
        assertTrue("$on", on.containsAll(setOf(Panels.WEATHER, Panels.TIME, "h:heart", Panels.DIARY, Panels.ROWS)))
        assertEquals(1, back.panelWidgets.values.count { it == Panels.TOOLS })
        assertEquals(was.cardItems, back.cardItems.take(23))
        assertEquals(back, Layout.fromJson(back.toJson()))
        // With the weather still there, there is no second one.
        val again = bare.addPanelWidget(Panels.WEATHER, 2).normalize(g).dashboardBack(was, g).normalize(g)
        assertEquals(1, again.panelWidgets.values.count { it == Panels.WEATHER })
        assertEquals(1, again.panelWidgets.values.count { it == Panels.TIME })
    }

    @Test
    fun aPageFilledSinceMovesAlongRatherThanBeingSqueezed() {
        val was = page()
        val away =
            was.takeOff(KueCard.ID)
                .copy(
                    home = emptyList(),
                    spots = emptyMap(),
                    widgets = emptyList(),
                    panelWidgets = emptyMap(),
                    inside = emptyMap(),
                )
                .addWidget(WidgetSlot(7, 600, 100, 0, 0, 0))
                .normalize(g)
        val back = away.dashboardBack(was, g, exact = true).normalize(g)
        assertEquals(6, back.pageCount)
        assertEquals(0, back.rows().page)
        assertEquals(1, back.widgets.first { it.widgetId == 7 }.page)
        // Whatever went with them, from the moment they went, is in the rows again.
        assertEquals(was.cardItems, back.cardItems)
    }

    /** Whatever is on the pages by then: they come back, nothing there is lost, and no two things share a place. */
    @Test
    fun nothingIsLostWhateverIsThere() {
        val dice = Random(7)
        repeat(400) { turn ->
            val grid =
                GridSize(
                    5 + dice.nextInt(8),
                    3 + dice.nextInt(6),
                    dice.nextInt(2),
                    60f + dice.nextInt(60),
                    dice.nextInt(2),
                )
            fun widget(id: Int) =
                WidgetSlot(
                    id,
                    50 + dice.nextInt(500),
                    listOf(25, 50, 100)[dice.nextInt(3)],
                    dice.nextInt(3),
                    dice.nextInt(grid.rows),
                    dice.nextInt(grid.cols),
                )
            val icons = (1..1 + dice.nextInt(40)).map { AppItem("a$it") }
            val inRows = icons.shuffled(dice).take(1 + dice.nextInt(icons.size)).map { it.id }
            val was =
                Layout(
                        widgets =
                            listOf(widget(KueCard.ID).copy(widthPct = 100, col = 0, heightDp = 190)) +
                                (0 until dice.nextInt(3)).map { widget(-1001 - it) } +
                                (0 until dice.nextInt(2)).map { widget(7 + it) },
                        panels = emptyList(),
                        panelWidgets =
                            mapOf(
                                KueCard.ID to Panels.ROWS,
                                -1001 to Panels.TOOLS,
                                -1002 to Panels.TIME,
                                -1003 to Panels.DIAL,
                            ),
                        home = icons,
                        cardItems = inRows,
                        cardSplit = dice.nextInt(inRows.size + 1),
                        gridded = true,
                    )
                    .normalize(grid)
            val later =
                was.takeOff(KueCard.ID)
                    .addWidget(widget(-1004))
                    .let { it.copy(panelWidgets = it.panelWidgets + (-1004 to Panels.DIARY)) }
                    .normalize(grid)
            val back = later.dashboardBack(was, grid, exact = dice.nextBoolean()).normalize(grid)
            val say = "turn $turn"
            assertEquals(say, icons.map { it.id }.toSet(), back.home.map { it.id }.toSet())
            assertEquals(say, icons.size, back.cardItems.size + back.spots.size)
            assertEquals(say, back.spots.size, back.spots.values.toSet().size)
            assertTrue(say, back.cardItems.containsAll(was.cardItems))
            assertEquals(
                say,
                later.widgets.map { it.widgetId }.toSet() + KueCard.ID,
                back.widgets.map { it.widgetId }.toSet(),
            )
            val taken =
                back.widgets.flatMap { w ->
                    val (rs, cs) = w.spanOn(grid, w.page)
                    (w.row until w.row + rs).flatMap { r -> (w.col until w.col + cs).map { c -> Spot(w.page, r, c) } }
                }
            assertEquals(say, taken.size, taken.toSet().size)
            assertTrue(say, back.spots.values.none { it in taken })
            // The other boxes stay on their pages, or move along together to let the rows have one.
            val by = back.rows().let { back.pageCount - later.pageCount to it.page }
            if (by.first in 0..1)
                for (w in later.widgets) assertEquals(
                    say,
                    w.page + if (w.page >= by.second) by.first else 0,
                    back.widgets.first { it.widgetId == w.widgetId }.page,
                )
        }
    }

    @Test
    fun onTheFeedTheyGoBackThere() {
        val was = page().widgetPage(KueCard.ID, Layout.FEED_PAGE)
        assertEquals(Layout.FEED_PAGE, was.takeOff(KueCard.ID).dashboardBack(was, g).rows().page)
    }

    @Test
    fun theyAreLostOnlyWithSomethingInThem() {
        val was = page()
        assertTrue(was.losesDashboard(was.away()))
        assertFalse(was.losesDashboard(was.removePanelWidget(-1002)))
        val empty = was.copy(cardItems = emptyList())
        assertFalse(empty.losesDashboard(empty.takeOff(KueCard.ID)))
        // An earlier version's made into boxes, with no apps in it: not lost.
        assertFalse(old().losesDashboard(old().removeWidget(KueCard.ID)))
    }

    /** A backup has KuePhone's own boxes in it; the other apps' widgets are those on the phone now. */
    @Test
    fun aBackupBringsItsBoxesWithIt() {
        val was = page().addWidget(WidgetSlot(7, 150, 100, 2, 3, 0)).addWidget(WidgetSlot(8, 150, 100, 2, 5, 0))
        val now = Layout(widgets = listOf(WidgetSlot(7, 90, 50, 0, 0, 0), WidgetSlot(12, 90, 50, 3, 0, 0)))
        val back = was.withWidgetsOf(now)
        assertEquals(
            page().widgets.map { it.widgetId }.toSet() + setOf(7, 12),
            back.widgets.map { it.widgetId }.toSet(),
        )
        assertEquals(2, back.widgets.first { it.widgetId == 7 }.page)
        assertEquals(was.cardItems, back.normalize(g).cardItems)
        assertNull(back.widgets.firstOrNull { it.widgetId == 8 })
    }
}
