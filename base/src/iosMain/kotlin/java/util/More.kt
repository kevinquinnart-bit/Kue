// v2026.12.30
package java.util

/** Something that may not be there. */
class Optional<T : Any> private constructor(private val held: T?) {
    val isPresent: Boolean
        get() = held != null

    fun get(): T = held ?: throw NoSuchElementException("No value present")

    fun orElse(other: T?): T? = held ?: other

    companion object {
        fun <T : Any> of(it: T): Optional<T> = Optional(it)

        fun <T : Any> ofNullable(it: T?): Optional<T> = Optional(it)

        fun <T : Any> empty(): Optional<T> = Optional(null)
    }
}

/** A map whose keys are the same only when they are the very same thing. */
class IdentityHashMap<K, V>() : AbstractMutableMap<K, V>() {
    constructor(size: Int) : this()

    private class Key(val it: Any?) {
        override fun equals(other: Any?): Boolean = other is Key && other.it === it

        override fun hashCode(): Int = it.hashCode()
    }

    private val held = LinkedHashMap<Key, V>()

    override val size: Int
        get() = held.size

    override fun put(key: K, value: V): V? = held.put(Key(key), value)

    override fun get(key: K): V? = held[Key(key)]

    override fun containsKey(key: K): Boolean = held.containsKey(Key(key))

    override fun remove(key: K): V? = held.remove(Key(key))

    override fun clear() = held.clear()

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>>
        get() {
            val out = LinkedHashSet<MutableMap.MutableEntry<K, V>>()
            for ((k, v) in held) {
                @Suppress("UNCHECKED_CAST")
                out +=
                    object : MutableMap.MutableEntry<K, V> {
                        override val key = k.it as K
                        override var value = v

                        override fun setValue(newValue: V): V {
                            val was = value
                            value = newValue
                            held[k] = newValue
                            return was
                        }
                    }
            }
            return out
        }
}
