package art.kquinn.kuehealth

// v0.2 (18 December 2026): steps settled between the watch and the phone (Kevin: "at least 2 sources of recording and
// maybe make a consensus from that because I left my watch off the other day but my phone was on me").

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.fitness.FitnessLocal
import com.google.android.gms.fitness.LocalRecordingClient
import com.google.android.gms.fitness.data.LocalDataType
import com.google.android.gms.fitness.data.LocalField
import com.google.android.gms.fitness.request.LocalDataReadRequest
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Some steps counted by one [source] between two times. */
data class Piece(val source: String, val start: Instant, val end: Instant, val count: Long)

/** A day settled between its sources: the [total], what each counted, and what the phone added that the rest missed. */
data class Settled(val total: Long, val parts: Map<String, Long>, val phoneAdded: Long)

/**
 * One count from several. The same walk is counted by the watch AND the phone, so they are never added together. Each
 * hour is settled by itself: counts close to the highest agree, and their middle is taken; one far below means that
 * device wasn't on Kevin for that hour, so it is left out. A watch on the bedside table is filled in by the phone, and a
 * phone on the desk by the watch.
 */
object Consensus {
    /** The phone's own count, kept by Health Connect. */
    const val PHONE = "phone"
    /** The phone's own count, kept by Google Play services (the same feet as [PHONE], so never a second opinion). */
    const val PHONE_PLAY = "phone-play"

    /** Within a fifth of the highest is agreeing. */
    private const val CLOSE = 0.8
    private val LONG = Duration.ofMinutes(75).toMillis()
    private const val HOUR = 3_600_000L

    /** Health Connect's names for steps counted by the phone itself: "android" before June 2026, a made-up one since. */
    fun isPhone(pkg: String) = pkg == "android" || pkg.startsWith("com.android.healthconnect.phone")

    fun settle(pieces: List<Piece>, day: LocalDate, zone: ZoneId): Settled {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val hours = ((to - from + HOUR - 1) / HOUR).toInt() // 23 or 25 when the clocks change.
        val counted = HashMap<String, DoubleArray>()
        // Hours that can only be compared together: a source gave one count across them (some apps share one a day).
        val joined = BooleanArray(hours)
        for (p in pieces) {
            val a = p.start.toEpochMilli()
            val b = p.end.toEpochMilli().coerceAtLeast(a + 1)
            if (b <= from || a >= to || p.count <= 0) continue
            val first = ((a.coerceAtLeast(from) - from) / HOUR).toInt()
            val last = ((b.coerceAtMost(to) - 1 - from) / HOUR).toInt()
            val mine = counted.getOrPut(p.source) { DoubleArray(hours) }
            for (h in first..last) {
                val over = minOf(b, from + (h + 1) * HOUR) - maxOf(a, from + h * HOUR)
                mine[h] += p.count * over.toDouble() / (b - a)
                if (b - a > LONG && h < last) joined[h] = true
            }
        }
        var total = 0.0
        var added = 0.0
        val parts = LinkedHashMap<String, Double>()
        var h = 0
        while (h < hours) {
            var end = h
            while (joined[end]) end++
            val here = counted.mapValues { (_, v) -> (h..end).sumOf { v[it] } }.toMutableMap()
            // The phone counted twice over is still one phone: whichever kept more.
            here.remove(PHONE_PLAY)?.let { here[PHONE] = maxOf(it, here[PHONE] ?: 0.0) }
            for ((s, n) in here) parts[s] = (parts[s] ?: 0.0) + n
            val top = here.values.maxOrNull() ?: 0.0
            if (top > 0) {
                val agree = here.filterValues { it >= top * CLOSE }
                val settled = agree.values.average()
                total += settled
                if (agree.keys == setOf(PHONE) && here.size > 1) added += settled - here.filterKeys { it != PHONE }.values.max()
            }
            h = end + 1
        }
        return Settled(Math.round(total), parts.mapValues { Math.round(it.value) }.filterValues { it > 0 }, Math.round(added))
    }

