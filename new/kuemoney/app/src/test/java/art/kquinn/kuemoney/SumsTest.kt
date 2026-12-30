// v2026.12.24
package art.kquinn.kuemoney

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SumsTest {
    private val today = LocalDate.of(2026, 12, 13)

    @Test
    fun money() {
        assertEquals(799L, Sums.pence("£7.99"))
        assertEquals(104550L, Sums.pence("1,045.5"))
        assertEquals(0L, Sums.pence(""))
        assertNull(Sums.pence("abc"))
        assertNull(Sums.pence("-5"))
        assertEquals("£1,045.50", Sums.money(104550))
    }

    @Test
    fun monthlyAndYearly() {
        val list =
            listOf(
                Payment("a", "Netflix", 1099, "month"),
                Payment("b", "Google One", 7999, "year"),
                Payment("c", "Window cleaner", 1500, "4 weeks"),
                Payment("d", "Gym", 500, "week"),
                Payment("e", "Old thing", 999, "month", stopped = true),
            )
        // 10.99 + 79.99/12 + 15 x 13/12 + 5 x 52/12 = 10.99 + 6.666 + 16.25 + 21.667 = 55.57
        assertEquals(5557L, Sums.monthlyAll(list))
        // 131.88 + 79.99 + 195 + 260 = 666.87
        assertEquals(66687L, Sums.yearlyAll(list))
    }

    @Test
    fun nextPaymentMovesOn() {
        assertEquals("2026-12-15", Sums.nextFrom("2026-11-15", "month", today))
        assertEquals("2026-12-13", Sums.nextFrom("2026-12-13", "month", today))
        assertEquals("2027-03-01", Sums.nextFrom("2026-03-01", "year", today))
        assertEquals("2026-12-17", Sums.nextFrom("2026-12-03", "week", today))
        // The 31st falls on the last day of a short month, then back to the 31st.
        assertEquals(LocalDate.of(2027, 2, 28), Sums.step(LocalDate.of(2027, 1, 31), "month", 31))
        assertEquals(LocalDate.of(2027, 3, 31), Sums.step(LocalDate.of(2027, 2, 28), "month", 31))
        assertEquals("2026-12-31", Sums.nextFrom("2026-10-31", "month", today, 31))
        assertEquals("2027-03-31", Sums.nextFrom("2027-02-28", "month", LocalDate.of(2027, 3, 1), 31))
    }

    @Test
    fun comingUpAndLeftThisMonth() {
        val list =
            listOf(
                Payment("a", "Netflix", 1099, "month", next = "2026-12-20"),
                Payment("b", "Spotify", 1199, "month", next = "2026-12-28", trialEnds = "2026-12-16"),
                Payment("c", "Car insurance", 45000, "year", next = "2027-06-01"),
                Payment("d", "Gym", 500, "week", next = "2026-12-14"),
            )
        val c = Sums.coming(list, today, 14)
        assertEquals(listOf("Gym", "Spotify", "Netflix", "Gym"), c.map { it.what })
        assertEquals(true, c[1].trial)
        // Rest of December: gym 14, 21, 28 (15.00), Netflix 20 (10.99), Spotify 28 (11.99).
        assertEquals(3798L, Sums.leftThisMonth(list, today))
    }

    @Test
    fun reminders() {
        val list =
            listOf(
                Payment("a", "Netflix", 1099, "month", next = "2026-12-14"),
                Payment("b", "TV Licence", 17450, "year", next = "2026-12-20"),
                Payment("c", "Disney+", 899, "month", next = "2027-01-16", trialEnds = "2026-12-16"),
                Payment("d", "Water", 3000, "month", next = "2026-12-20"),
            )
        assertEquals(listOf("Netflix", "Disney+", "TV Licence"), Sums.remindToday(list, today).map { it.what })
        val (title, body) = Reminders.words(Sums.remindToday(list, today).first(), list[0], today)
        assertEquals("Netflix £10.99 tomorrow", title)
        assertEquals("14 Dec 2026", body)
    }

    @Test
    fun priceRises() {
        val p = Payment("a", "Netflix", 1099, "month")
        assertNull(Sums.change(p))
        val up = Sums.withAmount(p, 1299, LocalDate.of(2026, 3, 1))
        assertEquals(1299L, up.pence)
        assertEquals(200L to "", Sums.change(up))
        assertEquals(up, Sums.withAmount(up, 1299, today))
    }

    @Test
    fun words() {
        assertEquals("in 7 days", Sums.inWords(Sums.daysTo("2026-12-20", today)))
        assertEquals("tomorrow", Sums.inWords(Sums.daysTo("2026-12-14", today)))
        assertEquals("1 Jan 2027", Sums.nice("2027-01-01"))
        assertEquals("https://one.google.com", Sums.site("one.google.com"))
        assertEquals("", Sums.site(" "))
    }
}
