// v2026.12.25
package androidx.health.connect.client.records

import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import androidx.health.connect.client.units.Volume
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.roundToLong
import kue.parts.HealthDoor
import platform.HealthKit.HKQuantityTypeIdentifierActiveEnergyBurned
import platform.HealthKit.HKQuantityTypeIdentifierDistanceWalkingRunning
import platform.HealthKit.HKQuantityTypeIdentifierHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierRestingHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierStepCount
import platform.HealthKit.HKStatisticsOptionCumulativeSum
import platform.HealthKit.HKStatisticsOptionDiscreteAverage
import platform.HealthKit.HKStatisticsOptionDiscreteMax
import platform.HealthKit.HKStatisticsOptionDiscreteMin
import platform.HealthKit.HKUnit

interface Record {
    val metadata: Metadata
}

class StepsRecord(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val count: Long,
    override val metadata: Metadata,
) : Record {
    companion object {
        val COUNT_TOTAL =
            AggregateMetric("steps", HKQuantityTypeIdentifierStepCount, HKStatisticsOptionCumulativeSum) { s ->
                s.sumQuantity()?.doubleValueForUnit(HealthDoor.count)?.roundToLong()
            }
    }
}

class DistanceRecord(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val distance: Length,
    override val metadata: Metadata,
) : Record {
    companion object {
        val DISTANCE_TOTAL =
            AggregateMetric(
                "metres",
                HKQuantityTypeIdentifierDistanceWalkingRunning,
                HKStatisticsOptionCumulativeSum,
            ) { s ->
                s.sumQuantity()?.doubleValueForUnit(HKUnit.unitFromString("m"))?.let { Length.meters(it) }
            }
    }
}

class ActiveCaloriesBurnedRecord(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val energy: Energy,
    override val metadata: Metadata,
) : Record {
    companion object {
        val ACTIVE_CALORIES_TOTAL =
            AggregateMetric(
                "active",
                HKQuantityTypeIdentifierActiveEnergyBurned,
                HKStatisticsOptionCumulativeSum,
            ) { s ->
                s.sumQuantity()?.doubleValueForUnit(HKUnit.unitFromString("kcal"))?.let { Energy.kilocalories(it) }
            }
    }
}

class TotalCaloriesBurnedRecord(
    val startTime: Instant,
    val endTime: Instant,
    val energy: Energy,
    override val metadata: Metadata,
) : Record

class HeartRateRecord(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val samples: List<Sample>,
    override val metadata: Metadata,
) : Record {
    class Sample(val time: Instant, val beatsPerMinute: Long)

    companion object {
        val BPM_MIN =
            AggregateMetric("low", HKQuantityTypeIdentifierHeartRate, HKStatisticsOptionDiscreteMin) { s ->
                s.minimumQuantity()?.doubleValueForUnit(HealthDoor.beats)?.roundToLong()
            }
        val BPM_AVG =
            AggregateMetric("average", HKQuantityTypeIdentifierHeartRate, HKStatisticsOptionDiscreteAverage) { s ->
                s.averageQuantity()?.doubleValueForUnit(HealthDoor.beats)?.roundToLong()
            }
        val BPM_MAX =
            AggregateMetric("high", HKQuantityTypeIdentifierHeartRate, HKStatisticsOptionDiscreteMax) { s ->
                s.maximumQuantity()?.doubleValueForUnit(HealthDoor.beats)?.roundToLong()
            }
    }
}

class RestingHeartRateRecord(val time: Instant, val beatsPerMinute: Long, override val metadata: Metadata) : Record {
    companion object {
        val BPM_AVG =
            AggregateMetric(
                "resting",
                HKQuantityTypeIdentifierRestingHeartRate,
                HKStatisticsOptionDiscreteAverage,
            ) { s ->
                s.averageQuantity()?.doubleValueForUnit(HealthDoor.beats)?.roundToLong()
            }
    }
}

class OxygenSaturationRecord(
    val time: Instant,
    val zoneOffset: ZoneOffset?,
    val percentage: Percentage,
    override val metadata: Metadata,
) : Record

class BloodPressureRecord(
    val time: Instant,
    val systolic: Pressure,
    val diastolic: Pressure,
    override val metadata: Metadata,
) : Record

class BloodGlucoseRecord(val time: Instant, val level: BloodGlucose, override val metadata: Metadata) : Record

class HydrationRecord(
    val startTime: Instant,
    val endTime: Instant,
    val volume: Volume,
    override val metadata: Metadata,
) : Record

class WeightRecord(val time: Instant, val weight: Mass, override val metadata: Metadata) : Record

class HeartRateVariabilityRmssdRecord(
    val time: Instant,
    val heartRateVariabilityMillis: Double,
    override val metadata: Metadata,
) : Record

class Vo2MaxRecord(
    val time: Instant,
    val vo2MillilitersPerMinuteKilogram: Double,
    override val metadata: Metadata,
) : Record

class ExerciseSessionRecord(val startTime: Instant, val endTime: Instant, override val metadata: Metadata) : Record

class SleepSessionRecord(
    val startTime: Instant,
    val startZoneOffset: ZoneOffset?,
    val endTime: Instant,
    val endZoneOffset: ZoneOffset?,
    val stages: List<Stage>,
    override val metadata: Metadata,
) : Record {
    class Stage(val startTime: Instant, val endTime: Instant, val stage: Int)

    companion object {
        const val STAGE_TYPE_AWAKE = 1
        const val STAGE_TYPE_SLEEPING = 2
        const val STAGE_TYPE_OUT_OF_BED = 3
        const val STAGE_TYPE_LIGHT = 4
        const val STAGE_TYPE_DEEP = 5
        const val STAGE_TYPE_REM = 6

        /** Added up from the nights themselves, as the iPhone keeps no sum of them. */
        internal const val SLEPT = "slept"
        val SLEEP_DURATION_TOTAL = AggregateMetric<Duration>(SLEPT, null, HKStatisticsOptionCumulativeSum) { null }
    }
}

class MenstruationPeriodRecord(val startTime: Instant, val endTime: Instant, override val metadata: Metadata) : Record

class MenstruationFlowRecord(val time: Instant, val flow: Int, override val metadata: Metadata) : Record
