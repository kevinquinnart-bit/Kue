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

/** The dashboard taken off the home screen, and put back as it was. */
class DashboardTest {
    private val g = GridSize(rows = 8, cols = 6, rowDp = 75.7f)
    private val foot = -1001

    @Before fun rowsOfApps() = Phone.chooseCardApps(true)

    @After fun noRows() = Phone.chooseCardApps(false)

    /** A page run by the dashboard with 23 folders in its rows, the search bar under it; more on the next pages. */
    private fun page(): Layout {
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
            .withLook(Panels.WEATHER) { it.copy(height = 120) }
            .withLook(Panels.TIME) { it.copy(part = 560) }
            .normalize(g)
    }

    private fun Layout.card() = widgets.first { it.widgetId == KueCard.ID }

    @Test
    fun takenOffItsRowsGoOnThePageAndPutBackTheyAreAsTheyWere() {
        val was = page()
        // The first page keeps its last row for a search bar while the dashboard is away.
        val away = was.removeWidget(KueCard.ID).normalize(g.copy(bottomRows = 1))
        assertFalse(away.hasCard())
        assertTrue(away.cardItems.isEmpty())
        assertEquals(23, away.spots.values.count { it.page == 0 })
        for (now in listOf(g, g.copy(bottomRows = 1))) {
            val back = away.dashboardBack(was, now).normalize(g)
            assertEquals(was.cardItems, back.cardItems)
            assertEquals(12, back.cardSplit)
            assertEquals(was.panels, back.panels)
            assertEquals(was.panelLooks, back.panelLooks)
            assertEquals(was.spots, back.spots)
            assertEquals(5, back.pageCount)
            assertEquals(0 to 0, back.card().page to back.card().row)
            assertTrue(back.widgets.first { it.widgetId == foot }.let { it.page == 0 && it.row > back.card().row })
        }
        assertEquals(0..6, away.dashboardBack(was, g).cardRoom(g))
    }

