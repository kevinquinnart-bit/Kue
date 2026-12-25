// v2026.12.25
package androidx.work

import android.app.Notification
import android.content.Context
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kue.base.Kinds
import kue.base.Phone
import kue.base.nowMillis
import kue.base.synchronized

/** Small values handed to work and back. */
class Data internal constructor(private val all: Map<String, Any?>) {
    fun getString(name: String): String? = all[name] as? String

    fun getInt(name: String, other: Int): Int = all[name] as? Int ?: other

    fun getLong(name: String, other: Long): Long = all[name] as? Long ?: other

    fun getBoolean(name: String, other: Boolean): Boolean = all[name] as? Boolean ?: other

    @Suppress("UNCHECKED_CAST") fun getStringArray(name: String): Array<String>? = all[name] as? Array<String>

    val keyValueMap: Map<String, Any?>
        get() = all

    class Builder {
        private val all = LinkedHashMap<String, Any?>()

        fun putString(name: String, value: String?): Builder = apply { all[name] = value }

        fun putInt(name: String, value: Int): Builder = apply { all[name] = value }

        fun putLong(name: String, value: Long): Builder = apply { all[name] = value }

        fun putBoolean(name: String, value: Boolean): Builder = apply { all[name] = value }

        fun putAll(more: Map<String, Any?>): Builder = apply { all.putAll(more) }

        fun build(): Data = Data(all)
    }

    companion object {
        val EMPTY = Data(emptyMap())
    }
}

fun workDataOf(vararg pairs: Pair<String, Any?>): Data = Data(pairs.toMap())

class WorkerParameters
internal constructor(val inputData: Data, val id: UUID, val tags: Set<String>, val runAttemptCount: Int)

class ForegroundInfo(val notificationId: Int, val notification: Notification, val kind: Int = 0)

abstract class ListenableWorker(val applicationContext: Context, private val params: WorkerParameters) {
    val inputData: Data
        get() = params.inputData

    val id: UUID
        get() = params.id

    val tags: Set<String>
        get() = params.tags

    val runAttemptCount: Int
        get() = params.runAttemptCount

    var isStopped: Boolean = false
        internal set

    internal abstract suspend fun go(): Result

    sealed class Result {
        class Success internal constructor(val data: Data) : Result()

        class Failure internal constructor(val data: Data) : Result()

        class Retry internal constructor() : Result()

        companion object {
            fun success(): Result = Success(Data.EMPTY)

            fun success(data: Data): Result = Success(data)

            fun failure(): Result = Failure(Data.EMPTY)

            fun failure(data: Data): Result = Failure(data)

            fun retry(): Result = Retry()
        }
    }
}

abstract class CoroutineWorker(context: Context, params: WorkerParameters) : ListenableWorker(context, params) {
    abstract suspend fun doWork(): Result

    open suspend fun getForegroundInfo(): ForegroundInfo = throw IllegalStateException("Not implemented")

    suspend fun setForeground(info: ForegroundInfo) {}

    suspend fun setProgress(data: Data) {}

    override suspend fun go(): Result = doWork()
}

abstract class Worker(context: Context, params: WorkerParameters) : ListenableWorker(context, params) {
    abstract fun doWork(): Result

    override suspend fun go(): Result = doWork()
}

enum class NetworkType {
    NOT_REQUIRED,
    CONNECTED,
    UNMETERED,
    NOT_ROAMING,
    METERED,
}

enum class ExistingPeriodicWorkPolicy {
    KEEP,
    REPLACE,
    UPDATE,
    CANCEL_AND_REENQUEUE,
}

enum class ExistingWorkPolicy {
    REPLACE,
    KEEP,
    APPEND,
    APPEND_OR_REPLACE,
}

enum class OutOfQuotaPolicy {
    RUN_AS_NON_EXPEDITED_WORK_REQUEST,
    DROP_WORK_REQUEST,
}

enum class BackoffPolicy {
    EXPONENTIAL,
    LINEAR,
}

