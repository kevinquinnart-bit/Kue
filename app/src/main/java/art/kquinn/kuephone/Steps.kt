// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Today's steps, settled between the watch and the phone exactly as KueHealth does it, from Health Connect. Health
 * Connect is part of Android on the phone and costs nothing; it holds the day's real total from whatever records steps
 * (Google Fit, Samsung Health, the phone itself). The phone's own step counter only knows the steps since KuePhone
 * first looked that day.
 */
object Steps {
    /** The one permission asked for: read steps. */
    val PERMISSION: String = HealthPermission.getReadPermission(StepsRecord::class)

    /** Whether Health Connect is on this phone and ready. */
    fun available(context: Context): Boolean = runCatching {
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }
        .getOrDefault(false)

    /** Today's total since midnight, or null when Health Connect can't be read (not there, or not allowed yet). */
    suspend fun today(context: Context): Int? {
        if (!available(context)) return null
        return runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            if (PERMISSION !in client.permissionController.getGrantedPermissions()) return null
            val zone = ZoneId.systemDefault()
            val day = LocalDate.now(zone)
            val start = day.atStartOfDay(zone).toInstant()
            val kue = withContext(Dispatchers.IO) { fromKueHealth(context) }
            if (kue?.together != false)
                runCatching { everyRecord(client, start, day.plusDays(1).atStartOfDay(zone).toInstant()) }
                    .onFailure { Report.note("health connect steps one by one: " + it.message) }
                    .getOrNull()
                    ?.let {
                        return Consensus.settle(it + kue?.pieces.orEmpty(), day, zone).total.toInt()
                    }
            val got =
                client.aggregate(
                    AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, Instant.now()))
                )
            (got[StepsRecord.COUNT_TOTAL] ?: 0L).toInt()
        }
            .onFailure { Report.note("health connect steps: " + it.message) }
            .getOrNull()
    }

    /** Each app's own steps, so the watch's and the phone's can be set beside each other. */
    private suspend fun everyRecord(client: HealthConnectClient, from: Instant, to: Instant): List<Piece> {
        val all = ArrayList<Piece>()
        var page: String? = null
        do {
            val got =
                client.readRecords(
                    ReadRecordsRequest(
                        StepsRecord::class,
                        TimeRangeFilter.between(from, to),
                        pageSize = 5000,
                        pageToken = page,
                    )
                )
            for (r in got.records) r.metadata.dataOrigin.packageName.let {
                all += Piece(if (Consensus.isPhone(it)) Consensus.PHONE else it, r.startTime, r.endTime, r.count)
            }
            page = got.pageToken
        } while (!page.isNullOrEmpty())
        return all
    }

    /** What KueHealth has counted on this phone today, and whether its "Watch and phone together" switch is on. */
    class Shared(val together: Boolean, val pieces: List<Piece>)

    /** The heart rate KueHealth last read off the watch's own face; null when it hasn't. */
    @Volatile
    var face: Health.Beat? = null
        private set

    /** Where KueHealth has them, and says when the watch has been read. */
    val TODAY: Uri = Uri.parse("content://art.kquinn.kuehealth.steps/today")

    /** Asks KueHealth, when it is on this phone; null when it isn't (or is an older one). Call off the main thread. */
    fun fromKueHealth(context: Context): Shared? = runCatching {
        context.contentResolver
            .query(TODAY, null, null, null, null)
            ?.use { c ->
                val pieces = ArrayList<Piece>()
                while (c.moveToNext()) pieces +=
                    Piece(
                        Consensus.PHONE_PLAY,
                        Instant.ofEpochMilli(c.getLong(0)),
                        Instant.ofEpochMilli(c.getLong(1)),
                        c.getLong(2),
                    )
                face =
                    c.extras
                        ?.takeIf { it.getLong("faceAt") > 0 }
                        ?.let { Health.Beat(Instant.ofEpochMilli(it.getLong("faceAt")), it.getLong("face"), "watch") }
                Shared(c.extras?.getBoolean("together", true) ?: true, pieces)
            }
    }
        .onFailure { Report.note("steps from KueHealth: " + it.message) }
        .getOrNull()

    /** Opens Health Connect, where the steps are kept and where its permissions are set. */
    fun open(context: Context) {
        val tries =
            listOf(
                Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS),
                Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"),
            )
        for (i in tries) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
            return
        Ui.say("Health Connect isn't on this phone")
    }
}
