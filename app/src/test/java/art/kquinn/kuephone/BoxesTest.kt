// v2026.12.25
package art.kquinn.kuephone

import java.util.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The boxes on the home screen: an earlier version's dashboard made into them, and things put in, moved and taken out.
 */
class BoxesTest {
    private val g = GridSize(rows = 8, cols = 5, rowDp = 76f)
    private val wide = 360f

    @Before fun rowsOfApps() = Phone.chooseCardApps(true)

    @After fun noRows() = Phone.chooseCardApps(false)

    /** A page run by an earlier version's dashboard, with the battery a bar of its own and ten folders in its rows. */
    private fun old(vararg more: String): Layout {
        val folders = (1..10).map { FolderItem("f$it", "Folder $it", listOf("a$it", "b$it")) }
        return Layout(
            widgets = listOf(WidgetSlot(KueCard.ID, 606, 100, 0, 0, 0)),
            panels = listOf(Panels.WEATHER, Panels.TIME, Panels.HEALTH, Panels.DIARY, Panels.TOOLS) + more,
            home = folders,
            cardItems = folders.map { it.id },
            cardSplit = 5,
            pageCount = 2,
            gridded = true,
        )
    }

    private fun Layout.made(): Layout = tidyBoxes().asBoxes(g, wide).evened().normalize(g).appsFit(g)

    /** The least the rows of apps are drawn at. */
    private val rows: Float
        get() = Panels.leastHeight(Panels.ROWS).toFloat()

    /** How far down the first page [id] is, and how tall. */
    private fun Layout.at(id: Int, page: Int = 0): Pair<Float, Float> {
        val d = drawnOn(page, g).getValue(id)
        return widgets.first { it.widgetId == id }.row * g.rowDp + d.sits to d.tall
    }

    private fun Layout.id(key: String): Int = panelWidgets.entries.first { it.value == key }.key

    private fun Layout.keys(box: Int): List<String> = tilesWith(box).ids.map { panelWidgets.getValue(it) }

    /**
     * Everything is somewhere once, known, and on a page there is, with no box on another; [close]: the first page has
     * no gap in it, [full]: nor any room left under it.
     */
    private fun ok(l: Layout, close: Boolean = true, full: Boolean = false) {
        val on = l.widgets.map { it.widgetId }
        assertEquals("twice on the pages", on.size, on.toSet().size)
        val inside = l.inside.values.flatMap { it.ids }
        assertEquals("twice in the boxes", inside.size, inside.toSet().size)
        assertTrue("in a box and on a page", inside.none { it in on })
        assertEquals("known", l.panelWidgets.keys, (on.filter { isPanelWidget(it) } + inside).toSet())
        assertEquals("boxes", l.inside.keys, l.panelWidgets.filterValues { it == Panels.BOX }.keys)
        assertTrue("one thing in a box", l.inside.values.all { it.ids.size > 1 })
        assertEquals("kept", l, Layout.fromJson(l.toJson()))
        assertEquals("settled", l, l.made())
        val drawn = l.drawnOn(0, g)
        val tops =
            l.widgets
                .filter { it.page == 0 }
                .map { w -> drawn.getValue(w.widgetId).let { d -> Triple(w, w.row * 76f + d.sits, d.tall) } }
                .sortedBy { it.second }
        for (a in tops) for (b in tops) if (a !== b) {
            val beside =
                a.first.col < b.first.col + b.first.span(g).second && b.first.col < a.first.col + a.first.span(g).second
            val over = a.second < b.second + b.third - 1.5f && b.second < a.second + a.third - 1.5f
            assertFalse("$a on $b", beside && over)
        }
        if (close) assertTrue("a gap in ${tops.map { it.second to it.third }}", l.together(0, g))
        if (full) assertEquals("ends at the foot", 608f, tops.maxOf { it.second + it.third }, 3f)
        // The rows of apps show all that is in them, whatever else is on the page.
        for (w in tops) if (w.first.widgetId == KueCard.ID) assertTrue("rows cut off", w.third >= rows - 3.5f)
    }

