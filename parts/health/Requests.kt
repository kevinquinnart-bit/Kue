// v2026.12.25
package androidx.health.connect.client.request

import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Period
import kotlin.reflect.KClass

class ReadRecordsRequest<T : Record>(
    val recordType: KClass<T>,
    val timeRangeFilter: TimeRangeFilter,
    val ascendingOrder: Boolean = true,
    val pageSize: Int = 1000,
    val pageToken: String? = null,
)

class AggregateRequest(val metrics: Set<AggregateMetric<*>>, val timeRangeFilter: TimeRangeFilter)

class AggregateGroupByPeriodRequest(
    val metrics: Set<AggregateMetric<*>>,
    val timeRangeFilter: TimeRangeFilter,
    val timeRangeSlicer: Period,
)

class AggregateGroupByDurationRequest(
    val metrics: Set<AggregateMetric<*>>,
    val timeRangeFilter: TimeRangeFilter,
    val timeRangeSlicer: Duration,
)
