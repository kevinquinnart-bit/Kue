// v2026.12.25
package art.kquinn.kuephone

import art.kquinn.kuephone.Tiles.Companion.column
import art.kquinn.kuephone.Tiles.Companion.grid
import art.kquinn.kuephone.Tiles.Companion.row
import art.kquinn.kuephone.Tiles.Grid
import art.kquinn.kuephone.Tiles.One
import art.kquinn.kuephone.Tiles.Split
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is in a box: where each thing is, and what putting in, taking out and pulling an edge do. */
class TilesTest {
    /** The dashboard: the time (1) beside four readings (2 to 5), over the diary (6). */
    private val dash = column(row(One(1), column(row(One(2), One(3)), row(One(4), One(5)))), One(6))

    /** The same with the readings in a grid. */
    private val even = column(row(One(1), grid(listOf(2, 3, 4, 5), 2)!!), One(6))

    private val small = setOf(2, 3, 4, 5, 7, 8, 9)

    private fun least(id: Int) = if (id in small) Room(56f, 34f) else if (id == 1) Room(110f, 56f) else Room(200f, 56f)

    private fun usual(id: Int) = if (id in small) Room(84f, 44f) else if (id == 1) Room(168f, 90f) else Room(336f, 72f)

    private fun ok(t: Tiles, w: Float, h: Float) {
        val p = t.places(w, h)
        assertEquals(t.ids.toSet(), p.keys)
        // Nothing over anything else, nothing off the box, and no hole: areas and gaps come to all of it.
        val all = p.values.toList()
        for (a in all) {
            assertTrue("$a off", a.x >= -0.1f && a.y >= -0.1f && a.right <= w + 0.5f && a.foot <= h + 0.5f)
            for (b in all) if (a !== b) {
                val apart = a.right <= b.x + 0.5f || b.right <= a.x + 0.5f
                assertTrue("$a on $b", apart || a.foot <= b.y + 0.5f || b.foot <= a.y + 0.5f)
            }
        }
        fun check(t: Tiles) {
            if (t !is Split) return
            assertEquals(1000, t.shares.sum())
            assertEquals(t.parts.size, t.shares.size)
            assertTrue(t.parts.size > 1 && t.parts.none { it is Split && it.across == t.across })
            t.parts.forEach { check(it) }
        }
        check(t)
    }

    @Test
    fun placesAreAsTheyLook() {
        val p = dash.places(336f, 160f)
        ok(dash, 336f, 160f)
        assertEquals(164f, p.getValue(1).w, 0.5f)
        assertEquals(78f, p.getValue(2).w, 0.5f)
        assertEquals(336f, p.getValue(6).w, 0.5f)
        assertEquals(p.getValue(1).h, p.getValue(4).foot, 0.5f)
    }

    /** A small button goes in with the other small ones, not in a line of its own or over the diary. */
    @Test
    fun aSmallOneGoesWithTheOthers() {
        val has = Room(336f, 160f)
        val f = even.putBest(7, has, ::least, ::usual, { it in small })
        ok(f.tiles, has.w, f.tall)
        assertEquals(listOf(1, 2, 3, 4, 5, 7, 6), f.tiles.ids)
        val p = f.tiles.places(has.w, f.tall)
        assertTrue("beside the time: " + p[7], p.getValue(7).x > 160f && p.getValue(7).foot <= p.getValue(1).foot + 1f)
        assertEquals(336f, p.getValue(6).w, 0.5f)
        // And a second one beside it.
        val g = f.tiles.putBest(8, Room(336f, f.tall), ::least, ::usual, { it in small })
        val q = g.tiles.places(has.w, g.tall)
        assertEquals("$q", q.getValue(7).y, q.getValue(8).y, 0.5f)
        assertEquals(q.getValue(2).w, q.getValue(7).w, 0.1f)
        assertEquals(f.tall, g.tall, 2f)
        // Six more, and none of them is too small to read.
        var t = g.tiles
        var h = g.tall
        fun kind(id: Int) = if (id > 9) 7 else id
        for (n in 20..25) {
            val m = t.putBest(n, Room(336f, h), { least(kind(it)) }, { usual(kind(it)) }, { kind(it) in small })
            t = m.tiles
            h = m.tall
            ok(t, 336f, h)
            for ((k, r) in t.places(336f, h)) assertTrue("$k $r", r.w >= 55f && r.h >= 33f)
        }
        // Where there is height to spare, the others make room for it and the box stays as it is.
        val tall = even.putBest(7, Room(336f, 320f), ::least, ::usual, { it in small })
        assertEquals(320f, tall.tall, 1f)
    }