    @Test
    fun whatHasChangedSinceStaysAsItIs() {
        val was = page()
        // Since then: one folder in the dock, one gone, a new app on the page, and the diary in a box of its own.
        val off = was.removeWidget(KueCard.ID).normalize(g)
        val away =
            off.copy(
                    home = off.home.filter { it.id != "f1" && it.id != "f2" } + AppItem("new"),
                    dock = listOf(off.folder("f1")!!),
                    spots = off.spots - "f1" - "f2" + ("app:new" to Spot(0, 5, 0)),
                )
                .addPanelWidget(Panels.DIARY, 1)
                .normalize(g)
        val back = away.dashboardBack(was, g).normalize(g)
        assertEquals(was.cardItems - listOf("f1", "f2") + "app:new", back.cardItems)
        assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH), back.panels)
        assertEquals(listOf("f1"), back.dock.map { it.id })
        assertEquals(1, back.widgets.first { back.panelWidgets[it.widgetId] == Panels.DIARY }.page)
    }

    /** From a backup made earlier in the day: its panels are as they were last, not as the backup has them. */
    @Test
    fun itsPanelsAreAsTheyWereLast() {
        val backup = page()
        val later = backup.withPanel(Panels.DIARY, false).withLook(Panels.WEATHER) { it.copy(height = 150) }
        val back = later.removeWidget(KueCard.ID).normalize(g).dashboardBack(backup, g).normalize(g)
        assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH), back.panels)
        assertEquals(150, back.look(Panels.WEATHER).height)
        assertEquals(560, back.look(Panels.TIME).part)
        assertEquals(backup.cardItems, back.cardItems)
        // Put on again in the meantime, on another page with nothing in its rows: that one gives way to it.
        val again = later.removeWidget(KueCard.ID).normalize(g).withCard(3).normalize(g)
        assertTrue(again.cardItems.isEmpty())
        val whole = again.dashboardBack(backup, g).normalize(g)
        assertEquals(1, whole.widgets.count { it.widgetId == KueCard.ID })
        assertEquals(0, whole.card().page)
        assertEquals(backup.cardItems, whole.cardItems)
    }

    @Test
    fun aPageFilledSinceMovesAlongRatherThanBeingSqueezed() {
        val was = page()
        val away =
            was.removeWidget(KueCard.ID)
                .copy(home = emptyList(), spots = emptyMap())
                .addWidget(WidgetSlot(7, 500, 100, 0, 0, 0))
                .normalize(g)
        val back = away.dashboardBack(was, g, exact = true).normalize(g)
        assertEquals(6, back.pageCount)
        assertEquals(0 to 0, back.card().page to back.card().row)
        assertEquals(1, back.widgets.first { it.widgetId == 7 }.page)
        // Whatever went with it, from the moment it went, is in its rows again.
        assertEquals(was.cardItems, back.cardItems)
    }

    /** Whatever is on the pages by then: it comes back, nothing on them is lost, and no two things share a place. */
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
            val apps = dice.nextInt(4) > 0
            Phone.chooseCardApps(apps)
            fun widget(id: Int) =
                WidgetSlot(
                    id,
                    50 + dice.nextInt(500),
                    listOf(25, 50, 100)[dice.nextInt(3)],
                    dice.nextInt(3),
                    dice.nextInt(grid.rows),
                    dice.nextInt(grid.cols),
                )
            val icons = (1..dice.nextInt(40)).map { AppItem("a$it") }
            val inRows =
                if (apps) icons.shuffled(dice).take(dice.nextInt(icons.size + 1)).map { it.id } else emptyList()
            val was =
                Layout(
                        widgets =
                            listOf(widget(KueCard.ID).copy(widthPct = 100, col = 0)) +
                                (0 until dice.nextInt(3)).map { widget(-1001 - it) } +
                                (0 until dice.nextInt(2)).map { widget(7 + it) },
                        panelWidgets = mapOf(-1001 to Panels.TOOLS, -1002 to Panels.TIME, -1003 to Panels.DIAL),
                        home = icons,
                        cardItems = inRows,
                        cardSplit = if (inRows.isEmpty()) -1 else dice.nextInt(inRows.size + 1),
                        gridded = true,
                    )
                    .normalize(grid)
            val later =
                was.removeWidget(KueCard.ID)
                    .addWidget(widget(-1004))
                    .copy(panelWidgets = was.panelWidgets + (-1004 to Panels.DIARY))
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
            // The other boxes stay on their pages, or move along together to let it have one.
            val by =
                back.widgets.first { it.widgetId == KueCard.ID }.let { back.pageCount - later.pageCount to it.page }
            for (w in later.widgets) assertEquals(
                say,
                w.page + if (w.page >= by.second) by.first else 0,
                back.widgets.first { it.widgetId == w.widgetId }.page,
            )
        }
    }

    @Test
    fun oneWithNoAppsInItGoesWhereThereIsRoom() {
        Phone.chooseCardApps(false)
        val was =
            Layout(
                    home = listOf(AppItem("a"), AppItem("b")),
                    widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 0, 2, 0)),
                )
                .normalize(g)
        val away = was.removeWidget(KueCard.ID).addWidget(WidgetSlot(9, 140, 100, 0, 2, 0)).normalize(g)
        val back = away.dashboardBack(was, g).normalize(g)
        assertEquals(1, back.pageCount)
        assertEquals(0 to 4, back.card().page to back.card().row)
        assertEquals(2, back.widgets.first { it.widgetId == 9 }.row)
        // On the feed it goes back there.
        val feed = was.widgetPage(KueCard.ID, Layout.FEED_PAGE)
        assertEquals(Layout.FEED_PAGE, away.dashboardBack(feed, g).card().page)
    }

    @Test
    fun itIsLostOnlyWhenSomethingInItIs() {
        val was = page()
        assertTrue(was.losesDashboard(was.removeWidget(KueCard.ID).normalize(g)))
        assertFalse(was.losesDashboard(was.withPanel(Panels.WEATHER, false)))
        // Each panel in a box of its own, with no apps in it: split up, not lost.
        Phone.chooseCardApps(false)
        val plain = Layout(widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 0, 0, 0))).normalize(g)
        assertFalse(plain.losesDashboard(plain.splitDashboard(g)))
        assertTrue(plain.losesDashboard(plain.removeWidget(KueCard.ID)))
    }

    /**
     * A backup has KuePhone's own panels and the dashboard in it; the other apps' widgets are those on the phone now.
     */
    @Test
    fun aBackupBringsTheDashboardWithIt() {
        val was = page().addWidget(WidgetSlot(7, 150, 100, 2, 3, 0)).addWidget(WidgetSlot(8, 150, 100, 2, 5, 0))
        val now = Layout(widgets = listOf(WidgetSlot(7, 90, 50, 0, 0, 0), WidgetSlot(12, 90, 50, 3, 0, 0)))
        val back = was.withWidgetsOf(now)
        assertEquals(setOf(KueCard.ID, foot, 7, 12), back.widgets.map { it.widgetId }.toSet())
        assertEquals(2, back.widgets.first { it.widgetId == 7 }.page)
        assertEquals(was.cardItems, back.normalize(g).cardItems)
        assertNull(back.widgets.firstOrNull { it.widgetId == 8 })
    }
}
