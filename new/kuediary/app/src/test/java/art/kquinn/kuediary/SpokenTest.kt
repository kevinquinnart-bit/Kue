// v2026.12.27
package art.kquinn.kuediary

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenTest {
    /** A Sunday, just after eight in the morning. */
    private val now = LocalDateTime.of(2026, 12, 27, 8, 5)

    private fun day(m: Int, d: Int, y: Int = 2026) = LocalDate.of(y, m, d)

    private fun at(h: Int, m: Int = 0) = LocalTime.of(h, m)

    private fun check(said: String, title: String, day: LocalDate?, start: LocalTime?, end: LocalTime? = null): Spoken {
        val s = Spoken.read(said, now)
        assertEquals("$said: title", title, s.title)
        assertEquals("$said: day", day, s.day)
        assertEquals("$said: start", start, s.start)
        assertEquals("$said: end", end, s.end)
        return s
    }

    @Test
    fun ordinaryThings() {
        check("dentist on Tuesday at half two", "Dentist", day(12, 29), at(14, 30))
        check("Dentist on Tuesday at 2:30 p.m.", "Dentist", day(12, 29), at(14, 30))
        check("Dentist Tuesday at 2.30.", "Dentist", day(12, 29), at(14, 30))
        check("lunch with Ann tomorrow at one", "Lunch with Ann", day(12, 28), at(13))
        check("I've got a haircut on Friday morning at ten", "Haircut", day(1, 1, 2027), at(10))
        check("Put bins out tonight", "Bins out", day(12, 27), at(19))
        check("Football tonight at eight", "Football", day(12, 27), at(20))
        check("Ring the bank at 9", "Ring the bank", day(12, 27), at(9))
        check("Ring the bank at quarter to eight", "Ring the bank", day(12, 28), at(7, 45))
        check("buy three eggs", "Buy three eggs", null, null)
        check("Train at 17:42 tomorrow", "Train", day(12, 28), at(17, 42))
        check("Drinks at 7 o'clock in the evening on Saturday", "Drinks", day(1, 2, 2027), at(19))
        check("Lunch at midday tomorrow", "Lunch", day(12, 28), at(12))
    }

    @Test
    fun days() {
        check("Mum's birthday on the third of January", "Mum's birthday", day(1, 3, 2027), null)
        check("Car service 14 January 2027 at 8am", "Car service", day(1, 14, 2027), at(8))
        check("Holiday starts June 5th", "Holiday starts", day(6, 5, 2027), null)
        check("Concert on December 30th at half past seven", "Concert", day(12, 30), at(7, 30))
        check("Choir a week on Tuesday", "Choir", day(1, 5, 2027), null)
        check("Choir Tuesday week", "Choir", day(1, 5, 2027), null)
        check("Choir next Tuesday", "Choir", day(12, 29), null)
        check("Meeting in two weeks at 11", "Meeting", day(1, 10, 2027), at(11))
        check("Rent due on the 1st", "Rent due", day(1, 1, 2027), null)
        check("Physio the day after tomorrow at noon", "Physio", day(12, 29), at(12))
        check("Party on the twenty-first of March", "Party", day(3, 21, 2027), null)
        // Said on a Wednesday, next Friday is the one in the week after.
        assertEquals(day(1, 8, 2027), Spoken.read("Choir next Friday", LocalDateTime.of(2026, 12, 30, 9, 0)).day)
        // The day itself said again is a week on.
        assertEquals(day(1, 3, 2027), Spoken.read("Mass on Sunday", now).day)
    }

    @Test
    fun howLong() {
        check("Work from nine to five tomorrow", "Work", day(12, 28), at(9), at(17))
        check("Class from 2 till 4 on Monday", "Class", day(12, 28), at(14), at(16))
        check("Meeting tomorrow from 10am to 11.30am", "Meeting", day(12, 28), at(10), at(11, 30))
        check("Meeting tomorrow from 1 to 2 pm", "Meeting", day(12, 28), at(13), at(14))
        check("Swimming tomorrow at six for an hour", "Swimming", day(12, 28), at(18), at(19))
        check("Swimming tomorrow at 6 a.m. for 45 minutes", "Swimming", day(12, 28), at(6), at(6, 45))
        assertTrue(check("Annual leave on Thursday all day", "Annual leave", day(12, 31), null).allDay)
    }

    @Test
    fun repeatsAndReminders() {
        val bins = check("Bins every Tuesday", "Bins", day(12, 29), null)
        assertEquals(Freq.WEEKLY, bins.freq)
        assertNull(bins.reminder)
        val pills = check("Take pills every day at eight in the morning", "Take pills", day(12, 28), at(8))
        assertEquals(Freq.DAILY, pills.freq)
        assertEquals(
            60,
            check("Dentist Tuesday at 3 remind me an hour before", "Dentist", day(12, 29), at(15)).reminder,
        )
        assertEquals(
            1440,
            check("Flight on Friday at 6am and remind me the day before", "Flight", day(1, 1, 2027), at(6)).reminder,
        )
        assertEquals(
            0,
            check("Remind me to ring the doctor tomorrow at nine", "Ring the doctor", day(12, 28), at(9)).reminder,
        )
    }

    @Test
    fun whatIsNotAboutWhenStays() {
        check("Add lunch at the Royal on Thursday at 1 to my diary", "Lunch at the Royal", day(12, 31), at(13))
        check("Read March of the Penguins", "Read March of the Penguins", null, null)
        check("Pay for the second instalment", "Pay for the second instalment", null, null)
        check("", "", null, null)
        check("Tuesday at four", "", day(12, 29), at(16))
    }

    @Test
    fun dictationGoesOnThePage() {
        assertEquals(
            "Went to the shop, then home.\nTired",
            Dictation.tidy("Went to the shop comma then home full stop new line tired"),
        )
        assertEquals("One.\n\nTwo", Dictation.tidy("One full stop new paragraph two"))
        assertEquals("At 3 p.m. the bus came", Dictation.tidy("At 3 p.m. the bus came"))
        assertEquals("It was cold", Dictation.join("", "it was cold", true))
        assertEquals("I went to the shop", Dictation.join("I went to", "the shop", true))
        assertEquals("It was cold. We went home", Dictation.join("It was cold", "we went home", false))
        assertEquals("It was cold. We went home", Dictation.join("It was cold. ", "we went home", true))
        assertEquals("One\nTwo", Dictation.join("One\n", "two", false))
        assertEquals("One, two", Dictation.join("One", ", two", false))
        assertEquals("As it was", Dictation.join("As it was", "  ", false))
    }
}