    /** All of a grid is one size, in line, with nothing empty: in a short last line they share the places. */
    @Test
    fun aGridIsEven() {
        for (n in 2..9) for (across in 1..5) {
            val t = grid((2..n + 1).toList(), across) as Grid
            ok(t, 336f, 200f)
            val p = t.places(336f, 200f)
            val lines = p.values.groupBy { it.y }.values.toList()
            assertEquals((n + t.cols - 1) / t.cols, lines.size)
            val one = p.getValue(2)
            for (l in lines) {
                assertEquals("$n by $across", 336f, l.map { it.w }.sum() + 8f * (l.size - 1), 0.5f)
                for (q in l) {
                    assertEquals(one.h, q.h, 0.1f)
                    // Every edge is on one of the lines between the places.
                    val at = q.x / (one.w + 8f)
                    assertEquals("$n by $across $q", Math.round(at).toFloat(), at, 0.01f)
                }
            }
            for (l in lines.dropLast(1)) for (q in l) assertEquals(one.w, q.w, 0.1f)
            assertEquals(t, Tiles.fromJson(JSONObject(JSONObject().put("t", t.toJson()).toString()).get("t")))
        }
        // His six: three to a line.
        val p = grid(listOf(2, 3, 4, 5, 7, 8), 3)!!.places(336f, 88f)
        assertEquals(Place(0f, 0f, 320f / 3, 40f), p[2])
        assertEquals(p.getValue(4).x, p.getValue(8).x, 0.1f)
        assertEquals(One(2), grid(listOf(2), 3))
        assertNull(grid(emptyList(), 3))
        assertEquals(One(3), grid(listOf(2, 3), 2)!!.without(2))
    }

    /** With no room for as many across as it has, it has fewer; the time beside it gives way first. */
    @Test
    fun aGridInANarrowPlace() {
        val six = grid(listOf(2, 3, 4, 5, 7, 8), 4)!!
        assertEquals(4, (six.wideEnough(336f, ::least) as Grid).cols)
        assertEquals(2, (six.wideEnough(164f, ::least) as Grid).cols)
        assertEquals(1, (six.wideEnough(60f, ::least) as Grid).cols)
        val t = row(One(1), six).wideEnough(336f, ::least)
        val p = t.places(336f, 160f)
        assertEquals(3, p.values.filter { it.y < 1f && it.x > 100f }.size)
        for ((k, r) in p) assertTrue("$k $r", r.w >= least(k).w - 0.6f)
    }

    /** Held over one of the small ones, a small one goes in just there; anything else goes beside all of them. */
    @Test
    fun aimedIntoAGrid() {
        val has = Room(336f, 160f)
        val p = even.places(has.w, has.h)
        fun over(id: Int, x: Float, y: Float, me: Boolean = true) =
            p.getValue(id).let { even.aimed(it.x + it.w * x, it.y + it.h * y, has, me) { k -> k in small } }
        fun put(way: List<Way>) = even.putBest(7, has, ::least, ::usual, { it in small }, way).tiles.ids
        assertEquals(listOf(1, 7, 2, 3, 4, 5, 6), put(over(2, 0.2f, 0.5f)))
        assertEquals(listOf(1, 2, 7, 3, 4, 5, 6), put(over(2, 0.8f, 0.5f)))
        assertEquals(listOf(1, 2, 3, 4, 5, 7, 6), put(over(5, 0.8f, 0.9f)))
        // Over the time it goes beside that, by itself.
        val left = even.putBest(7, has, ::least, ::usual, { it in small }, over(1, 0.05f, 0.5f)).tiles
        assertEquals(7, left.ids[0])
        // The diary over the last reading: not in the middle of them.
        for (x in listOf(0.1f, 0.5f, 0.9f)) for (y in listOf(0.1f, 0.5f, 0.9f)) for (way in
            over(5, x, y, me = false)) assertTrue("$way", way.side != null)
        // One of two alone by the side of the other: a grid of the two.
        val two = One(2).aimed(300f, 20f, Room(336f, 60f), true) { it in small }
        assertEquals(
            grid(listOf(2, 7), 2),
            One(2).putBest(7, Room(336f, 60f), ::least, ::usual, { it in small }, two).tiles,
        )
    }

