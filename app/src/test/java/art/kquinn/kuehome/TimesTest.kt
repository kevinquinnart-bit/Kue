// v2026.12.24
package art.kquinn.kuehome

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimesTest {
    private val london = ZoneId.of("Europe/London")

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, london).toInstant().toEpochMilli()

    private fun light(on: Int = -1, off: Int = -1, days: Int = 127, timer: Long = 0) =
        Light(
            address = "AA",
            btName = "ELK-BLEDOM",
            name = "Light 1",
            dailyOn = on,
            dailyOff = off,
            days = days,
            offTimerAt = timer,
        )

    @Test
    fun laterToday() {
        // Saturday, 04:10. On at 18:00 is today.
        assertEquals(at(2026, 12, 12, 18, 0), Times.nextDaily(18 * 60, 127, at(2026, 12, 12, 4, 10), london))
    }

    @Test
    fun passedTodayMeansTomorrow() {
        assertEquals(at(2026, 12, 13, 3, 0), Times.nextDaily(3 * 60, 127, at(2026, 12, 12, 4, 10), london))
    }

    @Test
    fun onlyChosenDays() {
        // Weekdays only (Monday to Friday): from Saturday the next is Monday 14 December.
        assertEquals(at(2026, 12, 14, 7, 30), Times.nextDaily(7 * 60 + 30, 0b0011111, at(2026, 12, 12, 4, 10), london))
    }

    @Test
    fun clocksGoingForward() {
        // the clocks go forward in the UK: 22:00 that day is still 22:00 local.
        assertEquals(at(2026, 3, 29, 22, 0), Times.nextDaily(22 * 60, 127, at(2026, 3, 29, 9, 0), london))
    }

    @Test
    fun nothingSetMeansNothing() {
        assertNull(Times.nextDaily(-1, 127, at(2026, 12, 12, 4, 10), london))
        assertNull(Times.nextDaily(600, 0, at(2026, 12, 12, 4, 10), london))
        assertTrue(Times.events(listOf(light()), emptyList(), at(2026, 12, 12, 4, 10), london).isEmpty())
    }

    @Test
    fun soonestFirst() {
        val now = at(2026, 12, 12, 17, 0)
        val events =
            Times.events(
                listOf(light(on = 18 * 60, off = 23 * 60, timer = now + 10 * 60_000)),
                emptyList(),
                now,
                london,
            )
        assertEquals(listOf(false, true, false), events.map { it.on })
        assertTrue(events[0].timer)
    }

    @Test
    fun dueWhenTheAlarmComes() {
        val l = light(on = 18 * 60, off = 23 * 60)
        val firing = at(2026, 12, 12, 18, 0) + 20_000 // the alarm a little late
        val due = Times.dueAt(listOf(l), emptyList(), firing, london)
        assertEquals(1, due.size)
        assertTrue(due[0].on)
        // A timer that has passed is due however late.
        val t = light(timer = firing - 30 * 60_000)
        assertEquals(1, Times.dueAt(listOf(t), emptyList(), firing, london).size)
    }

    private fun preset(on: Int = -1, off: Int = -1, lights: List<String> = emptyList()) =
        Preset(
            id = "P1",
            name = "Evening",
            lights = lights,
            show = Show.WHITE,
            warmth = 10,
            brightness = 60,
            onAt = on,
            offAt = off,
        )

    @Test
    fun presetTimesReachEveryLightItIsFor() {
        val a = light()
        val b = a.copy(address = "BB", name = "Light 2")
        val now = at(2026, 12, 12, 16, 34)
        val all = Times.events(listOf(a, b), listOf(preset(on = 18 * 60, off = 23 * 60)), now, london)
        assertEquals(4, all.size)
        assertTrue(all.all { it.preset == "P1" })
        val one = Times.events(listOf(a, b), listOf(preset(on = 18 * 60, lights = listOf("BB"))), now, london)
        assertEquals(listOf("BB"), one.map { it.address })
    }

    @Test
    fun presetOnIsDueAtItsTime() {
        val firing = at(2026, 12, 12, 18, 0) + 5_000
        val due = Times.dueAt(listOf(light()), listOf(preset(on = 18 * 60)), firing, london)
        assertEquals(1, due.size)
        assertTrue(due[0].on)
        assertEquals("P1", due[0].preset)
    }

    @Test
    fun presetLookIsSentInFull() {
        val l = light()
        val cmds = Lights.presetCommands(preset(), l).map { it.first }
        assertEquals(listOf("power", "colour", "brightness"), cmds)
        val fx = Lights.presetCommands(preset().copy(show = Show.EFFECT), l).map { it.first }
        assertEquals(listOf("power", "effect", "speed"), fx)
        val after = Lights.withPreset(l.copy(on = false), preset())
        assertTrue(after.on)
        assertEquals(Show.WHITE, after.show)
        assertEquals(60, after.brightness)
    }
}
