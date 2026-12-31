// v2026.12.31
package art.kquinn.kuediary

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Repeats on chosen days, tasks, time zones, notices, what comes round, free times, letters, holidays and the light. */
class FullTest {
    private val london = ZoneId.of("Europe/London")
    private val was = TimeZone.getDefault()

    /** The phone is in London, wherever the computer testing it is. */
    @Before fun inLondon() = TimeZone.setDefault(TimeZone.getTimeZone(london))

    @After fun andBack() = TimeZone.setDefault(was)

    private fun ms(d: LocalDateTime, z: ZoneId = london) = d.atZone(z).toInstant().toEpochMilli()

    private fun day(s: String) = LocalDate.parse(s)

    private fun at(s: String) = LocalDateTime.parse(s)

    private fun timed(uid: String, title: String, s: String, minutes: Int = 60, change: (Event) -> Event = { it }) =
        change(Event(uid, title, ms(at(s)), ms(at(s)) + minutes * 60_000L))

    private fun whole(uid: String, title: String, d: String, days: Long = 1) =
        Event(uid, title, Events.utcDay(day(d)), Events.utcDay(day(d).plusDays(days)), allDay = true)

    private fun days(e: Event, from: String, to: String) =
        Events.between(listOf(e), ms(day(from).atStartOfDay()), ms(day(to).atStartOfDay()), london)
            .map { Events.dayOf(it, london).toString() }

    @Test
    fun weekdaysOnly() {
        // Wednesday 30 December 2026.
        val e = timed("a", "Pills", "2026-12-30T08:00") { it.copy(freq = Freq.WEEKLY, days = setOf(1, 2, 3, 4, 5)) }
        assertEquals(
            listOf("2026-12-30", "2026-12-31", "2027-01-01", "2027-01-04", "2027-01-05"),
            days(e, "2026-12-28", "2027-01-06"),
        )
        // Counted, they stop after that many times and not that many weeks.
        assertEquals(3, days(e.copy(count = 3), "2026-12-28", "2027-03-01").size)
        // Every other week, still from the week it began in.
        val two = e.copy(days = setOf(1, 5), interval = 2)
        assertEquals(listOf("2027-01-01", "2027-01-11", "2027-01-15"), days(two, "2026-12-28", "2027-01-20"))
    }

    @Test
    fun aWeekdayOfTheMonth() {
        val e = timed("a", "Club", "2027-01-12T19:00") { it.copy(freq = Freq.MONTHLY, week = 2) }
        assertEquals(listOf("2027-01-12", "2027-02-09", "2027-03-09", "2027-04-13"), days(e, "2027-01-01", "2027-05-01"))
        val last = timed("b", "Payday", "2027-01-29T09:00") { it.copy(freq = Freq.MONTHLY, week = -1) }
        assertEquals(listOf("2027-01-29", "2027-02-26", "2027-03-26"), days(last, "2027-01-01", "2027-04-01"))
    }

    @Test
    fun askedAboutLongAfterItBegan() {
        // The way straight to the times asked about gives the same ones as counting from the first.
        for (f in listOf(Freq.DAILY, Freq.WEEKLY, Freq.MONTHLY, Freq.YEARLY)) for (n in 1..3) {
            val e = timed("a", "x", "2015-01-31T09:00") { it.copy(freq = f, interval = n) }
            val from = ms(at("2026-06-01T00:00"))
            val all = Events.starts(e, london).takeWhile { it < from + 900L * 86_400_000 }.filter { it >= from }.toList()
            val some = Events.starts(e, london, from).takeWhile { it < from + 900L * 86_400_000 }.filter { it >= from }.toList()
            assertEquals("$f $n", all, some)
        }
    }

    @Test
    fun nineStaysNineInItsOwnZone() {
        val york = ZoneId.of("America/New_York")
        // New York changes its clocks on 14 March 2027, two weeks before London.
        val e =
            Event("a", "Call", ms(at("2027-03-08T09:00"), york), ms(at("2027-03-08T10:00"), york))
                .copy(freq = Freq.WEEKLY, zone = "America/New_York")
        val hours =
            Events.starts(e, london).take(4).map { Instant.ofEpochMilli(it).atZone(london).hour }.toList()
        assertEquals(listOf(14, 13, 13, 14), hours)
    }