    @Test
    fun theOldDashboardIsBoxesInTheSamePlaces() {
        val l = old(Panels.BATTERY).made()
        ok(l, full = true)
        // The weather, the dashboard, the bar and the rows, down the page; the battery in with the readings.
        val order = l.widgets.sortedBy { it.row }.map { l.panelWidgets[it.widgetId] }
        assertEquals(listOf(Panels.WEATHER, Panels.BOX, Panels.TOOLS, Panels.ROWS), order)
        assertEquals(
            listOf("time", "h:steps", "h:sleep", "h:heart", "h:calories", "battery", "diary"),
            l.keys(l.id(Panels.TIME)),
        )
        assertEquals(3, l.styleFor(l.id(Panels.BATTERY)).face)
        assertEquals(2, l.pageCount)
        assertEquals(old().cardItems, l.cardItems)
        assertTrue(l.panels.isEmpty())
        // The battery is beside the time, under the readings.
        val at = l.inside.values.first().places(330f, 220f)
        assertTrue(at.getValue(l.id(Panels.BATTERY)).x > 150f)
        assertTrue(at.getValue(l.id(Panels.BATTERY)).y > at.getValue(l.id("h:heart")).y)
        // Without apps in it there are no rows, and it takes only what it needs.
        Phone.chooseCardApps(false)
        val plain = old().copy(cardItems = emptyList()).made()
        assertFalse(plain.hasCard())
        ok(plain, close = false)
        // One that isn't there stays gone, and a home screen with none of that is as it was.
        val none = Layout(widgets = listOf(WidgetSlot(7, 200, 100, 0, 0, 0)), panels = emptyList()).normalize(g)
        assertEquals(none, none.asBoxes(g, wide))
    }

    /** Whatever was on the dashboard, it is all there, on the one page. */
    @Test
    fun anyOldDashboard() {
        val r = Random(5)
        for (n in 1..400) {
            val on = Panels.ALL.filter { r.nextInt(3) > 0 }.shuffled(r)
            Phone.chooseCardApps(r.nextInt(4) > 0)
            var was = old().copy(panels = on, panelLooks = emptyMap())
            for (k in on) if (r.nextInt(3) == 0)
                was =
                    was.withLook(k) {
                        it.copy(width = 1 + r.nextInt(4), joined = r.nextBoolean(), height = r.nextInt(3) * 60)
                    }
            val l = was.made()
            val all = l.panelWidgets.values.toList()
            for (k in on) if (k != Panels.HEALTH) assertEquals("$k of $on", 1, all.count { it == k })
            if (Panels.HEALTH in on) assertEquals(4, all.count { Panels.reading(it) != null })
            assertTrue("$on: " + l.widgets, l.widgets.all { it.page == 0 })
            assertEquals(2, l.pageCount)
            ok(l, close = false)
        }
    }

    @Test
    fun aHealthSquareOnItsOwnIsFourReadings() {
        val l = Layout(panels = emptyList()).addPanelWidget(Panels.HEALTH, 0).made()
        assertEquals(1, l.widgets.size)
        assertEquals(READINGS.map { Panels.READING + it }, l.keys(l.widgets[0].widgetId))
        ok(l)
    }

    /** Put on the page, a button goes in the dashboard with the others; something big gets a box of its own. */
    @Test
    fun addedWhereItBelongs() {
        var l = old().made()
        val box = l.boxOf(l.id(Panels.TIME))!!
        for (k in listOf(Panels.BATTERY, Panels.CAMERA, "fn_torch")) {
            val (m, id) = l.adding(k, 0, g, wide)
            l = m.made()
            assertEquals(k, box, l.boxOf(id))
            assertEquals(k, l.panelWidgets[id])
            ok(l)
        }
        // Where there is no such box, it is on the page by itself.
        val (m, id) = l.adding(Panels.CAMERA, 1, g, wide)
        assertNull(m.made().boxOf(id))
        assertEquals(1, m.made().widgets.first { it.widgetId == id }.page)
        // Asked to, it goes in any box.
        val (n, on) = l.adding(Panels.PLAYING, 0, g, wide, with = l.id(Panels.WEATHER))
        assertEquals(n.made().boxOf(l.id(Panels.WEATHER)), n.made().boxOf(on))
        assertNotNull(n.made().boxOf(on))
        ok(n.made())
    }

