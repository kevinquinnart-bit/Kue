// v2026.12.25
package kue.base

import java.lang.Class
import java.lang.Runnable
import java.lang.Thread
import java.util.TreeMap
import java.util.TreeSet
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract
import kotlin.native.identityHashCode
import kotlin.native.ref.WeakReference
import kotlin.reflect.KClass
import platform.Foundation.NSLock
import platform.Foundation.NSRecursiveLock

/** One lock for each thing locked on, let go once the thing has gone. */
object Monitors {
    private class Held(val of: WeakReference<Any>, val lock: NSRecursiveLock)

    private val guard = NSLock()
    private val all = HashMap<Int, ArrayList<Held>>()

    fun of(what: Any): NSRecursiveLock {
        val code = what.identityHashCode()
        guard.lock()
        try {
            val here = all.getOrPut(code) { ArrayList(1) }
            here
                .firstOrNull { it.of.get() === what }
                ?.let {
                    return it.lock
                }
            here.removeAll { it.of.get() == null }
            return NSRecursiveLock().also { here += Held(WeakReference(what), it) }
        } finally {
            guard.unlock()
        }
    }
}

/** Runs [block] with nobody else inside a block locked on the same thing. */
@OptIn(ExperimentalContracts::class)
inline fun <T> synchronized(lock: Any, block: () -> T): T {
    contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
    val held = Monitors.of(lock)
    held.lock()
    try {
        return block()
    } finally {
        held.unlock()
    }
}

val <T : Any> KClass<T>.java: Class<T>
    get() = Class(this)

@Suppress("UNCHECKED_CAST")
val <T : Any> T.javaClass: Class<T>
    get() = Class(this::class as KClass<T>)

fun thread(
    start: Boolean = true,
    isDaemon: Boolean = false,
    name: String? = null,
    priority: Int = -1,
    block: () -> Unit,
): Thread {
    val t = Thread(Runnable { block() }, name ?: "kue")
    if (start) t.start()
    return t
}

fun <T> MutableCollection<T>.removeIf(which: (T) -> Boolean): Boolean {
    val i = iterator()
    var any = false
    while (i.hasNext()) if (which(i.next())) {
        i.remove()
        any = true
    }
    return any
}

fun <K, V> Map<K, V>.getOrDefault(key: K, other: V): V = this[key] ?: other

fun <K, V> MutableMap<K, V>.putIfAbsent(key: K, value: V): V? =
    this[key]
        ?: run {
            put(key, value)
            null
        }

fun <K, V> MutableMap<K, V>.computeIfAbsent(key: K, make: (K) -> V): V = this[key] ?: make(key).also { put(key, it) }

fun <K, V : Any> MutableMap<K, V>.merge(key: K, value: V, join: (V, V) -> V?): V? {
    val old = this[key]
    val now = if (old == null) value else join(old, value)
    if (now == null) remove(key) else put(key, now)
    return now
}

fun <T : Comparable<T>> Iterable<T>.toSortedSet(): TreeSet<T> = TreeSet(toList())

fun <K : Comparable<K>, V> Map<K, V>.toSortedMap(): TreeMap<K, V> = TreeMap<K, V>().also { it.putAll(this) }

fun <K, V> Map<K, V>.toSortedMap(order: Comparator<in K>): TreeMap<K, V> = TreeMap<K, V>(order).also { it.putAll(this) }
