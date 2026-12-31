// v2026.12.31
package art.kquinn.kuecar

import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The glovebox's sums: work miles, what a mile costs, what the next MOT may fail, clean air, and the way back. */
class KitTest {
    private val today = LocalDate.of(2026, 12, 31)

    private fun test(date: String, miles: Int?, passed: Boolean, vararg notes: String) =
        MotTest(number = date, date = date, passed = passed, miles = miles, expiry = null, defects = notes.map { Defect(it.substringAfter(':'), it.substringBefore(':'), false) })

    @Test
    fun workMiles() {
        assertEquals(2025, KitMaths.taxYear(LocalDate.of(2026, 4, 5)))
        assertEquals(2026, KitMaths.taxYear(LocalDate.of(2026, 4, 6)))
        val t = listOf(Trip("a", "2026-04-05", 1_000), Trip("b", "2026-04-06", 1_005), Trip("c", "2026-12-01", 200))
        // 120.5 miles at 55p, the rate from April 2026.
        assertEquals(1_205 to 6_627L, KitMaths.claim(t, 2026))
        assertEquals(1_000 to 4_500L, KitMaths.claim(t, 2025))
        // Past ten thousand miles the rest is at 25p.
        assertEquals(120_000 to 600_000L, KitMaths.claim(listOf(Trip("a", "2026-05-01", 120_000)), 2026))
        assertEquals("Date,Miles,What for,Car\n2026-04-06,100.5,\"Leeds, the client\",Golf\n", KitMaths.table(listOf(Trip("b", "2026-04-06", 1_005, "Leeds, the client"))) { "Golf" })
    }

    private val car =
        Car(
            "1",
            "AB12CDE",
            make = "FORD",
            model = "FIESTA",
            fuel = "Petrol",
            firstUsed = "2012-05-01",
            tests =
                listOf(
                    test("2026-06-30", 60_000, true, "ADVISORY:Nearside Front Tyre worn close to legal limit/worn on edge (5.2.3 (e))", "ADVISORY:Offside Rear Suspension arm corroded but not seriously weakened (5.3.3 (b) (i))"),
                    test("2025-06-30", 52_700, true, "ADVISORY:Front tyres worn close to limit"),
                    test("2024-06-30", 45_400, true, "ADVISORY:Offside Front Tyre slightly damaged"),
                    test("2024-06-29", 45_400, false, "FAIL:Brake pads worn below 1.5mm"),
                ),
            fills = listOf(Fill("f", "2026-10-01", 40.0, 5_600, 61_900)),
            services = listOf(Service("s", "2026-08-01", "Kwik Fit", 60_700, 12_000, "Two front tyres")),
        )

    @Test
    fun whatTheNextMotMayFail() {
        val w = KitMaths.watch(car)
        assertEquals(listOf("Suspension", "Tyres"), w.map { it.part })
        // Three MOTs running said tyres, but they were changed in August.
        assertEquals(3, w[1].times)
        assertTrue(w[1].done && !w[0].done)
        assertEquals("Nearside Front Tyre worn close to legal limit/worn on edge", w[1].text)
        assertTrue(KitMaths.watch(car.copy(tests = emptyList())).isEmpty())
        assertEquals("Lights", KitMaths.part("Nearside Headlamp aim too low"))
    }

    @Test
    fun onTheClock() {
        // 20 a day or so from June 2024 to October 2026, and three months on.
        val now = KitMaths.clock(car, today)!!
        assertTrue(now.toString(), now in 63_500..64_200)
        assertNull(KitMaths.clock(car.copy(tests = emptyList(), fills = emptyList(), services = emptyList()), today))
    }

    @Test
    fun whatAMileCosts() {
        val y = KitMaths.year(car, listOf(Cost("c", "1", "2026-03-01", "Insurance", 50_000), Cost("d", "2", "2026-03-01", "Tax", 99_999), Cost("e", "1", "2025-03-01", "Tax", 1)), today)
        assertEquals(listOf("Insurance" to 50_000L, "Services and repairs" to 12_000L, "Fuel" to 5_600L), y)
        val each = KitMaths.aMile(y.sumOf { it.second }, car)!!
        assertTrue(each.toString(), each in 8.0..10.0)
    }

    @Test
    fun cleanAir() {
        assertEquals(true, KitMaths.clean("Petrol", "2012-05-01"))
        assertEquals(false, KitMaths.clean("Petrol", "2004-05-01"))
        assertEquals(false, KitMaths.clean("Diesel", "2014-05-01"))
        assertEquals(true, KitMaths.clean("Diesel", "2016-05-01"))
        assertEquals(true, KitMaths.clean("Electric", ""))
        assertNull(KitMaths.clean("Petrol", ""))
    }

    @Test
    fun theWayBack() {
        // A hundredth of a degree north is about 1,112 metres.
        val (far, turn) = KitMaths.way(51.50, -0.10, 51.51, -0.10)
        assertTrue(abs(far - 1_112) < 4 && (turn < 0.5 || turn > 359.5))
        assertTrue(abs(KitMaths.way(51.50, -0.10, 51.50, -0.09).second - 90) < 0.5)
        assertEquals("120 m, 2 min walk", KitMaths.walk(121.0))
        assertEquals("0.7 miles, 14 min walk", KitMaths.walk(1_112.0))
    }

    @Test
    fun itsStory() {
        val s = KitMaths.story(car, emptyList(), today)
        assertTrue(s, "AB12 CDE" in s && "Mileage has only ever gone up" in s && "Two front tyres" in s && "61,900 miles" in s)
    }
}