    /** Out on the page and back in; its look goes with it, and taken off, everything of it goes. */
    @Test
    fun outAndIn() {
        val l =
            old(Panels.BATTERY).made().let { m -> m.withStyle(m.id(Panels.BATTERY)) { it.copy(fill = Paint.YELLOW) } }
        val id = l.id(Panels.BATTERY)
        val out = l.outOfBox(id, 20, 84, wide, g).fitPanel(id, 0, 400f, 84f, 2, 1, g)!!.made()
        assertNull(out.boxOf(id))
        assertEquals(Paint.YELLOW, out.styleFor(id).fill)
        assertEquals(0, out.widgets.first { it.widgetId == id }.page)
        ok(out, close = false)
        val back = out.intoBox(id, out.id(Panels.TIME), out.fitIn(id, out.id(Panels.TIME), wide)!!, g, wide).made()
        assertEquals(back.boxOf(back.id(Panels.TIME)), back.boxOf(id))
        ok(back, close = false)
        val gone = back.removePanelWidget(id, wide, g).made()
        assertFalse(id in gone.panelWidgets || id in gone.panelStyles)
        ok(gone, close = false)
        // Down to the last one, which is just itself, where the box was.
        var m = gone
        for (k in m.keys(m.id(Panels.TIME)) - Panels.TIME) m = m.removePanelWidget(m.id(k), wide, g).made()
        assertNull(m.boxOf(m.id(Panels.TIME)))
        assertTrue(m.inside.isEmpty())
        ok(m, close = false)
        // A box doesn't go in a box.
        assertNull(l.fitIn(l.boxOf(id)!!, l.id(Panels.WEATHER), wide))
    }

    /**
     * One box with it all in: the time over the battery, a stack of five pulled every way beside them, and the rest.
     */
    private fun his(page: Int = 0): Layout {
        val kinds =
            listOf(Panels.TIME, Panels.BATTERY, "h:sleep", "h:steps", "h:distance", "h:heart", "h:calories") +
                listOf(Panels.WEATHER, Panels.TOOLS, Panels.DIARY)
        val id = kinds.withIndex().associate { (i, k) -> k to -1001 - i }
        fun one(k: String) = Tiles.One(id.getValue(k))
        val left = Tiles.split(false, listOf(one(Panels.TIME), one(Panels.BATTERY)), listOf(170f, 32f))!!
        val right =
            Tiles.split(
                false,
                listOf("h:sleep", "h:steps", "h:distance", "h:heart", "h:calories").map { one(it) },
                listOf(63f, 33f, 33f, 26f, 24f),
            )!!
        val rest = listOf(Tiles.row(left, right), one(Panels.WEATHER), one(Panels.TOOLS), one(Panels.DIARY))
        val box = -1020
        return Layout(
            widgets = listOf(WidgetSlot(box, 470, 100, page, 0, 0)),
            panels = emptyList(),
            panelWidgets = id.entries.associate { (k, v) -> v to k } + (box to Panels.BOX),
            panelStyles =
                mapOf(
                    box to PanelStyle(edge = 0xFF5CCEFF, wide = 1),
                    id.getValue(Panels.BATTERY) to PanelStyle(face = 3),
                ),
            inside = mapOf(box to Tiles.split(false, rest, listOf(211f, 100f, 48f, 74f))!!),
            pageCount = 2,
            gridded = true,
            grids = false,
        )
    }

    /** How big everything in the box of [id] is. */
    private fun Layout.sizes(id: Int): Map<String, Place> {
        val has = insideOf(slotOf(id)!!, wide)
        return tilesWith(id).places(has.w, has.h).mapKeys { panelWidgets.getValue(it.key) }
    }

