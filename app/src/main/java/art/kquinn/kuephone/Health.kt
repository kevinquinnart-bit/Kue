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
 * The health square in the Kue card (v2, 13 December 2026: the trainer for steps; which apps today's steps came from;
 * v1, 12 December 2026, 16:47: "where a watch is being used it should pull that data
 * as well ... a group of 4 of the main icons in a square as default (user can pick)"). Everything is read from Health
 * Connect, where Android keeps what the phone and any watch's app write, so a watch shows here once its own app is set to
 * share with Health Connect. Four are shown; which four is picked in Settings › Kue card.
 */
object Health {
    /** A trainer, side on and tilted heel up, in lines (Kevin, 13 December 2026, 23:44, from his picture). */
    const val TRAINER = "M3.84 12.03L5.38 6.67Q5.92 4.76 7.83 5.31Q8 7.98 10.05 8.01L11.73 6.05Q12.45 5.51 13.17 6.28L16.38 10.76Q20.4 13.04 19.41 16.5M3.15 11.83L19.59 16.55Q20.62 16.84 19.93 17.96Q19.19 19.24 17.8 18.84L3.96 14.87Q2.4 14.43 2.85 12.87ZM6.49 8.67L5.84 10.92M13.36 8.21L14.48 7.59M14.57 9.87L15.69 9.25M7.77 15.97L8.02 15.1M11.23 16.96L11.48 16.09M14.69 17.95L14.94 17.09"

    /**
     * The apps that have put today's steps into Health Connect, by name: a check Kevin can make himself that his watch's
     * app is sharing (13 December 2026: "phone and watch disagree"). Empty when none have, null when not allowed.
     */
    suspend fun sources(context: Context): List<String>? {
        if (!Steps.available(context)) return null
        val client = runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull() ?: return null
        if (Steps.PERMISSION !in runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())) return null
        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val pkgs = runCatching {
            client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(midnight, Instant.now()), pageSize = 500))
                .records.map { it.metadata.dataOrigin.packageName }.distinct()
        }.getOrDefault(emptyList())
        // This phone's own count, whether Health Connect or KueHealth keeps it.
        val kue = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Steps.fromKueHealth(context) }
        val mine = if (pkgs.any { Consensus.isPhone(it) } || (kue != null && kue.together && kue.pieces.isNotEmpty())) listOf("this phone") else emptyList()
        return mine + pkgs.filterNot { Consensus.isPhone(it) }.map { p -> runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(p, 0)).toString() }.getOrDefault(p) }
    }

    /** One reading: its name in Settings, its unit, its drawn icon (filled or in lines) and colour, and its permission. */
    class Kind(val key: String, val name: String, val unit: String, val icon: String, val filled: Boolean, val colour: Color, val permission: String)

    val ALL = listOf(
        Kind("steps", "Steps", "steps", "", true, Color(0xFF3DE554), HealthPermission.getReadPermission(StepsRecord::class)),
        Kind("distance", "Distance", "miles", "M6 20c0-3 3-3 6-6s6-3 6-6M6 8a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 20a2 2 0 1 0 0-4 2 2 0 0 0 0 4z", false, Color(0xFF2FB57A), HealthPermission.getReadPermission(DistanceRecord::class)),
        Kind("sleep", "Sleep", "sleep", "M19.5 14.5A8 8 0 1 1 9.5 4.5a6.5 6.5 0 0 0 10 10z", true, Color(0xFFA45CFF), HealthPermission.getReadPermission(SleepSessionRecord::class)),
        Kind("heart", "Heart rate", "bpm", "M12 20s-7.5-4.6-7.5-10.2A4.2 4.2 0 0 1 12 7.3a4.2 4.2 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z", true, Color(0xFFFF2D55), HealthPermission.getReadPermission(HeartRateRecord::class)),
        Kind("calories", "Calories", "kcal", "M12.2 2.5C12.8 5.6 15.4 7.2 16 9.6C16.5 9.2 16.8 8.4 16.9 7.6C18.4 9.6 19 11.8 19 14A7 7 0 0 1 5 14C5 9.8 10.6 7.6 12.2 2.5Z", true, Color(0xFFFF6A1F), HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)),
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
