// v2026.12.30
package java.util.concurrent

import java.lang.Runnable
import java.lang.System
import java.lang.Thread
import java.util.Collections
import kue.base.synchronized
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

open class ExecutionException(message: String?, cause: Throwable?) : Exception(message, cause)

open class TimeoutException(message: String? = null) : Exception(message)

open class RejectedExecutionException(message: String? = null) : RuntimeException(message)

typealias CancellationException = kotlin.coroutines.cancellation.CancellationException

enum class TimeUnit(internal val nanos: Long) {
    NANOSECONDS(1),
    MICROSECONDS(1000),
    MILLISECONDS(1_000_000),
    SECONDS(1_000_000_000L),
    MINUTES(60_000_000_000L),
    HOURS(3_600_000_000_000L),
    DAYS(86_400_000_000_000L);

    private fun to(n: Long, unit: TimeUnit): Long =
        if (nanos >= unit.nanos) n * (nanos / unit.nanos) else n / (unit.nanos / nanos)

    fun toNanos(n: Long): Long = to(n, NANOSECONDS)

    fun toMicros(n: Long): Long = to(n, MICROSECONDS)

    fun toMillis(n: Long): Long = to(n, MILLISECONDS)

    fun toSeconds(n: Long): Long = to(n, SECONDS)

    fun toMinutes(n: Long): Long = to(n, MINUTES)

    fun toHours(n: Long): Long = to(n, HOURS)

    fun toDays(n: Long): Long = to(n, DAYS)

    fun convert(n: Long, from: TimeUnit): Long = from.to(n, this)

    fun sleep(n: Long) = Thread.sleep(toMillis(n))
}

fun interface Callable<T> {
    fun call(): T
}

fun interface Executor {
    fun execute(task: Runnable)
}

fun interface ThreadFactory {
    fun newThread(task: Runnable): Thread
}

private fun NSCondition.pause(end: NSDate?): Boolean =
    if (end == null) {
        wait()
        true
    } else waitUntilDate(end)

/** Opens once it has been counted down to nothing. */
class CountDownLatch(count: Int) {
    private val gate = NSCondition()
    private var left = count

    val count: Long
        get() = left.toLong()

    fun countDown() {
        gate.lock()
        if (left > 0) left--
        if (left == 0) gate.broadcast()
        gate.unlock()
    }

    fun await() {
        gate.lock()
        while (left > 0) gate.wait()
        gate.unlock()
    }

    fun await(time: Long, unit: TimeUnit): Boolean {
        val end = NSDate.dateWithTimeIntervalSinceNow(unit.toMillis(time) / 1000.0)
        gate.lock()
        while (left > 0) if (!gate.waitUntilDate(end)) break
        val open = left == 0
        gate.unlock()
        return open
    }
}

class Semaphore(private var free: Int) {
    private val gate = NSCondition()

    fun acquire() {
        gate.lock()
        while (free <= 0) gate.wait()
        free--
        gate.unlock()
    }

    fun tryAcquire(): Boolean {
        gate.lock()
        val got = free > 0
        if (got) free--
        gate.unlock()
        return got
    }

    fun release() {
        gate.lock()
        free++
        gate.signal()
        gate.unlock()
    }
}

interface Future<T> {
    val isDone: Boolean
    val isCancelled: Boolean

    fun cancel(interrupt: Boolean): Boolean

    fun get(): T

    fun get(time: Long, unit: TimeUnit): T
}

class FutureTask<T>(private val work: Callable<T>) : Future<T>, Runnable {
    private val gate = NSCondition()
    private var result: Result<T>? = null
    override var isCancelled = false
        private set

    override val isDone: Boolean
        get() = result != null || isCancelled

    override fun run() {
        if (isCancelled) return
        val got = runCatching { work.call() }
        gate.lock()
        result = got
        gate.broadcast()
        gate.unlock()
    }

    override fun cancel(interrupt: Boolean): Boolean {
        gate.lock()
        val can = result == null
        if (can) isCancelled = true
        gate.broadcast()
        gate.unlock()
        return can
    }

    private fun wait(end: NSDate?): T {
        gate.lock()
        while (!isDone) if (!gate.pause(end)) break
        gate.unlock()
        if (isCancelled) throw kotlin.coroutines.cancellation.CancellationException("cancelled")
        val got = result ?: throw TimeoutException()
        got.exceptionOrNull()?.let {
            throw ExecutionException(it.toString(), it)
        }
        return got.getOrThrow()
    }

    override fun get(): T = wait(null)

    override fun get(time: Long, unit: TimeUnit): T =
        wait(NSDate.dateWithTimeIntervalSinceNow(unit.toMillis(time) / 1000.0))
}

typealias ScheduledFuture<T> = FutureTask<T>

