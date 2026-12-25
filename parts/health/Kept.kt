// v2026.12.25
package androidx.health.connect.client.records

import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.BloodGlucose
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import androidx.health.connect.client.units.Volume
import java.time.Instant
import kotlin.math.roundToLong
import kotlin.reflect.KClass
import kue.parts.HealthDoor
import platform.HealthKit.HKCategorySample
import platform.HealthKit.HKCategoryType
import platform.HealthKit.HKCategoryValueMenstrualFlowHeavy
import platform.HealthKit.HKCategoryValueMenstrualFlowLight
import platform.HealthKit.HKCategoryValueMenstrualFlowMedium
import platform.HealthKit.HKCategoryValueMenstrualFlowNone
import platform.HealthKit.HKCategoryValueSleepAnalysisAsleepCore
import platform.HealthKit.HKCategoryValueSleepAnalysisAsleepDeep
import platform.HealthKit.HKCategoryValueSleepAnalysisAsleepREM
import platform.HealthKit.HKCategoryValueSleepAnalysisAwake
import platform.HealthKit.HKCategoryValueSleepAnalysisInBed
import platform.HealthKit.HKCorrelation
import platform.HealthKit.HKMetadataKeySyncIdentifier
import platform.HealthKit.HKMetadataKeySyncVersion
import platform.HealthKit.HKObject
import platform.HealthKit.HKQuantity
import platform.HealthKit.HKQuantitySample
import platform.HealthKit.HKQuantityTypeIdentifierActiveEnergyBurned
import platform.HealthKit.HKQuantityTypeIdentifierBloodGlucose
import platform.HealthKit.HKQuantityTypeIdentifierBloodPressureDiastolic
import platform.HealthKit.HKQuantityTypeIdentifierBloodPressureSystolic
import platform.HealthKit.HKQuantityTypeIdentifierBodyMass
import platform.HealthKit.HKQuantityTypeIdentifierDietaryWater
import platform.HealthKit.HKQuantityTypeIdentifierDistanceWalkingRunning
import platform.HealthKit.HKQuantityTypeIdentifierHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierHeartRateVariabilitySDNN
import platform.HealthKit.HKQuantityTypeIdentifierOxygenSaturation
import platform.HealthKit.HKQuantityTypeIdentifierRestingHeartRate
import platform.HealthKit.HKQuantityTypeIdentifierStepCount
import platform.HealthKit.HKQuantityTypeIdentifierVO2Max
import platform.HealthKit.HKSample
import platform.HealthKit.HKUnit

/** Between Health's readings and the kinds the app knows. */
internal object Kept {
    private fun start(s: HKSample): Instant = Instant.ofEpochMilli(HealthDoor.ms(s.startDate))

    private fun end(s: HKSample): Instant = Instant.ofEpochMilli(HealthDoor.ms(s.endDate))

    private fun meta(s: HKSample) = Metadata(DataOrigin(HealthDoor.source(s)))

    private fun unit(name: String): HKUnit = HKUnit.unitFromString(name)

