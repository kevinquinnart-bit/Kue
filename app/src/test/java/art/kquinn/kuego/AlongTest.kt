// v2026.12.31
package art.kquinn.kuego

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Following a journey, when to leave, the last train home, the Hopper, and a fair place to meet. */
class AlongTest {
    /** A line due north from [lat], a point every hundred metres or so. */
    private fun north(lat: Double, km: Double) = (0..(km * 10).toInt()).map { Pt(lat + it * 0.0009, -0.1) }

    private fun leg(mode: String, line: String, to: String, leaves: String, arrives: String, path: List<Pt>, trouble: String = "") =
        Leg(mode, line.lowercase(), line, "", 10, "", to, leaves, arrives, trouble, 3, path, emptyList())

    // 500 m on foot, 5 km by Tube, 500 m on foot.
    private val j =
        Journey(
            "23:40",
            "00:12",
            32,
            280,
            listOf(
                leg("walking", "", "Angel", "23:40", "23:47", north(51.50, 0.5)),
                leg("tube", "Northern", "Old Street", "23:50", "00:05", north(51.5045, 5.0)),
                leg("walking", "", "", "00:05", "00:12", north(51.5495, 0.5)),
            ),
        )
    private val began = LocalDateTime.of(2026, 12, 30, 23, 39)

    @Test
    fun throughMidnight() {
        assertEquals(listOf("2026-12-30T23:47", "2026-12-31T00:05", "2026-12-31T00:12"), Along.ends(j, began).map { it.toString() })
    }

    @Test
    fun goingAlong() {
        var s = Along.spot(j, began, began.plusMinutes(3), Pt(51.502, -0.1), 0)
        assertEquals(0, s.leg)
        assertTrue(s.words, s.words == "Walk to Angel, 300 m")
        // At the station: on to the train's part, a long way to go.
        s = Along.spot(j, began, began.plusMinutes(9), Pt(51.5060, -0.1), s.leg)
        assertEquals(1, s.leg)
        assertFalse(s.off)
        // Within a kilometre of the stop: get off.
        s = Along.spot(j, began, began.plusMinutes(22), Pt(51.5420, -0.1), s.leg)
        assertTrue(s.words, s.off && s.words == "Get off at Old Street")
        s = Along.spot(j, began, began.plusMinutes(32), Pt(51.5538, -0.1), 2)
        assertTrue(s.there)
    }

    @Test
    fun inATunnel() {
        var s = Along.spot(j, began, LocalDateTime.of(2026, 12, 30, 23, 55), null, 1)
        assertEquals("Northern to Old Street, about 10 min", s.words)
        s = Along.spot(j, began, LocalDateTime.of(2026, 12, 31, 0, 3), null, 1)
        assertTrue(s.off)
        // Never put back to an earlier part.
        assertEquals(2, Along.spot(j, began, began, null, 2).leg)
    }

    @Test
    fun tellingSomeone() = assertEquals("I'll be at Mum's about 00:12, by Northern.", Along.share(j, "Mum's", null))

    private val a = Place("Home", "", Pt(51.5, -0.1))
    private val work = Regular(1, "Work", a, Place("Office", "", Pt(51.6, -0.1)), setOf(1, 2, 3, 4, 5), 9, 0, usual = 40)

    @Test
    fun whenToLeave() {
        // Wednesday night: Thursday's, looked at 85 minutes before nine.
        assertEquals("2026-12-31T07:35", Along.lookAt(work, began).toString())
        // Friday after it has been looked at: Monday's.
        assertEquals("2027-01-04T07:35", Along.lookAt(work, LocalDateTime.of(2027, 1, 1, 8, 0)).toString())
        val slow = Journey("08:02", "08:55", 53, null, listOf(leg("tube", "Victoria", "Oxford Circus", "08:05", "08:50", emptyList(), "Severe delays")))
        assertEquals("Leave at 08:02, 13 min longer than usual" to "Victoria, there at 08:55, 53 min", Along.morning(work, listOf(slow)))
        assertEquals("Leave at 08:02, trouble on Victoria", Along.morning(work.copy(usual = 53), listOf(slow))!!.first)
        assertNull(Along.morning(work, emptyList()))
        assertEquals("Weekdays", Along.days(work.days))
        assertEquals("Mon, Sat", Along.days(setOf(6, 1)))
        // One bad day doesn't become the usual.
        assertEquals(40, Along.learn(40, 90))
        assertEquals(42, Along.learn(40, 48))
    }

    @Test
    fun lastTrain() {
        val now = LocalDateTime.of(2026, 12, 31, 0, 20)
        val asks = Along.asks(now)
        assertEquals("2026-12-31T00:30", asks.first().toString())
        assertEquals("2026-12-31T03:00", asks.last().toString())
        fun at(h: Int, m: Int, mode: String) = LocalDateTime.of(2026, 12, 31, h, m) to Journey("", "", 1, null, listOf(leg("walking", "", "", "", "", emptyList()), leg(mode, "", "", "", "", emptyList())))
        val l = Along.lastTrain(listOf(at(0, 25, "tube"), at(0, 41, "tube"), at(1, 30, "bus"), at(5, 10, "tube")), LocalDateTime.of(2026, 12, 31, 4, 0))
        assertEquals("2026-12-31T00:41", l!!.first.toString())
    }

    @Test
    fun aFairPlace() {
        // One in Brixton, one in Walthamstow: somewhere central is tried.
        val all = listOf(Pt(51.4627, -0.1145), Pt(51.5830, -0.0195))
        val worth = Along.worth(all, Along.hubs)
        assertEquals(6, worth.size)
        assertTrue(worth.toString(), worth.all { it.pt!!.lat in 51.49..51.57 })
        assertTrue(Along.hubs.size > 40 && Along.hubs.all { it.pt!!.lat in 51.3..51.7 && it.pt.lon in -0.4..0.3 })
        val f = Along.fairest(listOf(worth[0] to listOf(10, 50), worth[1] to listOf(30, 32), worth[2] to listOf(5, null)))
        assertEquals(listOf(worth[1], worth[0]), f.map { it.first })
    }

    @Test
    fun freeBuses() {
        assertEquals(59, Along.hopper(1_000, 60_000))
        assertNull(Along.hopper(1_000, 3_700_000))
        assertNull(Along.hopper(0, 1_000))
    }

    @Test
    fun walkingIsAsQuick() {
        assertEquals(18, Along.walkInstead(Pt(51.50, -0.1), Pt(51.51, -0.1), 15))
        assertNull(Along.walkInstead(Pt(51.50, -0.1), Pt(51.55, -0.1), 25))
    }
}
