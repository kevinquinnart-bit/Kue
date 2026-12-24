// v2026.12.24
package art.kquinn.kuehealth

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import com.google.android.gms.tasks.Task
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The phone's own step count, kept in the background by Google Play services even while KueHealth is shut, with no
 * account and nothing sent anywhere. Phones whose Health Connect already counts the phone's steps don't need it.
 */
object PhoneSteps {
    const val PERMISSION = Manifest.permission.ACTIVITY_RECOGNITION

    fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun here(context: Context) =
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE) ==
            ConnectionResult.SUCCESS

    /** One reading at a time: KueHealth and KuePhone's card can ask together. */
    private val turn = Mutex()

    // Left out of Android's backup: both are about this phone only.
    private fun started(context: Context) = File(context.noBackupFilesDir, "phone-steps-started")

    private fun kept(context: Context) = File(context.noBackupFilesDir, "phone-steps")

    /**
     * The phone's steps by the hour since [from], counting from the first time this is called ([start]; without it,
     * only what is already being counted is read). Null when it can't.
     */
    @SuppressLint("MissingPermission")
    suspend fun read(context: Context, from: Instant, now: Instant, start: Boolean = true): List<Piece>? =
        turn.withLock {
            if (!allowed(context)) return@withLock null
            if (!here(context)) {
                Report.note("phone steps: Google Play services missing or too old")
                return@withLock null
            }
            val client = FitnessLocal.getLocalRecordingClient(context)
            val mark = started(context)
            val since = mark.takeIf { it.exists() }?.readText()?.toLongOrNull()
            val fresh = HashMap<Long, Long>()
            if (since != null)
                runCatching {
                    val answer =
                        client
                            .readData(
                                LocalDataReadRequest.Builder()
                                    .aggregate(LocalDataType.TYPE_STEP_COUNT_DELTA)
                                    .bucketByTime(1, TimeUnit.HOURS)
                                    .setTimeRange(
                                        maxOf(
                                                from,
                                                now.minusSeconds(9 * 86_400).truncatedTo(ChronoUnit.HOURS),
                                            )
                                            .epochSecond,
                                        now.epochSecond,
                                        TimeUnit.SECONDS,
                                    )
                                    .build()
                            )
                            .done()
                    for (b in answer.buckets) {
                        val n =
                            b.dataSets.sumOf { d ->
                                d.dataPoints.sumOf { it.getValue(LocalField.FIELD_STEPS).asInt().toLong() }
                            }
                        if (n > 0) fresh[b.getStartTime(TimeUnit.SECONDS)] = n
                    }
                }
                    .onFailure { Report.note("phone steps read: " + it.message) }
            // Asking again makes it forget what it held, so only the first time, or after a whole day of nothing.
            val dayAgo = now.epochSecond - 86_400
            if (start && (since == null || (since < dayAgo && fresh.keys.none { it >= dayAgo })))
                runCatching {
                    client.subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA).done()
                    mark.writeText(now.epochSecond.toString())
                    Report.note("phone steps: counting started")
                }
                    .onFailure {
                        Report.note("phone steps start: " + it.message)
                        if (since == null) return@withLock null
                    }
            keep(kept(context), fresh, from).map { (at, n) ->
                Piece(Consensus.PHONE_PLAY, Instant.ofEpochSecond(at), Instant.ofEpochSecond(at + 3600), n)
            }
        }

    /** Adds the [fresh] hours to the ones kept in [file] and gives back those since [from]; kept for ten days. */
    fun keep(file: File, fresh: Map<Long, Long>, from: Instant): Map<Long, Long> {
        val all = runCatching {
            file.readLines().mapNotNull { l ->
                l.split(" ").let { p ->
                    (p[0].toLongOrNull() ?: return@mapNotNull null) to
                        (p.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null)
                }
            }
        }
            .getOrDefault(emptyList())
            .toMap()
            .toMutableMap()
        for ((at, n) in fresh) all[at] = maxOf(n, all[at] ?: 0)
        val newest = all.keys.maxOrNull() ?: return emptyMap()
        val live = all.filterKeys { it >= newest - 10 * 86_400 }.toSortedMap()
        if (fresh.isNotEmpty())
            runCatching { file.writeText(live.entries.joinToString("\n") { it.key.toString() + " " + it.value }) }
        return live.filterKeys { it >= from.epochSecond }
    }

    /** Stops the phone counting (the switch in Settings turned off). */
    fun stop(context: Context) {
        if (!started(context).delete()) return
        runCatching { FitnessLocal.getLocalRecordingClient(context).unsubscribe(LocalDataType.TYPE_STEP_COUNT_DELTA) }
        Report.note("phone steps: counting stopped")
    }

    private suspend fun <T> Task<T>.done(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { if (c.isActive) c.resume(it) }
        addOnFailureListener { if (c.isActive) c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }
}
