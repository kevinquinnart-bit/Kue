// v2026.12.31
package kue.parts

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import kotlin.coroutines.resume
import kotlin.reflect.KClass
import kotlinx.coroutines.suspendCancellableCoroutine
import kue.base.Permissions
import kue.base.Phone
import kue.base.nowMillis
import platform.CoreMotion.CMAuthorizationStatusAuthorized
import platform.CoreMotion.CMAuthorizationStatusDenied
import platform.CoreMotion.CMAuthorizationStatusRestricted
import platform.CoreMotion.CMPedometer
import platform.Foundation.NSDate
import platform.Foundation.NSPredicate
import platform.Foundation.NSSortDescriptor
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.HealthKit.HKAuthorizationStatusSharingAuthorized
import platform.HealthKit.HKCategoryTypeIdentifierMenstrualFlow
import platform.HealthKit.HKCategoryTypeIdentifierSleepAnalysis
import platform.HealthKit.HKCorrelationTypeIdentifierBloodPressure
import platform.HealthKit.HKHealthStore
import platform.HealthKit.HKObjectQueryNoLimit
import platform.HealthKit.HKObjectType
import platform.HealthKit.HKQuantityType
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
import platform.HealthKit.HKQuery
import platform.HealthKit.HKQueryOptionNone
import platform.HealthKit.HKSample
import platform.HealthKit.HKSampleQuery
import platform.HealthKit.HKSampleSortIdentifierStartDate
import platform.HealthKit.HKSampleType
import platform.HealthKit.HKStatistics
import platform.HealthKit.HKStatisticsOptions
import platform.HealthKit.HKStatisticsQuery
import platform.HealthKit.HKUnit
import platform.HealthKit.predicateForSamplesWithStartDate

/** The iPhone's Health, by the kinds of reading Android's health store has. */
object HealthDoor {
    val store by lazy { HKHealthStore() }

    val here: Boolean
        get() = HKHealthStore.isHealthDataAvailable()

    fun quantity(name: String?): HKQuantityType = HKQuantityType.quantityTypeForIdentifier(name)!!

    val sleep: HKSampleType
        get() = HKObjectType.categoryTypeForIdentifier(HKCategoryTypeIdentifierSleepAnalysis)!!

    val periods: HKSampleType
        get() = HKObjectType.categoryTypeForIdentifier(HKCategoryTypeIdentifierMenstrualFlow)!!

    val pressure: HKSampleType
        get() = HKObjectType.correlationTypeForIdentifier(HKCorrelationTypeIdentifierBloodPressure)!!

    val workouts: HKSampleType
        get() = HKObjectType.workoutType()

    /** What has to be asked for to read or keep one of Android's kinds, by its name. */
    private fun kinds(name: String): List<HKObjectType> =
        when (name) {
            "StepsRecord" -> listOf(quantity(HKQuantityTypeIdentifierStepCount))
            "DistanceRecord" -> listOf(quantity(HKQuantityTypeIdentifierDistanceWalkingRunning))
            "ActiveCaloriesBurnedRecord" -> listOf(quantity(HKQuantityTypeIdentifierActiveEnergyBurned))
            "HeartRateRecord" -> listOf(quantity(HKQuantityTypeIdentifierHeartRate))
            "RestingHeartRateRecord" -> listOf(quantity(HKQuantityTypeIdentifierRestingHeartRate))
            "OxygenSaturationRecord" -> listOf(quantity(HKQuantityTypeIdentifierOxygenSaturation))
            "BloodPressureRecord" ->
                listOf(
                    quantity(HKQuantityTypeIdentifierBloodPressureSystolic),
                    quantity(HKQuantityTypeIdentifierBloodPressureDiastolic),
                )
            "BloodGlucoseRecord" -> listOf(quantity(HKQuantityTypeIdentifierBloodGlucose))
            "HydrationRecord" -> listOf(quantity(HKQuantityTypeIdentifierDietaryWater))
            "WeightRecord" -> listOf(quantity(HKQuantityTypeIdentifierBodyMass))
            "HeartRateVariabilityRmssdRecord" -> listOf(quantity(HKQuantityTypeIdentifierHeartRateVariabilitySDNN))
            "Vo2MaxRecord" -> listOf(quantity(HKQuantityTypeIdentifierVO2Max))
            "SleepSessionRecord" -> listOf(sleep)
            "ExerciseSessionRecord" -> listOf(workouts)
            "MenstruationPeriodRecord",
            "MenstruationFlowRecord" -> listOf(periods)
            else -> emptyList()
        }

    fun permission(write: Boolean, kind: KClass<*>): String = (if (write) "write:" else "read:") + kind.simpleName