/** Several threads that share out what they are given. */
open class ExecutorService internal constructor(private val most: Int, private val made: ThreadFactory? = null) :
    Executor {
    private class Job(val at: Long, val order: Long, val task: Runnable, val every: Long = 0)

    private val gate = NSCondition()
    private val waiting = ArrayList<Job>()
    private var threads = 0
    private var idle = 0
    private var count = 0L
    var isShutdown = false
        private set

    val isTerminated: Boolean
        get() = isShutdown && threads == 0

    private fun now() = System.nanoTime()

    private fun put(job: Job) {
        gate.lock()
        if (isShutdown) {
            gate.unlock()
            throw RejectedExecutionException("shut down")
        }
        waiting += job
        val more = idle == 0 && threads < most
        if (more) threads++
        gate.signal()
        gate.unlock()
        if (more) (made?.newThread(Runnable { work() }) ?: Thread(Runnable { work() }, "kue-pool")).start()
    }

    private fun work() {
        gate.lock()
        while (true) {
            val next = waiting.minWithOrNull(compareBy({ it.at }, { it.order }))
            val now = now()
            if (next != null && next.at <= now) {
                waiting.remove(next)
                gate.unlock()
                try {
                    next.task.run()
                } catch (e: Throwable) {
                    Thread.getDefaultUncaughtExceptionHandler()?.uncaughtException(Thread.currentThread(), e)
                }
                gate.lock()
                if (next.every > 0 && !isShutdown) waiting += Job(now() + next.every, count++, next.task, next.every)
                continue
            }
            if (isShutdown && next == null) break
            idle++
            val rested = if (next != null) (next.at - now) / 1e9 else 20.0
            val woken = gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(rested))
            idle--
            if (!woken && waiting.isEmpty()) break
        }
        threads--
        gate.broadcast()
        gate.unlock()
    }

    override fun execute(task: Runnable) = put(Job(0, count++, task))

    fun submit(task: Runnable): Future<Unit> = FutureTask<Unit>(Callable { task.run() }).also { execute(it) }

    fun <T> submit(task: Callable<T>): Future<T> = FutureTask(task).also { execute(it) }

    fun schedule(task: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<Unit> =
        FutureTask<Unit>(Callable { task.run() }).also { put(Job(now() + unit.toNanos(delay), count++, it)) }

    fun scheduleWithFixedDelay(task: Runnable, first: Long, every: Long, unit: TimeUnit) =
        put(Job(now() + unit.toNanos(first), count++, task, unit.toNanos(every)))

    fun scheduleAtFixedRate(task: Runnable, first: Long, every: Long, unit: TimeUnit) =
        scheduleWithFixedDelay(task, first, every, unit)

    fun shutdown() {
        gate.lock()
        isShutdown = true
        gate.broadcast()
        gate.unlock()
    }

    fun shutdownNow(): List<Runnable> {
        gate.lock()
        val left = waiting.map { it.task }
        waiting.clear()
        isShutdown = true
        gate.broadcast()
        gate.unlock()
        return left
    }

    fun awaitTermination(time: Long, unit: TimeUnit): Boolean {
        val end = NSDate.dateWithTimeIntervalSinceNow(unit.toMillis(time) / 1000.0)
        gate.lock()
        while (threads > 0) if (!gate.waitUntilDate(end)) break
        val over = threads == 0
        gate.unlock()
        return over
    }
}

typealias ScheduledExecutorService = ExecutorService

object Executors {
    fun newSingleThreadExecutor(): ExecutorService = ExecutorService(1)

    fun newSingleThreadExecutor(made: ThreadFactory): ExecutorService = ExecutorService(1, made)

    fun newFixedThreadPool(most: Int): ExecutorService = ExecutorService(most)

    fun newFixedThreadPool(most: Int, made: ThreadFactory): ExecutorService = ExecutorService(most, made)

    fun newCachedThreadPool(): ExecutorService = ExecutorService(32)

    fun newScheduledThreadPool(most: Int): ExecutorService = ExecutorService(most)

    fun newSingleThreadScheduledExecutor(): ExecutorService = ExecutorService(1)
}

/** Pairs that several threads may use at once; walking through them walks a copy. */
class ConcurrentHashMap<K, V>(from: Map<K, V> = emptyMap()) : MutableMap<K, V> {
    constructor(size: Int) : this()

    private val held = LinkedHashMap<K, V>(from)

    override val size: Int
        get() = synchronized(held) { held.size }

    override fun isEmpty(): Boolean = size == 0

    override fun containsKey(key: K): Boolean = synchronized(held) { held.containsKey(key) }

    override fun containsValue(value: V): Boolean = synchronized(held) { held.containsValue(value) }

    override fun get(key: K): V? = synchronized(held) { held[key] }

    override fun put(key: K, value: V): V? = synchronized(held) { held.put(key, value) }

    override fun putAll(from: Map<out K, V>) = synchronized(held) { held.putAll(from) }

    override fun remove(key: K): V? = synchronized(held) { held.remove(key) }

    override fun clear() = synchronized(held) { held.clear() }

    fun putIfAbsent(key: K, value: V): V? = synchronized(held) { held[key] ?: null.also { held[key] = value } }