    /** What was put together one by one is even as soon as this version has it, in the room it had. */
    @Test
    fun hisStackIsEven() {
        val was = his()
        val l = was.made()
        ok(l)
        assertEquals(was.widgets, l.widgets)
        assertEquals(was.panelStyles, l.panelStyles)
        val p = l.sizes(l.id("h:sleep"))
        for (k in listOf("h:steps", "h:distance", "h:heart", "h:calories")) assertEquals(
            k,
            p.getValue("h:sleep").h,
            p.getValue(k).h,
            0.1f,
        )
        assertTrue("${p["h:calories"]}", p.getValue("h:calories").h > 34f)
        assertEquals(l, Layout.fromJson(l.toJson())!!.made())
        // Not again: from then on it is as it is left.
        val alone = l.copy(inside = was.inside)
        assertEquals(alone, alone.made())
    }

    /** His six in a grid of four, six or eight places: a box of its own in the room under, or in with the rest. */
    @Test
    fun aGridOfFourSixOrEight() {
        val l = his().made()
        val six = l.smallWith(l.id(Panels.BATTERY)).map { l.panelWidgets.getValue(it) }
        assertEquals(6, six.size)
        val box = l.boxOf(l.id(Panels.TIME))!!
        val (_, tall) = l.at(box)
        for (id in listOf(l.id(Panels.BATTERY), l.id("h:steps"), box)) for (across in 1..4) {
            val m = l.inGrid(id, across, true, g, wide).made()
            ok(m)
            assertEquals("$across", (l.panelWidgets.values + Panels.BOX).sorted(), m.panelWidgets.values.sorted())
            val own = m.boxOf(m.id(Panels.BATTERY))!!
            assertTrue(own != m.boxOf(m.id(Panels.TIME)))
            assertEquals(6, m.tilesWith(own).ids.size)
            assertTrue(m.onlySmall(own))
            assertEquals(across, m.gridOf(own))
            // Its look is that of the box it came from, which is only as tall as what is left in it.
            assertEquals(m.panelStyles[box], m.panelStyles[own])
            assertTrue(m.at(box).second < tall - 60f)
            assertEquals(m.at(box).let { (y, h) -> y + h }, m.at(own).first, 2f)
            val p = m.sizes(own)
            for ((k, r) in p) assertTrue("$across $k $r", r.h >= 39f && r.w >= 56f)
            // Six one under another are as much as the page can hold, so there the rest are lower.
            if (across > 1) assertEquals(88f, m.sizes(box).getValue(Panels.TIME).h, 3f)
            // And in with the rest again.
            val back = m.inGrid(own, across, false, g, wide).made()
            ok(back)
            assertEquals(1, back.widgets.size)
            assertEquals(l.panelWidgets.values.sorted(), back.panelWidgets.values.sorted())

            val n = l.inGrid(id, across, false, g, wide).made()
            ok(n)
            assertEquals(1, n.widgets.size)
            assertEquals(across, n.gridOf(box))
            val q = n.sizes(box)
            // Beside the time while there is width for it, else all along under it.
            val battery = q.getValue(Panels.BATTERY)
            val time = q.getValue(Panels.TIME)
            assertEquals("$across $q", across < 3, battery.y < time.foot && time.w < 200f)
            if (across > 2) assertEquals("$across $q", time.foot, six.minOf { q.getValue(it).y }, 9f)
            for (k in six) assertTrue("$across $k ${q[k]}", q.getValue(k).w >= 71f && q.getValue(k).h >= 35f)
            for (k in listOf(Panels.WEATHER, Panels.DIARY)) assertTrue(
                "$across $k ${q[k]}",
                q.getValue(k).h >= l.sizes(box).getValue(k).h - (if (across == 1) 60f else 3f),
            )
        }
        // One more goes in it, last; in eight places there is room for two.
        val m = l.inGrid(box, 4, true, g, wide).made()
        val own = m.boxOf(m.id(Panels.BATTERY))!!
        var more = m.adding(Panels.CAMERA, 0, g, wide, with = own).first.made()
        more = more.adding("fn_torch", 0, g, wide, with = own).first.made()
        ok(more)
        assertEquals(8, more.tilesWith(own).ids.size)
        assertEquals(m.at(own).second, more.at(own).second, 2f)
        assertEquals(1, more.sizes(own).values.map { Math.round(it.w) }.distinct().size)
    }

