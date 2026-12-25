// v2026.12.25
package androidx.health.connect.client

import android.content.Context
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.aggregate.AggregationResultGroupedByPeriod
import androidx.health.connect.client.records.Kept
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.response.ReadRecordsResponse
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kue.parts.HealthDoor

class PermissionController internal constructor() {
    suspend fun getGrantedPermissions(): Set<String> = HealthDoor.granted()

    companion object {
        fun createRequestPermissionResultContract(): ActivityResultContract<Set<String>, Set<String>> =
            object : ActivityResultContract<Set<String>, Set<String>>() {
                override fun run(input: Set<String>, done: (Set<String>) -> Unit) = HealthDoor.ask(input, done)
            }
    }
}

/** The iPhone's Health, asked the way Android's health store is. */
class HealthConnectClient private constructor() {
    val permissionController = PermissionController()

    suspend fun <T : Record> readRecords(asked: ReadRecordsRequest<T>): ReadRecordsResponse<T> {
        val (from, to) = asked.timeRangeFilter.ms()
        val most = if (asked.ascendingOrder) 0 else asked.pageSize
        return ReadRecordsResponse(Kept.read(asked.recordType, from, to, !asked.ascendingOrder, most), null)
    }

    suspend fun aggregate(asked: AggregateRequest): AggregationResult {
        val (from, to) = asked.timeRangeFilter.ms()
        return sums(asked.metrics, from, to)
    }

    /** The time asleep in [nights], without the times awake in between. */
    private fun slept(nights: List<SleepSessionRecord>): Duration {
        var ms = 0L
        for (n in nights) {
            val asleep =
                n.stages.filter {
                    it.stage != SleepSessionRecord.STAGE_TYPE_AWAKE &&
                        it.stage != SleepSessionRecord.STAGE_TYPE_OUT_OF_BED
                }
            ms +=
                if (n.stages.isEmpty()) n.endTime.toEpochMilli() - n.startTime.toEpochMilli()
                else asleep.sumOf { it.endTime.toEpochMilli() - it.startTime.toEpochMilli() }
        }
        return Duration.ofMillis(ms)
    }

    private suspend fun sums(
        of: Set<AggregateMetric<*>>,
        from: Long,
        to: Long,
    ): AggregationResult {
        val got = HashMap<String, Any>()
        val origins = HashSet<DataOrigin>()
        for (m in of) {
            if (m.name == SleepSessionRecord.SLEPT) {
                val nights = Kept.read(SleepSessionRecord::class, from, to, false, 0)
                if (nights.isNotEmpty()) got[m.name] = slept(nights)
                nights.forEach { origins += it.metadata.dataOrigin }
                continue
            }
            val s = HealthDoor.sums(HealthDoor.quantity(m.kind), from, to, m.how) ?: continue
            m.take(s)?.let { got[m.name] = it }
            s.sources.orEmpty().filterIsInstance<platform.HealthKit.HKSource>().forEach {
                origins += DataOrigin(it.bundleIdentifier)
            }
        }
        return AggregationResult(got, origins)
    }

    suspend fun aggregateGroupByPeriod(asked: AggregateGroupByPeriodRequest): List<AggregationResultGroupedByPeriod> {
        val zone = ZoneId.systemDefault()
        val out = ArrayList<AggregationResultGroupedByPeriod>()
        val (from, to) = asked.timeRangeFilter.locals()
        var at = from
        while (at < to) {
            val next = at.plus(asked.timeRangeSlicer)
            val a = at.atZone(zone).toInstant().toEpochMilli()
            val b = next.atZone(zone).toInstant().toEpochMilli()
            out += AggregationResultGroupedByPeriod(sums(asked.metrics, a, b), at, next)
            at = next
        }
        return out
    }

    suspend fun aggregateGroupByDuration(
        asked: AggregateGroupByDurationRequest
    ): List<AggregationResultGroupedByDuration> {
        val (from, to) = asked.timeRangeFilter.ms()
        val step = asked.timeRangeSlicer.toMillis()
        val out = ArrayList<AggregationResultGroupedByDuration>()
        var at = from
        while (at < to) {
            val end = minOf(at + step, to)
            out +=
                AggregationResultGroupedByDuration(
                    sums(asked.metrics, at, end),
                    Instant.ofEpochMilli(at),
                    Instant.ofEpochMilli(end),
                )
            at += step
        }
        return out
    }

    suspend fun insertRecords(records: List<Record>) {
        val all = records.flatMap { Kept.made(it) }
        if (all.isEmpty()) return
        suspendCancellableCoroutine { c ->
            HealthDoor.store.saveObjects(all) { yes, error ->
                if (!c.isActive) return@saveObjects
                if (yes) c.resume(Unit)
                else c.resumeWithException(IOException(error?.localizedDescription ?: "Health wouldn't keep it"))
            }
        }
    }

    companion object {
        const val SDK_UNAVAILABLE = 1
        const val SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED = 2
        const val SDK_AVAILABLE = 3
        const val ACTION_HEALTH_CONNECT_SETTINGS = "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
        private val one by lazy { HealthConnectClient() }

        fun getSdkStatus(context: Context): Int = if (HealthDoor.here) SDK_AVAILABLE else SDK_UNAVAILABLE

        fun getOrCreate(context: Context): HealthConnectClient = one
    }
}