class Constraints private constructor(internal val network: NetworkType) {
    class Builder {
        private var network = NetworkType.NOT_REQUIRED

        fun setRequiredNetworkType(to: NetworkType): Builder = apply { network = to }

        fun setRequiresCharging(on: Boolean): Builder = this

        fun setRequiresBatteryNotLow(on: Boolean): Builder = this

        fun setRequiresStorageNotLow(on: Boolean): Builder = this

        fun setRequiresDeviceIdle(on: Boolean): Builder = this

        fun build(): Constraints = Constraints(network)
    }

    companion object {
        val NONE = Builder().build()
    }
}

open class WorkRequest
internal constructor(
    internal val kind: KClass<*>,
    internal val every: Long,
    internal val wait: Long,
    internal val data: Data,
    internal val tags: Set<String>,
    internal val needs: Constraints,
) {
    val id: UUID = UUID.randomUUID()

    @Suppress("UNCHECKED_CAST")
    abstract class Builder<B : Builder<B, W>, W : WorkRequest>(internal val kind: KClass<*>) {
        internal var wait = 0L
        internal var data = Data.EMPTY
        internal val tags = HashSet<String>()
        internal var needs = Constraints.NONE

        fun setInitialDelay(n: Long, unit: TimeUnit): B = apply { wait = unit.toMillis(n) } as B

        fun setInitialDelay(n: Duration): B = apply { wait = n.toMillis() } as B

        fun setInputData(to: Data): B = apply { data = to } as B

        fun setConstraints(to: Constraints): B = apply { needs = to } as B

        fun setBackoffCriteria(how: BackoffPolicy, n: Long, unit: TimeUnit): B = this as B

        fun setExpedited(how: OutOfQuotaPolicy): B = this as B

        fun addTag(tag: String): B = apply { tags += tag } as B

        abstract fun build(): W
    }
}

class PeriodicWorkRequest private constructor(b: Builder, every: Long) :
    WorkRequest(b.kind, every, b.wait, b.data, b.tags, b.needs) {
    class Builder(kind: KClass<*>, every: Long, unit: TimeUnit) :
        WorkRequest.Builder<Builder, PeriodicWorkRequest>(kind) {
        private val gap = unit.toMillis(every)

        override fun build(): PeriodicWorkRequest = PeriodicWorkRequest(this, gap)
    }
}

class OneTimeWorkRequest private constructor(b: Builder) : WorkRequest(b.kind, 0, b.wait, b.data, b.tags, b.needs) {
    class Builder(kind: KClass<*>) : WorkRequest.Builder<Builder, OneTimeWorkRequest>(kind) {
        override fun build(): OneTimeWorkRequest = OneTimeWorkRequest(this)
    }
}

inline fun <reified W : ListenableWorker> PeriodicWorkRequestBuilder(
    every: Long,
    unit: TimeUnit,
): PeriodicWorkRequest.Builder = PeriodicWorkRequest.Builder(W::class, every, unit)

inline fun <reified W : ListenableWorker> PeriodicWorkRequestBuilder(
    every: Long,
    unit: TimeUnit,
    within: Long,
    of: TimeUnit,
): PeriodicWorkRequest.Builder = PeriodicWorkRequest.Builder(W::class, every, unit)

inline fun <reified W : ListenableWorker> PeriodicWorkRequestBuilder(every: Duration): PeriodicWorkRequest.Builder =
    PeriodicWorkRequest.Builder(W::class, every.toMillis(), TimeUnit.MILLISECONDS)

inline fun <reified W : ListenableWorker> OneTimeWorkRequestBuilder(): OneTimeWorkRequest.Builder =
    OneTimeWorkRequest.Builder(W::class)

class WorkInfo(val id: UUID, val state: State) {
    enum class State {
        ENQUEUED,
        RUNNING,
        SUCCEEDED,
        FAILED,
        BLOCKED,
        CANCELLED,
    }
}