    @Test
    fun oneTimeOrTheRestChanged() {
        val e = timed("a", "Gym", "2027-01-04T18:00") { it.copy(freq = Freq.WEEKLY, count = 10) }
        val third = ms(at("2027-01-18T18:00"))
        val (before, rest) = Events.split(e, third, "b", london)
        assertEquals(listOf("2027-01-04", "2027-01-11"), days(before!!, "2027-01-01", "2027-06-01"))
        assertEquals(8, days(rest, "2027-01-01", "2027-06-01").size)
        assertNull(Events.split(e, e.start, "b", london).first)
        val one = Events.alone(e, third, "c")
        assertFalse(one.repeats)
        assertEquals(third, one.start)
    }

    @Test
    fun lateTasks() {
        val today = day("2026-12-30")
        val bins = whole("a", "Bins", "2026-12-01").copy(task = true, freq = Freq.WEEKLY)
        // Every Tuesday: yesterday's is late, last week's no longer matters.
        assertEquals(listOf(day("2026-12-29")), Events.overdue(listOf(bins), today, london).map { Events.dayOf(it, london) })
        val done = bins.copy(done = setOf(Events.utcDay(day("2026-12-29"))))
        assertTrue(Events.overdue(listOf(done), today, london).isEmpty())
        // For some time: never late, and on no day.
        val some = Event("b", "Shed", 0L, 0L, allDay = true, task = true)
        assertTrue(some.someday)
        assertTrue(Events.overdue(listOf(some), today, london).isEmpty())
        assertTrue(Events.on(listOf(some), day("1970-01-01"), london).isEmpty())
    }

    @Test
    fun besideEachOther() {
        val list =
            Events.on(
                listOf(
                    timed("a", "A", "2027-01-04T09:00", 120),
                    timed("b", "B", "2027-01-04T10:00", 60),
                    timed("c", "C", "2027-01-04T11:00", 60),
                    timed("d", "D", "2027-01-04T15:00", 60),
                ),
                day("2027-01-04"),
                london,
            )
        val s = Events.beside(list).associateBy { it.occurrence.event.uid }
        assertEquals(0 to 2, s["a"]!!.column to s["a"]!!.columns)
        assertEquals(1 to 2, s["b"]!!.column to s["b"]!!.columns)
        // The others are over when it starts, so it has the whole width.
        assertEquals(0 to 1, s["c"]!!.column to s["c"]!!.columns)
        assertEquals(0 to 1, s["d"]!!.column to s["d"]!!.columns)
        val hits = Events.clashes(list, ms(at("2027-01-04T10:30")), ms(at("2027-01-04T10:45")))
        assertEquals(listOf("A", "B"), hits.map { it.event.title })
    }

    @Test
    fun everythingGoesOutToAFileAndBack() {
        val e =
            timed("a", "Choir, Christmas", "2026-12-07T19:30", 90) {
                it.copy(
                    freq = Freq.WEEKLY,
                    days = setOf(1, 4),
                    skips = setOf(ms(at("2026-12-10T19:30"))),
                    reminder = 10,
                    also = listOf(60, 1440),
                    book = "choir",
                    colour = 4,
                    zone = "",
                    guests = listOf("Maura Kelly <maura@example.com>"),
                    link = "https://meet.google.com/abc-defg-hij",
                    travel = 20,
                    ready = 15,
                    bring = listOf("Folder", "Water, still"),
                    counting = true,
                    place = "St Mary's",
                    updated = ms(at("2026-12-01T00:00")),
                )
            }
        val back = Ics.read(Ics.write(listOf(e)), london).events.single()
        assertEquals(e, back)
        val task = whole("t", "Tax", "2027-01-31").copy(task = true, done = setOf(Events.utcDay(day("2027-01-31"))), reminder = 1440, updated = 1_000L)
        assertEquals(task, Ics.read(Ics.write(listOf(task)), london).events.single())
        val some = Event("s", "Shed", 0L, 0L, allDay = true, task = true, updated = 1_000L)
        assertTrue(Ics.read(Ics.write(listOf(some)), london).events.single().someday)
        // Sent to someone else, it says who is asked and nothing private.
        val sent = Ics.write(listOf(e), "REQUEST", from = "me@example.com").replace("\r\n ", "")
        assertTrue("ATTENDEE;CN=\"Maura Kelly\"" in sent && "mailto:maura@example.com" in sent)
        assertTrue("ORGANIZER:mailto:me@example.com" in sent)
        assertFalse("X-KUE" in sent)
        assertTrue("BYDAY=MO,TH" in sent)
    }

