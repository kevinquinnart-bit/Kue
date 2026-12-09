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
        val l = Layout(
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
        // One app left: the folder becomes that app, and "a" sits just after it.
        assertEquals(listOf("b", "a", "x"), out.home.map { (it as AppItem).key })
        val apart = l.takeApart("f")
        assertEquals(listOf("a", "b", "x"), apart.home.map { (it as AppItem).key })
    }

    @Test
    fun addToFolderTakesTheAppFromWhereItWas() {
        val l = Layout(home = listOf(FolderItem("f", "F", listOf("a", "b")), AppItem("c")), dock = apps("d"))
        val m = l.addToFolder("d", "f").addToFolder("c", "f")
        assertEquals(listOf("a", "b", "d", "c"), (m.home.single() as FolderItem).apps)
        assertTrue(m.dock.isEmpty())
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
        assertEquals(listOf("a", "c"), m.home.map { (it as AppItem).key })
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
        assertEquals(listOf("Maps", "Google Maps"), Alphabet.search(listOf("Google Maps", "Maps"), "ma") { it })
    }
}
