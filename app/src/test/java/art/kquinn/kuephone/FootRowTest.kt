// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The search bar at the foot of the first page: its row takes nothing. */
class FootRowTest {
    private val g = GridSize(4, 3, topRows = 0, rowDp = 100f, bottomRows = 1)

    @Test
    fun theFootRowOfPageOneTakesNothing() {
        val l = Layout(home = (1..12).map { AppItem("a$it") }, gridded = false).normalize(g)
        assertTrue(l.spots.values.none { it.page == 0 && it.row == 3 })
        // Page 2 uses every row.
        assertEquals(9, l.spots.values.count { it.page == 0 })
        assertTrue(l.spots.values.any { it.page == 1 })
    }

    @Test
    fun aWidgetOnPageOneStopsAboveTheFoot() {
        val w = WidgetSlot(5, 400, 100, 0, 0, 0)
        assertEquals(3 to 3, w.spanOn(g, 0))
        assertEquals(4 to 3, w.spanOn(g, 1))
        val l = Layout(widgets = listOf(w), gridded = true).normalize(g)
        assertEquals(0, l.widgets[0].row)
    }

    @Test
    fun takingTheCardOffPutsItsAppsBackOnThePages() {
        val card = WidgetSlot(KueCard.ID, 400, 100, 0, 0, 0)
        val l =
            Layout(
                    widgets = listOf(card),
                    home = listOf(AppItem("a"), AppItem("b")),
                    cardItems = listOf("app:a", "app:b"),
                    gridded = true,
                )
                .normalize(g)
        assertTrue(l.spots.isEmpty())
        val off = l.removeWidget(KueCard.ID).normalize(g)
        assertEquals(setOf("app:a", "app:b"), off.spots.keys)
        assertTrue(off.cardItems.isEmpty())
    }
}