    @Test
    fun theClocksAreTold() {
        val e = timed("a", "x", "2027-01-04T18:00") { it.copy(freq = Freq.WEEKLY, zone = "Europe/London") }
        val out = Ics.write(listOf(e), now = ms(at("2027-01-01T00:00")))
        assertTrue(out, "DTSTART;TZID=Europe/London:20270104T180000" in out)
        assertTrue(out, "DTSTART:20270328T010000" in out)
        assertTrue(out, "RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU" in out)
        assertTrue(out, "RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=-1SU" in out)
        assertTrue(out, "TZOFFSETFROM:+0000\r\nTZOFFSETTO:+0100" in out)
    }

    @Test
    fun oneTimeChangedInAFile() {
        val ics =
            """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:w1
            DTSTART;TZID=Europe/London:20270104T100000
            DTEND;TZID=Europe/London:20270104T110000
            RRULE:FREQ=WEEKLY;BYDAY=MO
            SUMMARY:Standup
            END:VEVENT
            BEGIN:VEVENT
            UID:w1
            RECURRENCE-ID;TZID=Europe/London:20270111T100000
            DTSTART;TZID=Europe/London:20270112T140000
            DTEND;TZID=Europe/London:20270112T150000
            SUMMARY:Standup
            END:VEVENT
            END:VCALENDAR
            """
                .trimIndent()
        val got = Ics.read(ics, london).events
        assertEquals(2, got.map { it.uid }.distinct().size)
        val all = Events.between(got, ms(at("2027-01-01T00:00")), ms(at("2027-01-20T00:00")), london)
        assertEquals(listOf("2027-01-04", "2027-01-12", "2027-01-18"), all.map { Events.dayOf(it, london).toString() })
    }

    @Test
    fun noticesInOrder() {
        val e =
            timed("a", "Dentist", "2027-01-05T14:00", 30) {
                it.copy(reminder = 60, also = listOf(1440), travel = 20, ready = 15, place = "High Street", bring = listOf("Card"))
            }
        val birthday = whole("b", "Mum", "2027-01-05").copy(reminder = 0, freq = Freq.YEARLY, since = 1939)
        val from = ms(at("2027-01-04T00:00"))
        val to = ms(at("2027-01-06T00:00"))
        val got = Notices.plan(listOf(e, birthday), from, to, Notices.Wants(sooner = 5, morning = 7), london)
        assertEquals(
            listOf(
                "2027-01-04T07:00 MORNING",
                "2027-01-04T14:00 ENTRY",
                "2027-01-05T07:00 MORNING",
                "2027-01-05T09:00 ENTRY",
                "2027-01-05T13:00 ENTRY",
                "2027-01-05T13:20 READY",
                "2027-01-05T13:35 LEAVE",
            ),
            got.map { Instant.ofEpochMilli(it.at).atZone(london).toLocalDateTime().toString() + " " + it.kind },
        )
        val go = Notices.words(got.last(), listOf(e), london)
        assertEquals("Time to go: Dentist", go.first)
        assertTrue(go.second, "Take: Card" in go.second && "High Street" in go.second)
        // Nothing for one turned down, from a quiet diary, or ticked.
        assertTrue(Notices.plan(listOf(e.copy(answer = "no")), from, to, Notices.Wants(), london).isEmpty())
        assertTrue(Notices.plan(listOf(e.copy(book = "x")), from, to, Notices.Wants(quiet = setOf("x")), london).isEmpty())
        assertTrue(Notices.plan(listOf(e.copy(task = true, done = setOf(e.start))), from, to, Notices.Wants(), london).isEmpty())
    }

