// v2026.12.31
package art.kquinn.kuephone

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who it has been a while since, the time where they are, and times put off to. */
class BetweenTest {
    private val london = ZoneId.of("Europe/London")
    private val now = LocalDate.of(2026, 12, 31).atTime(12, 0).atZone(london).toInstant().toEpochMilli()
    private val day = 86_400_000L

    private fun calls(number: String, name: String?, vararg daysAgo: Int, secs: Long = 300) =
        daysAgo.map { Dialler.Recent(listOf(it.toLong()), number, name, 1, now - it * day, secs, false) }

    @Test
    fun someoneUsuallyRungIsMissed() {
        val mum = calls("028 8224 0001", "Mum", 11, 15, 19, 24, 28, 32, 40)
        val a = Between.away(mum, now).single()
        assertEquals(Between.Away("028 8224 0001", "Mum", 4, 11), a)
        assertEquals("You usually speak every 4 days. It has been 11.", Between.awayWords(a))
        assertTrue("told not to say", Between.away(mum, now, mapOf(Between.tail("02882240001") to now + day)).isEmpty())
        assertEquals("told so a while ago", 1, Between.away(mum, now, mapOf(Between.tail("02882240001") to now - day)).size)
    }

    @Test
    fun nobodyIsMadeAFussOfWithoutCause() {
        assertTrue("within their usual", Between.away(calls("1", "Sam", 7, 14, 21, 28, 35, 42), now).isEmpty())
        assertTrue("a few calls in one week", Between.away(calls("2", "Plumber", 20, 21, 22, 23, 24), now).isEmpty())
        assertTrue("no name", Between.away(calls("3", null, 11, 15, 19, 24, 28, 40), now).isEmpty())
        assertTrue("never answered", Between.away(calls("4", "Jo", 11, 15, 19, 24, 28, 40, secs = 0), now).isEmpty())
        assertTrue("long gone", Between.away(calls("5", "Old boss", 300, 304, 308, 312, 340), now).isEmpty())
    }

    @Test
    fun whenTheyLastSpoke() {
        val l = calls("+447700900123", "Ann", 2, secs = 0) + calls("07700 900123", "Ann", 21, secs = 754)
        assertEquals("Last spoke 3 weeks ago, for 12 min", Between.lastSpoke(l, "07700900123", now))
        assertEquals("", Between.lastSpoke(l, "07700900999", now))
        assertEquals("yesterday", Between.ago(now - 13 * 3_600_000L, now, london))
        assertEquals("today", Between.ago(now - 11 * 3_600_000L, now, london))
        assertEquals("4 months ago", Between.ago(now - 130 * day, now, london))
    }

    @Test
    fun aNumbersCountry() {
        assertEquals("AU", Between.country("+61 2 9374 4000"))
        assertEquals("IE", Between.country("00353 1 234 5678"))
        assertEquals("US", Between.country("+1 212 555 0100"))
        assertEquals("CA", Between.country("+1 416 555 0100"))
        assertEquals("AE", Between.country("+971 4 000 0000"))
        assertNull(Between.country("028 8224 0001"))
        assertNull(Between.country("+999 1"))
    }

    @Test
    fun theTimeWhereTheyAre() {
        val t = Instant.ofEpochMilli(now)
        assertEquals("9:00 pm in Japan", Between.there("JP", listOf("Asia/Tokyo"), t, london))
        assertEquals("4:00 am to 7:00 am in United States", Between.there("US", listOf("America/New_York", "America/Chicago", "America/Los_Angeles"), t, london))
        assertEquals("the same as here", "", Between.there("IE", listOf("Europe/Dublin"), t, london))
        assertTrue(Between.asleep("3:10 am in Australia"))
        assertTrue(Between.asleep("11:10 pm in Australia"))
        assertFalse(Between.asleep("4:00 am to 9:00 am in United States"))
        assertFalse(Between.asleep("12:30 pm in France"))
        assertTrue(Between.asleep("12:30 am in France"))
        assertFalse(Between.asleep(""))
    }

    @Test
    fun aTimeTyped() {
        val n = LocalDateTime.of(2026, 12, 31, 14, 0)
        assertEquals(n.withHour(20), Between.read("8 pm", n))
        assertEquals(n.withHour(19).withMinute(30), Between.read("19.30", n))
        assertEquals("gone by today, so tomorrow", n.plusDays(1).withHour(7).withMinute(30), Between.read("7:30", n))
        assertEquals(LocalDateTime.of(2027, 1, 1, 8, 0), Between.read("tomorrow at 8am", n))
        assertEquals(LocalDateTime.of(2027, 1, 3, 9, 0), Between.read("3 Jan 9:00", n))
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 15), Between.read("12:15 am", n))
        assertNull("which 8?", Between.read("8", n))
        assertNull(Between.read("25:00", n))
        assertNull(Between.read("today 9:00", n))
        assertNull(Between.read("30 feb 9:00", n))
        assertNull(Between.read("soon", n))
    }

    @Test
    fun theTimesOffered() {
        assertEquals(listOf("In 15 minutes", "In an hour", "This evening", "Tomorrow at 9"), Between.times(LocalDateTime.of(2026, 12, 31, 14, 0)).map { it.first })
        val f = Between.times(LocalDateTime.of(2027, 1, 1, 19, 0))
        assertEquals(listOf("In 15 minutes", "In an hour", "Tomorrow at 9", "On Monday"), f.map { it.first })
        assertEquals(LocalDateTime.of(2027, 1, 4, 9, 30), f.last().second)
    }

    @Test
    fun howOftenToday() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "112th"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 112).map { Between.ordinal(it) })
    }
}