    @Suppress("UNCHECKED_CAST")
    suspend fun <T : Record> read(kind: KClass<T>, from: Long, to: Long, newest: Boolean, most: Int): List<T> {
        suspend fun all(name: String?, unit: String, make: (HKSample, Double) -> Record): List<Record> =
            HealthDoor.samples(HealthDoor.quantity(name), from, to, newest, most).mapNotNull { s ->
                (s as? HKQuantitySample)?.let { make(it, it.quantity.doubleValueForUnit(unit(unit))) }
            }
        val got: List<Record> =
            when (kind) {
                StepsRecord::class ->
                    all(HKQuantityTypeIdentifierStepCount, "count") { s, n ->
                        StepsRecord(start(s), null, end(s), null, n.roundToLong(), meta(s))
                    }
                DistanceRecord::class ->
                    all(HKQuantityTypeIdentifierDistanceWalkingRunning, "m") { s, n ->
                        DistanceRecord(start(s), null, end(s), null, Length.meters(n), meta(s))
                    }
                ActiveCaloriesBurnedRecord::class ->
                    all(HKQuantityTypeIdentifierActiveEnergyBurned, "kcal") { s, n ->
                        ActiveCaloriesBurnedRecord(start(s), null, end(s), null, Energy.kilocalories(n), meta(s))
                    }
                HeartRateRecord::class ->
                    all(HKQuantityTypeIdentifierHeartRate, "count/min") { s, n ->
                        val at = start(s)
                        HeartRateRecord(
                            at,
                            null,
                            end(s),
                            null,
                            listOf(HeartRateRecord.Sample(at, n.roundToLong())),
                            meta(s),
                        )
                    }
                RestingHeartRateRecord::class ->
                    all(HKQuantityTypeIdentifierRestingHeartRate, "count/min") { s, n ->
                        RestingHeartRateRecord(start(s), n.roundToLong(), meta(s))
                    }
                OxygenSaturationRecord::class ->
                    all(HKQuantityTypeIdentifierOxygenSaturation, "%") { s, n ->
                        OxygenSaturationRecord(start(s), null, Percentage(n * 100), meta(s))
                    }
                BloodGlucoseRecord::class ->
                    all(HKQuantityTypeIdentifierBloodGlucose, "mmol<180.1558800000541>/L") { s, n ->
                        BloodGlucoseRecord(start(s), BloodGlucose(n), meta(s))
                    }
                HydrationRecord::class ->
                    all(HKQuantityTypeIdentifierDietaryWater, "mL") { s, n ->
                        HydrationRecord(start(s), end(s), Volume(n), meta(s))
                    }
                WeightRecord::class ->
                    all(HKQuantityTypeIdentifierBodyMass, "kg") { s, n -> WeightRecord(start(s), Mass(n), meta(s)) }
                HeartRateVariabilityRmssdRecord::class ->
                    all(HKQuantityTypeIdentifierHeartRateVariabilitySDNN, "ms") { s, n ->
                        HeartRateVariabilityRmssdRecord(start(s), n, meta(s))
                    }
                Vo2MaxRecord::class ->
                    all(HKQuantityTypeIdentifierVO2Max, "ml/(kg*min)") { s, n -> Vo2MaxRecord(start(s), n, meta(s)) }
                BloodPressureRecord::class ->
                    HealthDoor.samples(HealthDoor.pressure, from, to, newest, most).mapNotNull { pressure(it) }
                ExerciseSessionRecord::class ->
                    HealthDoor.samples(HealthDoor.workouts, from, to, newest, most).map {
                        ExerciseSessionRecord(start(it), end(it), meta(it))
                    }
                SleepSessionRecord::class -> nights(HealthDoor.samples(HealthDoor.sleep, from, to))
                MenstruationFlowRecord::class ->
                    HealthDoor.samples(HealthDoor.periods, from, to, newest, most).mapNotNull { flow(it) }
                else -> emptyList()
            }
        return got as List<T>
    }

    private fun pressure(s: HKSample): Record? {
        val both = s as? HKCorrelation ?: return null
        fun part(name: String?): Double? =
            (both.objectsForType(HealthDoor.quantity(name)).firstOrNull() as? HKQuantitySample)
                ?.quantity
                ?.doubleValueForUnit(unit("mmHg"))
        val high = part(HKQuantityTypeIdentifierBloodPressureSystolic) ?: return null
        val low = part(HKQuantityTypeIdentifierBloodPressureDiastolic) ?: return null
        return BloodPressureRecord(start(s), Pressure(high), Pressure(low), meta(s))
    }

    private fun flow(s: HKSample): Record? {
        val how =
            when ((s as? HKCategorySample)?.value) {
                HKCategoryValueMenstrualFlowLight -> 1
                HKCategoryValueMenstrualFlowMedium -> 2
                HKCategoryValueMenstrualFlowHeavy -> 3
                HKCategoryValueMenstrualFlowNone,
                null -> return null
                else -> 0
            }
        return MenstruationFlowRecord(start(s), how, meta(s))
    }