    @Test
    fun aLateTaskIsSaidTheMorningAfter() {
        val t = whole("a", "Tax", "2027-01-04").copy(task = true)
        val got = Notices.plan(listOf(t), ms(at("2027-01-04T10:00")), ms(at("2027-01-20T00:00")), Notices.Wants(), london)
        assertEquals(
            listOf("2027-01-05T09:00", "2027-01-11T09:00", "2027-01-18T09:00"),
            got.filter { it.kind == Kind.OVERDUE }.map { Instant.ofEpochMilli(it.at).atZone(london).toLocalDateTime().toString() },
        )
    }

    @Test
    fun whatComesRound() {
        val today = day("2026-12-30")
        val hair = listOf("2026-07-02", "2026-08-06", "2026-09-08", "2026-10-15", "2026-11-19").mapIndexed { i, d -> timed("h$i", if (i == 2) "Barber" else "Haircut", d + "T10:00") }
        val maura = listOf("2026-05-02", "2026-07-30", "2026-10-01").mapIndexed { i, d -> timed("m$i", listOf("Lunch with Maura", "Coffee with Maura", "Cinema with Maura")[i], d + "T13:00") }
        val once = timed("o", "Funeral", "2026-11-02T11:00")
        val got = Rhythms.find(hair + maura + once, today, london)
        assertEquals(listOf("Haircut", "Maura"), got.sortedBy { it.name }.map { it.name })
        val h = got.first { it.name == "Haircut" }
        assertEquals(35, h.every)
        assertEquals("Usually every 5 weeks. Last was 6 weeks ago.", Rhythms.say(h, today))
        // Already in the diary to come, set to repeat, or long given up: nothing to say.
        assertTrue(Rhythms.find(hair + timed("n", "Haircut", "2027-01-05T10:00"), today, london).isEmpty())
        assertTrue(Rhythms.find(hair + timed("r", "Haircut", "2026-01-05T10:00") { it.copy(freq = Freq.MONTHLY) }, today, london).isEmpty())
        assertTrue(Rhythms.find(hair, day("2027-09-30"), london).isEmpty())
        val (was, times) = Rhythms.before(hair, "Barbers", ms(at("2026-12-30T00:00")))!!
        assertEquals("h4" to 5, was.uid to times)
    }

    @Test
    fun spans() {
        assertEquals(
            listOf("a day", "3 days", "a week", "2 weeks", "7 weeks", "2 months", "a year", "2 years"),
            listOf(1, 3, 7, 14, 49, 61, 365, 731).map { Rhythms.span(it) },
        )
        assertEquals(listOf("1 sleep", "5 sleeps", "4 weekends", "120 days"), listOf(1L, 5L, 25L, 120L).map { Views.count(day("2026-12-30"), day("2026-12-30").plusDays(it)) })
    }

    @Test
    fun freeTimes() {
        val busy =
            listOf(
                timed("a", "A", "2027-01-04T10:00", 60),
                timed("b", "B", "2027-01-04T13:00", 90) { it.copy(travel = 30) },
                timed("c", "C", "2027-01-04T15:00", 60) { it.copy(free = true) },
            )
        val got = Gaps.on(busy, day("2027-01-04"), 60, at("2027-01-04T08:12"), zone = london)
        assertEquals(
            listOf("09:00-10:00", "11:00-12:30", "15:00-20:00"),
            got.map { (a, b) -> a.toLocalTime().toString() + "-" + b.toLocalTime() },
        )
        assertEquals("I'm free:\nMon 4 Jan, 09:00 to 10:00 or 11:00 to 12:30", Finding.words(listOf(day("2027-01-04") to got.take(2))))
        assertEquals(at("2027-01-04T09:15"), Gaps.first(busy, 30, at("2027-01-04T09:03"), 1, london).single())
        val full = (0..6).map { timed("f$it", "F$it", "2027-01-06T%02d:00".format(9 + it)) }
        assertEquals(day("2027-01-07"), Gaps.clearer(full, day("2027-01-06"), day("2027-01-04"), london))
        assertNull(Gaps.clearer(busy, day("2027-01-04"), day("2027-01-04"), london))
    }