    /**
     * How far the settled steps went. The watch's own distance when its count stands; otherwise stretched or shrunk to
     * match; on a day it has none, the week's usual step length ([stride], metres).
     */
    fun metres(settled: Long, steps: Long, metres: Double, stride: Double?): Double = when {
        settled == steps -> metres
        steps > 0 && metres / steps in SANE -> metres * settled / steps
        stride != null && stride in SANE -> settled * stride
        else -> metres
    }

    /** A believable step length. */
    private val SANE = 0.3..1.5
}

/**
 * The phone's own step count, kept in the background by Google Play services even while KueHealth is shut, with no
 * account and nothing sent anywhere. Phones whose Health Connect already counts the phone's steps don't need it.
 */
object PhoneSteps {
    const val PERMISSION = Manifest.permission.ACTIVITY_RECOGNITION

    fun allowed(context: Context) =
        android.os.Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun here(context: Context) = GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context, LocalRecordingClient.LOCAL_RECORDING_CLIENT_MIN_VERSION_CODE) == ConnectionResult.SUCCESS

    // Left out of Android's backup: both are about this phone only.
    private fun started(context: Context) = File(context.noBackupFilesDir, "phone-steps-started")
    private fun kept(context: Context) = File(context.noBackupFilesDir, "phone-steps")

    /** The phone's steps by the hour since [from], counting from the first time this is called. Null when it can't. */
    @SuppressLint("MissingPermission")
    suspend fun read(context: Context, from: Instant, now: Instant): List<Piece>? {
        if (!allowed(context)) return null
        if (!here(context)) { Report.note("phone steps: Google Play services missing or too old"); return null }
        val client = FitnessLocal.getLocalRecordingClient(context)
        val mark = started(context)
        val since = mark.takeIf { it.exists() }?.readText()?.toLongOrNull()
        val fresh = HashMap<Long, Long>()
        if (since != null) runCatching {
            val answer = client.readData(
                LocalDataReadRequest.Builder().aggregate(LocalDataType.TYPE_STEP_COUNT_DELTA).bucketByTime(1, TimeUnit.HOURS)
                    .setTimeRange(from.epochSecond, now.epochSecond, TimeUnit.SECONDS).build(),
            ).done()
            for (b in answer.buckets) {
                val n = b.dataSets.sumOf { d -> d.dataPoints.sumOf { it.getValue(LocalField.FIELD_STEPS).asInt().toLong() } }
                if (n > 0) fresh[b.getStartTime(TimeUnit.SECONDS)] = n
            }
        }.onFailure { Report.note("phone steps read: " + it.message) }
        // Asking again makes it forget what it held, so only the first time, or after a whole day of nothing.
        val dayAgo = now.epochSecond - 86_400
        if (since == null || (since < dayAgo && fresh.keys.none { it >= dayAgo })) runCatching {
            client.subscribe(LocalDataType.TYPE_STEP_COUNT_DELTA).done()
            mark.writeText(now.epochSecond.toString())
            Report.note("phone steps: counting started")
        }.onFailure { Report.note("phone steps start: " + it.message); if (since == null) return null }
        return keep(kept(context), fresh, from).map { (at, n) -> Piece(Consensus.PHONE_PLAY, Instant.ofEpochSecond(at), Instant.ofEpochSecond(at + 3600), n) }
    }

    /** Adds the [fresh] hours to the ones kept in [file], drops those before [from], and gives back all of them. */
    fun keep(file: File, fresh: Map<Long, Long>, from: Instant): Map<Long, Long> {
        val all = runCatching { file.readLines().mapNotNull { l -> l.split(" ").let { p -> (p[0].toLongOrNull() ?: return@mapNotNull null) to (p.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null) } } }
            .getOrDefault(emptyList()).toMap().toMutableMap()
        for ((at, n) in fresh) all[at] = maxOf(n, all[at] ?: 0)
        val live = all.filterKeys { it >= from.epochSecond }.toSortedMap()
        runCatching { file.writeText(live.entries.joinToString("\n") { it.key.toString() + " " + it.value }) }
        return live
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