    private val prefs
        get() = Phone.app.getSharedPreferences("kue-health", Context.MODE_PRIVATE)

    /**
     * What may be read is the person's own business on an iPhone: it says only what may be kept. What has been asked
     * for is taken as allowed, and gives nothing when it isn't.
     */
    fun granted(): Set<String> {
        val asked = prefs.getStringSet("asked", emptySet()).orEmpty()
        return asked
            .filter { p ->
                !p.startsWith("write:") ||
                    kinds(p.drop(6)).all {
                        store.authorizationStatusForType(it) == HKAuthorizationStatusSharingAuthorized
                    }
            }
            .toSet()
    }

    /** The page of Apple Health's own that asks. It can be slow to wake, and is then asked [once] more. */
    fun ask(names: Set<String>, done: (Set<String>) -> Unit) = ask(names, true, done)

    private fun ask(names: Set<String>, once: Boolean, done: (Set<String>) -> Unit) {
        if (!here) return done(emptySet())
        val read = names.filter { it.startsWith("read:") }.flatMap { kinds(it.drop(5)) }.toSet()
        val write = names.filter { it.startsWith("write:") }.flatMap { kinds(it.drop(6)) }.toSet()
        store.requestAuthorizationToShareTypes(write, read) { yes, why ->
            if (!yes) Log.w("KueHealth", "Health was not asked: ${why?.localizedDescription}")
            if (!yes && once) return@requestAuthorizationToShareTypes Phone.onMain { ask(names, false, done) }
            if (yes) {
                val before = prefs.getStringSet("asked", emptySet()).orEmpty()
                prefs.edit().putStringSet("asked", before + names).apply()
            }
            Phone.onMain { done(granted()) }
        }
    }

    fun date(ms: Long): NSDate = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)

    fun ms(date: NSDate): Long = (date.timeIntervalSince1970 * 1000).toLong()

    fun between(from: Long, to: Long): NSPredicate =
        HKQuery.predicateForSamplesWithStartDate(date(from), date(to), HKQueryOptionNone)

    /** Every reading of one kind in a stretch of time, oldest first unless [newest]. */
    suspend fun samples(
        of: HKSampleType,
        from: Long,
        to: Long,
        newest: Boolean = false,
        most: Int = 0,
    ): List<HKSample> = suspendCancellableCoroutine { c ->
        val order = NSSortDescriptor.sortDescriptorWithKey(HKSampleSortIdentifierStartDate, !newest)
        val limit = if (most > 0) most.toULong() else HKObjectQueryNoLimit
        val ask =
            HKSampleQuery(of, between(from, to), limit, listOf(order)) { _, got, _ ->
                if (c.isActive) c.resume(got.orEmpty().filterIsInstance<HKSample>())
            }
        c.invokeOnCancellation { store.stopQuery(ask) }
        store.executeQuery(ask)
    }

    /** Health's own sum, lowest, average or highest over a stretch, with nothing counted twice. */
    suspend fun sums(of: HKQuantityType, from: Long, to: Long, how: HKStatisticsOptions): HKStatistics? =
        suspendCancellableCoroutine { c ->
            val ask = HKStatisticsQuery(of, between(from, to), how) { _, got, _ -> if (c.isActive) c.resume(got) }
            c.invokeOnCancellation { store.stopQuery(ask) }
            store.executeQuery(ask)
        }

    /** The app or thing a reading came from, by a name that says whether it was this phone. */
    fun source(of: HKSample): String {
        val from = of.sourceRevision
        val id = from.source.bundleIdentifier
        val own = id.startsWith("com.apple.health")
        if (own && from.productType.orEmpty().startsWith("iPhone")) return "android"
        PackageManager.labels[id] = from.source.name
        return id
    }

    val count: HKUnit
        get() = HKUnit.unitFromString("count")

    val beats: HKUnit
        get() = HKUnit.unitFromString("count/min")
}

fun health() {
    fun state() = CMPedometer.authorizationStatus()
    Permissions.ways["android.permission.ACTIVITY_RECOGNITION"] =
        Permissions.Way(
            { state() == CMAuthorizationStatusAuthorized },
            { state().let { it == CMAuthorizationStatusDenied || it == CMAuthorizationStatusRestricted } },
        ) { done ->
            // The iPhone asks by itself the first time the count is read.
            val now = nowMillis()
            CMPedometer().queryPedometerDataFromDate(HealthDoor.date(now - 60_000), HealthDoor.date(now)) { _, _ ->
                Phone.onMain { done(state() == CMAuthorizationStatusAuthorized) }
            }
        }
}
