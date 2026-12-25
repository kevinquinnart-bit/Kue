// v2026.12.25
package android.app.usage

/** How long each app was used, which an iPhone tells nobody else. */
class UsageStats {
    val totalTimeInForeground = 0L
    val lastTimeUsed = 0L
}

class UsageStatsManager {
    fun queryAndAggregateUsageStats(from: Long, to: Long): Map<String, UsageStats> = emptyMap()
}
