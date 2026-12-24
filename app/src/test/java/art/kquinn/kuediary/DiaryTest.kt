// v2026.12.24
package art.kquinn.kuediary

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryTest {
    private val london = ZoneId.of("Europe/London")

    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int, z: ZoneId) =
        LocalDateTime.of(y, m, d, h, min).atZone(z).toInstant().toEpochMilli()

    @Test
    fun googleInviteInUtc() {
        val ics =
            """
            BEGIN:VCALENDAR
            PRODID:-//Google Inc//Google Calendar 70.9054//EN
            VERSION:2.0
            METHOD:REQUEST
            BEGIN:VEVENT
            DTSTART:20261224T190000Z
            DTEND:20261224T200000Z
            DTSTAMP:20261220T120000Z
            ORGANIZER;CN=Andrew Smith:mailto:andrew@example.com
            UID:abc123@google.com
            DESCRIPTION:Bring a bottle\, please\nSee you there
            LOCATION:The Star\, High Road
            SEQUENCE:0
            SUMMARY:Christmas Eve drinks
            BEGIN:VALARM
            ACTION:DISPLAY
            TRIGGER:-P0DT0H30M0S
            END:VALARM
            END:VEVENT
            END:VCALENDAR
            """
                .trimIndent()
        val r = Ics.read(ics, london)
        assertFalse(r.cancels)
        val e = r.events.single()
        assertEquals("abc123@google.com", e.uid)
        assertEquals("Christmas Eve drinks", e.title)
        assertEquals("The Star, High Road", e.place)
        assertEquals("Bring a bottle, please\nSee you there", e.notes)
        assertEquals("Andrew Smith", e.organizer)
        assertEquals(ms(2026, 12, 24, 19, 0, ZoneOffset.UTC), e.start)
        assertEquals(60 * 60_000L, e.length)
        assertEquals(30, e.reminder)
        assertFalse(e.allDay)
    }

    @Test
    fun iphoneInviteWithZoneAndFoldedLine() {
        val ics =
            "BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nBEGIN:VEVENT\r\nUID:ios-1\r\nDTSTART;TZID=Europe/London:20260715T093000\r\n" +
                "DURATION:PT45M\r\nSUMMARY:A very long title that the phone has folded onto the next \r\n line here\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        val e = Ics.read(ics, ZoneOffset.UTC).events.single()
        assertEquals(ms(2026, 7, 15, 9, 30, london), e.start)
        assertEquals(45 * 60_000L, e.length)
        assertEquals("A very long title that the phone has folded onto the next line here", e.title)
    }

    @Test
    fun outlookWindowsZoneName() {
        val ics =
            "BEGIN:VCALENDAR\nBEGIN:VEVENT\nUID:o1\nDTSTART;TZID=\"Pacific Standard Time\":20260301T080000\nDTEND;TZID=\"Pacific Standard Time\":20260301T090000\nSUMMARY:Call\nEND:VEVENT\nEND:VCALENDAR"
        val e = Ics.read(ics, london).events.single()
        assertEquals(ms(2026, 3, 1, 8, 0, ZoneId.of("America/Los_Angeles")), e.start)
    }

    @Test
    fun allDayAndCancel() {
        val ics =
            "BEGIN:VCALENDAR\nMETHOD:CANCEL\nBEGIN:VEVENT\nUID:d1\nDTSTART;VALUE=DATE:20261225\nDTEND;VALUE=DATE:20261226\nSUMMARY:Christmas\nSTATUS:CANCELLED\nEND:VEVENT\nEND:VCALENDAR"
        val r = Ics.read(ics, london)
        assertTrue(r.cancels)
        val e = r.events.single()
        assertTrue(e.allDay)
        assertEquals(Events.utcDay(LocalDate.of(2026, 12, 25)), e.start)
        assertEquals(Events.utcDay(LocalDate.of(2026, 12, 26)), e.end)
    }

    @Test
    fun weeklyRepeatWithCountAndSkip() {
        val first = ms(2026, 1, 5, 18, 0, london)
        val skip = ms(2026, 1, 12, 18, 0, london)
        val e = Event("w", "Football", first, first + 3_600_000L, freq = Freq.WEEKLY, count = 4, skips = setOf(skip))
        val got = Events.between(listOf(e), first, ms(2026, 12, 31, 0, 0, london), london).map { it.start }
        assertEquals(listOf(first, ms(2026, 1, 19, 18, 0, london), ms(2026, 1, 26, 18, 0, london)), got)
    }

    @Test
    fun repeatKeepsTheClockTimeOverTheClockChange() {
        val first = ms(2026, 3, 22, 9, 0, london)
        val e = Event("d", "Walk", first, first + 1_800_000L, freq = Freq.WEEKLY)
        val next = Events.between(listOf(e), first + 1_800_001L, ms(2026, 4, 1, 0, 0, london), london).first().start
        assertEquals(ms(2026, 3, 29, 9, 0, london), next)
    }

    @Test
    fun allDayShowsOnItsDaysOnly() {
        val e =
            Event(
                "a",
                "Holiday",
                Events.utcDay(LocalDate.of(2026, 8, 3)),
                Events.utcDay(LocalDate.of(2026, 8, 6)),
                allDay = true,
            )
        assertTrue(Events.on(listOf(e), LocalDate.of(2026, 8, 5), london).isNotEmpty())
        assertTrue(Events.on(listOf(e), LocalDate.of(2026, 8, 6), london).isEmpty())
        assertTrue(Events.on(listOf(e), LocalDate.of(2026, 8, 2), london).isEmpty())
    }

    @Test
    fun writeThenReadGivesTheSame() {
        val e =
            Event(
                "r1",
                "Dentist; check-up, 6 months",
                ms(2026, 2, 3, 14, 15, london),
                ms(2026, 2, 3, 15, 0, london),
                place = "High St",
                notes = "Line one\nLine two",
                freq = Freq.MONTHLY,
                interval = 6,
                reminder = 60,
                updated = 1_000L,
            )
        val day =
            Event(
                "r2",
                "Birthday",
                Events.utcDay(LocalDate.of(2026, 5, 1)),
                Events.utcDay(LocalDate.of(2026, 5, 2)),
                allDay = true,
                freq = Freq.YEARLY,
            )
        val back = Ics.read(Ics.write(listOf(e, day)), london).events.associateBy { it.uid }
        val a = back.getValue("r1")
        assertEquals(e.title, a.title)
        assertEquals(e.start, a.start)
        assertEquals(e.end, a.end)
        assertEquals(e.notes, a.notes)
        assertEquals(Freq.MONTHLY, a.freq)
        assertEquals(6, a.interval)
        assertEquals(60, a.reminder)
        val b = back.getValue("r2")
        assertTrue(b.allDay)
        assertEquals(day.start, b.start)
        assertEquals(Freq.YEARLY, b.freq)
    }

    @Test
    fun laterInviteReplacesEarlierAndCancelRemoves() {
        val old = Event("u", "Meeting", 0, 1, sequence = 0, reminder = 15)
        val (one, said) = Events.merge(emptyMap(), old)
        assertEquals("added", said)
        val (two, said2) = Events.merge(one, old.copy(title = "Meeting moved", sequence = 1, reminder = -1))
        assertEquals("updated", said2)
        assertEquals("Meeting moved", two.getValue("u").title)
        assertEquals(15, two.getValue("u").reminder)
        val (_, said3) = Events.merge(two, old.copy(title = "Stale", sequence = 0))
        assertEquals("already up to date", said3)
        val (four, said4) = Events.merge(two, old, cancel = true)
        assertEquals("taken off", said4)
        assertTrue(four.getValue("u").deleted)
    }

    private fun birthday(uid: String, year: Int, title: String = "Timmy Wright's birthday") =
        Event(
            uid,
            title,
            Events.utcDay(LocalDate.of(year, 1, 15)),
            Events.utcDay(LocalDate.of(year, 1, 16)),
            allDay = true,
            freq = Freq.YEARLY,
            organizer = "me@example.com",
        )

    private fun mapOfEvents(vararg e: Event) = e.associateBy { it.uid }

    @Test
    fun birthdayKeptTwiceShowsOnce() {
        val day = LocalDate.of(2027, 1, 15)
        for (other in
            listOf(birthday("b", 2015), birthday("b", 2020), birthday("b", 2020, "Timmy Wright\u2019s  Birthday"))) {
            val have = mapOfEvents(birthday("a", 2015).copy(reminder = 60), other.copy(notes = "Card"))
            assertEquals(2, Events.on(have.values, day, london).size)
            val tidied = Events.tidy(have, 5L)
            val left = Events.on(tidied.values, day, london).single().event
            assertEquals("a", left.uid)
            assertEquals(60, left.reminder)
            assertEquals("Card", left.notes)
            assertTrue(tidied.getValue("b").deleted)
            assertEquals(tidied, Events.tidy(tidied, 9L))
        }
    }

    @Test
    fun differentEntriesAreLeftAlone() {
        val start = ms(2027, 1, 14, 14, 15, london)
        val physio = Event("p", "Physio", start, start + 3_600_000L, place = "No 3")
        val later = physio.copy(uid = "q", start = start + 7_200_000L, end = start + 10_800_000L)
        val elsewhere = physio.copy(uid = "r", place = "No 9")
        val have = mapOfEvents(physio, later, elsewhere, birthday("a", 2015), birthday("c", 2015, "Tom's birthday"))
        assertEquals(have, Events.tidy(have, 5L))
    }

    @Test
    fun aTimeStaysOffOnlyWhereNeitherShowedIt() {
        val d = { y: Int -> Events.utcDay(LocalDate.of(y, 1, 15)) }
        val a = birthday("a", 2015).copy(skips = setOf(d(2017), d(2026), d(2027)))
        val b = birthday("b", 2020).copy(skips = setOf(d(2027)))
        assertEquals(setOf(d(2017), d(2027)), Events.tidy(mapOfEvents(a, b), 5L).getValue("a").skips)
    }

    /** The days swiped through: those something starts on, in order, each once, and the ones asked for. */
    @Test
    fun daysToSwipeThrough() {
        val z = ZoneId.of("Europe/London")
        val d = LocalDate.of(2026, 12, 25)
        fun at(x: LocalDate, h: Int) = x.atTime(h, 0).atZone(z).toInstant().toEpochMilli()
        val list =
            listOf(
                Event(
                    "a",
                    "Christmas Day",
                    Events.utcDay(d),
                    Events.utcDay(d.plusDays(1)),
                    allDay = true,
                    freq = Freq.YEARLY,
                ),
                Event("b", "Away", Events.utcDay(d.plusDays(3)), Events.utcDay(d.plusDays(6)), allDay = true),
                Event("c", "Lunch", at(d, 13), at(d, 15)),
                Event("e", "Late", at(d.plusDays(8), 23), at(d.plusDays(9), 1)),
            )
        assertEquals(
            listOf(d.minusDays(2), d, d.plusDays(3), d.plusDays(8)),
            Events.stops(list, d.minusDays(30), d.plusDays(30), setOf(d.minusDays(2), d), z),
        )
        assertEquals(2, Events.stops(list, d, d.plusDays(365), emptySet(), z).count { it.dayOfYear == d.dayOfYear })
        assertEquals("Tomorrow", Say.off(d.plusDays(1), d))
        assertEquals("In 3 days", Say.off(d.plusDays(3), d))
        assertEquals("", Say.off(d.minusDays(4), d))
    }
}
