package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's steps from Health Connect (v1, 12 December 2026). Health Connect is part of Android on Kevin's phone and costs
 * nothing; it holds the day's real total from whatever records steps (Google Fit, Samsung Health, the phone itself). The
 * phone's own step counter only knows steps since it was switched on, so read alone it missed everything before
 * KuePhone first looked each day (Kevin's card showed 14 steps at lunchtime).
 */
object Steps {
    /** The one permission asked for: read steps. */
    val PERMISSION: String = HealthPermission.getReadPermission(StepsRecord::class)

    /** Whether Health Connect is on this phone and ready. */
    fun available(context: Context): Boolean =
        runCatching { HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE }.getOrDefault(false)

    /** Today's total since midnight, or null when Health Connect can't be read (not there, or not allowed yet). */
    suspend fun today(context: Context): Int? {
        if (!available(context)) return null
        return runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            if (PERMISSION !in client.permissionController.getGrantedPermissions()) return null
            val zone = ZoneId.systemDefault()
            val start = LocalDate.now(zone).atStartOfDay(zone).toInstant()
            val got = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, Instant.now())))
            (got[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
        }.onFailure { Report.note("health connect steps: " + it.message) }.getOrNull()
    }

    /** Opens Health Connect, where the steps are kept and where its permissions are set. */
    fun open(context: Context) {
        val tries = listOf(
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS),
            Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"),
        )
        for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        Ui.say("Health Connect isn't on this phone")
    }
}