    /** The whole of a box goes with everything in it. */
    @Test
    fun aBoxTakenOff() {
        val l = old(Panels.BATTERY).made()
        val m = l.removePanelWidget(l.boxOf(l.id(Panels.TIME))!!, wide, g).made()
        assertEquals(setOf(Panels.WEATHER, Panels.TOOLS, Panels.ROWS), m.panelWidgets.values.toSet())
        ok(m)
    }

    /** Anything done in any order: nothing is lost, nothing is twice, nothing leaves its page. */
    @Test
    fun usedAnyhow() {
        val r = Random(11)
        val kinds = Panels.BUTTONS.toList() + Panels.READINGS + listOf(Panels.PLAYING, Panels.DIARY, Panels.WEATHER)
        for (round in 1..40) {
            var l = old(Panels.BATTERY).made()
            for (step in 1..25) {
                val was = l
                val any = l.panelWidgets.keys.filter { it != KueCard.ID && l.slotOf(it)?.page == 0 }
                val id = any[r.nextInt(any.size)]
                when (r.nextInt(5)) {
                    0 -> if (any.size < 14) l = l.adding(kinds[r.nextInt(kinds.size)], 0, g, wide).first
                    1 -> if (any.size > 4) l = l.removePanelWidget(id, wide, g)
                    2 ->
                        if (l.boxOf(id) != null)
                            l.outOfBox(id, 100, 90, wide, g).fitPanel(id, 0, r.nextFloat() * 600f, 90f, 0, 5, g)?.let {
                                l = it
                            }
                    3 -> {
                        val with = any[r.nextInt(any.size)]
                        val fit = l.fitIn(id, with, wide, r.nextFloat() * 336f, r.nextFloat() * 200f)
                        if (fit != null) l = l.intoBox(id, with, fit, g, wide)
                    }
                    else ->
                        l.widgets
                            .firstOrNull { it.widgetId == id && it.row >= 0 }
                            ?.let { w ->
                                val y = r.nextFloat() * 600f
                                l.fitPanel(id, 0, y, 40f + r.nextInt(260), 0, 5, g)?.let { l = it }
                                assertEquals(w.widgetId, id)
                            }
                }
                l = l.made()
                ok(l, close = false)
                assertTrue("$round.$step lost: ${was.widgets} to ${l.widgets}", l.hasCard() && l.cardItems.size == 10)
            }
        }
    }

    /** A box is as tall as it is pulled: the ones up against its foot follow it, and nothing else changes size. */
    @Test
    fun asTallAsItIsPulled() {
        val l = old().made()
        val weather = l.id(Panels.WEATHER)
        val rest = l.widgets.map { it.widgetId } - weather
        val tall = l.at(weather).second
        val low = l.leastBox(weather).toFloat()
        assertTrue(low < tall - 5f)
        val less = l.fitPanel(weather, 0, 0f, low, 0, 5, g, 0f, sized = true)!!.made()
        assertEquals(low, less.at(weather).second, 1f)
        for (id in rest) assertEquals(l.at(id).second, less.at(id).second, 1.5f)
        ok(less)
        assertEquals(608f - (tall - low), rest.maxOf { less.at(it).let { (y, h) -> y + h } }, 4f)
        // Down again as far as it was, they are where they were.
        val back = less.fitPanel(weather, 0, 0f, tall, 0, 5, g, 0f, sized = true)!!.made()
        for (id in rest) assertEquals(l.at(id).second, back.at(id).second, 2f)
        ok(back)
        // One with a gap over it stays where it is.
        val apart = less.fitPanel(KueCard.ID, 0, 400f, 200f, 0, 5, g, less.at(KueCard.ID).first)!!.made()
        val y = apart.at(KueCard.ID).first
        val still = apart.fitPanel(weather, 0, 0f, tall - 1f, 0, 5, g, 0f, sized = true)!!.made()
        assertEquals(y, still.at(KueCard.ID).first, 1f)
    }

