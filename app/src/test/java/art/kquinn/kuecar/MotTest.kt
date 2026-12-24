// v2026.12.24
package art.kquinn.kuecar

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotTests {
    // Shaped as DVSA's MOT history service documents its answer for one vehicle.
    private val sample =
        """
        {
          "registration": "AB12CDE", "make": "FORD", "model": "FOCUS", "firstUsedDate": "2012-03-01",
          "fuelType": "Petrol", "primaryColour": "BLUE", "registrationDate": "2012-03-01", "manufactureDate": "2012-02-20",
          "engineSize": "1596", "hasOutstandingRecall": "Yes",
          "motTests": [
            { "completedDate": "2024-02-20T10:15:00.000Z", "testResult": "PASSED", "expiryDate": "2025-02-28",
              "odometerValue": "61000", "odometerUnit": "MI", "odometerResultType": "READ", "motTestNumber": "111",
              "dataSource": "DVSA", "defects": [ { "text": "Front tyre worn close to legal limit", "type": "ADVISORY", "dangerous": false } ] },
            { "completedDate": "2025-02-18T09:00:00.000Z", "testResult": "FAILED", "odometerValue": "58000",
              "odometerUnit": "MI", "odometerResultType": "READ", "motTestNumber": "222", "dataSource": "DVSA",
              "defects": [ { "text": "Brake pipe corroded", "type": "DANGEROUS", "dangerous": true } ] },
            { "completedDate": "2025-02-19T14:00:00.000Z", "testResult": "PASSED", "expiryDate": "2026-02-28",
              "odometerValue": "58010", "odometerUnit": "MI", "odometerResultType": "READ", "motTestNumber": "333",
              "dataSource": "DVSA", "defects": [] },
            { "completedDate": "2023-02-10T10:00:00.000Z", "testResult": "PASSED", "expiryDate": "2024-02-28",
              "odometerValue": "80000", "odometerUnit": "KM", "odometerResultType": "READ", "motTestNumber": "000",
              "dataSource": "DVSA", "defects": [] }
          ]
        }
        """
            .trimIndent()

    @Test
    fun readsTheVehicle() {
        val v = Mot.parse(sample)
        assertEquals("AB12CDE", v.plate)
        assertEquals("Ford", v.make)
        assertEquals("Focus", v.model)
        assertEquals("Blue", v.colour)
        assertEquals("2012-03-01", v.firstUsed)
        assertTrue(v.recall)
        assertEquals(4, v.tests.size)
        assertEquals("2025-02-19", v.tests.first().date)
        assertFalse(v.tests[1].passed)
        assertTrue(v.tests[1].defects.single().dangerous)
        assertEquals(49709, v.tests.last().miles) // 80,000 km in miles
    }

    @Test fun motDueIsTheNewestPass() = assertEquals("2026-02-28", Mot.due(Mot.parse(sample)))

    @Test
    fun newCarUsesItsFirstMotDate() {
        val v =
            Mot.parse(
                """{ "registration": "AB25XYZ", "make": "KIA", "model": "EV3", "motTestDueDate": "2028-04-30", "hasOutstandingRecall": "No" }"""
            )
        assertEquals("2028-04-30", Mot.due(v))
        assertFalse(v.recall)
        assertTrue(v.tests.isEmpty())
    }

    @Test
    fun mileageThatWentDownIsCaught() {
        val drops = Mot.drops(Mot.parse(sample).tests)
        assertEquals(1, drops.size)
        assertEquals(61000, drops.single().first.miles)
        assertEquals(58000, drops.single().second.miles)
    }

    @Test
    fun mileageThatOnlyGoesUpIsFine() {
        val t =
            listOf(
                MotTest("2022-01-01", true, null, 10000, "1", emptyList()),
                MotTest("2023-01-01", true, null, 20000, "2", emptyList()),
            )
        assertTrue(Mot.drops(t).isEmpty())
        assertEquals(10000, Mot.milesAYear(t))
    }

    @Test
    fun platesAreTidied() {
        assertEquals("AB12CDE", Mot.plate("ab12 cde"))
        assertEquals("AB12 CDE", Mot.shown("ab12cde"))
        assertEquals("A1", Mot.shown("a 1"))
    }

    @Test
    fun daysInWords() {
        val today = LocalDate.of(2026, 12, 13)
        assertEquals("in 30 days", Mot.inWords(Mot.daysTo("2027-01-12", today)))
        assertEquals("tomorrow", Mot.inWords(Mot.daysTo("2026-12-14", today)))
        assertEquals("today", Mot.inWords(Mot.daysTo("2026-12-13", today)))
        assertEquals("3 days ago", Mot.inWords(Mot.daysTo("2026-12-10", today)))
        assertNull(Mot.daysTo(null, today))
        assertEquals("3 Mar 2027", Mot.nice("2027-03-03"))
    }
}

class SumsTests {
    @Test
    fun moneyIsExact() {
        assertEquals(18950L, Sums.pence("£189.50"))
        assertEquals(104550L, Sums.pence("1,045.5"))
        assertEquals(0L, Sums.pence(""))
        assertNull(Sums.pence("abc"))
        assertEquals("£1,045.50", Sums.money(104550))
    }

    @Test
    fun milesPerGallonFromFullToFull() {
        val fills =
            listOf(
                Fill("a", "2026-01-01", 40.0, 6000, 10000, true),
                Fill("b", "2026-01-10", 10.0, 1500, 10150, false),
                Fill("c", "2026-01-20", 35.46, 5300, 10500, true),
            )
        // 500 miles on 45.46 litres = 10 gallons.
        assertEquals(50.0, Sums.mpg(fills)!!, 0.01)
        assertNull(Sums.mpg(fills.take(1)))
    }

    @Test
    fun spentByYear() {
        val c =
            Car(
                "1",
                "AB12CDE",
                services = listOf(Service("s", "2026-03-01", pence = 20000), Service("t", "2025-03-01", pence = 15000)),
                fills = listOf(Fill("f", "2026-05-01", 40.0, 6000)),
            )
        assertEquals(26000L, Sums.spent(c, 2026))
        assertEquals(15000L, Sums.spent(c, 2025))
        assertEquals(41000L, Sums.spent(c))
    }

    @Test
    fun remindersComeAMonthTwoWeeksTheDayBeforeAndOnTheDay() {
        val today = LocalDate.of(2026, 12, 13)
        val c =
            Car(
                "1",
                "AB12CDE",
                motDue = "2027-01-12",
                taxDue = "2026-12-27",
                insuranceDue = "2026-12-14",
                serviceDue = "2026-12-20",
            )
        val due = Sums.remindToday(listOf(c), today).map { it.what }
        assertEquals(listOf("Insurance", "Tax", "MOT"), due)
        assertEquals(listOf("Service"), Sums.remindToday(listOf(c), LocalDate.of(2026, 12, 20)).map { it.what })
        val (title, body) = Reminders.words(Due("1", "MOT", "2027-01-12"), c, today)
        assertEquals("MOT due in 30 days: AB12 CDE", title)
        assertEquals("AB12 CDE · 12 Jan 2027", body)
    }

    @Test
    fun duesSoonestFirst() {
        val a = Car("1", "A1", motDue = "2027-05-01")
        val b = Car("2", "B2", taxDue = "2027-01-01", serviceDue = "")
        assertEquals(listOf("2", "1"), Sums.dues(listOf(a, b)).map { it.carId })
    }
}
