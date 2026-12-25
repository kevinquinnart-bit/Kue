// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How things on the home screen are dressed: what is kept, what an earlier version kept, and one look on them all. */
class LooksTest {
    private val yellow = 0xFFFFD23F
    private val green = 0xFF7CE38B

    /** A look and a colour by their numbers, as an earlier version kept them. */
    private fun old(look: Int, colour: Int, small: Boolean, inBox: Boolean = false): PanelStyle =
        PanelStyle.fromJson(
            JSONObject().put("l", look).put("c", colour).put("s", 2).put("w", false).put("f", 3),
            small,
            inBox,
        )

    /** A home screen dressed by an earlier version looks the same. */
    @Test
    fun earlierLooksStay() {
        val kept = PanelStyle(shape = 2, word = false, face = 3)
        assertEquals(kept, old(0, -1, small = true))
        assertEquals(kept.copy(edge = green, wide = 1, ink = green), old(0, 3, small = true))
        assertEquals(kept.copy(ink = green), old(0, 3, small = true, inBox = true))
        assertEquals(kept.copy(edge = green, wide = 1), old(0, 3, small = false))
        assertEquals(kept.copy(fill = Paint.NONE, ink = yellow), old(1, 0, small = true))
        assertEquals(kept.copy(fill = Paint.NONE), old(1, 0, small = false))
        assertEquals(kept.copy(fill = Paint.YELLOW), old(2, -1, small = true))
        assertEquals(kept.copy(fill = green), old(2, 3, small = true))
        assertEquals(kept.copy(fill = Paint.LIGHTER), old(2, 3, small = false))
        assertEquals(kept.copy(fill = Paint.NONE, edge = Paint.BLUE, wide = 2), old(3, -1, small = false))
        assertEquals(kept.copy(fill = Paint.NONE, edge = green, wide = 2, ink = green), old(3, 3, small = true))
        assertEquals(PanelStyle(), PanelStyle.fromJson(JSONObject()))
    }

    /** And read with what each thing is and where it is. */
    @Test
    fun earlierHomeScreen() {
        val l =
            Layout(
                panels = emptyList(),
                widgets = listOf(WidgetSlot(-1010, 200, 100, 0, 0, 0), WidgetSlot(-1003, 84, 20, 0, 3, 0)),
                panelWidgets =
                    mapOf(
                        -1010 to Panels.BOX,
                        -1001 to Panels.TIME,
                        -1002 to Panels.CAMERA,
                        -1003 to Panels.CAMERA,
                    ),
                inside = mapOf(-1010 to Tiles.row(Tiles.One(-1001), Tiles.One(-1002))),
            )
        val one = JSONObject().put("l", 0).put("c", 3).put("s", 0).put("w", true).put("f", 0)
        val styles = JSONObject()
        for (id in l.panelWidgets.keys) styles.put(id.toString(), one)
        val back = Layout.fromJson(JSONObject(l.toJson()).put("styles", styles).toString())!!
        assertEquals(PanelStyle(edge = green, wide = 1), back.styleFor(-1010))
        assertEquals(PanelStyle(), back.styleFor(-1001))
        assertEquals(PanelStyle(ink = green), back.styleFor(-1002))
        assertEquals(PanelStyle(edge = green, wide = 1, ink = green), back.styleFor(-1003))
        assertEquals(back, Layout.fromJson(back.toJson()))
    }

    /** What nothing has been chosen for goes by what it is and where. */
    @Test
    fun asTheyCome() {
        val s = PanelStyle()
        assertEquals(Paint.BOX to Paint.BOX, s.settled(Wear.BOX, false).let { it.fill to it.edge })
        assertEquals(Paint.BOX to Paint.BOX, s.settled(Wear.SMALL, false).let { it.fill to it.edge })
        assertEquals(Paint.BOX to Paint.BOX, s.settled(Wear.BAR, true).let { it.fill to it.edge })
        assertEquals(Paint.LIGHTER to Paint.NONE, s.settled(Wear.SMALL, true).let { it.fill to it.edge })
        assertEquals(50, s.settled(Wear.SMALL, true).solid)
        assertEquals(Paint.NONE to Paint.NONE, s.settled(Wear.BOX, true).let { it.fill to it.edge })
        // A colour has no line round it until it is given one, and none has nothing.
        assertEquals(Paint.NONE, s.copy(fill = green).settled(Wear.BOX, false).edge)
        assertFalse(s.copy(fill = Paint.NONE).boxed(Wear.BOX, false))
        assertTrue(s.copy(fill = Paint.NONE, edge = green).boxed(Wear.BOX, true))
        assertFalse(s.boxed(Wear.BOX, true))
        assertTrue(s.boxed(Wear.SMALL, true))
        // Another app's widget comes with nothing round it.
        assertFalse(Layout(widgets = listOf(WidgetSlot(7, 100))).styleFor(7).boxed(Wear.BOX, false))
    }

    /** One look on all of a kind: every button, or every box, and nothing else of theirs is touched. */
    @Test
    fun sameOnAll() {
        val g = GridSize(rows = 8, cols = 5, rowDp = 90f)
        var l = Layout(panels = emptyList()).addPanelFitting(Panels.TIME, 0, g).addPanelFitting(Panels.WEATHER, 0, g)
        for (k in listOf(Panels.SEARCH, Panels.BATTERY, Sos.KEY)) l = l.addPanelFitting(k, 0, g)
        fun id(key: String) = l.panelWidgets.entries.first { it.value == key }.key
        l = l.withStyle(id(Panels.BATTERY)) { it.copy(face = 3, word = false, put = 1) }
        assertFalse(l.styleFor(id(Panels.BATTERY)).asked)
        l =
            l.withStyle(id(Panels.SEARCH)) {
                it.copy(fill = green, shape = 1, text = yellow, sign = "M1 1h2", size = 80)
            }
        val m = l.alikeAs(id(Panels.SEARCH))
        val battery = m.styleFor(id(Panels.BATTERY))
        assertEquals(listOf(green, yellow), listOf(battery.fill, battery.text))
        assertEquals(listOf(1, 80, 3), listOf(battery.shape, battery.size, battery.face))
        assertEquals(false to 1, battery.word to battery.put)
        assertEquals("", battery.sign)
        // SOS keeps its red, and the boxes are not buttons.
        assertEquals(Paint.RED, m.styleFor(id(Sos.KEY)).fill)
        assertEquals(PanelStyle(), m.styleFor(id(Panels.TIME)))
        val boxes = m.withStyle(id(Panels.TIME)) { it.copy(edge = green, wide = 4) }.alikeAs(id(Panels.TIME))
        assertEquals(green to 4, boxes.styleFor(id(Panels.WEATHER)).let { it.edge to it.wide })
        assertEquals(battery, boxes.styleFor(id(Panels.BATTERY)))
    }

    /** The whole range of colours: no two the same but the greys' ends, and each there to be read on. */
    @Test
    fun everyColour() {
        val all = (0 until Paint.SHADES).flatMap { s -> (0 until Paint.HUES).map { Paint.ranged(it, s) } }
        assertEquals(all.size, all.toSet().size)
        assertEquals(0xFFFFFFFF, all.first())
        assertEquals(0xFF000000, all[Paint.HUES - 1])
        assertTrue(all.all { it in 0xFF000000..0xFFFFFFFF && Paint.bright(it) })
        assertEquals(K.Dark, Paint.against(Paint.of(yellow)!!))
        assertEquals(Color.White, Paint.against(Paint.of(0xFF2F6BFF)!!))
    }
}