    /** The edge of one in the middle follows the finger: all of the grid changes, so its own edge goes further. */
    @Test
    fun aGridIsPulledAsOne() {
        val t = column(row(One(1), grid(listOf(2, 3, 4, 5, 7), 2)!!), One(6))
        assertEquals(1f, t.reach(1, Side.RIGHT), 0f)
        assertEquals(3f, t.reach(2, Side.UNDER), 0.01f)
        assertEquals(1.5f, t.reach(5, Side.UNDER), 0.01f)
        assertEquals(1f, t.reach(7, Side.UNDER), 0.01f)
        assertEquals(1f, t.reach(2, Side.LEFT), 0.01f)
        assertEquals(2f, t.reach(3, Side.LEFT), 0.01f)
        assertEquals(2f, t.reach(2, Side.RIGHT), 0.01f)
        assertEquals(1f, t.reach(7, Side.LEFT), 0.01f)
        val has = Room(336f, 240f)
        val was = t.places(has.w, has.h)
        // The line by the time, pulled by the first one's left side.
        val (path, n) = t.lineBy(2, Side.LEFT)!!
        val now = t.lineMoved(2, path, n, -20f, has, ::least).first.places(has.w, has.h)
        assertEquals(was.getValue(1).w - 20f, now.getValue(1).w, 1f)
        for (id in listOf(2, 3, 4, 5)) assertEquals(was.getValue(id).w + 10f, now.getValue(id).w, 1f)
        // Taller by the last one's foot.
        val low = t.grown(7, 30f, 240f, false).places(336f, 270f)
        for (id in listOf(2, 3, 4, 5, 7)) assertEquals(was.getValue(id).h + 10f, low.getValue(id).h, 1f)
        assertEquals(was.getValue(6).h, low.getValue(6).h, 1f)
    }

    /** Small ones put together one by one before there were grids: each lot one, where it was; nothing else moves. */
    @Test
    fun evenedOut() {
        val was =
            column(
                row(
                    Tiles.split(false, listOf(One(1), One(9)), listOf(8f, 2f))!!,
                    Tiles.split(
                        false,
                        listOf(One(2), One(3), One(4), One(5), One(7)),
                        listOf(63f, 33f, 33f, 26f, 24f),
                    )!!,
                ),
                One(6),
            )
        val t = was.evened { it in small }
        val p = was.places(336f, 300f)
        val q = t.places(336f, 300f)
        assertEquals(was.ids, t.ids)
        for (id in listOf(1, 9, 6)) assertEquals(p[id], q[id])
        for (id in listOf(3, 4, 5, 7)) assertEquals(q.getValue(2).h, q.getValue(id).h, 0.1f)
        assertEquals(p.getValue(7).foot, q.getValue(7).foot, 0.5f)
        assertEquals(t, t.evened { it in small })
        // Two by two stays so, with one more under them.
        val five = column(row(One(2), One(3)), row(One(4), One(5)), One(7)).evened { it in small }
        assertEquals(grid(listOf(2, 3, 4, 5, 7), 2), five)
        // In columns, they are read along the lines.
        val cols = row(column(One(2), One(3)), column(One(4), One(5))).evened { it in small }
        assertEquals(grid(listOf(2, 4, 3, 5), 2), cols)
        assertEquals(even, dash.evened { it in small })
        assertEquals(One(6), One(6).evened { it in small })
    }

    @Test
    fun onlyBigThings() {
        val f = One(6).putBest(7, Room(336f, 72f), ::least, ::usual, { it in small })
        ok(f.tiles, 336f, f.tall)
        for ((k, r) in f.tiles.places(336f, f.tall)) assertTrue(
            "$k $r",
            r.w >= least(k).w - 1f && r.h >= least(k).h - 1f,
        )
    }

    /** Taken out, what was beside it has its room; the last but one leaves just the last. */
    @Test
    fun takenOut() {
        val t = dash.without(5)!!
        ok(t, 336f, 160f)
        assertEquals(164f, t.places(336f, 160f).getValue(4).w, 0.5f)
        assertEquals(One(6), dash.without(1)!!.without(2)!!.without(3)!!.without(4)!!.without(5))
        assertNull(One(6).without(6))
        assertEquals(dash, dash.without(99))
    }

    /** Over the side of something it goes to that side; at the box's own edge, along all of it. */
    @Test
    fun aimedAt() {
        val has = Room(336f, 160f)
        fun put(x: Float, y: Float): Map<Int, Place> {
            val f = dash.putBest(7, has, ::least, ::usual, { false }, dash.aimed(x, y, has))
            ok(f.tiles, has.w, f.tall)
            return f.tiles.places(has.w, f.tall)
        }
        // The left of the time.
        put(8f, 45f).let { assertTrue("$it", it.getValue(7).right < it.getValue(1).x && it.getValue(7).x < 1f) }
        // Between the line of the time and the diary.
        put(168f, 100f).let {
            val at = it.getValue(7)
            assertTrue("$it", at.y > it.getValue(1).foot - 1f && at.foot < it.getValue(6).y + 1f)
        }
        // Under the last two readings: a line of its own there.
        put(290f, 74f).let {
            val at = it.getValue(7)
            assertTrue("$it", at.y > it.getValue(5).foot - 1f && at.x > 160f && at.w > 150f)
        }
        // Under the diary.
        put(168f, 158f).let { assertTrue("$it", it.getValue(7).y > it.getValue(6).foot - 1f) }
        // Anywhere at all, it goes in somewhere near.
        for (x in 0..336 step 12) for (y in 0..160 step 8) {
            val p = put(x.toFloat(), y.toFloat())
            assertEquals(7, p.size)
        }
    }

