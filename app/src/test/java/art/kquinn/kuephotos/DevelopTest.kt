// v2026.12.31
package art.kquinn.kuephotos

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The darkroom's sums, a collage's places, and finding a photo by what is in it. */
class DevelopTest {
    @Test
    fun nothingDoneChangesNothing() {
        val m = Develop.table(Edit())
        for (c in listOf(Triple(0, 0, 0), Triple(255, 255, 255), Triple(12, 200, 77))) assertEquals(c, Develop.through(m, c.first, c.second, c.third))
    }

    @Test
    fun colours() {
        val (r, g, b) = Develop.through(Develop.table(Edit(look = 6)), 200, 30, 90)
        assertTrue(r == g && g == b)
        assertEquals(170, Develop.through(Develop.table(Edit(light = 1f)), 100, 100, 100).first)
        val warm = Develop.through(Develop.table(Edit(warmth = 1f)), 100, 100, 100)
        assertTrue(warm.first > 110 && warm.second == 100 && warm.third < 90)
        // More contrast leaves the middle where it is and pushes the rest apart.
        val c = Develop.table(Edit(contrast = 1f))
        assertEquals(128, Develop.through(c, 128, 128, 128).first)
        assertTrue(Develop.through(c, 60, 60, 60).first < 30 && Develop.through(c, 200, 200, 200).first > 230)
        assertEquals(9, Develop.looks.size)
    }

    @Test
    fun betterByItself() {
        // A dull, dark photo: everything between 20 and 100.
        val dark = IntArray(256) { if (it in 20..100) 10 else 0 }
        val (l, c) = Develop.better(dark)
        assertTrue("$l $c", l > 0.1f && c > 0.3f)
        // One already spread evenly is hardly touched.
        val (l2, c2) = Develop.better(IntArray(256) { 10 })
        assertTrue("$l2 $c2", abs(l2) < 0.1f && abs(c2) < 0.1f)
        assertEquals(0f to 0f, Develop.better(IntArray(256)))
    }

    @Test
    fun shapesAndCorners() {
        assertEquals(Part(0.125f, 0f, 0.875f, 1f), Develop.shaped(400, 300, 1f, 1f))
        val p = Develop.shaped(300, 400, 16f, 9f)
        assertEquals(16f / 9, p.wide * 300 / (p.high * 400), 0.01f)
        assertEquals(1f, Develop.fill(100f, 50f, 0f), 0.001f)
        assertTrue(Develop.fill(100f, 50f, 10f) > 1.2f)
        // A corner can't cross the other, nor the box leave the picture.
        assertEquals(0.4f, Develop.moved(Part(0f, 0f, 0.5f, 0.5f), 0, 0.9f, 0f).l, 0.001f)
        assertEquals(Part(0.5f, 0f, 1f, 0.5f), Develop.moved(Part(0f, 0f, 0.5f, 0.5f), 4, 0.9f, -0.3f))
    }

    @Test
    fun collages() {
        for (pattern in 0..2) for (n in 1..9) {
            val all = Develop.places(n, pattern)
            assertEquals(n, all.size)
            assertEquals("$n of $pattern cover the sheet", 1f, all.map { it.wide * it.high }.sum(), 0.001f)
        }
        assertEquals(listOf(Part(0f, 0f, 0.5f, 1f), Part(0.5f, 0f, 1f, 1f)), Develop.places(2, 0))
    }

    @Test
    fun foundByWhatIsInIt() {
        val s = Sight("beach dog sky", "Total £12.40 VAT 20% TESCO", 53.9, -1.1, "York, North Yorkshire, United Kingdom")
        for (w in listOf("dog", "dogs", "Beach", "sea", "york", "tesco", "receipt", "bea", "puppy")) assertTrue(w, Seen.holds(s, w))
        for (w in listOf("cat", "og", "london", "d")) assertFalse(w, Seen.holds(s, w))
        assertFalse(Seen.holds(null, "dog"))
        assertEquals(Seen.cell(53.96, -1.08), Seen.cell(53.965, -1.085))
        assertTrue(Seen.cell(53.96, -1.08) != Seen.cell(53.4, -2.2))
    }
}