    @Test
    fun outOfALetter() {
        val now = at("2026-12-30T12:00")
        val nhs =
            Gleaned.read(
                "Dear Mr Quinn,\n\n29/12/2026\n\nYour appointment with the eye clinic is on Tuesday 19 January 2027 at 2.30pm.\n\nBelfast City Hospital\n51 Lisburn Road\nBelfast\nBT9 7AB\n\nPlease bring your glasses.",
                now,
            )
        assertEquals(day("2027-01-19"), nhs.day)
        assertEquals(LocalTime.of(14, 30), nhs.start)
        assertTrue(nhs.place, nhs.place.startsWith("Belfast City Hospital") && nhs.place.endsWith("BT9 7AB"))
        assertTrue("glasses" in nhs.notes)
        val text = Gleaned.read("Hi, are you still ok for dinner on Friday at 7:30pm? Table at Balloo House", now)
        assertEquals(day("2027-01-01"), text.day)
        assertEquals(LocalTime.of(19, 30), text.start)
        val mail =
            Gleaned.read(
                "Subject: Project review\nWhen: Thu 14 Jan 2027 10:00 - 11:30\nJoin: https://us02web.zoom.us/j/8123456789?pwd=abc\n",
                now,
            )
        assertEquals("Project review", mail.title)
        assertEquals(LocalTime.of(11, 30), mail.end)
        assertEquals("https://us02web.zoom.us/j/8123456789?pwd=abc", mail.link)
        val hair = Gleaned.read("Your haircut is booked for 14 Jan at 10.15am\nCutting Edge, 4 Main Street, Bangor BT20 4AG", now)
        assertEquals("Haircut", hair.title)
        assertEquals("Cutting Edge, 4 Main Street, Bangor BT20 4AG", hair.place)
        assertEquals(LocalTime.of(10, 15), hair.start)
        val plain = Gleaned.read("MOT due 03/02/27, 9am, Kwik Fit", now)
        assertEquals(day("2027-02-03"), plain.day)
        assertEquals(LocalTime.of(9, 0), plain.start)
        assertEquals("MOT due, Kwik Fit", plain.title)
        assertNull(Gleaned.read("Thanks for the present!", now).day)
    }

    @Test
    fun videoCalls() {
        assertEquals("Google Meet" to "https://meet.google.com/abc-defg-hij", Links.video("Join: https://meet.google.com/abc-defg-hij."))
        assertEquals("Teams", Links.video("x", "<https://teams.microsoft.com/l/meetup-join/19%3a>")!!.first)
        assertNull(Links.video("https://example.com/zoom"))
    }

    @Test
    fun whatItIsAbout() {
        for ((title, id) in
            mapOf(
                "Dentist" to "dentist",
                "Mum's birthday" to "birthday",
                "Car MOT" to "car",
                "Football with the lads" to "football",
                "Flight to Rome" to "flight",
                "Dinner at Maura's" to "meal",
                "Lunch meeting" to "meal",
                "Bins out" to "bins",
            )) assertEquals(title, id, Pictures.of(title)?.id)
        // Only whole words: a carpet is not a car.
        assertNull(Pictures.of("Carpets fitted"))
        assertEquals(Pictures.ALL.size, Pictures.ALL.map { it.id }.distinct().size)
    }

