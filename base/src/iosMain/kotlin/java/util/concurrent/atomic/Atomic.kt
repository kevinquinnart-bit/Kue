// v2026.12.30
package java.util.concurrent.atomic

import kotlin.concurrent.atomics.AtomicBoolean as Flag
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong as Long64
import kotlin.concurrent.atomics.AtomicReference as Ref

class AtomicBoolean(now: Boolean = false) {
    private val v = Flag(now)

    fun get(): Boolean = v.load()

    fun set(to: Boolean) = v.store(to)

    fun getAndSet(to: Boolean): Boolean = v.exchange(to)

    fun compareAndSet(from: Boolean, to: Boolean): Boolean = v.compareAndSet(from, to)
}

class AtomicInteger(now: Int = 0) {
    private val v = AtomicInt(now)

    fun get(): Int = v.load()

    fun set(to: Int) = v.store(to)

    fun getAndSet(to: Int): Int = v.exchange(to)

    fun incrementAndGet(): Int = addAndGet(1)

    fun decrementAndGet(): Int = addAndGet(-1)

    fun getAndIncrement(): Int = getAndAdd(1)

    fun getAndDecrement(): Int = getAndAdd(-1)

    fun addAndGet(n: Int): Int = getAndAdd(n) + n

    fun getAndAdd(n: Int): Int = v.fetchAndAdd(n)

    fun compareAndSet(from: Int, to: Int): Boolean = v.compareAndSet(from, to)

    override fun toString(): String = get().toString()
}

class AtomicLong(now: Long = 0) {
    private val v = Long64(now)

    fun get(): Long = v.load()

    fun set(to: Long) = v.store(to)

    fun getAndSet(to: Long): Long = v.exchange(to)

    fun incrementAndGet(): Long = addAndGet(1)

    fun decrementAndGet(): Long = addAndGet(-1)

    fun getAndIncrement(): Long = getAndAdd(1)

    fun addAndGet(n: Long): Long = getAndAdd(n) + n

    fun getAndAdd(n: Long): Long = v.fetchAndAdd(n)

    fun compareAndSet(from: Long, to: Long): Boolean = v.compareAndSet(from, to)

    override fun toString(): String = get().toString()
}

class AtomicReference<T>(now: T) {
    private val v = Ref(now)

    fun get(): T = v.load()

    fun set(to: T) = v.store(to)

    fun getAndSet(to: T): T = v.exchange(to)

    fun compareAndSet(from: T, to: T): Boolean = v.compareAndSet(from, to)
}

/** One that holds nothing yet. */
fun <T> AtomicReference(): AtomicReference<T?> = AtomicReference(null)
