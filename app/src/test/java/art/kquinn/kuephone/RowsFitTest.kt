// v2026.12.26
package art.kquinn.kuephone

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The rows of apps pulled in: their icons get smaller to fit, and stay so until they are given room again. */
class RowsFitTest {
    private val g = GridSize(rows = 8, cols = 5, rowDp = 76f)
    private val id = KueCard.ID

    @Before fun rowsOfApps() = Phone.chooseCardApps(true)

    @After fun noRows() = Phone.chooseCardApps(false)

    /** A page with the weather over the diary, and the rows of apps at its foot. */
    private fun page(): Layout {
        val apps = (1..10).map { AppItem("a$it") }
        val l = Layout(panels = emptyList(), home = apps, cardItems = apps.map { it.id }, gridded = true)
        return l.withRows(0, g)
            .addPanelFitting(Panels.WEATHER, 0, g)
            .addPanelFitting(Panels.DIARY, 0, g)
            .normalize(g)
            .appsFit(g)
    }

    private fun Layout.tall(of: Int = id): Float = drawnOn(0, g).getValue(of).tall

    private fun Layout.top(of: Int = id): Float =
        widgets.first { it.widgetId == of }.row * g.rowDp + drawnOn(0, g).getValue(of).sits

    /** As the finger does it: its box pulled to [tall] dp, and the page as it is kept after. */
    private fun Layout.pulled(tall: Float): Layout =
        rowsPulled(tall)
            .fitPanel(id, 0, top(), tall, 0, g.cols, g, top(), sized = true)!!
            .rowsFilled()
            .normalize(g)
            .appsFit(g)

    /** How big the icons are in the box as it is. */
    private fun Layout.icons(): Int = sizeIn(styleFor(id), tall() - Phone.gapUnderDp - 4f)

    @Test
    fun theirIconsShrinkToFit() {
        val l = page()
        assertEquals(100, l.icons())
        val need = rowsLeast(PanelStyle())
        var last = 101
        for (by in listOf(0f, 12f, 24f, 36f, 48f)) {
            val m = l.pulled(need - by)
            assertEquals("pulled in by $by", need - by, m.tall(), 3f)
            // First closer up, then smaller.
            assertTrue("smaller each time", if (by < 24f) m.icons() <= last else m.icons() < last)
            last = m.icons()
            assertEquals(m, Layout.fromJson(m.toJson()))
            assertEquals("settled", m.widgets, m.normalize(g).appsFit(g).widgets)
        }
        // And no lower than they can be told apart.
        assertTrue(rowsFloor(PanelStyle()) < need - 48)
        assertEquals(LEAST_SIZE, sizeIn(PanelStyle(), 10f))
    }

    @Test
    fun pulledOutTheyAreAsBigAsTheyWere() {
        val need = rowsLeast(PanelStyle())
        val small = page().pulled(need - 40f)
        assertTrue(small.icons() < 95)
        val back = small.pulled(need.toFloat())
        assertEquals(100, back.icons())
        assertEquals(0, back.styleFor(id).least)
        assertEquals(PanelStyle(), back.styleFor(id))
        // Asked for by number instead, their box follows.
        val by = small.withIcons(id, 60, g).normalize(g).appsFit(g)
        assertEquals(60, by.icons())
        assertEquals(rowsLeast(PanelStyle(size = 60)).toFloat(), by.tall(), 3.5f)
        assertEquals(100, by.withIcons(id, 100, g).normalize(g).appsFit(g).icons())
    }

    /** Pulled out further they get bigger, and close up on each other; there are as many side by side as before. */
    @Test
    fun biggerThanTheyCome() {
        val need = rowsLeast(PanelStyle())
        val big = page().pulled(need + 24f)
        assertTrue("${big.icons()}", big.icons() in 110..130)
        assertTrue(big.pulled(need - 40f).icons() < 95)
        assertEquals(big.icons(), big.pulled(need - 40f).pulled(need + 24f).icons())
        assertEquals(120, page().withIcons(id, 120, g).icons())
        // No bigger than there is room for side by side, and no fewer of them.
        assertEquals(5 to 58, PanelStyle().acrossIn(346f, 58, 5, 52))
        assertEquals(5 to 63, PanelStyle().acrossIn(346f, 80, 5, 52))
        // On a full page nothing else is pushed off it, however far the finger goes.
        val l0 = page()
        val on = l0.pulled(2000f)
        assertEquals(
            l0.widgets.map { it.widgetId to it.page }.toSet(),
            on.widgets.map { it.widgetId to it.page }.toSet(),
        )
        // With no height to be had they get as big as they can, or stay as they are.
        val l = page()
        val weather = l.panelWidgets.entries.first { it.value == Panels.WEATHER }.key
        val top = l.top(weather)
        val full = l.fitPanel(weather, 0, top, 560f, 0, g.cols, g, top, sized = true)!!.normalize(g).appsFit(g)
        val at = full.withIcons(id, 150, g)
        assertTrue(at === full || at.icons() > full.icons())
    }

    /** What else is pulled about on the page doesn't make them any smaller than they were left. */
    @Test
    fun othersDontSqueezeThem() {
        for (l in listOf(page(), page().pulled(rowsLeast(PanelStyle()) - 30f))) {
            val had = l.icons()
            val weather = l.panelWidgets.entries.first { it.value == Panels.WEATHER }.key
            val m =
                l.fitPanel(weather, 0, l.top(weather), 560f, 0, g.cols, g, l.top(weather), sized = true)!!
                    .normalize(g)
                    .appsFit(g)
            assertTrue("$had then ${m.icons()}", m.icons() >= had - 1)
        }
    }

    /** Their names can stay the size they are, get smaller with them, or go. */
    @Test
    fun theirNames() {
        val s = PanelStyle(size = 60)
        assertEquals(1f, s.nameBy(), 0f)
        assertEquals(0.7f, s.copy(shrinks = true).nameBy(), 0.001f)
        assertEquals(0.8f, s.copy(shrinks = true).nameBy(80), 0.001f)
        assertEquals(1.2f, s.copy(letters = 120).nameBy(), 0.001f)
        assertTrue(rowsDp(s.copy(shrinks = true)) < rowsDp(s))
        assertTrue(rowsDp(s.copy(word = false)) < rowsDp(s.copy(shrinks = true)))
        // The room they leave is the icons'.
        val tall = rowsDp() - 40f
        assertTrue(sizeIn(PanelStyle(word = false), tall) > sizeIn(PanelStyle(), tall))
    }

    /** As many to a row as are asked for, the icons giving way to let them in. */
    @Test
    fun howManyAcross() {
        assertEquals(5 to 48, PanelStyle().acrossIn(340f, 48, 5))
        assertEquals(3 to 48, PanelStyle().acrossIn(170f, 48, 5))
        assertEquals(4 to 48, PanelStyle(across = 4).acrossIn(340f, 48, 5))
        val (n, icon) = PanelStyle(across = 8).acrossIn(340f, 48, 5)
        assertEquals(8, n)
        assertTrue(icon * n < 340f)
    }
}
