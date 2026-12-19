package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

/** The Kue card's panels as their own pieces (19 December 2026). */
class PanelsTest {
    /** Out of the box: the weather alone; time and health side by side over the diary in one growing box; the bar. */
    @Test
    fun standardIsTheCardAsItWas() {
        val l = Layout()
        val b = Panels.boxes(l.panels) { l.look(it) }
        assertEquals(3, b.size)
        assertEquals(listOf(Panels.WEATHER), b[0].keys)
        assertFalse(b[0].grow)
        assertEquals(listOf(Panels.Line(listOf(Panels.TIME, Panels.HEALTH)), Panels.Line(listOf(Panels.DIARY))), b[1].lines)
        assertTrue(b[1].grow)
        assertEquals(listOf(Panels.TOOLS), b[2].keys)
    }

    /** Saved before the split, "diary" meant the weather, the diary and the bar together. */
    @Test
    fun oldSavesUpgrade() {
        assertEquals(Panels.START, Panels.upgrade(listOf("time", "health", "diary")))
        assertEquals(listOf(Panels.TIME, Panels.DIAL), Panels.upgrade(listOf("time", "dial")))
        assertEquals(listOf(Panels.WEATHER, Panels.DIARY, Panels.TOOLS), Panels.upgrade(listOf("agenda")))
        // An old save read back: upgraded once.
        val old = JSONObject(Layout().toJson()).apply { remove("pv"); remove("looks"); put("panels", org.json.JSONArray(listOf("time", "diary"))) }.toString()
        assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.TOOLS), Layout.fromJson(old)!!.panels)
    }

    /** A new save keeps exactly what was chosen, weather off included, and every look. */
    @Test
    fun choicesSavedAndReadBack() {
        val l = Layout(panels = listOf(Panels.DIARY, Panels.TIME))
            .withLook(Panels.TIME) { it.copy(width = 3, size = 1.35f, grow = false, height = 120) }
            .withLook(Panels.DIARY) { it.copy(joined = false) }
        val back = Layout.fromJson(l.toJson())!!
        assertEquals(l.panels, back.panels)
        assertEquals(l.panelLooks, back.panelLooks)
        assertEquals(PanelLook(width = 3, grow = false, size = 1.35f, joined = true, height = 120), back.look(Panels.TIME).copy(joined = true))
        // Saved before quarters, "h" meant half width.
        assertEquals(2, PanelLook.fromJson(JSONObject().put("h", true), Panels.WEATHER).width)
        assertEquals(4, PanelLook.fromJson(JSONObject().put("h", false), Panels.TIME).width)
        assertEquals(Panels.MAX_SIZE, PanelLook.fromJson(JSONObject().put("s", 9.0), Panels.TIME).size)
    }

    @Test
    fun switchingAndMoving() {
        val l = Layout().withPanel(Panels.WEATHER, false)
        assertEquals(listOf(Panels.TIME, Panels.HEALTH, Panels.DIARY, Panels.TOOLS), l.panels)
        // Back on: before the first that starts after it.
        assertEquals(Panels.START, l.withPanel(Panels.WEATHER, true).panels)
        assertEquals(Panels.START + Panels.DIAL, Layout().withPanel(Panels.DIAL, true).panels)
        // Search, Camera and Settings on their own: off to start, after the bar when switched on, kept when saved.
        val three = Layout().withPanel(Panels.CAMERA, true).withPanel(Panels.SEARCH, true)
        assertEquals(Panels.START + listOf(Panels.SEARCH, Panels.CAMERA), three.panels)
        assertEquals(three.panels, Layout.fromJson(three.toJson())!!.panels)
        val m = Layout().movePanel(Panels.DIARY, -1)
        assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.HEALTH, Panels.TOOLS), m.panels)
        assertEquals(m, m.movePanel(Panels.WEATHER, -1).movePanel(Panels.WEATHER, 1).movePanel(Panels.WEATHER, -1))
        assertEquals(Layout(), m.withLook(Panels.TIME) { it.copy(size = 0.85f) }.standardPanels())
    }

    /** Two halves share a line; a half beside a full one doesn't; the bar never joins or is joined. */
    @Test
    fun boxesAndLines() {
        val looks = mapOf(
            Panels.WEATHER to PanelLook(width = 2),
            Panels.DIAL to PanelLook(width = 2, joined = true),
            Panels.TOOLS to PanelLook(joined = true),
            Panels.DIARY to PanelLook(joined = true),
        )
        val b = Panels.boxes(listOf(Panels.WEATHER, Panels.DIAL, Panels.TOOLS, Panels.DIARY)) { looks[it] ?: PanelLook() }
        assertEquals(3, b.size)
        assertEquals(listOf(Panels.Line(listOf(Panels.WEATHER, Panels.DIAL))), b[0].lines)
        assertEquals(listOf(Panels.TOOLS), b[1].keys)
        assertEquals(listOf(Panels.DIARY), b[2].keys)
        val c = Panels.boxes(listOf(Panels.TIME, Panels.DIARY, Panels.HEALTH)) { k -> if (k == Panels.DIARY) PanelLook(joined = true) else PanelLook(width = 2, joined = true) }
        assertEquals(listOf(listOf(Panels.TIME), listOf(Panels.DIARY), listOf(Panels.HEALTH)), c.single().lines.map { it.keys })
        // Quarters: 1 + 3 share a line, the next 1 starts another.
        val q = Panels.boxes(listOf(Panels.TIME, Panels.HEALTH, Panels.DIAL)) { k -> PanelLook(width = if (k == Panels.HEALTH) 3 else 1, joined = true) }
        assertEquals(listOf(listOf(Panels.TIME, Panels.HEALTH), listOf(Panels.DIAL)), q.single().lines.map { it.keys })
    }

    /** A page with only empty places on it counts as empty; a widget or an app doesn't. */
    @Test
    fun emptyPage() {
        val l = Layout(spots = mapOf("gap:1" to Spot(1, 0, 0), "app:a" to Spot(0, 0, 0)), widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 2)), pageCount = 3)
        assertFalse(l.pageIsEmpty(0))
        assertTrue(l.pageIsEmpty(1))
        assertFalse(l.pageIsEmpty(2))
    }

    /** Panels on their own: any number, each its own number below Android's and the card's, kept and taken off. */
    @Test
    fun panelsOnTheirOwn() {
        val l = Layout().addPanelWidget(Panels.TIME, 0).addPanelWidget(Panels.TIME, 2).addPanelWidget(Panels.WEATHER, 3)
        assertEquals(listOf(-1001, -1002, -1003), l.widgets.map { it.widgetId })
        assertEquals(listOf(0, 2, 3), l.widgets.map { it.page })
        assertTrue(l.widgets.all { isPanelWidget(it.widgetId) } && !isPanelWidget(KueCard.ID))
        val back = Layout.fromJson(l.toJson())!!
        assertEquals(l.panelWidgets, back.panelWidgets)
        val off = back.removePanelWidget(-1002)
        assertEquals(setOf(-1001, -1003), off.panelWidgets.keys)
        assertEquals(-1004, off.addPanelWidget(Panels.DIAL, 1).widgets.last().widgetId)
    }
}