/**
 * Work done out of sight. An iPhone lets an app work while it is open, and now and then for a moment while it is
 * closed: what is due is done as soon as either comes.
 */
class WorkManager private constructor() {
    private class Held(val name: String, val request: WorkRequest) {
        var job: Job? = null
        var next = 0L
        var tries = 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val all = LinkedHashMap<String, Held>()

    private val prefs
        get() = Phone.app.getSharedPreferences("kue-work", Context.MODE_PRIVATE)

    fun enqueueUniquePeriodicWork(name: String, how: ExistingPeriodicWorkPolicy, request: PeriodicWorkRequest) {
        val was = prefs.getLong("next:$name", 0L)
        if (how == ExistingPeriodicWorkPolicy.KEEP && synchronized(all) { name in all }) return
        val fresh = was == 0L || how != ExistingPeriodicWorkPolicy.KEEP && how != ExistingPeriodicWorkPolicy.UPDATE
        put(name, request, if (fresh) nowMillis() + request.wait else was)
    }

    fun enqueueUniqueWork(name: String, how: ExistingWorkPolicy, request: OneTimeWorkRequest) {
        if (how == ExistingWorkPolicy.KEEP && synchronized(all) { name in all }) return
        put(name, request, nowMillis() + request.wait)
    }

    fun enqueue(request: WorkRequest) = put(request.id.toString(), request, nowMillis() + request.wait)

    fun cancelUniqueWork(name: String) {
        synchronized(all) { all.remove(name) }?.job?.cancel()
        prefs.edit().remove("next:$name").apply()
    }

    fun cancelAllWorkByTag(tag: String) {
        val names = synchronized(all) { all.values.filter { tag in it.request.tags }.map { it.name } }
        names.forEach { cancelUniqueWork(it) }
    }

    fun cancelWorkById(id: UUID) {
        synchronized(all) { all.values.firstOrNull { it.request.id == id } }?.let { cancelUniqueWork(it.name) }
    }

    private fun put(name: String, request: WorkRequest, next: Long) {
        val held = Held(name, request)
        held.next = next
        synchronized(all) { all.put(name, held) }?.job?.cancel()
        if (request.every > 0) prefs.edit().putLong("next:$name", next).apply()
        wait(held)
    }

    private fun wait(held: Held) {
        held.job = scope.launch {
            delay((held.next - nowMillis()).coerceAtLeast(0))
            run(held)
        }
    }

    private suspend fun run(held: Held) {
        val r = held.request
        val make = Kinds.workers[r.kind]
        val said =
            if (make == null) ListenableWorker.Result.failure()
            else
                try {
                    make(Phone.app, WorkerParameters(r.data, r.id, r.tags, held.tries)).go()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    ListenableWorker.Result.failure()
                }
        val now = nowMillis()
        if (said is ListenableWorker.Result.Retry && held.tries < 5) {
            held.tries++
            held.next = now + 30_000L * (1 shl held.tries)
        } else if (r.every > 0) {
            held.tries = 0
            held.next = maxOf(held.next + r.every, now + r.every / 2)
        } else {
            synchronized(all) { if (all[held.name] === held) all.remove(held.name) }
            return
        }
        if (synchronized(all) { all[held.name] !== held }) return
        if (r.every > 0) prefs.edit().putLong("next:" + held.name, held.next).apply()
        wait(held)
    }

    /** Everything due by now, done one after another: for the moments the phone gives a closed app. */
    internal suspend fun due() {
        for (h in synchronized(all) { all.values.filter { it.next <= nowMillis() } }) {
            h.job?.cancel()
            run(h)
        }
    }

    /** When the next work is due; 0 when there is none. */
    internal fun next(): Long =
        synchronized(all) { all.values.filter { it.request.every > 0 }.minOfOrNull { it.next } ?: 0L }

    companion object {
        private val one = WorkManager()

        fun getInstance(context: Context): WorkManager = one
    }
}
