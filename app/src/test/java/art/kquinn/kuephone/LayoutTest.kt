// v2026.12.26
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private fun apps(vararg keys: String) = keys.map { AppItem(it) }

    @Test
    fun savedAndReadBackTheSame() {
        val l =
            Layout(
                widgets = listOf(WidgetSlot(7, 180), WidgetSlot(9, 120)),
                home = listOf(AppItem("a/.A"), FolderItem("f1", "News", listOf("b/.B", "c/.C"))),
                dock = apps("d/.D", "e/.E"),
            )
        assertEquals(l, Layout.fromJson(l.toJson()))
        assertNull(Layout.fromJson(""))
        assertNull(Layout.fromJson("not json"))
    }

    @Test
    fun moveWithinTheGrid() {
        val l = Layout(home = apps("a", "b", "c", "d"))
        val m = l.move("app:a", Zone.HOME, 2)
        assertEquals(listOf("b", "c", "a", "d"), m.home.map { (it as AppItem).key })
    }

    @Test
    fun moveIntoTheDockAndAFullDockSwaps() {
        val l = Layout(home = apps("a", "b"), dock = apps("1", "2", "3", "4", "5"))
        val m = l.move("app:a", Zone.DOCK, 1)
        assertEquals(listOf("1", "a", "3", "4", "5"), m.dock.map { (it as AppItem).key })
        // The pushed-out "2" goes back where "a" came from.
        assertEquals(listOf("2", "b"), m.home.map { (it as AppItem).key })
        assertEquals(Layout.DOCK_MAX, m.dock.size)
    }

    @Test
    fun aNewAppFromAllAppsIsPutDownOnce() {
        val l = Layout(home = apps("a"))
        val m = l.move("app:z", Zone.HOME, 0, AppItem("z"))
        assertEquals(listOf("z", "a"), m.home.map { (it as AppItem).key })
        // Already on the home screen: not put down twice.
        assertEquals(m, m.move("app:z2", Zone.HOME, 0, AppItem("a")))
    }

    @Test
    fun appOnAppMakesAFolderWhereTheTargetWas() {
        val l = Layout(home = apps("a", "b", "c"))
        val m = l.dropOnto("app:c", "app:a", "f1")
        assertEquals(2, m.home.size)
        val f = m.home[0] as FolderItem
        assertEquals(listOf("a", "c"), f.apps)
        assertEquals("b", (m.home[1] as AppItem).key)
    }

    @Test
    fun appOnFolderGoesIn() {
        val l = Layout(home = listOf(FolderItem("f", "F", listOf("a", "b"))), dock = apps("c"))
        val m = l.dropOnto("app:c", "f", "unused")
        assertEquals(listOf("a", "b", "c"), (m.home[0] as FolderItem).apps)
        assertTrue(m.dock.isEmpty())
    }

    @Test
    fun foldersTidyThemselves() {
        val l = Layout(home = listOf(FolderItem("f", "F", listOf("a", "b")), AppItem("x")))
        val out = l.outOfFolder("a", "f")
        // One app left: it stays a folder, and "a" sits just after it.
        assertEquals(listOf("b"), out.folder("f")!!.apps)
        assertEquals(listOf("f", "app:a", "app:x"), out.home.map { it.id })
        // The last one out: the folder goes.
        assertEquals(null, out.outOfFolder("b", "f").folder("f"))
        // Dragged out: its own icon beside the folder, which keeps it. Never a second icon.
        val beside = l.besideFolder("a", "f")
        assertEquals(listOf("f", "app:a", "app:x"), beside.home.map { it.id })
        assertEquals(listOf("a", "b"), beside.folder("f")!!.apps)
        assertEquals(beside, beside.besideFolder("a", "f"))
        assertEquals(listOf("app:b", "app:a", "app:x"), beside.takeApart("f").home.map { it.id })
        val apart = l.takeApart("f")
        assertEquals(listOf("a", "b", "x"), apart.home.map { (it as AppItem).key })
    }

    @Test
    fun addToFolderKeepsTheAppsIconAndItIsInOneFolderOnly() {
        val l =
            Layout(
                home = listOf(FolderItem("f", "F", listOf("a", "b")), AppItem("c"), FolderItem("g", "G", listOf("d"))),
                dock = apps("d"),
            )
        val m = l.addToFolder("d", "f").addToFolder("c", "f")
        assertEquals(listOf("a", "b", "d", "c"), m.folder("f")!!.apps)
        // Out of its old folder, which is empty and goes; the icons on the home screen and dock stay.
        assertEquals(null, m.folder("g"))
        assertTrue(m.hasIcon("c") && m.hasIcon("d"))
        assertEquals(l.dock, m.dock)
    }

    @Test
    fun draggedOutOfAllAppsAnAppInAFolderGetsAnIconToo() {
        val l = Layout(home = listOf(FolderItem("f", "F", listOf("a", "b"))))
        val m = l.move("app:a", Zone.HOME, 1, AppItem("a"))
        assertTrue(m.hasIcon("a"))
        assertEquals("f", m.folderOf("a")!!.id)
        // Dropped on another folder: it moves to that one.
        val two = l.copy(home = l.home + FolderItem("g", "G", listOf("z")))
        val n = two.dropOnto("app:a", "g", "unused", AppItem("a"))
        assertEquals(listOf("z", "a"), n.folder("g")!!.apps)
        assertEquals(listOf("b"), n.folder("f")!!.apps)
    }

    @Test
    fun newFolderSitsWhereTheAppWas() {
        val l = Layout(home = apps("a", "b"))
        val m = l.newFolder("b", "f", "Sport")
        assertEquals("Sport", (m.home[1] as FolderItem).name)
        assertEquals(listOf("b"), (m.home[1] as FolderItem).apps)
        assertEquals("Renamed", m.renameFolder("f", " Renamed ").folder("f")!!.name)
        assertEquals("Sport", m.renameFolder("f", "  ").folder("f")!!.name)
    }

    @Test
    fun removedAppsComeOffEverywhere() {
        val l = Layout(home = listOf(AppItem("a"), FolderItem("f", "F", listOf("b", "c"))), dock = apps("d"))
        val m = l.prune(setOf("a", "c"))
        assertEquals(listOf("app:a", "f"), m.home.map { it.id })
        assertEquals(listOf("c"), m.folder("f")!!.apps)
        assertTrue(m.dock.isEmpty())
        assertFalse(m.contains("b"))
    }

    @Test
    fun widgetsResizeWithinLimitsAndMove() {
        val l = Layout(widgets = listOf(WidgetSlot(1, 100), WidgetSlot(2, 100)))
        assertEquals(140, l.resizeWidget(1, 1).widgets[0].heightDp)
        assertEquals(Layout.WIDGET_MIN_DP, l.resizeWidget(1, -5).widgets[0].heightDp)
        assertEquals(listOf(2, 1), l.moveWidget(1, 1).widgets.map { it.widgetId })
        assertEquals(l, l.moveWidget(1, -1))
        assertEquals(listOf(2), l.removeWidget(1).widgets.map { it.widgetId })
        assertEquals(l, l.addWidget(WidgetSlot(1, 300)))
    }

    @Test
    fun allAppsLettersAndSearch() {
        val names = listOf("Uber", "bolt", "BBC Weather", "Éire News", "123 App", "Amazon")
        val groups = Alphabet.group(names) { it }
        assertEquals(listOf("A", "B", "E", "U", "#"), groups.map { it.first })
        assertEquals(listOf("BBC Weather", "bolt"), groups.first { it.first == "B" }.second)
        assertTrue(Alphabet.matches("BBC Weather", "weath"))
        assertTrue(Alphabet.matches("Google Maps", "gm"))
        assertFalse(Alphabet.matches("Google Maps", "x"))
        // Accents or none, typed or in the name.
        val rte = listOf("RTÉ Player", "RTE News", "Portal")
        assertEquals(listOf("RTE News", "RTÉ Player"), Alphabet.search(rte, "rte") { it })
        assertEquals(listOf("RTE News", "RTÉ Player"), Alphabet.search(rte, "rté") { it })
        assertTrue(Alphabet.has("Siobhán", "siobhan"))
        assertEquals(listOf("Maps", "Google Maps"), Alphabet.search(listOf("Google Maps", "Maps"), "ma") { it })
    }

    @Test
    fun aTwoRowDockTakesMoreBeforeSwapping() {
        val l = Layout(home = apps("f"), dock = apps("a", "b", "c", "d", "e"))
        // Five across, one row: full, so the app dropped on the dock swaps with the one there.
        val one = l.move("app:f", Zone.DOCK, 1)
        assertEquals(listOf("a", "f", "c", "d", "e"), one.dock.map { (it as AppItem).key })
        assertEquals(listOf("b"), one.home.map { (it as AppItem).key })
        // Five across, two rows: room for ten, so it just goes in.
        val two = l.move("app:f", Zone.DOCK, 5, dockMax = 10)
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), two.dock.map { (it as AppItem).key })
        assertTrue(two.home.isEmpty())
    }

    @Test
    fun feedWidgetsAreKeptAndCanMoveToTheHomeScreen() {
        val l = Layout(widgets = listOf(WidgetSlot(3, 200, 100, Layout.FEED_PAGE), WidgetSlot(4, 120)))
        assertEquals(l, Layout.fromJson(l.toJson()))
        // Nothing further than the dock (the feed is -1, the dock bar -2).
        assertEquals(Layout.DOCK_PAGE, l.widgetPage(3, -5).widgets.first { it.widgetId == 3 }.page)
        assertEquals(0, l.widgetPage(3, 0).widgets.first { it.widgetId == 3 }.page)
        assertEquals(Layout.FEED_PAGE, l.widgetPage(4, Layout.FEED_PAGE).widgets.first { it.widgetId == 4 }.page)
    }

    @Test
    fun aSavedDockIsReadUpToTheLimit() {
        val big = Layout(dock = (1..20).map { AppItem("k$it") })
        assertEquals(Layout.DOCK_LIMIT, Layout.fromJson(big.toJson())!!.dock.size)
    }

    @Test
    fun smartFoldersRememberWhatWasTakenOut() {
        val l = Layout(home = listOf(FolderItem("n", "News", listOf("bbc"), smart = "News"), AppItem("sky")))
        // A Smart Folder with one app stays a folder.
        assertTrue(l.tidyFolders().home[0] is FolderItem)
        val filled = l.addToFolder("guardian", "n")
        assertEquals(listOf("bbc", "guardian"), (filled.home[0] as FolderItem).apps)
        // Taken out: remembered.
        val out = filled.outOfFolder("guardian", "n")
        assertEquals(listOf("guardian"), (out.home[0] as FolderItem).out)
        // Saved and read back with its kind and what was taken out.
        assertEquals(out, Layout.fromJson(out.toJson()))
        // Turned off: an ordinary folder again.
        assertEquals("", (out.smartFolder("n", "").home[0] as FolderItem).smart)
    }

    @Test
    fun widgetsAreDraggedToAnotherPageTheFeedOrTheDock() {
        val l = Layout(widgets = listOf(WidgetSlot(1, 100), WidgetSlot(2, 100), WidgetSlot(3, 300, 100, 1)))
        // Before widget 1 on the first page.
        assertEquals(listOf(2, 1, 3), l.placeWidget(2, 0, 1).widgets.map { it.widgetId })
        // To page 1, after the widget already there.
        val p1 = l.placeWidget(1, 1, null)
        assertEquals(listOf(2, 3, 1), p1.widgets.map { it.widgetId })
        assertEquals(1, p1.widgets.first { it.widgetId == 1 }.page)
        // Into the dock, kept when saved.
        val dock = l.placeWidget(3, Layout.DOCK_PAGE, null)
        assertEquals(Layout.DOCK_PAGE, Layout.fromJson(dock.toJson())!!.widgets.first { it.widgetId == 3 }.page)
        // Onto the feed.
        assertEquals(Layout.FEED_PAGE, l.placeWidget(2, Layout.FEED_PAGE, null).widgets.first { it.widgetId == 2 }.page)
    }

    @Test
    fun severalAreMovedTogether() {
        val l =
            Layout(
                home =
                    listOf(
                        AppItem("a"),
                        FolderItem("f", "News", listOf("n1", "n2")),
                        AppItem("b"),
                        PageBreak("p"),
                        AppItem("c"),
                    ),
                dock = apps("d"),
            )
        // Folder f and app c to the start of the home screen, in screen order.
        val m = l.moveGroup(listOf("app:c", "f"), Zone.HOME, 0)
        assertEquals(listOf("f", "app:c", "app:a", "app:b", "p"), m.home.map { it.id })
        // To the end of the first page (before the page break at place 3): counted as the screen was.
        val e = l.moveGroup(listOf("app:a", "app:d"), Zone.HOME, 3)
        assertEquals(listOf("f", "app:b", "app:a", "app:d", "p", "app:c"), e.home.map { it.id })
        assertTrue(e.dock.isEmpty())
        // Too many for the dock: nothing moves.
        assertEquals(l, l.moveGroup(listOf("app:a", "app:b"), Zone.DOCK, 1, dockMax = 2))
        // Into one folder, with the folder's apps.
        val g = l.groupFolder(listOf("app:a", "f", "app:d"), "g", "Folder")
        assertEquals(listOf("a", "n1", "n2", "d"), (g.home[0] as FolderItem).apps)
        assertEquals(listOf("g", "app:b", "p", "app:c"), g.home.map { it.id })
        assertTrue(g.dock.isEmpty())
    }

    @Test
    fun appsStayWhereTheyArePut() {
        val l = Layout(home = apps("a", "b", "c", "d"), dock = apps("e"))
        // b dragged to an empty place two along after d: its old place stays empty, nothing slides left.
        val m = l.placeAt("app:b", 4, pad = 2)
        assertEquals(
            listOf("app:a", "gap", "app:c", "app:d", "gap", "gap", "app:b"),
            m.home.map { if (it is Gap) "gap" else it.id },
        )
        // Dropped into an empty place: it fills it.
        val gapAt = m.home.indexOfFirst { it is Gap }
        val n = m.placeAt("app:e", gapAt)
        assertEquals(
            listOf("app:a", "app:e", "app:c", "app:d", "gap", "gap", "app:b"),
            n.home.map { if (it is Gap) "gap" else it.id },
        )
        assertTrue(n.dock.isEmpty())
        // The last one moved away: the empty places left at the end go.
        val o = n.placeAt("app:b", 0)
        assertEquals(listOf("app:b", "app:a", "app:e", "app:c", "app:d"), o.home.map { it.id })
        // Empty places are saved and read back.
        assertEquals(m, Layout.fromJson(m.toJson()))
        // Before a page mark, empty places with nothing after them go too.
        val p = Layout(home = listOf(AppItem("a"), Gap("g1"), PageBreak("p"), AppItem("b"))).trimGaps()
        assertEquals(listOf("app:a", "p", "app:b"), p.home.map { it.id })
    }

    @Test
    fun theDockKeepsAppsExactlyWhereTheyArePut() {
        fun keys(l: Layout) = l.dock.map { if (it is AppItem) it.key else "_" }
        // Into an empty slot further along: empty places fill the way, and the home screen keeps an empty place.
        val l = Layout(home = apps("h", "z"), dock = apps("a", "b"))
        val one = l.placeInDock("app:h", 4, dockMax = 5)
        assertEquals(listOf("a", "b", "_", "_", "h"), keys(one))
        assertEquals(listOf("_", "z"), one.home.map { if (it is AppItem) it.key else "_" })
        // Moved along the dock: where it was is left empty, nothing else shifts.
        val two = one.placeInDock("app:a", 2, dockMax = 5)
        assertEquals(listOf("_", "b", "a", "_", "h"), keys(two))
        // Onto an app: in before it, and the nearest empty place after closes up.
        val three = two.placeInDock("app:z", 1, dockMax = 5)
        assertEquals(listOf("_", "z", "b", "a", "h"), keys(three))
        // A full dock takes no more.
        val full = Layout(home = apps("x"), dock = apps("1", "2", "3", "4", "5"))
        assertEquals(full, full.placeInDock("app:x", 2, dockMax = 5))
        // Empty places at the dock's end go; the last app moved out leaves nothing behind.
        val end = Layout(dock = apps("a", "b")).placeAt("app:b", 0)
        assertEquals(listOf("a"), keys(end))
        // Kept when saved.
        assertEquals(keys(two), keys(Layout.fromJson(two.toJson())!!))
    }

    @Test
    fun closeGapsClosesUpEveryEmptyPlace() {
        val l =
            Layout(
                home = listOf(Gap("g1"), Gap("g2"), AppItem("a"), Gap("g3"), PageBreak("p"), AppItem("b")),
                dock = listOf(Gap("d1"), AppItem("c")),
            )
        val c = l.closeGaps()
        assertEquals(listOf("app:a", "p", "app:b"), c.home.map { it.id })
        assertEquals(listOf("app:c"), c.dock.map { it.id })
    }
}
