// v2026.12.24
package art.kquinn.kuehealth

import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchKeepTest {
    private val zone = ZoneId.of("Europe/London")
    private val day = LocalDate.of(2026, 12, 23)

    private fun at(h: Int, m: Int, s: Int = 0): Instant = ZonedDateTime.of(2026, 12, 23, h, m, s, 0, zone).toInstant()

    @Test
    fun stepsDistanceAndCalories() {
        val s = Ido.Slots(day, listOf(Ido.Slot(600, 15, 100, 5, 80), Ido.Slot(855, 15, 40, 0, 30)))
        val all = WatchKeep.steps(s, zone, at(14, 20))
        assertEquals(140L, all.filterIsInstance<StepsRecord>().sumOf { it.count })
        assertEquals(110.0, all.filterIsInstance<DistanceRecord>().sumOf { it.distance.inMeters }, 0.01)
        assertEquals(5.0, all.filterIsInstance<ActiveCaloriesBurnedRecord>().sumOf { it.energy.inKilocalories }, 0.01)
        // The quarter hour still going ends now, not later.
        assertEquals(at(14, 20), all.filterIsInstance<StepsRecord>().last().endTime)
        // Read again, the same quarter hour has the same name, so it is replaced and never added.
        val again = WatchKeep.steps(s, zone, at(14, 30))
        assertEquals(all.map { it.metadata.clientRecordId }, again.map { it.metadata.clientRecordId })
        assertEquals(all.size, all.map { it.metadata.clientRecordId }.toSet().size)
        assertTrue(again[0].metadata.clientRecordVersion > all[0].metadata.clientRecordVersion)
        // Only what is new since last time.
        assertEquals(1, WatchKeep.steps(s, zone, at(14, 30), at(13, 0)).filterIsInstance<StepsRecord>().size)
    }

    @Test
    fun beatsByTheQuarterHour() {
        val h =
            Ido.Points(
                day,
                listOf(Ido.Point(36_000, 60), Ido.Point(36_300, 62), Ido.Point(37_000, 70), Ido.Point(80_000, 99)),
            )
        val all = WatchKeep.heart(h, zone, at(11, 0)).filterIsInstance<HeartRateRecord>()
        assertEquals(listOf(listOf(60L, 62L), listOf(70L)), all.map { r -> r.samples.map { it.beatsPerMinute } })
        assertTrue(all.all { r -> r.samples.all { it.time >= r.startTime && it.time < r.endTime } })
        val o =
            WatchKeep.oxygen(Ido.Points(day, listOf(Ido.Point(3600, 97))), zone, at(11, 0)).single()
                as OxygenSaturationRecord
        assertEquals(97.0, o.percentage.value, 0.01)
        assertEquals(at(1, 0), o.time)
    }

    @Test
    fun aNightsStagesNeverRunPastItsEnd() {
        val s =
            Ido.Slept(
                LocalDateTime.of(2026, 12, 22, 23, 0),
                LocalDateTime.of(2026, 12, 23, 1, 0),
                listOf(2 to 60, 3 to 30, 4 to 200, 1 to 5),
            )
        val r = WatchKeep.night(s, zone, at(9, 0))!!
        assertEquals(
            listOf(
                SleepSessionRecord.STAGE_TYPE_LIGHT,
                SleepSessionRecord.STAGE_TYPE_DEEP,
                SleepSessionRecord.STAGE_TYPE_REM,
            ),
            r.stages.map { it.stage },
        )
        assertEquals(at(1, 0), r.stages.last().endTime)
        assertNull("still asleep", WatchKeep.night(s, zone, at(0, 30)))
    }
}