    /** Health keeps each stretch of sleep on its own: those less than an hour apart from one source are one sleep. */
    private fun nights(all: List<HKSample>): List<Record> {
        val out = ArrayList<Record>()
        val asleep = all.filterIsInstance<HKCategorySample>().filter { it.value != HKCategoryValueSleepAnalysisInBed }
        for (list in asleep.groupBy { HealthDoor.source(it) }.values) {
            var run = ArrayList<HKCategorySample>()
            fun close() {
                if (run.isEmpty()) return
                val stages = run.mapNotNull { s ->
                    val kind =
                        when (s.value) {
                            HKCategoryValueSleepAnalysisAwake -> SleepSessionRecord.STAGE_TYPE_AWAKE
                            HKCategoryValueSleepAnalysisAsleepCore -> SleepSessionRecord.STAGE_TYPE_LIGHT
                            HKCategoryValueSleepAnalysisAsleepDeep -> SleepSessionRecord.STAGE_TYPE_DEEP
                            HKCategoryValueSleepAnalysisAsleepREM -> SleepSessionRecord.STAGE_TYPE_REM
                            else -> null
                        }
                    kind?.let { SleepSessionRecord.Stage(start(s), end(s), it) }
                }
                val to = run.maxOf { end(it) }
                out += SleepSessionRecord(start(run.first()), null, to, null, stages, meta(run.first()))
                run = ArrayList()
            }
            for (s in list.sortedBy { HealthDoor.ms(it.startDate) }) {
                if (run.isNotEmpty() && start(s).toEpochMilli() - run.maxOf { end(it) }.toEpochMilli() > 3_600_000)
                    close()
                run += s
            }
            close()
        }
        return out
    }

    /** A reading of the app's own as Health keeps it. The same one kept again takes the first one's place. */
    fun made(r: Record): List<HKObject> {
        val m = r.metadata
        val note: Map<Any?, *>? =
            m.clientRecordId?.let {
                mapOf<Any?, Any?>(HKMetadataKeySyncIdentifier to it, HKMetadataKeySyncVersion to m.clientRecordVersion)
            }
        fun one(name: String?, unit: String, n: Double, from: Instant, to: Instant, mark: String = ""): HKObject {
            val own =
                if (note == null || mark.isEmpty()) note
                else note + (HKMetadataKeySyncIdentifier to m.clientRecordId + mark)
            return HKQuantitySample.quantitySampleWithType(
                HealthDoor.quantity(name),
                HKQuantity.quantityWithUnit(unit(unit), n),
                HealthDoor.date(from.toEpochMilli()),
                HealthDoor.date(to.toEpochMilli()),
                own,
            )
        }
        return when (r) {
            is StepsRecord ->
                listOf(one(HKQuantityTypeIdentifierStepCount, "count", r.count.toDouble(), r.startTime, r.endTime))
            is DistanceRecord ->
                listOf(
                    one(
                        HKQuantityTypeIdentifierDistanceWalkingRunning,
                        "m",
                        r.distance.inMeters,
                        r.startTime,
                        r.endTime,
                    )
                )
            is ActiveCaloriesBurnedRecord ->
                listOf(
                    one(
                        HKQuantityTypeIdentifierActiveEnergyBurned,
                        "kcal",
                        r.energy.inKilocalories,
                        r.startTime,
                        r.endTime,
                    )
                )
            is HeartRateRecord ->
                r.samples.map {
                    val mark = "-" + it.time.epochSecond
                    one(
                        HKQuantityTypeIdentifierHeartRate,
                        "count/min",
                        it.beatsPerMinute.toDouble(),
                        it.time,
                        it.time,
                        mark,
                    )
                }
            is OxygenSaturationRecord ->
                listOf(one(HKQuantityTypeIdentifierOxygenSaturation, "%", r.percentage.value / 100, r.time, r.time))
            is SleepSessionRecord ->
                r.stages.mapIndexed { i, s ->
                    val kind =
                        when (s.stage) {
                            SleepSessionRecord.STAGE_TYPE_AWAKE -> HKCategoryValueSleepAnalysisAwake
                            SleepSessionRecord.STAGE_TYPE_DEEP -> HKCategoryValueSleepAnalysisAsleepDeep
                            SleepSessionRecord.STAGE_TYPE_REM -> HKCategoryValueSleepAnalysisAsleepREM
                            else -> HKCategoryValueSleepAnalysisAsleepCore
                        }
                    HKCategorySample.categorySampleWithType(
                        HealthDoor.sleep as HKCategoryType,
                        kind,
                        HealthDoor.date(s.startTime.toEpochMilli()),
                        HealthDoor.date(s.endTime.toEpochMilli()),
                        note?.plus(HKMetadataKeySyncIdentifier to m.clientRecordId + "-" + i),
                    )
                }
            else -> emptyList()
        }
    }
}
