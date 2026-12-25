// v2026.12.25
package androidx.health.connect.client.aggregate

import androidx.health.connect.client.records.metadata.DataOrigin
import java.time.Instant
import java.time.LocalDateTime
import platform.HealthKit.HKStatistics
import platform.HealthKit.HKStatisticsOptions

/** One sum that can be asked for: of which readings, how, and what it comes out as. */
class AggregateMetric<T : Any>
internal constructor(
    internal val name: String,
    internal val kind: String?,
    internal val how: HKStatisticsOptions,
    internal val take: (HKStatistics) -> T?,
)

class AggregationResult internal constructor(private val got: Map<String, Any>, val dataOrigins: Set<DataOrigin>) {
    @Suppress("UNCHECKED_CAST") operator fun <T : Any> get(of: AggregateMetric<T>): T? = got[of.name] as T?
}

class AggregationResultGroupedByPeriod
internal constructor(val result: AggregationResult, val startTime: LocalDateTime, val endTime: LocalDateTime)

class AggregationResultGroupedByDuration
internal constructor(val result: AggregationResult, val startTime: Instant, val endTime: Instant)
