// v2026.12.24
package art.kquinn.kuephone

import art.kquinn.kuephone.Tiles.Companion.column
import art.kquinn.kuephone.Tiles.Companion.row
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
        val f = dash.putBest(7, has, ::least, ::usual, { it in small })
        ok(f.tiles, has.w, f.tall)
        val p = f.tiles.places(has.w, f.tall)
        assertTrue("beside the time: " + p[7], p.getValue(7).x > 160f && p.getValue(7).foot <= p.getValue(1).foot + 1f)
        assertEquals(336f, p.getValue(6).w, 0.5f)
        // And a second one beside it.
        val g = f.tiles.putBest(8, Room(336f, f.tall), ::least, ::usual, { it in small })
        val q = g.tiles.places(has.w, g.tall)
        assertEquals("$q", q.getValue(7).y, q.getValue(8).y, 0.5f)
        assertEquals(q.getValue(2).w, q.getValue(7).w, 2f)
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
    }

    @Test
    fun onlyBigThings() {
        val f = One(6).putBest(7, Room(336f, 72f), ::least, ::usual, { it in small })
        ok(f.tiles, 336f, f.tall)
        for ((k, r) in f.tiles.places(336f, f.tall))
            assertTrue("$k $r", r.w >= least(k).w - 1f && r.h >= least(k).h - 1f)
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
            val f = dash.putBest(7, has, ::least, ::usual, among = dash.aimed(x, y, has))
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