    fun computeIfAbsent(key: K, make: (K) -> V): V = synchronized(held) { held.getOrPut(key) { make(key) } }

    fun getOrPut(key: K, make: () -> V): V = synchronized(held) { held.getOrPut(key) { make() } }

    private class Entry<K, V>(private val of: ConcurrentHashMap<K, V>, override val key: K, value: V) :
        MutableMap.MutableEntry<K, V> {
        override var value: V = value
            private set

        override fun setValue(newValue: V): V = value.also {
            of[key] = newValue
            value = newValue
        }
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() = Walk { synchronized(held) { held.entries.map { Entry(this, it.key, it.value) } } to { remove(it.key) } }

    override val keys: MutableSet<K>
        get() = Walk { synchronized(held) { held.keys.toList() } to { remove(it) } }

    override val values: MutableCollection<V>
        get() = synchronized(held) { held.values.toMutableList() }

    private class Walk<T>(private val now: () -> Pair<List<T>, (T) -> Unit>) : AbstractMutableSet<T>() {
        override val size: Int
            get() = now().first.size

        override fun add(element: T): Boolean = throw UnsupportedOperationException()

        override fun iterator(): MutableIterator<T> {
            val (all, drop) = now()
            val i = all.iterator()
            return object : MutableIterator<T> {
                private var last: List<T> = emptyList()

                override fun hasNext(): Boolean = i.hasNext()

                override fun next(): T = i.next().also { last = listOf(it) }

                override fun remove() = last.forEach(drop)
            }
        }
    }

    override fun toString(): String = synchronized(held) { held.toString() }

    companion object {
        fun <T> newKeySet(): MutableSet<T> = Collections.synchronizedSet(HashSet())
    }
}

class CopyOnWriteArrayList<T>(from: Collection<T> = emptyList()) : AbstractMutableList<T>() {
    private var held: List<T> = from.toList()

    override val size: Int
        get() = held.size

    override fun get(index: Int): T = held[index]

    override fun set(index: Int, element: T): T =
        synchronized(this) {
            val old = held[index]
            held = held.toMutableList().also { it[index] = element }
            old
        }

    override fun add(index: Int, element: T) =
        synchronized(this) {
            held = held.toMutableList().also { it.add(index, element) }
        }

    override fun removeAt(index: Int): T =
        synchronized(this) {
            val old = held[index]
            held = held.toMutableList().also { it.removeAt(index) }
            old
        }

    // The base class would take a thing out by way of the iterator below, which comes back here.
    override fun remove(element: T): Boolean =
        synchronized(this) {
            val at = held.indexOf(element)
            if (at >= 0) held = held.toMutableList().also { it.removeAt(at) }
            at >= 0
        }

    override fun iterator(): MutableIterator<T> {
        val now = held.iterator()
        return object : MutableIterator<T> {
            private var last: List<T> = emptyList()

            override fun hasNext(): Boolean = now.hasNext()

            override fun next(): T = now.next().also { last = listOf(it) }

            override fun remove() = last.forEach { this@CopyOnWriteArrayList.remove(it) }
        }
    }
}

/** A line of things that waits when it is full or empty. */
open class LinkedBlockingQueue<T>(private val most: Int = Int.MAX_VALUE) {
    private val gate = NSCondition()
    private val held = ArrayDeque<T>()

    val size: Int
        get() = held.size

    fun isEmpty(): Boolean = held.isEmpty()

    operator fun plusAssign(more: Iterable<T>) = more.forEach(::put)

    fun put(what: T) {
        gate.lock()
        while (held.size >= most) gate.wait()
        held.addLast(what)
        gate.broadcast()
        gate.unlock()
    }

    fun offer(what: T): Boolean {
        gate.lock()
        val room = held.size < most
        if (room) held.addLast(what)
        gate.broadcast()
        gate.unlock()
        return room
    }

    fun add(what: T): Boolean = offer(what)

    fun take(): T {
        gate.lock()
        while (held.isEmpty()) gate.wait()
        val got = held.removeFirst()
        gate.broadcast()
        gate.unlock()
        return got
    }

    fun poll(): T? {
        gate.lock()
        val got = held.removeFirstOrNull()
        gate.broadcast()
        gate.unlock()
        return got
    }

    fun poll(time: Long, unit: TimeUnit): T? {
        val end = NSDate.dateWithTimeIntervalSinceNow(unit.toMillis(time) / 1000.0)
        gate.lock()
        while (held.isEmpty()) if (!gate.waitUntilDate(end)) break
        val got = held.removeFirstOrNull()
        gate.broadcast()
        gate.unlock()
        return got
    }

    fun clear() {
        gate.lock()
        held.clear()
        gate.broadcast()
        gate.unlock()
    }
}

typealias ArrayBlockingQueue<T> = LinkedBlockingQueue<T>

typealias ConcurrentLinkedQueue<T> = LinkedBlockingQueue<T>
