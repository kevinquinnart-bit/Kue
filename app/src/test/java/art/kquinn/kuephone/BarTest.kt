// v2026.12.25
package art.kquinn.kuephone

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar of buttons: what is on it, in what order and on how many lines. */
class BarTest {
    @After fun asItWas() = Phone.chooseSearchBar(true)

    private fun Layout.id(key: String): Int = panelWidgets.entries.first { it.value == key }.key

    private val BarSet.keys: List<String>
        get() = items.map { it.key }

    /** One nobody has touched is as it was: the search box and three signs, or three buttons by name. */
    @Test
    fun asItComes() {
        val l = Layout(panels = emptyList()).addPanelWidget(Panels.TOOLS, 0)
        val id = l.id(Panels.TOOLS)
        assertEquals(listOf(Bar.ENGINE, Panels.CAMERA, Panels.SETTINGS), l.barFor(id).keys)
        assertTrue(l.barFor(id).box)
        Phone.chooseSearchBar(false)
        assertEquals(listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS), l.barFor(id).keys)
        assertFalse(l.barFor(id).box)
        assertEquals(1, l.barFor(id).names)
    }

    /** What is put on it is kept with the home screen, and goes when it does. */
    @Test
    fun keptAndGone() {
        val l = Layout(panels = emptyList()).addPanelWidget(Panels.TOOLS, 0)
        val id = l.id(Panels.TOOLS)
        val on = listOf("fn_torch", "h:steps", "who_42", "a:com.example/x", "f:f1", "fn_quick")
        val m =
            on.fold(l) { acc, k -> acc.withBar(id) { it.flipped(k) } }
                .withBar(id) { b ->
                    b.copy(
                        box = false,
                        names = 2,
                        lines = 1,
                        items =
                            b.items.map { if (it.key == "fn_torch") it.copy(ink = Paint.RED, sign = "M4 4h9") else it },
                    )
                }
        assertEquals(listOf(Bar.ENGINE, Panels.CAMERA, Panels.SETTINGS) + on, m.barFor(id).keys)
        assertEquals(m, Layout.fromJson(m.toJson()))
        assertEquals(
            listOf(Bar.ENGINE) + on,
            m.withBar(id) { it.flipped(Panels.CAMERA).flipped(Panels.SETTINGS) }.barFor(id).keys,
        )
        assertTrue(m.removePanelWidget(id).bars.isEmpty())
        // One it doesn't know is left out, and the rest still read.
        val odd = m.withBar(id) { it.copy(items = it.items + BarItem("from a later version")) }
        assertEquals(m.barFor(id), Layout.fromJson(odd.toJson())!!.barFor(id))
    }

    /** One line while they fit it a finger apart, two once they don't and the bar is tall enough. */
    @Test
    fun twoLinesWhenItIsFull() {
        fun bar(n: Int, box: Boolean = false) = BarSet(box, (1..n).map { BarItem("a:$it") })
        assertEquals(listOf(8), bar(8).inLines(340f, 100f).map { it.size })
        assertEquals(listOf(9), bar(9).inLines(340f, 44f).map { it.size })
        assertEquals(listOf(5, 4), bar(9).inLines(340f, 100f).map { it.size })
        // After the search box, which takes the place of a few: never a lone one on the second.
        assertEquals(listOf(7), bar(7, box = true).inLines(340f, 100f).map { it.size })
        assertEquals(listOf(3, 6), bar(9, box = true).inLines(340f, 100f).map { it.size })
        assertEquals(listOf(5, 8), bar(13, box = true).inLines(340f, 100f).map { it.size })
        for (n in 1..Bar.FULL) for (box in listOf(true, false)) for (names in 0..2) for (tall in
            listOf(44f, 80f, 120f)) {
            val b = bar(n, box).copy(names = names)
            assertEquals(b.items, b.inLines(336f, tall).flatten())
        }
    }

    /** With too many for one line it is made taller for a second, and the rest of the page makes way. */
    @Test
    fun roomForTheSecondLine() {
        val g = GridSize(rows = 8, cols = 5, rowDp = 90f)
        var l = Layout(panels = emptyList()).addPanelFitting(Panels.WEATHER, 0, g).addPanelFitting(Panels.TOOLS, 0, g)
        l = l.addPanelFitting(Panels.DIARY, 0, g).normalize(g)
        val id = l.id(Panels.TOOLS)
        val few = l.withBar(id) { it.flipped("fn_torch").flipped("fn_lock") }
        assertEquals(few.widgets, few.roomForBar(id, g, 340f).widgets)
        val many = Functions.KEYS.take(10).fold(l) { acc, k -> acc.withBar(id) { it.flipped(k) } }
        val made = many.roomForBar(id, g, 340f)
        val has = made.roomOf(id, 340f)
        assertTrue("$has", has.h >= Bar.TWO_LINES && made.barFor(id).inLines(has.w, has.h).size == 2)
        assertTrue(made.widgets.all { it.page == 0 })
        assertEquals(made.widgets, made.roomForBar(id, g, 340f).widgets)
    }
}