    @Test
    fun bankHolidays() {
        fun of(p: String, y: Int) = Holidays.of(p, y).map { it.first.toString() }
        // From gov.uk's own lists.
        assertEquals(
            listOf("2027-01-01", "2027-03-26", "2027-03-29", "2027-05-03", "2027-05-31", "2027-08-30", "2027-12-25", "2027-12-26", "2027-12-27", "2027-12-28"),
            of("england", 2027),
        )
        assertTrue(listOf("2026-03-17", "2026-07-13", "2026-12-28").all { it in of("ni", 2026) })
        assertTrue(listOf("2026-01-02", "2026-08-03", "2026-11-30", "2027-01-04").all { it in of("scotland", 2026) + of("scotland", 2027) })
        assertTrue(listOf("2026-02-02", "2026-06-01", "2026-10-26", "2027-02-01").all { it in of("ireland", 2026) + of("ireland", 2027) })
        assertTrue(listOf("2026-01-19", "2026-07-03", "2026-11-26").all { it in of("us", 2026) })
        assertEquals("Easter Monday", Holidays.on("england", day("2027-03-29")))
        assertEquals("Mother's Day", Holidays.kept("england", day("2027-03-07")))
        assertEquals("Clocks go forward an hour", Holidays.clocks(day("2027-03-28"), london))
        assertEquals("Clocks go back an hour", Holidays.clocks(day("2026-10-25"), london))
        assertNull(Holidays.clocks(day("2026-12-30"), london))
        assertEquals("england", Holidays.near("Europe/London"))
    }

    @Test
    fun theSunComesUp() {
        // London, from the almanac: 21 June 2027 04:43 to 21:21, 21 December 08:04 to 15:53.
        fun near(want: String, got: LocalTime) =
            assertTrue("$want $got", Math.abs(LocalTime.parse(want).toSecondOfDay() - got.toSecondOfDay()) <= 180)
        val june = Daylight.rises(day("2027-06-21"), 51.51, -0.13, london)!!
        near("04:43", june.first)
        near("21:21", june.second)
        val december = Daylight.rises(day("2027-12-21"), 51.51, -0.13, london)!!
        near("08:04", december.first)
        near("15:53", december.second)
        // Midsummer in Tromsø has no night.
        assertNull(Daylight.rises(day("2027-06-21"), 69.65, 18.96, ZoneId.of("Europe/Oslo")))
        assertEquals(0f, Daylight.light(-20.0))
        assertEquals(1f, Daylight.light(30.0))
    }

    @Test
    fun soonerForSlowGoers() {
        assertEquals(0, Away.slack(listOf(20, 20)))
        assertEquals(8, Away.slack(listOf(2, 8, 30)))
        assertEquals(30, Away.slack(listOf(50, 60, 55)))
    }

    @Test
    fun found() {
        val now = ms(at("2026-12-30T12:00"))
        val list =
            listOf(
                timed("a", "Dentist", "2026-06-02T10:00") { it.copy(place = "High Street") },
                timed("b", "Dentist", "2027-02-02T10:00"),
                timed("c", "Choir", "2026-01-05T19:00") { it.copy(freq = Freq.WEEKLY, notes = "High church") },
                timed("d", "Letter", "2028-01-01T10:00") { it.copy(sealed = true, notes = "secret") },
            )
        assertEquals(listOf("b", "a"), Finding.look(list, "dent", now).map { it.event.uid })
        assertEquals(listOf("c", "a"), Finding.look(list, "high", now).map { it.event.uid })
        assertTrue(Finding.look(list, "secret", now).isEmpty())
    }

    @Test
    fun weekNumbers() {
        // Read with Monday as the start of the week.
        assertEquals(DayOfWeek.MONDAY, Ways.weekStart)
        assertEquals(53, Views.number(day("2026-12-30")))
        assertEquals(53, Views.number(day("2027-01-03")))
        assertEquals(1, Views.number(day("2027-01-04")))
    }

    @Test
    fun codes() {
        val out = File("build/codes").apply { mkdirs() }
        // Every size it can be; tools outside read these back (see the README).
        for (n in listOf(5, 40, 120, 300, 600, 880)) {
            val text = "BEGIN:VEVENT " + "abc é 123 ".repeat(100).take(n)
            val qr = Qr.of(text)
            assertNotNull("$n", qr)
            // The three corners are where a camera looks first.
            assertTrue(qr!![0, 0] && qr[qr.size - 1, 0] && qr[0, qr.size - 1] && !qr[1, 1])
            File(out, "$n.txt").writeText(text + "\n--\n" + (0 until qr.size).joinToString("\n") { y -> (0 until qr.size).joinToString("") { x -> if (qr[x, y]) "1" else "0" } })
        }
        assertNull(Qr.of("x".repeat(2_000)))
    }
}
