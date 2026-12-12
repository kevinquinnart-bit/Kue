package art.kquinn.kuephone

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * The health square in the Kue card (v1, 12 December 2026, 16:47: "where a watch is being used it should pull that data
 * as well ... a group of 4 of the main icons in a square as default (user can pick)"). Everything is read from Health
 * Connect, where Android keeps what the phone and any watch's app write, so a watch shows here once its own app is set to
 * share with Health Connect. Four are shown; which four is picked in Settings › Kue card.
 */
object Health {
    /** One reading: its name in Settings, its unit, its drawn icon (filled or in lines) and colour, and its permission. */
    class Kind(val key: String, val name: String, val unit: String, val icon: String, val filled: Boolean, val colour: Color, val permission: String)

    val ALL = listOf(
        Kind("steps", "Steps", "steps", "", true, Color(0xFF4CC36A), HealthPermission.getReadPermission(StepsRecord::class)),
        Kind("distance", "Distance", "miles", "M6 20c0-3 3-3 6-6s6-3 6-6M6 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 20a2 2 0 1 0 0-4 2 2 0 0 0 0 4z", false, Color(0xFF2FB57A), HealthPermission.getReadPermission(DistanceRecord::class)),
        Kind("sleep", "Sleep", "sleep", "M19.5 14.5A8 8 0 1 1 9.5 4.5a6.5 6.5 0 0 0 10 10z", true, Color(0xFF8B6CF0), HealthPermission.getReadPermission(SleepSessionRecord::class)),
        Kind("heart", "Heart rate", "bpm", "M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z", true, Color(0xFFF0505A), HealthPermission.getReadPermission(HeartRateRecord::class)),
        Kind("calories", "Calories", "kcal", "M12 21a6 6 0 0 0 6-6c0-4.2-3.2-6.5-4.2-11-1.2 2.8-2.3 3.8-3.8 5C8.4 10.6 6 12.4 6 15a6 6 0 0 0 6 6z", true, Color(0xFFFF6A3D), HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)),
        Kind("oxygen", "Blood oxygen", "oxygen", "M12 3s6 6.6 6 11a6 6 0 0 1-12 0c0-4.4 6-11 6-11z", true, Color(0xFF3EC6D8), HealthPermission.getReadPermission(OxygenSaturationRecord::class)),
    )

    fun kind(key: String): Kind? = ALL.firstOrNull { it.key == key }

    /** The ones picked for the square, in the order above. */
    val chosen: List<Kind> get() = ALL.filter { it.key in Phone.cardHealth }

    /** Permissions for everything picked (steps always). */
    val permissions: Set<String> get() = (chosen.map { it.permission } + Steps.PERMISSION).toSet()

    /** Whether every picked reading is allowed. */
    suspend fun allowed(context: Context): Boolean = runCatching {
        Steps.available(context) && HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions().containsAll(permissions)
    }.getOrDefault(false)

    /** The picked readings (not steps, which the card already reads), as shown: key to value, null when there's none. */
    suspend fun read(context: Context): Map<String, String?> {
        if (!Steps.available(context)) return emptyMap()
        val client = runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() ?: return emptyMap()
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val out = HashMap<String, String?>()
        for (k in chosen) {
            if (k.key == "steps") continue
            if (k.permission !in granted) { out[k.key] = null; continue }
            out[k.key] = runCatching {
                when (k.key) {
                    "distance" -> client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), TimeRangeFilter.between(midnight, now)))[DistanceRecord.DISTANCE_TOTAL]
                        ?.let { String.format(Locale.UK, "%.2f", it.inMeters / 1609.344) }
                    // Last night: from 6pm yesterday to now.
                    "sleep" -> client.aggregate(AggregateRequest(setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), TimeRangeFilter.between(midnight.minus(Duration.ofHours(6)), now)))[SleepSessionRecord.SLEEP_DURATION_TOTAL]
                        ?.takeIf { !it.isZero }?.let { it.toHours().toString() + "h " + (it.toMinutes() % 60).toString().padStart(2, '0') }
                    // The latest reading in the last day.
                    "heart" -> client.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.after(now.minus(Duration.ofDays(1))), ascendingOrder = false, pageSize = 1))
                        .records.firstOrNull()?.samples?.maxByOrNull { it.time }?.beatsPerMinute?.toString()
                    "calories" -> client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), TimeRangeFilter.between(midnight, now)))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]
                        ?.let { Math.round(it.inKilocalories).toString() }
                    "oxygen" -> client.readRecords(ReadRecordsRequest(OxygenSaturationRecord::class, TimeRangeFilter.after(now.minus(Duration.ofDays(1))), ascendingOrder = false, pageSize = 1))
                        .records.firstOrNull()?.percentage?.value?.let { Math.round(it).toString() + "%" }
                    else -> null
                }
            }.onFailure { Report.note("health connect " + k.key + ": " + it.message) }.getOrNull()
        }
        return out
    }
}
