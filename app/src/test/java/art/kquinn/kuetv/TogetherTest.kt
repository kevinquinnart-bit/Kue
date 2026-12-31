// v2026.12.31
package art.kquinn.kuetv

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Choosing a film together, and going back to before someone nodded off. */
class TogetherTest {
    private fun film(id: Int, rating: Float = 6f, name: String = "Film $id") = Film(id.toString(), name, "", "c", "http://x/$id", rating = rating)

    private val films = (1..60).map { film(it, rating = 4f + it % 6) }

    @Test
    fun aHandIsDealtFromWhatNobodyHasSeen() {
        val d = Together.deal(films, 12, Random(1), not = setOf("1", "2"), watched = { it.id.toInt() % 2 == 0 })
        assertEquals(12, d.size)
        assertEquals(12, d.map { it.id }.toSet().size)
        assertTrue(d.none { it.id == "1" || it.id.toInt() % 2 == 0 })
        assertFalse("not the same each time", d.map { it.id } == Together.deal(films, 12, Random(2)).map { it.id })
        assertEquals("one film in two qualities is one film", 1, Together.deal(listOf(film(1, name = "Dune (2021)"), film(2, name = "DUNE 2021")), 5, Random(1)).size)
        assertTrue(Together.deal(emptyList(), 12, Random(1)).isEmpty())
    }

    @Test
    fun theBetterFilmsComeUpMore() {
        val mixed = (1..200).map { film(it, rating = if (it <= 100) 8f else 6.5f) }
        val good = (1..40).sumOf { s -> Together.deal(mixed, 12, Random(s)).count { it.rating > 7 } }
        assertTrue("$good of 480", good in 280..460)
    }

    @Test
    fun onlyWhatThereIsTimeFor() {
        val dealt = (1..6).map { film(it) }
        val minutes = mapOf("1" to 140, "2" to 88, "3" to 0, "4" to 95, "6" to 60)
        assertEquals(listOf("2", "6", "3", "5"), Together.fits(dealt, minutes, 90, 12).map { it.id })
        assertEquals(listOf("2", "6", "3"), Together.fits(dealt, minutes, 90, 3).map { it.id })
        assertEquals("any length", listOf("1", "2", "3"), Together.fits(dealt, minutes, 0, 3).map { it.id })
    }

    @Test
    fun whatEverybodyWouldWatch() {
        val dealt = listOf(film(1, 6f), film(2, 8f), film(3, 7f))
        val r = Together.count(dealt, listOf(setOf("1", "2"), setOf("2", "1", "3")))
        assertTrue(r.all)
        assertEquals("the best rated first", listOf("2", "1"), r.films.map { it.id })
        val n = Together.count(dealt, listOf(setOf("1"), setOf("3"), setOf("3")))
        assertFalse(n.all)
        assertEquals(listOf("3"), n.films.map { it.id })
        assertTrue(Together.count(dealt, listOf(emptySet(), emptySet())).films.isEmpty())
    }

    private val hour = 3_600_000L
    private val keys = listOf("e1", "e2", "e3", "e4")

    @Test
    fun someoneWhoNoddedOffIsOfferedTheWayBack() {
        val spot = Nod.Spot("e2", "Episode 2", 10 * 60_000L, 1_000 * hour)
        val now = 1_010 * hour
        assertTrue("it played on for an hour", Nod.offer(spot, "e2", 70 * 60_000L, keys, now))
        assertFalse("stopped soon after", Nod.offer(spot, "e2", 20 * 60_000L, keys, now))
        assertTrue("two episodes on", Nod.offer(spot, "e4", 5 * 60_000L, keys, now))
        assertFalse("an earlier one, chosen", Nod.offer(spot, "e1", 5 * 60_000L, keys, now))
        assertFalse("something else", Nod.offer(spot, "film", 70 * 60_000L, listOf("film"), now))
        assertFalse("days ago", Nod.offer(spot, "e2", 70 * 60_000L, keys, 1_050 * hour))
        assertFalse(Nod.offer(null, "e2", 70 * 60_000L, keys, now))
        assertFalse("from the start is offered anyway", Nod.offer(spot.copy(ms = 0), "e2", 70 * 60_000L, keys, now))
        assertTrue("right to the end of a 90 minute film", Nod.ranOut(spot, "e2", 90 * 60_000L, now))
        assertFalse("pressed near the end", Nod.ranOut(spot.copy(ms = 80 * 60_000L), "e2", 90 * 60_000L, now))
        assertFalse("another film", Nod.ranOut(spot, "e3", 90 * 60_000L, now))
    }

    @Test
    fun theSpotIsKeptAsWritten() {
        assertEquals(Nod.Spot("http://x/1", "A film", 61_000, 5), Nod.read("5\n61000\nhttp://x/1\nA film"))
        assertNull(Nod.read("nonsense"))
        assertEquals("", Together.ends(0, 0))
        assertTrue(Regex("Ends at \\d\\d:\\d\\d").matches(Together.ends(112, 0)))
    }
}
