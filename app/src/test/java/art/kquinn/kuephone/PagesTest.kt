// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {
    private fun apps(n: Int, from: Int = 0) = (from until from + n).map { AppItem("a$it") }

    @Test
    fun aPageMarkStartsANewPageAndFullPagesCarryOn() {
        val home = apps(3) + PageBreak("p1") + apps(5, 3)
        val spans = Paging.pages(home) { 4 }
        // Page 1: three apps. Page 2 (starts at the mark): four. Page 3: the one that didn't fit.
        assertEquals(listOf(0 until 3, 4 until 8, 8 until 9), spans.map { it.range })
        assertEquals(listOf(null, "p1", null), spans.map { it.breakId })
    }

    @Test
    fun anAddedPageIsEmptyUntilSomethingGoesOnIt() {
        val l = Layout(home = apps(2)).addPage("p9")
        val spans = Paging.pages(l.home) { 10 }
        assertEquals(2, spans.size)
        assertTrue(spans[1].range.isEmpty())
        assertEquals(3, spans[1].range.first)
        // An app dropped on the empty page goes in just after its mark.
        val moved = l.move("app:a0", Zone.HOME, spans[1].range.first - 1)
        val again = Paging.pages(moved.home) { 10 }
        assertEquals(
            listOf("a1"),
            moved.home.subList(again[0].range.first, again[0].range.last + 1).map { (it as AppItem).key },
        )
        assertEquals(
            listOf("a0"),
            moved.home.subList(again[1].range.first, again[1].range.last + 1).map { (it as AppItem).key },
        )
        // Marks are saved and read back, and never counted as apps.
        assertEquals(moved, Layout.fromJson(moved.toJson()))
        assertEquals(setOf("a0", "a1"), moved.keys())
    }

    @Test
    fun removingAPageMovesItsThingsBack() {
        val l =
            Layout(
                home = apps(1) + PageBreak("p1") + apps(1, 1),
                widgets = listOf(WidgetSlot(1, 100, page = 1), WidgetSlot(2, 100, page = 0)),
            )
        val r = l.removePage("p1", 1)
        assertEquals(1, Paging.pages(r.home) { 10 }.size)
        assertEquals(listOf(0, 0), r.widgets.map { it.page })
    }

    @Test
    fun foldersReorderByDragging() {
        val l = Layout(home = listOf(FolderItem("f", "F", listOf("a", "b", "c"))))
        assertEquals(listOf("c", "a", "b"), l.folderMove("f", "c", 0).folder("f")!!.apps)
        assertEquals(listOf("b", "c", "a"), l.folderMove("f", "a", 9).folder("f")!!.apps)
        assertEquals(l, l.folderMove("f", "zz", 0))
    }

    @Test
    fun widgetsSizeSitSideBySideAndChangePage() {
        val l = Layout(widgets = listOf(WidgetSlot(1, 100, 50), WidgetSlot(2, 160, 50), WidgetSlot(3, 80, 100)))
        val rows = Paging.widgetRows(l.widgets)
        assertEquals(listOf(listOf(1, 2), listOf(3)), rows.map { r -> r.map { it.widgetId } })
        assertEquals(160 + 8 + 80 + 8, Paging.widgetHeight(l.widgets, 8))
        val sized = l.sizeWidget(1, 5000, 10)
        assertEquals(Layout.WIDGET_MAX_DP, sized.widgets[0].heightDp)
        assertEquals(Layout.WIDGET_MIN_PCT, sized.widgets[0].widthPct)
        assertEquals(2, l.widgetPage(3, 2).widgets[2].page)
        assertEquals(l.widgetPage(3, 2), Layout.fromJson(l.widgetPage(3, 2).toJson()))
    }
}
