// v2026.12.24
package art.kquinn.kuehealth

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WomenTest {
    private val context
        get() = RuntimeEnvironment.getApplication()

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 12, 18)

    private fun d(s: String) = LocalDate.parse(s)

    private fun p(a: String, b: String = "", source: String = "") = Period(a, a, b, source)

    /** Starts 28, 30, 27 and 29 days apart; the last began 3 December. */
    private val four =
        listOf(
            p("2026-08-11", "2026-08-15"),
            p("2026-09-08", "2026-09-12"),
            p("2026-10-08", "2026-10-13"),
            p("2026-11-04", "2026-11-08"),
            p("2026-12-03", "2026-12-07"),
        )

    @Before
    fun start() {
        Mine.init(context)
        Mine.change { Kept() }
        Mine.chooseWomen(true)
        Mine.choosePeriods(true)
    }

    @Test
    fun cyclesAreCountedFirstDayToFirstDay() {
        assertEquals(listOf(28, 30, 27, 29), Cycle.lengths(four).map { it.second })
        assertEquals(29, Cycle.usual(four))
        assertEquals(5, Cycle.usualDays(four))
        assertEquals(Next(d("2027-01-01"), d("2026-12-30"), d("2027-01-03"), true), Cycle.next(four))
        assertEquals("Day 16 of your cycle", Cycle.now(four, today))
        assertEquals("Period, day 2", Cycle.now(four, d("2026-12-04")))
        assertEquals("2 days later than usual", Cycle.now(four, d("2027-01-05")))
    }

    @Test
    fun onePeriodGoesByTwentyEightDaysAndSaysSo() {
        val n = Cycle.next(listOf(p("2026-12-03", "2026-12-07")))!!
        assertEquals(d("2026-12-31"), n.day)
        assertFalse(n.known)
        assertNull(Cycle.next(emptyList()))
        // A year's gap is never taken for a cycle.
        assertFalse(Cycle.next(listOf(p("2025-10-01"), p("2026-12-03")))!!.known)
    }

    @Test
    fun ovulationOnlyFromRegularCycles() {
        assertEquals(d("2026-12-16") to d("2026-12-22"), Cycle.ovulation(four))
        assertNull(Cycle.ovulation(four.takeLast(3)))
        assertNull(Cycle.ovulation(listOf(p("2026-08-01"), p("2026-08-24"), p("2026-10-05"), p("2026-11-04"))))
    }

    @Test
    fun startingAndFinishing() {
        var l = Cycle.started(emptyList(), d("2026-12-17"), today, "a")
        assertEquals("", l.single().end)
        assertEquals("a", Cycle.on(l, today, today)?.id)
        // Saying so again changes nothing; the day before stretches it.
        assertEquals(l, Cycle.started(l, today, today, "b"))
        assertEquals("2026-12-15", Cycle.started(l, d("2026-12-15"), today, "b").single().start)
        assertEquals(l, Cycle.started(l, d("2026-12-20"), today, "b"))
        // An older one is taken as finished, at its usual length.
        l = Cycle.started(l, d("2026-11-18"), today, "c")
        assertEquals(listOf("2026-11-18" to "2026-11-22", "2026-12-17" to ""), l.map { it.start to it.end })
        l = Cycle.finished(l, d("2026-11-24"))
        assertEquals("2026-11-24", l.first().end)
        // Left open and forgotten, it stops after its usual length.
        assertNull(Cycle.on(listOf(p("2026-11-01")), d("2026-11-20"), today))
    }

    @Test
    fun onlyUnusualCyclesAreMentioned() {
        assertNull(Cycle.worth(four))
        assertTrue(
            Cycle.worth(listOf(p("2026-08-01"), p("2026-09-12"), p("2026-10-22"), p("2026-12-02")))!!.contains(
                "over 35"
            )
        )
        assertTrue(
            Cycle.worth(listOf(p("2026-11-01", "2026-11-10"), p("2026-11-29", "2026-12-07")))!!.contains(
                "longer than 7"
            )
        )
    }

    @Test
    fun sharedPeriodsJoinWithoutDoubling() {
        val w = Women(periods = listOf(p("2026-12-03", "2026-12-07")))
        val shared =
            listOf(
                Period("shared|2026-12-04", "2026-12-04", "2026-12-08", "app"),
                Period("shared|2026-11-05", "2026-11-05", "2026-11-09", "app"),
            )
        val m = Cycle.merge(w, shared, mapOf("2026-11-05" to 3), today)
        assertEquals(listOf("2026-11-05", "2026-12-03"), m.periods.map { it.start })
        assertEquals(3, m.days["2026-11-05"]?.flow)
        assertEquals(m, Cycle.merge(m, shared, mapOf("2026-11-05" to 3), today))
        // Taken off here, it stays off.
        val off = Cycle.without(m, m.periods.first())
        assertEquals(listOf("2026-12-03"), Cycle.merge(off, shared, emptyMap(), today).periods.map { it.start })
        assertEquals(
            listOf("2026-11-05" to "2026-11-09"),
            Cycle.fromFlows(mapOf("2026-11-05" to 3, "2026-11-06" to 4, "2026-11-09" to 2, "2026-11-20" to 1), "app")
                .map { it.start to it.end },
        )
    }

    @Test
    fun pregnancyIsCountedFromTheLastPeriod() {
        val due = Cycle.due(d("2026-08-12"))
        assertEquals(d("2027-05-19"), due)
        assertEquals(18 to 2, Cycle.along(due.toString(), today))
        assertEquals("18 weeks and 2 days", Cycle.alongWords(due.toString(), today))
        assertNull(Cycle.along("2028-05-19", today))
        assertEquals("First trimester", Cycle.third(12))
        assertEquals("Second trimester", Cycle.third(13))
        assertEquals("Third trimester", Cycle.third(28))
        val k = Kept(born = "1990-01-01", women = Women("pregnancy", due = due.toString()))
        assertNull(
            Readings.bodyAge(
                k,
                Month(emptyMap(), (1L..9L).map { Day(today.minusDays(it), 5000, 3000.0) }, emptyList()),
                zone,
            )
        )
        assertTrue(Readings.pressure(138.0, 80.0, true)!!.contains("midwife"))
        assertFalse(Readings.pressure(138.0, 80.0)!!.contains("midwife"))
    }

    @Test
    fun bleedingAfterAYearIsAlwaysMentioned() {
        val w = Women("menopause", listOf(p("2025-06-01", "2025-06-05")))
        assertTrue(Cycle.reached(w, today))
        assertEquals("1 year and 6 months", Cycle.since(Cycle.last(w)!!, today))
        assertNull(Cycle.bledAfter(w))
        // Spotting counts, and so does a whole period.
        assertEquals(d("2026-12-10"), Cycle.bledAfter(Cycle.note(w, d("2026-12-10"), DayNote(1))))
        assertEquals(d("2026-12-03"), Cycle.bledAfter(w.copy(periods = w.periods + p("2026-12-03"))))
        assertFalse(Cycle.reached(Women(periods = four), today))
    }

    @Test
    fun theReminderIsTwoDaysBeforeAndCanBeOff() {
        fun ms(x: LocalDate, h: Int) = x.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        val k = Kept(women = Women(periods = four))
        val from = ms(today, 12)
        val to = ms(d("2027-01-10"), 12)
        assertEquals(listOf(ms(d("2026-12-30"), 9)), Records.nudges(k, true, true, from, to, zone).map { it.at })
        assertEquals(0, Records.nudges(k, true, true, from, to, zone, false).size)
        assertEquals(
            0,
            Records.nudges(Kept(women = k.women.copy(stage = "menopause")), true, true, from, to, zone).size,
        )
        // One period alone is a guess: no reminder from it.
        assertEquals(
            0,
            Records.nudges(Kept(women = Women(periods = four.takeLast(1))), true, true, from, to, zone).size,
        )
    }

    @Test
    fun keptCopiedAndLeftOutOfTheSummary() {
        Mine.change { Kept(women = Cycle.note(Women(periods = four), d("2026-12-04"), DayNote(4, listOf("Cramps")))) }
        assertEquals(Mine.kept, Mine.read(Mine.text()))
        Mine.init(context)
        assertEquals(5, Mine.kept.women.periods.size)
        // A copy from before women's health still opens.
        assertEquals(Women(), Mine.read("""{"born":"1970-01-01","appointments":[]}""")!!.women)
        assertTrue(Readings.doctor(Mine.kept, null, zone).contains("Last period began 3 Dec 2026"))
        assertFalse(Readings.doctor(Mine.kept, null, zone, false).contains("period"))
        assertEquals(Women(periods = four), Cycle.note(Mine.kept.women, d("2026-12-04"), DayNote()))
    }

    @Test
    fun unitsSuitTheCountryAndGoBothWays() {
        assertEquals(Triple(true, "st", false), Units.usual("GB"))
        assertEquals(Triple(true, "lb", true), Units.usual("US"))
        assertEquals(Triple(false, "kg", false), Units.usual("AU"))
        Units.chooseMiles(context, true)
        assertEquals("2.6 miles", Units.distance(4180.0))
        assertEquals("0.10 miles", Units.distance(161.0))
        Units.chooseMiles(context, false)
        assertEquals("4.2 km", Units.distance(4180.0))
        assertEquals("850 m", Units.distance(850.4))
        Units.chooseWeight(context, "st")
        val kg = Units.weightFrom(12.0, 5.0)!!
        assertEquals(78.47, kg, 0.01)
        assertEquals("12 st 5 lb", Units.weightWords(kg))
        assertEquals("12" to "5", Units.weightTyped(kg))
        assertNull(Units.weightFrom(12.0, 14.0))
        assertEquals("9 lb", Units.weightWords(4.2))
        assertEquals("12 st 5 lb", Readings.shown(Measure.WEIGHT, Point(0, kg)))
        assertEquals("", Readings.unit(Measure.WEIGHT))
        assertEquals(175.26, Units.heightFrom(5.0, 9.0)!!, 0.01)
        assertEquals("5" to "9", Units.heightTyped(175.26))
        Units.chooseWeight(context, "lb")
        assertEquals("173", Readings.shown(Measure.WEIGHT, Point(0, kg)))
        Units.chooseWeight(context, "kg")
        assertEquals("78.5", Readings.shown(Measure.WEIGHT, Point(0, kg)))
        assertEquals("78.5 kg", Units.weightWords(kg))
        Units.chooseMg(context, true)
        assertEquals("97", Units.sugarWords(5.4))
        assertEquals(5.38, Units.sugarFrom(97.0)!!, 0.01)
        Units.chooseMg(context, false)
        assertNotNull(Readings.wrong(Measure.WEIGHT, 12.0, 0.0))
    }
}
