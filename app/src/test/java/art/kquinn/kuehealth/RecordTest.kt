// v2026.12.24
package art.kquinn.kuehealth

import android.app.NotificationManager
import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecordTest {
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 18)
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private fun ms(h: Int, m: Int = 0, d: LocalDate = day) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private val pill = Medicine("a", "Test tablet", "1 tablet", listOf("08:00", "20:00"))

    @Before
    fun start() {
        Mine.init(context)
        Units.country = "GB"
        Units.chooseWeight(context, "kg")
        Units.chooseMiles(context, false)
        Units.chooseMg(context, false)
        Mine.change { Kept() }
    }

    @Test
    fun medicineRemindersComeAtTheirTimes() {
        val k = Kept(medicines = listOf(pill))
        val all = Records.nudges(k, true, true, ms(7), ms(23), zone)
        assertEquals(listOf(ms(8), ms(20)), all.map { it.at })
        assertEquals("1 tablet · 8:00 am", all.first().body)
        // Taken early, stopped, or switched off: no reminder.
        assertEquals(1, Records.nudges(k.copy(taken = listOf("a|$day|08:00")), true, true, ms(7), ms(23), zone).size)
        assertEquals(
            0,
            Records.nudges(Kept(medicines = listOf(pill.copy(stopped = true))), true, true, ms(7), ms(23), zone).size,
        )
        assertEquals(0, Records.nudges(k, false, true, ms(7), ms(23), zone).size)
    }

    @Test
    fun appointmentsRemindTheEveningBeforeAndTwoHoursBefore() {
        val k = Kept(appointments = listOf(Appointment("v", "Blood test", "2026-12-19T09:30", "The surgery")))
        val all = Records.nudges(k, true, true, ms(12), ms(23, 0, day.plusDays(1)), zone)
        assertEquals(listOf(ms(18), ms(7, 30, day.plusDays(1))), all.map { it.at })
        assertEquals("Tomorrow: Blood test", all[0].title)
        assertEquals("Tomorrow, 9:30 am", Records.whenIs("2026-12-19T09:30", day))
    }

    @Test
    fun bedTimePastMidnight() =
        assertEquals(
            listOf(ms(23, 45)),
            Records.nudges(Kept(bed = "00:30"), true, true, ms(12), ms(23, 59), zone).map { it.at },
        )

    @Test
    fun aReminderShowsOnceAndIsAnswered() {
        val manager = context.getSystemService(NotificationManager::class.java)
        Mine.change { it.copy(medicines = listOf(pill)) }
        context.getSharedPreferences("nudges", Context.MODE_PRIVATE).edit().putLong("shownTo", ms(7, 59)).commit()
        Nudges.show(context, ms(8))
        Nudges.show(context, ms(8, 1))
        val n = shadowOf(manager).allNotifications.single()
        assertEquals(listOf("Taken", "In 30 minutes"), n.actions.map { it.title.toString() })
        assertEquals(MainActivity::class.java.name, shadowOf(n.contentIntent).savedIntent.component!!.className)
        // Locked, it says only that it is a reminder.
        assertEquals("KueHealth reminder", n.publicVersion.extras.getString("android.title"))
        NudgeReceiver().onReceive(context, shadowOf(n.actions[0].actionIntent).savedIntent)
        assertTrue("a|$day|08:00" in Mine.kept.taken)
        assertEquals(0, shadowOf(manager).size())
    }

    @Test
    fun inThirtyMinutesComesBack() {
        val key = "a|$day|08:00"
        val k = Kept(medicines = listOf(pill), later = listOf(ms(8, 35).toString() + "|" + key))
        assertEquals(listOf(ms(8, 35)), Records.nudges(k, true, true, ms(8, 10), ms(12), zone).map { it.at })
        assertEquals(0, Records.nudges(k.copy(taken = listOf(key)), true, true, ms(8, 10), ms(12), zone).size)
    }

    @Test
    fun resultsAgainstTheirOwnRange() {
        val r = TestResult("1", "Cholesterol", 5.6, "mmol/L", null, 5.0, "2026-12-01")
        assertEquals("Above the range", Records.against(r))
        assertEquals("under 5", Records.range(r))
        assertEquals("In range", Records.against(r.copy(value = 4.8)))
        assertEquals("No range given", Records.against(r.copy(high = null)))
        assertEquals(
            2,
            Records.byTest(
                    listOf(
                        r,
                        r.copy(id = "2", name = "cholesterol ", day = "2026-06-01"),
                        r.copy(id = "3", name = "PSA"),
                    )
                )
                .size,
        )
    }

    @Test
    fun whatWasAddedSurvives() {
        Mine.change {
            it.copy(born = "1970-05-01", medicines = listOf(pill), results = listOf(TestResult("1", "PSA", 1.2)))
        }
        Mine.add(Measure.PRESSURE, 128.0, 82.0)
        val before = Mine.kept
        Mine.init(context)
        assertEquals(before, Mine.kept)
        // A copy from an older KueHealth with parts missing still opens; something else doesn't.
        assertEquals("1970-05-01", Mine.read("{\"born\":\"1970-05-01\",\"appointments\":[]}")!!.born)
        assertNull(Mine.read("not a copy"))
    }

    @Test
    fun readingsAddUpByTheDay() {
        val e =
            listOf(
                Entry("1", "WATER", ms(9), 300.0),
                Entry("2", "WATER", ms(15), 500.0),
                Entry("3", "WATER", ms(9, 0, day.minusDays(1)), 200.0),
            )
        assertEquals(listOf(200.0, 800.0), Readings.all(Measure.WATER, null, e, zone).map { it.a })
        assertEquals("128/82", Readings.shown(Measure.PRESSURE, Point(0, 128.0, 82.0)))
        assertEquals("Calm", Readings.shown(Measure.MOOD, Point(0, 4.0)))
    }

    @Test
    fun typedReadingsAreChecked() {
        assertNull(Readings.wrong(Measure.PRESSURE, 128.0, 82.0))
        assertNotNull(Readings.wrong(Measure.PRESSURE, 82.0, 128.0))
        assertNotNull(Readings.wrong(Measure.WEIGHT, 1200.0, null))
        assertEquals(6.4, Records.typed("6,4")!!, 0.001)
        assertNull(Records.typed("six"))
    }

    @Test
    fun pressureWords() {
        assertNull(Readings.pressure(128.0, 82.0))
        assertTrue(Readings.pressure(136.0, 80.0)!!.startsWith("At or over 135/85"))
        assertTrue("999" in Readings.pressure(182.0, 100.0)!!)
    }

    @Test
    fun briskWalking() {
        val at = day.atTime(9, 0).atZone(zone).toInstant()
        fun p(m: Long, n: Long, s: String = "w") = Piece(s, at.plusSeconds(m * 60), at.plusSeconds(m * 60 + 60), n)
        assertEquals(2L, Readings.brisk(listOf(p(0, 110), p(1, 100), p(2, 60), p(0, 105, "phone")), day, zone))
        assertEquals(0L, Readings.brisk(listOf(Piece("w", at, at.plusSeconds(3600), 9000)), day, zone))
    }

    private fun night(d: LocalDate, from: Int, hours: Long) =
        d.minusDays(1).atTime(from, 0).atZone(zone).toInstant().let {
            Night(d, it, it.plusSeconds(hours * 3600), hours * 60, 0, 0, 0, 0)
        }

    @Test
    fun bodyAgeMovesTheRightWay() {
        assertEquals(0.0, BodyAge.steps(BodyAge.MID_STEPS), 0.001)
        assertEquals(0.0, BodyAge.heart(70.0), 0.001)
        assertEquals(0.5, BodyAge.heart(80.0), 0.001)
        assertTrue(BodyAge.steps(1500.0) in 2.5..3.0)
        assertTrue(BodyAge.steps(9000.0) < 0)
        assertEquals(0.0, BodyAge.sleep(7.5), 0.001)
        assertTrue(BodyAge.sleep(5.6) in 0.3..0.6)
        assertEquals("+0.5 years", BodyAge.words(0.5))
        assertEquals("0 years", BodyAge.words(-0.02))
    }

    @Test
    fun regularNights() {
        val same = (0L..4L).map { night(day.minusDays(it), 23, 7) }
        assertEquals(100.0, BodyAge.regularity(same, zone)!!, 0.001)
        val mixed = (0L..4L).map { night(day.minusDays(it), if (it % 2 == 0L) 20 else 23, 7) }
        assertEquals(50.0, BodyAge.regularity(mixed, zone)!!, 0.001)
        assertNull(BodyAge.regularity(same.take(3), zone))
    }

    @Test
    fun bodyAgeNeedsSomethingToGoOn() {
        assertNull(BodyAge.work(56.0, emptyList(), emptyList(), null, zone))
        val days = (1L..5L).map { Day(day.minusDays(it), 1500, 1000.0) }
        val a = BodyAge.work(56.0, days, emptyList(), 62.0, zone)!!
        assertTrue(a.age in 58.0..59.0)
        assertTrue(a.help!!.contains("1,000 steps"))
        assertEquals(2, a.factors.count { it.years != null })
    }

    @Test
    fun plans() {
        val before = (0L..6L).map { Day(day.minusDays(it), 1586, 0.0) }
        assertEquals(2100L, Records.walkTarget(before, 8000))
        assertEquals(8000L, Records.walkTarget(before.map { it.copy(steps = 7900) }, 8000))
        assertEquals(
            2,
            Records.onTime(
                listOf(night(day, 23, 7), night(day.minusDays(1), 23, 7), night(day.minusDays(2), 20, 7)),
                "22:45",
                zone,
            ),
        )
        assertEquals(24.7, Records.bmi(78.4, 178.0)!!, 0.1)
    }

    @Test
    fun theDoctorsSummary() {
        val k =
            Kept(
                born = "1970-05-01",
                medicines = listOf(pill, pill.copy(id = "b", name = "Old one", stopped = true)),
                results = listOf(TestResult("1", "Cholesterol", 5.6, "mmol/L", null, 5.0, "2026-12-01")),
            )
        val t = Readings.doctor(k, null, zone)
        assertTrue("Test tablet, 1 tablet, at 8:00 am, 8:00 pm" in t)
        assertFalse("Old one" in t)
        assertTrue("Cholesterol: 5.6 mmol/L, 1 Dec 2026 (range under 5, above the range)" in t)
    }

    @Test
    fun comingAndPast() {
        val now = LocalDateTime.of(2026, 12, 18, 10, 0)
        val l =
            listOf(
                Appointment("1", "Later", "2026-12-20T09:00"),
                Appointment("2", "Just started", "2026-12-18T09:30"),
                Appointment("3", "Gone", "2026-12-17T09:30"),
            )
        assertEquals(listOf("2", "1"), Records.coming(l, now).map { it.id })
        assertEquals(listOf("3"), Records.past(l, now).map { it.id })
    }
}