    /** The rows of apps are no different, by themselves or not: never taller than they are pulled, nor cut off. */
    @Test
    fun theRowsOfAppsStayAsTallAsTheyArePulled() {
        val l =
            Layout(
                    widgets = listOf(WidgetSlot(KueCard.ID, 606, 100, 1, 0, 0)),
                    panels = emptyList(),
                    panelWidgets = mapOf(KueCard.ID to Panels.ROWS),
                    home = old().home,
                    cardItems = old().cardItems,
                    cardSplit = 5,
                    pageCount = 2,
                    gridded = true,
                )
                .made()
        assertEquals(606f, l.at(KueCard.ID, 1).second, 2f)
        for (tall in listOf(420f, 300f, 350f)) {
            val m = l.fitPanel(KueCard.ID, 1, 0f, tall, 0, 5, g, 0f, sized = true)!!.made()
            assertEquals(tall, m.at(KueCard.ID, 1).second, 1f)
            assertEquals(m, m.made())
            assertEquals(m, Layout.fromJson(m.toJson())!!.made())
        }
        val m = l.fitPanel(KueCard.ID, 1, 0f, 40f, 0, 5, g, 0f, sized = true)!!.made()
        assertEquals(rows, m.at(KueCard.ID, 1).second, 1.5f)
    }

    /** Boxes that were up against each other still are when one of them, or something in one, is taken away. */
    @Test
    fun closedUpBehind() {
        val r = Random(23)
        for (n in 1..60) {
            var l = old(Panels.BATTERY).made()
            while (l.panelWidgets.size > 3) {
                val any = l.panelWidgets.keys.filter { it != KueCard.ID }
                val id = any[r.nextInt(any.size)]
                val was = l
                val b = l.boxOf(id)
                l = l.removePanelWidget(id, wide, g).made()
                for (w in l.widgets) if (w.widgetId != b && was.widgets.any { it.widgetId == w.widgetId })
                    assertEquals("$n", was.at(w.widgetId).second, l.at(w.widgetId).second, 3.5f)
                ok(l)
            }
        }
    }

    /** Boxes beside each other: the edge between two is theirs together, and one with no more to give goes under. */
    @Test
    fun theEdgeBetweenBoxes() {
        val four = GridSize(rows = 7, cols = 4, rowDp = 91f)
        val kinds = mapOf(-1001 to Panels.TIME, -1002 to Panels.BATTERY, -1003 to Panels.DIAL)
        val l =
            Layout(
                    widgets =
                        listOf(
                            WidgetSlot(-1001, 116, 50, 0, 0, 0),
                            WidgetSlot(-1002, 116, 50, 0, 0, 2),
                            WidgetSlot(-1003, 400, 100, 0, 2, 0, -66),
                        ),
                    panelWidgets = kinds,
                    panels = emptyList(),
                    gridded = true,
                )
                .normalize(four)
        fun Layout.cols(id: Int) = widgets.first { it.widgetId == id }.let { it.col to it.col + it.span(four).second }
        // The battery's left edge pulled in: the time takes what is left, and nothing moves up or down.
        val less = l.fitPanel(-1002, 0, 0f, 116f, 3, 1, four, 0f, sized = true)!!
        assertEquals(0 to 3, less.cols(-1001))
        assertEquals(3 to 4, less.cols(-1002))
        assertEquals(l.drawnOn(0, four)[-1003], less.drawnOn(0, four)[-1003])
        // And out again: the time gives it back.
        val back = less.fitPanel(-1002, 0, 0f, 116f, 2, 2, four, 0f, sized = true)!!
        assertEquals(0 to 2, back.cols(-1001))
        // Pulled a little way over the time, which can give no more, it stops at it.
        val held = back.fitPanel(-1002, 0, 0f, 116f, 1, 3, four, 0f, sized = true)!!
        assertEquals(back.cols(-1001) to back.cols(-1002), held.cols(-1001) to held.cols(-1002))
        // All the way across, there is no room to read the time beside it: it goes under.
        val whole = l.fitPanel(-1002, 0, 0f, 116f, 0, 4, four, 0f, sized = true)!!
        assertEquals(0 to 4, whole.cols(-1002))
        assertEquals(0 to 2, whole.cols(-1001))
        assertTrue(whole.widgets.first { it.widgetId == -1001 }.row > 0)
    }
}
