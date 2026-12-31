// v2026.12.31
package art.kquinn.kuego

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stops kept with a star, in Near me and on the home screen. */
class KeptStopsTest {
    private fun stop(id: String, lat: Double, metres: Double = 0.0) = Stop(id, "Stop $id", "bus", "", "", emptyList(), Pt(lat, -0.1), metres)

    private fun bus(line: String, to: String, seconds: Int) = Arrival(line, line, to, seconds, "", "bus")

    @Test
    fun keptOnesComeFirstAndOnlyOnce() {
        val far = stop("far", 51.60)
        val near = stop("b", 51.501)
        val round = listOf(stop("a", 51.5005, 60.0), stop("b", 51.501, 110.0), stop("c", 51.502, 220.0))
        val got = KeptStops.first(listOf(far, near), round, Pt(51.5, -0.1))
        assertEquals(listOf("b", "far", "a", "c"), got.map { it.id })
        assertEquals("TfL's own distance where it gives one", 110.0, got[0].metres, 0.1)
        assertTrue("about 11 km", got[1].metres in 11_000.0..11_300.0)
        assertEquals("as they were kept, when it isn't known where you are", listOf("far", "b"), KeptStops.first(listOf(far, near), emptyList(), null).map { it.id })
    }

    @Test
    fun timesAreTheClocksAndStayTrue() {
        // Midday on 1 July 2026 in Greenwich is one o'clock in London.
        val now = 1_782_907_200_000L
        val lines = KeptStops.lines(listOf(bus("43", "Friern Barnet", 240), bus("43", "Friern Barnet", 900), bus("134", "Warren Street", 61), bus("263", "Barnet", 1_500), bus("N20", "Barnet", 1_700)), now)
        assertEquals(listOf("134", "43", "263"), lines.map { it.line })
        assertEquals("13:04  13:15", lines[1].times)
        assertTrue(KeptStops.lines(emptyList(), now).isEmpty())
    }
}
