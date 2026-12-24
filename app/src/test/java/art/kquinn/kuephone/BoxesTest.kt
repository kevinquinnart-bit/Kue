// v2026.12.24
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

    private fun Layout.made(): Layout = tidyBoxes().asBoxes(g, wide).normalize(g).filled(0, g)

    private fun Layout.id(key: String): Int = panelWidgets.entries.first { it.value == key }.key

    private fun Layout.keys(box: Int): List<String> = tilesWith(box).ids.map { panelWidgets.getValue(it) }

    /** Everything is somewhere once, known, and on a page there is; the first page has no dead space. */
    private fun ok(l: Layout, full: Boolean = true) {
        val on = l.widgets.map { it.widgetId }
        assertEquals("twice on the pages", on.size, on.toSet().size)
        val inside = l.inside.values.flatMap { it.ids }
        assertEquals("twice in the boxes", inside.size, inside.toSet().size)
        assertTrue("in a box and on a page", inside.none { it in on })
        assertEquals("known", l.panelWidgets.keys, (on.filter { isPanelWidget(it) } + inside).toSet())
        assertEquals("boxes", l.inside.keys, l.panelWidgets.filterValues { it == Panels.BOX }.keys)
        assertTrue("one thing in a box", l.inside.values.all { it.ids.size > 1 })
        assertEquals("kept", l, Layout.fromJson(l.toJson()))
        assertEquals("settled", l, l.tidyBoxes().asBoxes(g, wide).normalize(g))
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
        if (full) {
            assertEquals("starts at the top", 0f, tops.first().second, 2f)
            assertEquals("ends at the foot", 608f, tops.maxOf { it.second + it.third }, 3f)
        }
    }

    @Test
    fun theOldDashboardIsBoxesInTheSamePlaces() {
        val l = old(Panels.BATTERY).made()
        ok(l)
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
        ok(plain, full = false)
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
            ok(l, full = false)
        }
    }

    @Test
    fun aHealthSquareOnItsOwnIsFourReadings() {
        val l = Layout(panels = emptyList()).addPanelWidget(Panels.HEALTH, 0).made()
        assertEquals(1, l.widgets.size)
        assertEquals(READINGS.map { Panels.READING + it }, l.keys(l.widgets[0].widgetId))
        ok(l, full = false)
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
        val l = old(Panels.BATTERY).made().let { m -> m.withStyle(m.id(Panels.BATTERY)) { it.copy(look = 2) } }
        val id = l.id(Panels.BATTERY)
        val out = l.outOfBox(id, 20, 84, wide).fitPanel(id, 0, 400f, 84f, 2, 1, g)!!.made()
        assertNull(out.boxOf(id))
        assertEquals(2, out.styleFor(id).look)
        assertEquals(0, out.widgets.first { it.widgetId == id }.page)
        ok(out, full = false)
        val back = out.intoBox(id, out.id(Panels.TIME), out.fitIn(id, out.id(Panels.TIME), wide)!!, g).made()
        assertEquals(back.boxOf(back.id(Panels.TIME)), back.boxOf(id))
        ok(back)
        val gone = back.removePanelWidget(id, wide).made()
        assertFalse(id in gone.panelWidgets || id in gone.panelStyles)
        ok(gone)
        // Down to the last one, which is just itself, where the box was.
        var m = gone
        for (k in m.keys(m.id(Panels.TIME)) - Panels.TIME) m = m.removePanelWidget(m.id(k), wide).made()
        assertNull(m.boxOf(m.id(Panels.TIME)))
        assertTrue(m.inside.isEmpty())
        ok(m)
        // A box doesn't go in a box.
        assertNull(l.fitIn(l.boxOf(id)!!, l.id(Panels.WEATHER), wide))
    }

    /** The whole of a box goes with everything in it. */
    @Test
    fun aBoxTakenOff() {
        val l = old(Panels.BATTERY).made()
        val m = l.removePanelWidget(l.boxOf(l.id(Panels.TIME))!!).made()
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
                    1 -> if (any.size > 4) l = l.removePanelWidget(id, wide)
                    2 ->
                        if (l.boxOf(id) != null)
                            l.outOfBox(id, 100, 90, wide)
                                .fitPanel(id, 0, r.nextFloat() * 600f, 90f, 0, 5, g)
                                ?.let { l = it }
                    3 -> {
                        val with = any[r.nextInt(any.size)]
                        val fit = l.fitIn(id, with, wide, r.nextFloat() * 336f, r.nextFloat() * 200f)
                        if (fit != null) l = l.intoBox(id, with, fit, g)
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
                // Only a page with no room at all sends the one thing on to the next.
                ok(l, full = l.widgets.all { it.page == 0 })
                assertTrue("$round.$step lost: ${was.widgets} to ${l.widgets}", l.hasCard() && l.cardItems.size == 10)
            }
        }
    }

    /** What the boxes don't take is shared out among them; the bar stays a bar, and the one pulled keeps its height. */
    @Test
    fun noDeadSpace() {
        val l = old().made()
        val weather = l.id(Panels.WEATHER)
        val short = l.copy(widgets = l.widgets.map { if (it.widgetId == weather) it.copy(heightDp = 84) else it })
        val m = short.filled(0, g, weather)
        assertEquals(84f, m.drawnOn(0, g).getValue(weather).tall, 1.5f)
        ok(m)
        val bar = l.id(Panels.TOOLS)
        assertEquals(l.drawnOn(0, g).getValue(bar).tall, m.drawnOn(0, g).getValue(bar).tall, 1.5f)
        assertEquals(m, m.filled(0, g))
        // Other pages are as they are left.
        val two = l.addPanelWidget(Panels.TIME, 1).normalize(g)
        assertEquals(two, two.filled(1, g))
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
