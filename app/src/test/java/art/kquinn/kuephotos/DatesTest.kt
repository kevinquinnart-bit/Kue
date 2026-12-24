// v2026.12.24
package art.kquinn.kuephotos

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DatesTest {
    private val zone = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2026, 12, 1)

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun daysAreNamedTheBritishWay() {
        assertEquals("Today", Dates.dayLabel(today, today))
        assertEquals("Yesterday", Dates.dayLabel(today.minusDays(1), today))
        assertEquals("Sat 28 Nov", Dates.dayLabel(LocalDate.of(2026, 11, 28), today))
        assertEquals("Fri 25 Dec 2020", Dates.dayLabel(LocalDate.of(2020, 12, 25), today))
        assertEquals("November", Dates.monthLabel(LocalDate.of(2026, 11, 28), today))
        assertEquals("December 2020", Dates.monthLabel(LocalDate.of(2020, 12, 25), today))
    }

    @Test
    fun aHeadingComesBeforeEachNewDay() {
        val times = listOf(at(2026, 12, 1, 15), at(2026, 12, 1, 9), at(2026, 11, 30), at(2025, 6, 2))
        val cells = Dates.cells(times, byMonth = false, today = today, zone = zone)
        assertEquals(
            listOf(
                Cell.Head("Today", "2026-12-01"),
                Cell.Pic(0),
                Cell.Pic(1),
                Cell.Head("Yesterday", "2026-11-30"),
                Cell.Pic(2),
                Cell.Head("Mon 2 Jun 2025", "2025-06-02"),
                Cell.Pic(3),
            ),
            cells,
        )
    }

    @Test
    fun byMonthMakesOneHeadingAMonth() {
        val times = listOf(at(2026, 12, 1), at(2026, 11, 30), at(2026, 11, 2))
        val cells = Dates.cells(times, byMonth = true, today = today, zone = zone)
        assertEquals(
            listOf(
                Cell.Head("December", "2026-12"),
                Cell.Pic(0),
                Cell.Head("November", "2026-11"),
                Cell.Pic(1),
                Cell.Pic(2),
            ),
            cells,
        )
    }

    @Test
    fun lengthsAndSizesInWords() {
        assertEquals("0:42", Dates.duration(42_000))
        assertEquals("12:05", Dates.duration(725_000))
        assertEquals("1:02:09", Dates.duration(3_729_000))
        assertEquals("2.5 MB", Dates.size(2_621_440))
        assertEquals("1.0 GB", Dates.size(1L shl 30))
        assertEquals("1 year ago", Dates.yearsAgo(1))
        assertEquals("3 years ago", Dates.yearsAgo(3))
    }
}
