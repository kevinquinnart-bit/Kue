// v2026.12.24
package art.kquinn.kuehealth

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ConsensusTest {
    private val zone = ZoneId.of("Europe/London")
    private val day = LocalDate.of(2026, 12, 16)
    private val watch = "com.veryfit"
    private val phone = Consensus.PHONE

    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, 16, h, m, 0, 0, zone).toInstant()

    private fun hour(source: String, h: Int, n: Long) = Piece(source, at(h), at(h, 59), n)

    private fun settle(vararg p: Piece) = Consensus.settle(p.toList(), day, zone)

    @Test
    fun watchLeftOffAllDay() {
        val s = settle(hour(phone, 9, 3000), hour(phone, 13, 2200))
        assertEquals(5200L, s.total)
        assertEquals(mapOf(phone to 5200L), s.parts)
        assertEquals(0L, s.phoneAdded)
        assertEquals(24, s.hours.size)
        assertEquals(listOf(3000L, 2200L), s.hours.filter { it > 0 })
        assertEquals(By.PHONE, s.by[9])
        assertEquals(By.NONE, s.by[10])
    }

    @Test
    fun whoCountedEachHour() {
        val s = settle(hour(phone, 9, 4000), hour(phone, 14, 1900), hour(watch, 14, 2000), hour(watch, 18, 700))
        assertEquals(listOf(By.PHONE, By.BOTH, By.WATCH), listOf(s.by[9], s.by[14], s.by[18]))
        assertEquals(listOf(4000L, 1950L, 700L), listOf(s.hours[9], s.hours[14], s.hours[18]))
        assertEquals(s.total, s.hours.sum())
    }

    @Test
    fun oneCountForTheDayHasNoHoursOfItsOwn() {
        val whole = Piece(watch, at(0), at(23, 59), 8000)
        assertEquals(emptyList<Long>(), settle(whole).hours)
        // With the phone beside it, the day is laid out as the phone saw it.
        val s = settle(whole, hour(phone, 8, 4000), hour(phone, 17, 4000))
        assertEquals(listOf(4000L, 4000L), listOf(s.hours[8], s.hours[17]))
        assertEquals(8000L, s.hours.sum())
    }

    @Test
    fun usualByThisTime() {
        val hours = List(24) { if (it in 8..11) 1000L else 0L }
        val d = Day(day, 4000, 0.0, hours = hours)
        assertEquals(2500L, Sums.usualBy(listOf(d, d, d), LocalTime.of(10, 30)))
        assertEquals(null, Sums.usualBy(listOf(d, d), LocalTime.of(10, 30)))
        assertEquals("1,500 more than", Sums.against(4000, 2500))
        assertEquals("1,000 fewer than", Sums.against(1500, 2500))
        assertEquals("About the same as", Sums.against(2600, 2500))
    }

    @Test
    fun lastSeen() {
        assertEquals("9:30 am", Sums.since(at(9, 30), at(22), zone))
        assertEquals("Wednesday", Sums.since(at(9, 30), at(22).plusSeconds(3 * 86_400), zone))
    }

    @Test
    fun watchLeftOffForTheMorning() {
        // Off until noon: the phone's 4,000 stand. Both on after: 2,000 and 1,900 agree, so their middle.
        val s = settle(hour(phone, 9, 4000), hour(phone, 14, 1900), hour(watch, 14, 2000))
        assertEquals(5950L, s.total)
        assertEquals(mapOf(phone to 5900L, watch to 2000L), s.parts)
        assertEquals(4000L, s.phoneAdded)
    }

    @Test
    fun phoneLeftOnTheDesk() {
        val s = settle(hour(watch, 10, 1500), hour(watch, 11, 1000), hour(phone, 11, 100))
        assertEquals(2500L, s.total)
        assertEquals(0L, s.phoneAdded)
    }

    @Test fun neverAddedTogether() = assertEquals(6000L, settle(hour(watch, 8, 6000), hour(phone, 8, 6000)).total)

    @Test
    fun oneCountForTheWholeDay() {
        // The watch's app sharing a single daily count, spread thin over 24 hours, must not be piled on the phone's
        // walks.
        val whole = Piece(watch, at(0), at(23, 59), 8000)
        assertEquals(7900L, settle(whole, hour(phone, 8, 4000), hour(phone, 17, 3800)).total)
        assertEquals(8000L, settle(whole, hour(phone, 8, 1000)).total)
    }

    @Test
    fun thePhoneKeptTwiceIsOnePhone() {
        val s = settle(hour(phone, 9, 1000), hour(Consensus.PHONE_PLAY, 9, 1040), hour(watch, 9, 960))
        assertEquals(1000L, s.total)
        assertEquals(mapOf(watch to 960L, phone to 1040L), s.parts)
    }

    @Test
    fun aWalkOverTheHourAndOverMidnight() {
        assertEquals(1000L, settle(Piece(watch, at(9, 30), at(10, 30), 1000)).total)
        assertEquals(500L, settle(Piece(watch, at(0).minusSeconds(1800), at(0, 30), 1000)).total)
    }

    @Test
    fun clocksGoingBack() {
        val d = LocalDate.of(2026, 10, 25)
        val end = d.plusDays(1).atStartOfDay(zone).toInstant()
        assertEquals(700L, Consensus.settle(listOf(Piece(watch, end.minusSeconds(1800), end, 700)), d, zone).total)
    }

    @Test fun nothingCounted() = assertEquals(Settled(0, emptyMap(), 0), settle())

    @Test
    fun healthConnectsNamesForThisPhone() {
        assertEquals(
            listOf(true, true, false),
            listOf("android", "com.android.healthconnect.phone.jd5bdd37e1", watch).map(Consensus::isPhone),
        )
    }

    @Test
    fun distanceFollowsTheSteps() {
        assertEquals(3000.0, Consensus.metres(4000, 4000, 3000.0, 0.7), 0.01)
        assertEquals(4500.0, Consensus.metres(6000, 4000, 3000.0, 0.7), 0.01)
        assertEquals(3500.0, Consensus.metres(5000, 0, 0.0, 0.7), 0.01)
        assertEquals(0.0, Consensus.metres(5000, 0, 0.0, null), 0.01)
    }

    @Test
    fun phoneHoursKept() {
        val f = File.createTempFile("steps", "")
        val from = Instant.ofEpochSecond(7200)
        PhoneSteps.keep(f, mapOf(3600L to 50L, 7200L to 100L), Instant.EPOCH)
        assertEquals(mapOf(7200L to 160L, 10800L to 20L), PhoneSteps.keep(f, mapOf(7200L to 160L, 10800L to 20L), from))
        assertEquals(mapOf(7200L to 160L, 10800L to 20L), PhoneSteps.keep(f, emptyMap(), from))
        // Reading only today doesn't lose the days before.
        assertEquals(mapOf(10800L to 20L), PhoneSteps.keep(f, emptyMap(), Instant.ofEpochSecond(10800)))
        assertEquals(mapOf(3600L to 50L, 7200L to 160L, 10800L to 20L), PhoneSteps.keep(f, emptyMap(), Instant.EPOCH))
        f.delete()
    }

    @Test
    fun oneNightFromTwoApps() {
        val stages = listOf(Stage(Sums.DEEP, at(1), at(3)))
        val n =
            Sums.nights(listOf(Session(at(0), at(7), stages, "a"), Session(at(0), at(7, 30), emptyList(), "b")), zone)
                .single()
        assertEquals(420L, n.asleep)
        assertEquals(120L, n.deep)
    }
}
