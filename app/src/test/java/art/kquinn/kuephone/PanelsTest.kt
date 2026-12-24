// v2026.12.24
package art.kquinn.kuephone

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Kue card's panels as their own pieces. */
class PanelsTest {
    /** Out of the box: the weather alone; time and health side by side over the diary in one growing box; the bar. */
    @Test
    fun standardIsTheCardAsItWas() {
        val l = Layout()
        val b = Panels.boxes(l.panels) { l.look(it) }
        assertEquals(3, b.size)
        assertEquals(listOf(Panels.WEATHER), b[0].keys)
        assertFalse(b[0].grow)
        assertEquals(
            listOf(Panels.Line(listOf(Panels.TIME, Panels.HEALTH)), Panels.Line(listOf(Panels.DIARY))),
            b[1].lines,
        )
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
        val old =
            JSONObject(Layout().toJson())
                .apply {
                    remove("pv")
                    remove("looks")
                    put("panels", JSONArray(listOf("time", "diary")))
                }
                .toString()
        assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.TOOLS), Layout.fromJson(old)!!.panels)
    }

    /** A new save keeps exactly what was chosen, weather off included, and every look. */
    @Test
    fun choicesSavedAndReadBack() {
        val l =
            Layout(panels = listOf(Panels.DIARY, Panels.TIME))
                .withLook(Panels.TIME) { it.copy(width = 3, size = 1.35f, grow = false, height = 120) }
                .withLook(Panels.DIARY) { it.copy(joined = false) }
        val back = Layout.fromJson(l.toJson())!!
        assertEquals(l.panels, back.panels)
        assertEquals(l.panelLooks, back.panelLooks)
        assertEquals(
            PanelLook(width = 3, grow = false, size = 1.35f, joined = true, height = 120),
            back.look(Panels.TIME).copy(joined = true),
        )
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
        val looks =
            mapOf(
                Panels.WEATHER to PanelLook(width = 2),
                Panels.DIAL to PanelLook(width = 2, joined = true),
                Panels.TOOLS to PanelLook(joined = true),
                Panels.DIARY to PanelLook(joined = true),
            )
        val b =
            Panels.boxes(listOf(Panels.WEATHER, Panels.DIAL, Panels.TOOLS, Panels.DIARY)) { looks[it] ?: PanelLook() }
        assertEquals(3, b.size)
        assertEquals(listOf(Panels.Line(listOf(Panels.WEATHER, Panels.DIAL))), b[0].lines)
        assertEquals(listOf(Panels.TOOLS), b[1].keys)
        assertEquals(listOf(Panels.DIARY), b[2].keys)
        val c =
            Panels.boxes(listOf(Panels.TIME, Panels.DIARY, Panels.HEALTH)) { k ->
                if (k == Panels.DIARY) PanelLook(joined = true) else PanelLook(width = 2, joined = true)
            }
        assertEquals(
            listOf(listOf(Panels.TIME), listOf(Panels.DIARY), listOf(Panels.HEALTH)),
            c.single().lines.map { it.keys },
        )
        // Quarters: 1 + 3 share a line, the next 1 starts another.
        val q =
            Panels.boxes(listOf(Panels.TIME, Panels.HEALTH, Panels.DIAL)) { k ->
                PanelLook(width = if (k == Panels.HEALTH) 3 else 1, joined = true)
            }
        assertEquals(listOf(listOf(Panels.TIME, Panels.HEALTH), listOf(Panels.DIAL)), q.single().lines.map { it.keys })
    }

    /** A page with only empty places on it counts as empty; a widget or an app doesn't. */
    @Test
    fun emptyPage() {
        val l =
            Layout(
                spots = mapOf("gap:1" to Spot(1, 0, 0), "app:a" to Spot(0, 0, 0)),
                widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 2)),
                pageCount = 3,
            )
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

    /**
     * A dashboard with one panel becomes that panel, in the same place; one of several goes on its own and the rest
     * stay.
     */
    @Test
    fun panelTakenOutOfTheDashboard() {
        val card = WidgetSlot(KueCard.ID, 188, 100, 1, 2, 0)
        val one = Layout(widgets = listOf(card), pageCount = 2, panels = listOf(Panels.TIME)).freePanel(Panels.TIME)
        assertEquals(listOf(card.copy(widgetId = -1001)), one.widgets)
        assertEquals(Panels.TIME, one.panelWidgets[-1001])
        val two =
            Layout(
                    widgets = listOf(card),
                    pageCount = 2,
                    panels = listOf(Panels.TIME, Panels.DIAL),
                    dial = listOf(5L, 6L),
                )
                .freePanel(Panels.DIAL)
        assertEquals(listOf(Panels.TIME), two.panels)
        assertEquals(listOf(KueCard.ID, -1001), two.widgets.map { it.widgetId })
        assertEquals(listOf(5L, 6L), two.dialFor(-1001))
        assertEquals(two, two.freePanel(Panels.WEATHER))
    }

    /** Small buttons go side by side in free places, keep their dress when saved, and lose it when taken off. */
    @Test
    fun buttonsSideBySide() {
        val g = GridSize(rows = 8, cols = 5, rowDp = 90f)
        var l = Layout().addPanelFitting(Panels.TIME, 0, g).normalize(g)
        for (k in listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS, Panels.BATTERY)) l =
            l.addPanelFitting(k, 0, g).normalize(g)
        val b = l.widgets.filter { l.panelWidgets[it.widgetId] in Panels.BUTTONS }
        assertEquals(listOf(0, 1, 2, 3), b.map { it.col })
        assertEquals(1, b.map { it.row }.distinct().size)
        assertTrue(b.all { it.span(g) == 1 to 1 && it.page == 0 })
        val id = b.last().widgetId
        val styled = l.withStyle(id) { it.copy(look = 2, colour = 3, shape = 1, word = false, face = 1) }
        val back = Layout.fromJson(styled.toJson())!!
        assertEquals(PanelStyle(2, 3, 1, false, 1), back.styleFor(id))
        assertEquals(20, back.widgets.first { it.widgetId == id }.widthPct)
        assertEquals(PanelStyle(), back.takeOff(id).styleFor(id))
        val bar = Layout().addPanelWidget(Panels.TOOLS, 0).normalize(g)
        val three = bar.splitTools(-1001, g).normalize(g)
        assertEquals(
            listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS),
            three.widgets.map { three.panelWidgets[it.widgetId] },
        )
        assertEquals(listOf(0, 1, 3), three.widgets.map { it.col })
        assertEquals(1, three.pageCount)
    }

    /** The dashboard with apps, split: each panel where it was, the apps at the foot, all on the one page. */
    @Test
    fun dashboardSplitUp() {
        val g = GridSize(rows = 8, cols = 5, rowDp = 78f)
        Phone.chooseCardApps(true)
        try {
            val l = Layout(widgets = listOf(WidgetSlot(KueCard.ID, 622, 100, 0, 0, 0)), pageCount = 3).normalize(g)
            assertEquals(0..7, l.cardRoom(g))
            val s = l.splitDashboard(g).normalize(g)
            val by = s.widgets.associateBy { s.panelWidgets[it.widgetId] ?: "apps" }
            assertEquals(setOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH, Panels.DIARY, Panels.TOOLS, "apps"), by.keys)
            assertEquals(3, s.pageCount)
            assertTrue(s.widgets.all { it.page == 0 })
            assertEquals(by.getValue(Panels.TIME).row, by.getValue(Panels.HEALTH).row)
            assertEquals(0, by.getValue(Panels.TIME).col)
            assertEquals(5, by.getValue(Panels.TIME).span(g).second + by.getValue(Panels.HEALTH).span(g).second)
            assertEquals(
                listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.TOOLS, "apps"),
                listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.TOOLS, "apps").sortedBy {
                    by.getValue(it).row
                },
            )
            assertEquals(by.getValue("apps").row..7, s.cardRoom(g))
            assertEquals(s, Layout.fromJson(s.toJson()))
            // One taken out: above the rest of the dashboard, on the same page.
            val one = l.freePanel(Panels.HEALTH, g).normalize(g)
            assertEquals(3, one.pageCount)
            val h = one.widgets.first { one.panelWidgets[it.widgetId] == Panels.HEALTH }
            assertEquals(0 to 0, h.page to h.row)
            assertEquals(h.span(g).first..7, one.cardRoom(g))
            assertEquals(listOf(Panels.WEATHER, Panels.TIME, Panels.DIARY, Panels.TOOLS), one.panels)
        } finally {
            Phone.chooseCardApps(false)
        }
        // Without apps the dashboard goes; no room for a row each, nothing changes.
        val plain = Layout(widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 0, 0, 0))).normalize(g)
        assertTrue(plain.splitDashboard(g).widgets.none { it.widgetId == KueCard.ID })
        val tight = GridSize(rows = 3, cols = 5, rowDp = 200f)
        assertEquals(plain, plain.splitDashboard(tight))
    }

    /** Dragged on to a page of other apps' widgets: they stay put, and it takes the nearest place it fits, or none. */
    @Test
    fun draggedPanelFindsItsPlace() {
        val g = GridSize(rows = 8, cols = 5, rowDp = 80f)
        // A calendar over a forecast, a free row, then the bar.
        val l =
            Layout(widgets = listOf(WidgetSlot(7, 240, 100, 0, 0, 0), WidgetSlot(8, 240, 100, 0, 3, 0)), pageCount = 2)
                .normalize(g)
                .addPanelWidget(Panels.TOOLS, 0)
                .normalize(g)
        assertEquals(6, l.widgets.last().row)
        val (out, id) = l.pullOut(Panels.CAMERA, -1001, g)
        assertEquals(Panels.CAMERA, out.panelWidgets[id])
        // Let go over the forecast: the nearest free row, one place wide, nothing else moved.
        val land = out.landing(id, Spot(0, 4, 2), 2, 1, g)!!
        val after = out.place(id, land, g)
        assertEquals(2, after.pageCount)
        for (w in l.widgets.filter { it.widgetId > 0 }) assertEquals(
            w,
            after.widgets.first { it.widgetId == w.widgetId },
        )
        assertTrue(after.widgets.all { it.page == 0 })
        // On the empty page: just where it is let go.
        assertEquals(Land(Spot(1, 3, 2), 2, 1), out.landing(id, Spot(1, 3, 2), 2, 1, g))
        // A page with no place left says so.
        val full =
            Layout(widgets = listOf(WidgetSlot(7, 640, 100, 0, 0, 0), WidgetSlot(8, 160, 100, 1, 0, 0)), pageCount = 2)
                .normalize(g)
        assertEquals(null, full.landing(8, Spot(0, 2, 0), 2, 5, g))
    }

    /** A panel shorter than its rows can be put to the very foot of the page, and anywhere between. */
    @Test
    fun panelGoesToTheFoot() {
        val g = GridSize(rows = 6, cols = 5, rowDp = 100f)
        assertEquals(0 to 0, g.settle(-40f, 330f, 0))
        assertEquals(2 to 70, g.settle(900f, 330f, 0))
        assertEquals(1 to 85, g.settle(185f, 330f, 0))
        assertEquals(2 to 0, g.settle(196f, 330f, 0))
        assertEquals(1 to 70, g.settle(174f, 330f, 0, close = true))
        assertEquals(2 to 0, g.settle(190f, 330f, 0, close = true))
        assertEquals(5, WidgetSlot(7, 330, 100, 0, 1, 0, 85).span(g).first)
        assertEquals(3 to 0, g.settle(310f, 300f, 0))
        val l = Layout(widgets = listOf(WidgetSlot(7, 330, 100, 0, 2, 0, 70)))
        assertEquals(70, Layout.fromJson(l.toJson())!!.widgets[0].down)
    }

    /**
     * The person's page: a clock over the quick dial. The dial takes all the clock leaves, and the clock makes way when
     * it must.
     */
    @Test
    fun dialTakesWhatTheClockLeaves() {
        val g = GridSize(rows = 6, cols = 4, rowDp = 90f)
        val base =
            Layout(
                panelWidgets = mapOf(-1001 to Panels.TIME, -1002 to Panels.DIAL),
                widgets = listOf(WidgetSlot(-1001, 110, 60, 0, 0, 0), WidgetSlot(-1002, 300, 100, 0, 2, 0)),
            )
        fun Layout.box(id: Int) =
            widgets
                .first { it.widgetId == id }
                .let { w ->
                    val d = drawnOn(0, g).getValue(id)
                    (w.row * 90f + d.sits) to (w.row * 90f + d.sits + d.tall)
                }
        // It sits up against the clock.
        assertEquals(110f to 410f, base.box(-1002))
        // Its foot pulled to the foot of the page: it stays there, to the dot.
        val full = base.fitPanel(-1002, 0, 110f, 430f, 0, 4, g, 110f, sized = true)!!
        assertEquals(110f, full.box(-1002).first, 1f)
        assertEquals(540f, full.box(-1002).second, 1f)
        assertEquals(full, full.normalize(g))
        assertEquals(full, Layout.fromJson(full.toJson()))
        // Higher than that: the clock gets shorter, down to its least, then the dial stops.
        val more = base.fitPanel(-1002, 0, 40f, 500f, 0, 4, g, 110f, sized = true)!!
        assertEquals(540f, more.box(-1002).second, 1f)
        assertTrue(more.box(-1001).second <= more.box(-1002).first + 1f)
        assertTrue(more.box(-1001).second < 110f || Panels.leastHeight(Panels.TIME) >= 110)
        // Let go over the clock, at the top: they change places.
        val swap = base.fitPanel(-1002, 0, 0f, 300f, 0, 4, g, 110f)!!
        assertEquals(0f, swap.box(-1002).first, 1f)
        assertTrue(swap.box(-1001).first >= swap.box(-1002).second - 1f)
        assertEquals(110f, swap.box(-1001).second - swap.box(-1001).first, 1f)
        // And back again, let go at the foot.
        val back = swap.fitPanel(-1002, 0, 240f, 300f, 0, 4, g, 0f)!!
        assertEquals(240f, back.box(-1002).first, 1f)
        assertTrue(back.box(-1001).second <= 241f)
        // Pulled down the page a little: the gap is where it was left.
        val low = base.fitPanel(-1002, 0, 150f, 300f, 0, 4, g, 110f)!!
        assertEquals(150f, low.box(-1002).first, 1f)
        // Another app's widget never moves.
        val mixed = base.copy(widgets = base.widgets + WidgetSlot(7, 90, 100, 0, 5, 0))
        val held = mixed.fitPanel(-1002, 0, 110f, 430f, 0, 4, g, 110f, sized = true)!!
        assertEquals(5, held.widgets.first { it.widgetId == 7 }.row)
        assertEquals(450f, held.box(-1002).second, 1f)
        assertTrue(listOf(full, more, swap, low, held).all { l -> l.widgets.all { it.page == 0 } })
    }

    /** Plain buttons in the dock share its line; the page keeps its shape when the dock takes some of it. */
    @Test
    fun buttonsInTheDock() {
        var l = Layout(panels = emptyList())
        for (k in listOf("fn_phone", "fn_messages", Panels.CAMERA, "fn_torch")) l =
            l.addPanelWidget(k, 0).let { m -> m.intoDock(m.panelWidgets.keys.min()) }
        assertEquals(listOf(25, 25, 25, 25), l.widgets.map { it.widthPct })
        assertEquals(
            listOf("fn_phone", "fn_messages", Panels.CAMERA, "fn_torch"),
            l.widgets.map { l.panelWidgets[it.widgetId] },
        )
        l = l.addPanelWidget("fn_maps", 0).let { m -> m.intoDock(m.panelWidgets.keys.min()) }
        assertEquals(listOf(20, 20, 20, 20, 20), l.widgets.map { it.widthPct })
        assertEquals(l, Layout.fromJson(l.toJson()))
        assertEquals("Phone", Panels.name("fn_phone"))
        assertTrue(Functions.KEYS.all { Functions.icon(it) != null && it in Panels.BUTTONS && Panels.known(it) })
    }

    /** Voice goes in the dock once, beside what is there, and never twice. */
    @Test
    fun voiceInTheDock() {
        val l = Layout(panels = emptyList()).withVoice()
        assertEquals(
            listOf(Voice.KEY),
            l.widgets.filter { it.page == Layout.DOCK_PAGE }.map { l.panelWidgets[it.widgetId] },
        )
        assertEquals(l, l.withVoice())
        assertEquals("Voice", Actions.NAMES[Actions.VOICE])
        assertEquals(Actions.VOICE, Actions.NAMES.lastIndex)
    }

    @Test
    fun pageKeepsItsShape() {
        val g = GridSize(rows = 6, cols = 4, rowDp = 90f)
        val small = g.copy(rowDp = 84f)
        val full =
            Layout(
                panelWidgets = mapOf(-1001 to Panels.TIME, -1002 to Panels.DIAL),
                gridded = true,
                widgets = listOf(WidgetSlot(-1002, 430, 100, 0, 2, 0, -70), WidgetSlot(-1001, 110, 60, 0, 0, 0)),
            )
        fun foot(l: Layout, x: GridSize) =
            l.widgets
                .first { it.widgetId == -1002 }
                .let { w ->
                    val d = l.drawnOn(0, x).getValue(-1002)
                    w.row * x.rowDp + d.sits + d.tall
                }
        assertEquals(540f, foot(full, g), 1f)
        // Known, and worked out when it isn't (a phone updated today).
        for (l in listOf(full.copy(fitDp = 90f, fitRows = 6), full)) {
            val now = l.refit(small).normalize(small)
            assertEquals(504f, foot(now, small), 3f)
            assertEquals(84f, now.fitDp)
            assertTrue(now.widgets.all { it.page == 0 })
        }
        // Fewer rows on a shorter page, and back again.
        val five = GridSize(rows = 5, cols = 4, rowDp = 96f)
        for (l in listOf(full.copy(fitDp = 90f, fitRows = 6), full)) {
            val now = l.refit(five).normalize(five)
            assertEquals(480f, foot(now, five), 4f)
            assertEquals(98f, now.drawnOn(0, five).getValue(-1001).tall, 3f)
            assertEquals(now, now.refit(five).normalize(five))
            assertEquals(540f, foot(now.refit(g).normalize(g), g), 6f)
        }
    }

    @Test
    fun coversAreKept() {
        val l = Layout(covers = mapOf("com.whatsapp/x" to AppCover(words = "Chat", look = 2, colour = 3, shape = 1)))
        assertEquals(l, Layout.fromJson(l.toJson()))
    }

    /** One notification for three missed calls counts as three; messages count one each. */
    @Test
    fun missedCallsAreCounted() {
        assertEquals(
            mapOf("dialer" to 3, Dots.TELECOM to 1, "sms" to 2),
            Dots.tally(
                listOf(
                    Triple("dialer", "missed_call", 3),
                    Triple(Dots.TELECOM, "missed_call", 0),
                    Triple("sms", "msg", 7),
                    Triple("sms", null, 0),
                )
            ),
        )
    }

    /** The ways to ring a person that other apps put into the contacts. */
    @Test
    fun callsOfOtherApps() {
        val item = "vnd.android.cursor.item/vnd."
        assertEquals("com.whatsapp", Calls.callerOf(item + "com.whatsapp.voip.call"))
        assertEquals("com.whatsapp.w4b", Calls.callerOf(item + "com.whatsapp.w4b.voip.call"))
        assertEquals("org.telegram.messenger", Calls.callerOf(item + "org.telegram.messenger.android.call"))
        assertEquals("org.thoughtcrime.securesms", Calls.callerOf(item + "org.thoughtcrime.securesms.call"))
        assertEquals("com.viber.voip", Calls.callerOf(item + "com.viber.voip.viber_number_call"))
        for (m in
            listOf(
                item + "com.whatsapp.video.call",
                item + "com.whatsapp.profile",
                item + "com.other.call",
                "vnd.android.cursor.item/phone_v2",
            )) assertEquals(null, Calls.callerOf(m))
    }

    /** A page taken away with what is on it: the rest stays put, a page back. */
    @Test
    fun pageGoesWithItsThings() {
        val g = GridSize(rows = 6, cols = 4, rowDp = 90f)
        val l =
            Layout(
                    home = listOf(AppItem("a"), AppItem("b"), AppItem("c")),
                    gridded = true,
                    pageCount = 3,
                    panelWidgets = mapOf(-1001 to Panels.DIAL, -1002 to Panels.TIME),
                    spots = mapOf("app:a" to Spot(0, 5, 1), "app:b" to Spot(1, 5, 2), "app:c" to Spot(2, 5, 3)),
                    widgets = listOf(WidgetSlot(-1001, 430, 100, 1, 0, 0), WidgetSlot(-1002, 110, 100, 2, 0, 0)),
                )
                .normalize(g)
        val r = l.clearPage(1).removePageAt(1, g)
        assertEquals(2, r.pageCount)
        assertEquals(mapOf("app:a" to Spot(0, 5, 1), "app:c" to Spot(1, 5, 3)), r.spots)
        assertEquals(listOf(AppItem("a"), AppItem("c")), r.home)
        assertEquals(mapOf(-1002 to Panels.TIME), r.panelWidgets)
        assertEquals(1, r.widgets.single().page)
        assertEquals(r, r.normalize(g))
    }

    /** A person's photo is a small button of its own, kept when saved, clear and round to start. */
    @Test
    fun personOnThePage() {
        val g = GridSize(rows = 6, cols = 4, rowDp = 90f)
        val l =
            Layout(panels = emptyList())
                .normalize(g)
                .addPanelFitting(People.key(42L), 0, g)
                .addPanelFitting(People.key(7L), 0, g)
                .normalize(g)
        assertEquals(setOf("who_42", "who_7"), l.panelWidgets.values.toSet())
        assertEquals(l, Layout.fromJson(l.toJson()))
        assertTrue(l.widgets.all { it.page == 0 && it.spanOn(g, 0) == (1 to 1) })
        assertEquals(PanelStyle(look = 1, shape = 1), l.styleFor(-1001))
        assertTrue(
            "who_42" in Panels.BUTTONS &&
                Panels.known("who_42") &&
                !Panels.known("who_x") &&
                "nobody" !in Panels.BUTTONS
        )
        assertEquals(42L, People.idOf("who_42"))
        val d = l.intoDock(-1001)
        assertEquals(DOCK_BUTTON_DP, d.widgets.first { it.widgetId == -1001 }.heightDp)
    }

    /**
     * A quick dial too full for its page carries on to the next, as far as it takes, and comes back when there is room.
     */
    @Test
    fun quickDialSpillsOver() {
        val g = GridSize(rows = 6, cols = 4, rowDp = 90f)
        val base =
            Layout(
                    home = listOf(AppItem("z")),
                    spots = mapOf("app:z" to Spot(1, 5, 0)),
                    gridded = true,
                    pageCount = 2,
                    panelWidgets = mapOf(-1001 to Panels.DIAL),
                    widgets = listOf(WidgetSlot(-1001, 430, 100, 0, 0, 0)),
                    dialAcross = mapOf(-1001 to 4),
                )
                .withDial(-1001, (1L..20L).toList())
                .normalize(g)
        val one = base.flowDial(-1001, 12, g).normalize(g)
        val next = one.dialNext.getValue(-1001)
        assertEquals((1L..12L).toList(), one.dialFor(-1001))
        assertEquals((13L..20L).toList(), one.dialFor(next))
        // On a page of its own right after; the app's page moves on.
        assertEquals(1, one.widgets.first { it.widgetId == next }.page)
        assertEquals(3, one.pageCount)
        assertEquals(Spot(2, 5, 0), one.spots["app:z"])
        assertEquals(4, one.acrossFor(next))
        assertEquals(-1001, one.dialHead(next))
        assertEquals((1L..20L).toList(), one.dialWhole(-1001))
        assertEquals(one, one.flowDial(-1001, 12, g))
        assertEquals(one, Layout.fromJson(one.toJson()))
        // Still too many for the second: a third.
        val two = one.flowDial(next, 5, g).normalize(g)
        assertEquals(3, two.dialChain(-1001).size)
        assertEquals(4, two.pageCount)
        assertEquals((1L..20L).toList(), two.dialWhole(-1001))
        // Fewer people: back on the first, and the pages it had go.
        val few = two.withWholeDial(-1001, (1L..9L).toList()).flowDial(-1001, 12, g).normalize(g)
        assertEquals(2, few.pageCount)
        assertEquals(emptyMap<Int, Int>(), few.dialNext)
        assertEquals(setOf(-1001), few.panelWidgets.keys)
        assertEquals(Spot(1, 5, 0), few.spots["app:z"])
        // Room for all of them again.
        assertEquals((1L..20L).toList(), two.flowDial(-1001, 20, g).dialFor(-1001))
        // An empty next page is used rather than a new one.
        assertEquals(2, base.copy(home = emptyList(), spots = emptyMap()).flowDial(-1001, 12, g).pageCount)
    }

    /** One more always fits beside a wide one in the dock, and they can be put in any order at the size they are. */
    @Test
    fun dockSharesItsLine() {
        fun Layout.dock() = widgets.filter { it.page == Layout.DOCK_PAGE }.map { it.widgetId to it.widthPct }
        fun Layout.more(k: String) = addPanelWidget(k, 0).let { m -> m.intoDock(m.panelWidgets.keys.min()) }
        var l = Layout(home = emptyList()).more("who_1")
        l = l.copy(widgets = l.widgets.map { it.copy(widthPct = 100, heightDp = 90) }).more("who_2")
        assertEquals(listOf(-1001 to 75, -1002 to 25), l.dock())
        assertTrue(l.widgets.all { it.heightDp == 90 })
        l = l.more("who_3").more("who_4").more("who_5").more("who_6")
        assertEquals(6, l.dock().size)
        assertTrue(l.dock().sumOf { it.second } <= 100)
        assertTrue(l.dock().all { it.second >= 12 })
        val wide = l.dock().first().second
        val o = l.orderDock(-1001, -1004)
        assertEquals(listOf(-1002, -1003, -1001, -1004, -1005, -1006), o.dock().map { it.first })
        assertEquals(wide, o.dock()[2].second)
        assertEquals(-1002, l.orderDock(-1002, null).dock().last().first)
    }

    /** The dashboard's spare height goes to its lines, the time and health first, and a height set by hand is kept. */
    @Test
    fun spareHeightIsShared() {
        assertEquals(listOf(100, 40), shareSpare(140, listOf(100, 40), listOf(false, false), listOf(true, false)))
        assertEquals(listOf(130, 40), shareSpare(170, listOf(100, 40), listOf(false, false), listOf(true, false)))
        val much = shareSpare(300, listOf(100, 40), listOf(false, false), listOf(true, false))
        assertEquals(300, much.sum())
        assertTrue(much[0] > 150 && much[1] > 40)
        assertEquals(listOf(120, 80), shareSpare(200, listOf(120, 40), listOf(true, false), listOf(true, false)))
        assertEquals(200, shareSpare(200, listOf(100, 40), listOf(true, true), listOf(true, false)).sum())
        assertEquals(listOf(100, 40), shareSpare(90, listOf(100, 40), listOf(false, false), listOf(true, false)))
    }

    /**
     * The divider between two panels moves freely, stays on one line, and is kept; panels on a line can change places.
     */
    @Test
    fun theDividerBetweenPanels() {
        assertEquals(listOf(620, 380), moveDivider(listOf(500, 500), 0, 120))
        assertEquals(listOf(660, 340), moveDivider(listOf(500, 500), 0, 400))
        assertEquals(listOf(340, 660), moveDivider(listOf(500, 500), 0, -900))
        assertEquals(listOf(330, 440, 230), moveDivider(listOf(330, 330, 340), 1, 110))
        assertEquals(listOf(500, 500), moveDivider(listOf(500, 500), 1, 90))
        val l = Layout(panels = listOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH, Panels.DIARY))
        assertEquals(listOf(Panels.TIME, Panels.HEALTH), l.lineOf(Panels.HEALTH))
        assertEquals(listOf(500, 500), l.sharesOf(l.lineOf(Panels.TIME)))
        val m = l.withLook(Panels.TIME) { it.copy(part = 640) }.withLook(Panels.HEALTH) { it.copy(part = 360) }
        assertEquals(listOf(Panels.TIME, Panels.HEALTH), m.lineOf(Panels.TIME))
        assertEquals(listOf(640, 360), Layout.fromJson(m.toJson())!!.sharesOf(m.lineOf(Panels.TIME)))
        val s = m.swapOnLine(Panels.TIME, 1)
        assertEquals(listOf(Panels.WEATHER, Panels.HEALTH, Panels.TIME, Panels.DIARY), s.panels)
        assertEquals(listOf(Panels.HEALTH, Panels.TIME), s.lineOf(Panels.TIME))
        assertEquals(listOf(360, 640), s.sharesOf(s.lineOf(Panels.TIME)))
        // The weather still has its box to itself, and the diary is still under them.
        assertEquals(
            listOf(listOf(Panels.WEATHER), listOf(Panels.HEALTH, Panels.TIME, Panels.DIARY)),
            Panels.boxes(s.panels) { s.look(it) }.map { it.keys },
        )
        assertEquals(m, s.swapOnLine(Panels.TIME, -1))
    }

    /** A photo dragged along quick dial: the others make way, and nobody is lost. */
    @Test
    fun quickDialPhotosInAnyOrder() {
        val l = listOf(1L, 2L, 3L, 4L, 5L)
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L), Dial.moved(l, 1L, 2))
        assertEquals(listOf(5L, 1L, 2L, 3L, 4L), Dial.moved(l, 5L, 0))
        assertEquals(l, Dial.moved(l, 3L, 2))
        assertEquals(listOf(1L, 3L, 4L, 5L, 2L), Dial.moved(l, 2L, 99))
        assertEquals(listOf(3L, 1L, 2L, 4L, 5L), Dial.reordered(l, listOf(3L, 1L, 2L)))
        assertEquals(listOf(8L, 9L), Dial.reordered(emptyList(), listOf(8L, 9L)))
    }

    /** Quick dial's people sorted each way; one gone from the contacts is last. */
    @Test
    fun quickDialSorted() {
        val n = mapOf(1L to "Mary Smith", 2L to "alan Young", 3L to "Éamon Brown", 4L to "Mary Jones")
        val l = listOf(1L, 9L, 2L, 3L, 4L)
        fun by(s: Dial.Sort) = Dial.sorted(l, s, setOf(3L, 4L)) { n[it] }
        assertEquals(listOf(2L, 3L, 4L, 1L, 9L), by(Dial.Sort.AZ))
        assertEquals(listOf(1L, 4L, 3L, 2L, 9L), by(Dial.Sort.ZA))
        assertEquals(listOf(3L, 4L, 1L, 2L, 9L), by(Dial.Sort.LAST))
        assertEquals(listOf(3L, 4L, 1L, 9L, 2L), by(Dial.Sort.STAR))
    }

    /** The dock's buttons go anywhere along it, and stay there. */
    @Test
    fun dockButtonsAnywhere() {
        assertEquals(listOf(37.5f), dockPlaces(listOf(25f), listOf(-1)))
        assertEquals(listOf(25f, 50f), dockPlaces(listOf(25f, 25f), listOf(-1, -1)))
        assertEquals(listOf(75f), dockPlaces(listOf(25f), listOf(90)))
        assertEquals(listOf(10f, 60f), dockPlaces(listOf(25f, 25f), listOf(10, 60)))
        assertEquals(listOf(10f, 35f), dockPlaces(listOf(25f, 25f), listOf(10, 20)))
        assertEquals(listOf(50f, 75f), dockPlaces(listOf(25f, 25f), listOf(70, 80)))
        fun Layout.dock() = widgets.filter { it.page == Layout.DOCK_PAGE }.map { it.widgetId to it.col }
        val one = Layout(home = emptyList()).addPanelWidget(Voice.KEY, 0).let { it.intoDock(-1001) }
        assertEquals(listOf(-1001 to 60), one.dropInDock(-1001, 72.5f)!!.dock())
        assertEquals(listOf(-1001 to 37), one.dropInDock(-1001, 52f)!!.dock())
        assertEquals(listOf(-1001 to 75), one.dropInDock(-1001, 99f)!!.dock())
        assertEquals(listOf(-1001 to 0), one.dropInDock(-1001, 2f)!!.dock())
        val kept =
            Layout.fromJson(one.dropInDock(-1001, 72.5f)!!.toJson())!!.normalize(
                GridSize(rows = 6, cols = 4, rowDp = 90f)
            )
        assertEquals(listOf(-1001 to 60), kept.dock())
        // A second from the page to the left of it: the first stays; then past it, they change about.
        val two = kept.addPanelWidget(Panels.SEARCH, 0).dropInDock(-1002, 20f)!!
        assertEquals(listOf(-1002 to 8, -1001 to 60), two.dock())
        assertEquals(listOf(-1001, -1002), two.dropInDock(-1002, 85f)!!.dock().map { it.first })
    }

    /** Boxes with room left between them close up on the page: heights kept, apps and other pages not touched. */
    @Test
    fun boxesCloseUp() {
        val g = GridSize(rows = 8, cols = 4, rowDp = 90f)
        val l =
            Layout(
                    home = listOf(AppItem("a")),
                    spots = mapOf("app:a" to Spot(0, 7, 0)),
                    gridded = true,
                    pageCount = 2,
                    widgets =
                        listOf(
                            WidgetSlot(-1001, 120, 100, 0, 0, 0, 1),
                            WidgetSlot(-1002, 100, 50, 0, 3, 0, 20),
                            WidgetSlot(-1003, 150, 50, 0, 3, 2, 5),
                            WidgetSlot(-1004, 90, 100, 1, 2, 0, 1),
                        ),
                    panelWidgets =
                        mapOf(
                            -1001 to Panels.TIME,
                            -1002 to Panels.DIARY,
                            -1003 to Panels.HEALTH,
                            -1004 to Panels.DIARY,
                        ),
                )
                .normalize(g)
        fun Layout.box(id: Int) =
            widgets
                .first { it.widgetId == id }
                .let { w ->
                    val d = drawnOn(0, g).getValue(id)
                    (w.row * 90f + d.sits) to d.tall
                }
        val c = l.pullTogether(0, g)
        assertEquals(0f, c.box(-1001).first, 1.5f)
        assertEquals(120f, c.box(-1001).second, 1.5f)
        assertEquals(120f, c.box(-1002).first, 1.5f)
        assertEquals(100f, c.box(-1002).second, 1.5f)
        assertEquals(120f, c.box(-1003).first, 1.5f)
        assertEquals(150f, c.box(-1003).second, 1.5f)
        assertEquals(l.spots, c.spots)
        assertEquals(l.widgets.first { it.widgetId == -1004 }, c.widgets.first { it.widgetId == -1004 })
        assertEquals(c, c.pullTogether(0, g))
        // An app above a box is not covered.
        val app = l.copy(spots = mapOf("app:a" to Spot(0, 2, 1))).normalize(g).pullTogether(0, g)
        assertEquals(Spot(0, 2, 1), app.spots["app:a"])
        assertTrue(app.box(-1002).first >= 268f)
    }

    /** An entry is on each day it runs over; an all-day one ends the day before its midnight. */
    @Test
    fun entriesOnTheirDays() {
        val z = ZoneId.of("Europe/London")
        val d = LocalDate.of(2026, 7, 10)
        fun utc(x: LocalDate) = x.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        fun at(x: LocalDate, h: Int) = x.atTime(h, 0).atZone(z).toInstant().toEpochMilli()
        val all = Feed.Found(1, "Holiday", utc(d), allDay = true, end = utc(d.plusDays(2)))
        assertEquals(listOf(false, true, true, false), (-1L..2L).map { all.on(d.plusDays(it), z) })
        val one = Feed.Found(2, "Birthday", utc(d), allDay = true)
        assertEquals(listOf(false, true, false), (-1L..1L).map { one.on(d.plusDays(it), z) })
        val night = Feed.Found(3, "Shift", at(d, 22), end = at(d.plusDays(1), 6))
        assertEquals(listOf(true, true, false), (0L..2L).map { night.on(d.plusDays(it), z) })
        val late = Feed.Found(4, "Party", at(d, 20), end = at(d.plusDays(1), 0))
        assertEquals(listOf(true, false), (0L..1L).map { late.on(d.plusDays(it), z) })
    }

    /** The search button opens the engine's front page. */
    @Test
    fun engineFrontPages() {
        assertEquals("https://www.google.com/", Search.home("https://www.google.com/search?q="))
        assertEquals("https://duckduckgo.com/", Search.home("https://duckduckgo.com/?q="))
        assertTrue(Search.ENGINES.all { Search.home(it.second).matches(Regex("https://[a-z.]+/")) })
    }

    /** The dock's corners bend with the boxes at its ends. */
    @Test
    fun dockCornersMatch() {
        var l = Layout(home = emptyList()).addPanelWidget(Panels.SEARCH, 0).intoDock(-1001)
        l = l.addPanelWidget(Panels.CAMERA, 0).intoDock(-1002)
        l = l.copy(widgets = l.widgets.map { it.copy(heightDp = 60) })
        assertEquals(listOf(18f, 18f, 18f, 18f), l.dockBends(true))
        assertEquals(listOf(18f, 18f, -1f, -1f), l.dockBends(false))
        val first = l.widgets.filter { it.page == Layout.DOCK_PAGE }.first().widgetId
        assertEquals(listOf(30f, 18f, 18f, 30f), l.withStyle(first) { it.copy(shape = 1) }.dockBends(true))
        assertEquals(listOf(6f, 18f, 18f, 6f), l.withStyle(first) { it.copy(shape = 2) }.dockBends(true))
        // One put in takes the shape and height of those there; one changed takes the others with it.
        val pill = l.withStyle(first) { it.copy(shape = 1) }.levelDock(first)
        assertTrue(l.widgets.all { pill.styleFor(it.widgetId).shape == 1 })
        val more = pill.addPanelWidget(Panels.SETTINGS, 0).intoDock(-1003)
        assertEquals(1, more.styleFor(-1003).shape)
        assertEquals(60, more.widgets.first { it.widgetId == -1003 }.heightDp)
        val low =
            more
                .copy(widgets = more.widgets.map { if (it.widgetId == -1003) it.copy(heightDp = 80) else it })
                .levelDock(-1003)
        assertTrue(low.widgets.all { it.heightDp == 80 })
        assertEquals(0, Layout().addPanelWidget(Panels.SETTINGS, 0).intoDock(-1001).styleFor(-1001).shape)
        assertEquals(
            listOf(15f, 15f, 15f, 15f),
            l.copy(widgets = l.widgets.map { it.copy(heightDp = 30) }).dockBends(true),
        )
        assertEquals(listOf(-1f, -1f, -1f, -1f), Layout().dockBends(true))
    }
}
