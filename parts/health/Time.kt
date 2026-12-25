// v2026.12.25
package androidx.health.connect.client.time

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class TimeRangeFilter private constructor(private val from: Any, private val to: Any) {
    private fun ms(at: Any): Long =
        (at as? Instant ?: (at as LocalDateTime).atZone(ZoneId.systemDefault()).toInstant()).toEpochMilli()

    private fun local(at: Any): LocalDateTime =
        at as? LocalDateTime ?: LocalDateTime.ofInstant(at as Instant, ZoneId.systemDefault())

    internal fun ms(): Pair<Long, Long> = ms(from) to ms(to)

    internal fun locals(): Pair<LocalDateTime, LocalDateTime> = local(from) to local(to)

    companion object {
        fun after(from: Instant): TimeRangeFilter = TimeRangeFilter(from, Instant.now())

        fun between(from: Instant, to: Instant): TimeRangeFilter = TimeRangeFilter(from, to)

        fun between(from: LocalDateTime, to: LocalDateTime): TimeRangeFilter = TimeRangeFilter(from, to)
    }
}
