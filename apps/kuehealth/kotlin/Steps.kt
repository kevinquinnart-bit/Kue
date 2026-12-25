// v2026.12.25
package art.kquinn.kuehealth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kue.parts.HealthDoor
import platform.CoreMotion.CMPedometer

/** The phone's own step count, which an iPhone keeps for a week whether or not KueHealth is open. */
object PhoneSteps {
    const val PERMISSION = Manifest.permission.ACTIVITY_RECOGNITION
    private val counter by lazy { CMPedometer() }

    fun allowed(context: Context) = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** The phone's steps by the hour since [from]. Null when it can't. */
    suspend fun read(context: Context, from: Instant, now: Instant, start: Boolean = true): List<Piece>? {
        if (!allowed(context) || !CMPedometer.isStepCountingAvailable()) return null
        var at = maxOf(from, now.minusSeconds(7 * 86_400)).truncatedTo(ChronoUnit.HOURS)
        val out = ArrayList<Piece>()
        while (at < now) {
            val end = minOf(at.plusSeconds(3600), now)
            val n = count(at, end)
            if (n > 0) out += Piece(Consensus.PHONE_PLAY, at, end, n)
            at = at.plusSeconds(3600)
        }
        return out
    }

    private suspend fun count(from: Instant, to: Instant): Long = suspendCancellableCoroutine { c ->
        counter.queryPedometerDataFromDate(
            HealthDoor.date(from.toEpochMilli()),
            HealthDoor.date(to.toEpochMilli()),
        ) { got, _ ->
            if (c.isActive) c.resume(got?.numberOfSteps?.longValue ?: 0L)
        }
    }

    fun stop(context: Context) {}
}