    /** An edge between two things is theirs alone; the box's own edge is nobody's. */
    @Test
    fun edges() {
        val has = Room(336f, 160f)
        assertNull(dash.lineBy(1, Side.LEFT))
        assertNull(dash.lineBy(6, Side.UNDER))
        assertNull(dash.lineBy(3, Side.RIGHT))
        val (path, n) = dash.lineBy(1, Side.RIGHT)!!
        val (wide, over) = dash.lineMoved(1, path, n, 30f, has, ::least)
        assertEquals(0f, over, 0.1f)
        ok(wide, has.w, has.h)
        assertEquals(194f, wide.places(has.w, has.h).getValue(1).w, 1f)
        assertEquals(63f, wide.places(has.w, has.h).getValue(2).w, 1f)
        // No further than the readings can still be read; the rest comes back.
        val (far, left) = dash.lineMoved(1, path, n, 100f, has, ::least)
        assertEquals(56f, far.places(has.w, has.h).getValue(2).w, 1f)
        assertTrue("$left", left in 50f..60f)
        // The foot of a reading is the line under both of its row.
        val (p2, n2) = dash.lineBy(2, Side.UNDER)!!
        val (low, _) = dash.lineMoved(2, p2, n2, 6f, Room(336f, 240f), ::least)
        val p = low.places(336f, 240f)
        assertEquals(p.getValue(2).h, p.getValue(3).h, 0.1f)
        assertTrue(p.getValue(2).h > p.getValue(4).h + 10f)
        // The foot of the last reading is the line over the diary: the reading alone gains what the diary gives.
        val tall = Room(336f, 240f)
        val (p3, n3) = dash.lineBy(5, Side.UNDER)!!
        val was = dash.places(tall.w, tall.h)
        val (more, _) = dash.lineMoved(5, p3, n3, 30f, tall, ::least)
        val q = more.places(tall.w, tall.h)
        assertEquals(was.getValue(2).h, q.getValue(2).h, 1f)
        assertEquals(was.getValue(5).h + 30f, q.getValue(5).h, 1f)
        assertEquals(was.getValue(6).h - 30f, q.getValue(6).h, 1f)
        // Its left side is the line in the middle of its row: just the one beside it gives way.
        val (p4, n4) = dash.lineBy(5, Side.LEFT)!!
        val r = dash.lineMoved(5, p4, n4, -20f, has, ::least).first.places(has.w, has.h)
        assertEquals(98f, r.getValue(5).w, 1f)
        assertEquals(58f, r.getValue(4).w, 1f)
        assertEquals(78f, r.getValue(2).w, 1f)
        // And the left side of the one before is the line by the time: that one alone gets wider.
        val (p5, n5) = dash.lineBy(4, Side.LEFT)!!
        val v = dash.lineMoved(4, p5, n5, -20f, has, ::least).first.places(has.w, has.h)
        assertEquals(98f, v.getValue(4).w, 1.5f)
        assertEquals(78f, v.getValue(5).w, 1.5f)
        assertEquals(144f, v.getValue(1).w, 1.5f)
    }

    /** The box pulled taller by the diary's foot: the diary alone gets it. */
    @Test
    fun tallerByOne() {
        val was = dash.places(336f, 160f)
        val now = dash.grown(6, 40f, 160f, false).places(336f, 200f)
        assertEquals(was.getValue(6).h + 40f, now.getValue(6).h, 1f)
        assertEquals(was.getValue(1).h, now.getValue(1).h, 1f)
        val by = dash.grown(4, 40f, 160f, false).places(336f, 200f)
        assertEquals(was.getValue(6).h, by.getValue(6).h, 1f)
        assertEquals(was.getValue(2).h, by.getValue(2).h, 1f)
        assertEquals(was.getValue(4).h + 40f, by.getValue(4).h, 1f)
        assertEquals(was.getValue(1).h + 40f, by.getValue(1).h, 1f)
        assertTrue(dash.spare(6, 160f, false, ::least) in 15f..25f)
    }

    @Test
    fun keptAndReadBack() {
        val o = JSONObject().put("t", dash.toJson())
        assertEquals(dash, Tiles.fromJson(JSONObject(o.toString()).get("t")))
        assertEquals(One(-1005), Tiles.fromJson(-1005))
        assertNull(Tiles.fromJson("x"))
    }

    @Test
    fun changedPlaces() {
        val p = dash.places(336f, 160f)
        val q = dash.changed(1, 6).places(336f, 160f)
        assertEquals(p.getValue(1), q.getValue(6))
        assertEquals(p.getValue(6), q.getValue(1))
        assertTrue(abs(q.getValue(2).x - p.getValue(2).x) < 0.1f)
    }
}
