// v2026.12.31
package java.util

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random as Dice
import kue.base.nowMillis
import kue.base.synchronized
import platform.CoreFoundation.CFLocaleCopyISOCountryCodes
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.NSLocaleCurrencyCode
import platform.Foundation.NSLocaleCurrencySymbol
import platform.Foundation.NSLocaleIdentifier
import platform.Foundation.NSLocaleLanguageCode
import platform.Foundation.currentLocale
import platform.Foundation.preferredLanguages

typealias HashMap<K, V> = kotlin.collections.HashMap<K, V>

typealias LinkedHashMap<K, V> = kotlin.collections.LinkedHashMap<K, V>

/** A map that can let go of its oldest as it grows: the one put in longest ago, or with [byUse] the one asked for. */
open class ForgettingMap<K, V>(
    size: Int = 16,
    load: Float = 0.75f,
    private val byUse: Boolean = false,
    private val held: kotlin.collections.LinkedHashMap<K, V> = kotlin.collections.LinkedHashMap(),
) : MutableMap<K, V> by held {
    protected open fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = false

    override fun get(key: K): V? {
        val v = held[key]
        if (byUse && v != null) {
            held.remove(key)
            held[key] = v
        }
        return v
    }

    override fun put(key: K, value: V): V? {
        val was = if (byUse) held.remove(key) else held[key]
        held[key] = value
        val first = held.entries.first()
        if (removeEldestEntry(first)) held.remove(first.key)
        return was
    }
}

typealias HashSet<T> = kotlin.collections.HashSet<T>

typealias LinkedHashSet<T> = kotlin.collections.LinkedHashSet<T>

typealias ArrayList<T> = kotlin.collections.ArrayList<T>

typealias ArrayDeque<T> = kotlin.collections.ArrayDeque<T>

typealias LinkedList<T> = kotlin.collections.ArrayDeque<T>

typealias NoSuchElementException = kotlin.NoSuchElementException

typealias Comparator<T> = kotlin.Comparator<T>

class Date(var time: Long) : Comparable<Date> {
    constructor() : this(nowMillis())

    fun before(other: Date): Boolean = time < other.time

    fun after(other: Date): Boolean = time > other.time

    fun toInstant(): Instant = Instant.ofEpochMilli(time)

    override fun compareTo(other: Date): Int = time.compareTo(other.time)

    override fun equals(other: Any?): Boolean = other is Date && other.time == time

    override fun hashCode(): Int = time.hashCode()

    override fun toString(): String = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.US).format(this)

    companion object {
        fun from(at: Instant): Date = Date(at.toEpochMilli())
    }
}

/** A language and country. */
class Locale(val language: String, val country: String = "") {
    val displayCountry: String
        get() = getDisplayCountry(UK)

    val displayLanguage: String
        get() = getDisplayLanguage(UK)

    val displayName: String
        get() = displayLanguage + if (country.isEmpty()) "" else " ($displayCountry)"

    fun getDisplayCountry(inside: Locale): String =
        named(inside).displayNameForKey(NSLocaleCountryCode, country) ?: country

    fun getDisplayLanguage(inside: Locale): String =
        named(inside).displayNameForKey(NSLocaleLanguageCode, language) ?: language

    fun getDisplayName(inside: Locale): String =
        named(inside).displayNameForKey(NSLocaleIdentifier, toString()) ?: toString()

    private fun named(l: Locale) = NSLocale(l.toLanguageTag())

    val isO3Country: String
        get() = country

    fun toLanguageTag(): String =
        if (language.isEmpty()) "und" else language + if (country.isEmpty()) "" else "-$country"

    override fun equals(other: Any?): Boolean =
        other is Locale && other.language == language && other.country == country

    override fun hashCode(): Int = language.hashCode() * 31 + country.hashCode()

    override fun toString(): String = language + if (country.isEmpty()) "" else "_$country"

    class Builder {
        private var language = ""
        private var region = ""

        fun setLanguage(to: String): Builder = apply { language = to.lowercase() }

        fun setRegion(to: String): Builder = apply { region = to.uppercase() }

        fun setLanguageTag(tag: String): Builder = apply {
            val l = forLanguageTag(tag)
            language = l.language
            region = l.country
        }

        fun build(): Locale = Locale(language, region)
    }

    companion object {
        val UK = Locale("en", "GB")
        val US = Locale("en", "US")
        val ENGLISH = Locale("en")
        val FRANCE = Locale("fr", "FR")
        val GERMANY = Locale("de", "DE")
        val CANADA = Locale("en", "CA")
        val ROOT = Locale("")

        private val phone: Locale by lazy {
            val tag = (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en-GB"
            val l = forLanguageTag(tag)
            val place = NSLocale.currentLocale.objectForKey(NSLocaleCountryCode) as? String
            Locale(l.language, place ?: l.country)
        }

        fun getDefault(): Locale = phone

        fun forLanguageTag(tag: String): Locale {
            val p = tag.split('-', '_')
            return Locale(
                p[0].lowercase(),
                p.drop(1).firstOrNull { it.length == 2 || it.length == 3 && it[0].isDigit() }?.uppercase() ?: "",
            )
        }

        fun getAvailableLocales(): Array<Locale> = arrayOf(UK, US)

        fun getISOCountries(): Array<String> =
            (CFBridgingRelease(CFLocaleCopyISOCountryCodes()) as? List<*>)
                .orEmpty()
                .map { it.toString() }
                .toTypedArray()
    }
}

class UUID(val mostSignificantBits: Long, val leastSignificantBits: Long) : Comparable<UUID> {
    override fun compareTo(other: UUID): Int = toString().compareTo(other.toString())

    override fun equals(other: Any?): Boolean =
        other is UUID &&
            other.mostSignificantBits == mostSignificantBits &&
            other.leastSignificantBits == leastSignificantBits

    override fun hashCode(): Int = (mostSignificantBits xor leastSignificantBits).hashCode()

    override fun toString(): String {
        val h =
            mostSignificantBits.toULong().toString(16).padStart(16, '0') +
                leastSignificantBits.toULong().toString(16).padStart(16, '0')
        return h.substring(0, 8) +
            "-" +
            h.substring(8, 12) +
            "-" +
            h.substring(12, 16) +
            "-" +
            h.substring(16, 20) +
            "-" +
            h.substring(20)
    }

    companion object {
        fun randomUUID(): UUID = fromString(platform.Foundation.NSUUID().UUIDString)

        fun fromString(text: String): UUID {
            val h = text.replace("-", "")
            if (h.length != 32) throw IllegalArgumentException("Invalid UUID string: $text")
            return UUID(h.substring(0, 16).toULong(16).toLong(), h.substring(16).toULong(16).toLong())
        }

        fun nameUUIDFromBytes(bytes: ByteArray): UUID {
            val d = MessageDigest.getInstance("MD5").digest(bytes)
            d[6] = ((d[6].toInt() and 0x0F) or 0x30).toByte()
            d[8] = ((d[8].toInt() and 0x3F) or 0x80).toByte()
            fun half(at: Int) = (0 until 8).fold(0L) { n, i -> (n shl 8) or (d[at + i].toLong() and 0xFF) }
            return UUID(half(0), half(8))
        }
    }
}

open class Random(private val dice: Dice = Dice.Default) : Dice() {
    constructor(seed: Long) : this(Dice(seed))

    override fun nextBits(bitCount: Int): Int = dice.nextBits(bitCount)
}

class TimeZone internal constructor(internal val zone: ZoneId) {
    val id: String
        get() = zone.id

    val rawOffset: Int
        get() {
            val now = Instant.now()
            return zone.rules.getOffset(now).totalSeconds * 1000 - if (zone.summer(now)) 3_600_000 else 0
        }

    fun getOffset(at: Long): Int = zone.rules.getOffset(Instant.ofEpochMilli(at)).totalSeconds * 1000

    fun toZoneId(): ZoneId = zone

    companion object {
        fun getDefault(): TimeZone = TimeZone(ZoneId.systemDefault())

        /** [zone] for the whole app in place of the phone's; with none, the phone's again. */
        fun setDefault(zone: TimeZone?) {
            ZoneId.chosen = zone?.zone
        }

        fun getTimeZone(id: String): TimeZone = TimeZone(runCatching { ZoneId.of(id) }.getOrDefault(ZoneOffset.UTC))

        fun getTimeZone(zone: ZoneId): TimeZone = TimeZone(zone)
    }
}

/** A day and time to change piece by piece. */
open class Calendar internal constructor(private var zone: ZoneId) {
    private var at: ZonedDateTime = ZonedDateTime.now(zone)
    var firstDayOfWeek: Int = MONDAY
    var isLenient: Boolean = true

    var timeInMillis: Long
        get() = at.toInstant().toEpochMilli()
        set(to) {
            at = Instant.ofEpochMilli(to).atZone(zone)
        }

    var time: Date
        get() = Date(timeInMillis)
        set(to) {
            timeInMillis = to.time
        }

    var timeZone: TimeZone
        get() = TimeZone(zone)
        set(to) {
            at = at.withZoneSameInstant(to.zone)
            zone = to.zone
        }

    fun get(field: Int): Int =
        when (field) {
            YEAR -> at.year
            MONTH -> at.monthValue - 1
            DAY_OF_MONTH -> at.dayOfMonth
            DAY_OF_YEAR -> at.toLocalDate().dayOfYear
            DAY_OF_WEEK -> at.dayOfWeek.value % 7 + 1
            HOUR_OF_DAY -> at.hour
            HOUR -> at.hour % 12
            AM_PM -> at.hour / 12
            MINUTE -> at.minute
            SECOND -> at.second
            MILLISECOND -> at.nano / 1_000_000
            WEEK_OF_YEAR -> WeekFields.ISO.weekOfWeekBasedYear().read(at).toInt()
            ZONE_OFFSET -> timeZone.rawOffset
            DST_OFFSET -> at.offset.totalSeconds * 1000 - timeZone.rawOffset
            else -> throw IllegalArgumentException("no such field")
        }

    fun set(field: Int, value: Int) = add(field, value - get(field), true)

    fun set(year: Int, month: Int, day: Int) {
        at =
            ZonedDateTime.of(
                LocalDate.of(year, 1, 1).plusMonths(month.toLong()).plusDays(day - 1L),
                at.toLocalTime(),
                zone,
            )
    }

    fun set(year: Int, month: Int, day: Int, hour: Int, minute: Int) {
        set(year, month, day)
        set(HOUR_OF_DAY, hour)
        set(MINUTE, minute)
    }

    fun set(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int) {
        set(year, month, day, hour, minute)
        set(SECOND, second)
    }

    fun add(field: Int, count: Int) = add(field, count, false)

    private fun add(field: Int, count: Int, onClock: Boolean) {
        val n = count.toLong()
        fun clock(seconds: Long) {
            at =
                if (onClock) ZonedDateTime.of(at.toLocalDateTime().plusSeconds(seconds), zone)
                else at.plusSeconds(seconds)
        }
        when (field) {
            YEAR -> at = at.plusYears(n)
            MONTH -> at = at.plusMonths(n)
            DAY_OF_MONTH,
            DAY_OF_YEAR,
            DAY_OF_WEEK -> at = at.plusDays(n)
            WEEK_OF_YEAR -> at = at.plusWeeks(n)
            HOUR_OF_DAY,
            HOUR -> clock(n * 3600)
            AM_PM -> clock(n * 43200)
            MINUTE -> clock(n * 60)
            SECOND -> clock(n)
            MILLISECOND -> timeInMillis += n
            else -> throw IllegalArgumentException("no such field")
        }
    }

    fun clear() {
        at = ZonedDateTime.of(LocalDate.EPOCH, LocalTime.MIDNIGHT, zone)
    }

    fun clear(field: Int) = set(field, if (field == DAY_OF_MONTH) 1 else 0)

    fun getActualMaximum(field: Int): Int =
        when (field) {
            DAY_OF_MONTH -> at.toLocalDate().lengthOfMonth()
            DAY_OF_YEAR -> at.toLocalDate().lengthOfYear()
            else -> throw IllegalArgumentException("no such field")
        }

    fun before(other: Any?): Boolean = other is Calendar && timeInMillis < other.timeInMillis

    fun after(other: Any?): Boolean = other is Calendar && timeInMillis > other.timeInMillis

    fun getDisplayName(field: Int, style: Int, locale: Locale): String? {
        val how = if (style == LONG) TextStyle.FULL else TextStyle.SHORT
        return if (field == MONTH) at.month.getDisplayName(how, locale)
        else if (field == DAY_OF_WEEK) at.dayOfWeek.getDisplayName(how, locale) else null
    }

    fun toInstant(): Instant = at.toInstant()

    fun clone(): Any = Calendar(zone).also { it.timeInMillis = timeInMillis }

    companion object {
        const val YEAR = 1
        const val MONTH = 2
        const val WEEK_OF_YEAR = 3
        const val DATE = 5
        const val DAY_OF_MONTH = 5
        const val DAY_OF_YEAR = 6
        const val DAY_OF_WEEK = 7
        const val AM_PM = 9
        const val HOUR = 10
        const val HOUR_OF_DAY = 11
        const val MINUTE = 12
        const val SECOND = 13
        const val MILLISECOND = 14
        const val ZONE_OFFSET = 15
        const val DST_OFFSET = 16
        const val SUNDAY = 1
        const val MONDAY = 2
        const val TUESDAY = 3
        const val WEDNESDAY = 4
        const val THURSDAY = 5
        const val FRIDAY = 6
        const val SATURDAY = 7
        const val JANUARY = 0
        const val DECEMBER = 11
        const val SHORT = 1
        const val LONG = 2
        const val AM = 0
        const val PM = 1

        fun getInstance(): Calendar = Calendar(ZoneId.systemDefault())

        fun getInstance(locale: Locale): Calendar = getInstance()

        fun getInstance(zone: TimeZone): Calendar = Calendar(zone.zone)

        fun getInstance(zone: TimeZone, locale: Locale): Calendar = Calendar(zone.zone)
    }
}

/** Things handed out one at a time. */
class Enumeration<T> internal constructor(private val all: Collection<T>) {
    private val left = all.iterator()

    fun hasMoreElements(): Boolean = left.hasNext()

    fun nextElement(): T = left.next()

    fun toList(): List<T> = all.toList()

    fun asSequence(): Sequence<T> = all.asSequence()

    operator fun iterator(): Iterator<T> = left
}

object Collections {
    fun <T> enumeration(all: Collection<T>): Enumeration<T> = Enumeration(all)

    fun <T> list(all: Enumeration<T>): ArrayList<T> = ArrayList(all.toList())

    fun <T> emptyList(): List<T> = listOf()

    fun <T> synchronizedSet(of: MutableSet<T>): MutableSet<T> = Guarded.OfSet(of)

    fun <T> synchronizedList(of: MutableList<T>): MutableList<T> = Guarded.OfList(of)

    fun <K, V> synchronizedMap(of: MutableMap<K, V>): MutableMap<K, V> = ConcurrentHashMap<K, V>(of)

    fun <T> newSetFromMap(of: MutableMap<T, Boolean>): MutableSet<T> = Guarded.OfSet(HashSet())

    fun <T> unmodifiableList(of: List<T>): List<T> = of.toList()

    fun <T> unmodifiableSet(of: Set<T>): Set<T> = of.toSet()

    fun <K, V> unmodifiableMap(of: Map<K, V>): Map<K, V> = of.toMap()

    fun shuffle(of: MutableList<*>) = of.shuffle()

    fun <T : Comparable<T>> sort(of: MutableList<T>) = of.sort()
}

/** Collections that several threads may use at once; walking through one walks a copy. */
internal object Guarded {
    class OfSet<T>(private val of: MutableSet<T>) : AbstractMutableSet<T>() {
        override val size: Int
            get() = synchronized(this) { of.size }

        override fun add(element: T): Boolean = synchronized(this) { of.add(element) }

        override fun remove(element: T): Boolean = synchronized(this) { of.remove(element) }

        override fun contains(element: T): Boolean = synchronized(this) { of.contains(element) }

        override fun clear() = synchronized(this) { of.clear() }

        override fun iterator(): MutableIterator<T> {
            val now = synchronized(this) { of.toList() }.iterator()
            return object : MutableIterator<T> {
                private var last: T? = null
                private var has = false

                override fun hasNext(): Boolean = now.hasNext()

                override fun next(): T =
                    now.next().also {
                        last = it
                        has = true
                    }

                @Suppress("UNCHECKED_CAST")
                override fun remove() {
                    if (has) remove(last as T)
                }
            }
        }
    }

    class OfList<T>(private val of: MutableList<T>) : AbstractMutableList<T>() {
        override val size: Int
            get() = synchronized(this) { of.size }

        override fun get(index: Int): T = synchronized(this) { of[index] }

        override fun set(index: Int, element: T): T = synchronized(this) { of.set(index, element) }

        override fun add(index: Int, element: T) = synchronized(this) { of.add(index, element) }

        override fun removeAt(index: Int): T = synchronized(this) { of.removeAt(index) }
    }
}

/** Pairs kept in the order of their keys. */
class TreeMap<K, V>(private val order: Comparator<in K>? = null) : AbstractMutableMap<K, V>() {
    constructor(of: Map<K, V>) : this(null) {
        putAll(of)
    }

    private val keysInOrder = ArrayList<K>()
    private val held = HashMap<K, V>()

    @Suppress("UNCHECKED_CAST")
    private fun compare(a: K, b: K): Int = order?.compare(a, b) ?: (a as Comparable<K>).compareTo(b)

    /** Where a key is, or -1 less where it would go. */
    private fun find(key: K): Int {
        var low = 0
        var high = keysInOrder.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val c = compare(keysInOrder[mid], key)
            if (c < 0) low = mid + 1 else if (c > 0) high = mid - 1 else return mid
        }
        return -(low + 1)
    }

    override fun put(key: K, value: V): V? {
        val i = find(key)
        if (i >= 0) return held.put(keysInOrder[i], value)
        keysInOrder.add(-(i + 1), key)
        return held.put(key, value)
    }

    override fun get(key: K): V? = held[key] ?: find(key).let { if (it >= 0) held[keysInOrder[it]] else null }

    override fun containsKey(key: K): Boolean = find(key) >= 0

    override fun remove(key: K): V? {
        val i = find(key)
        return if (i < 0) null else held.remove(keysInOrder.removeAt(i))
    }

    override fun clear() {
        keysInOrder.clear()
        held.clear()
    }

    private inner class Pair(override val key: K) : MutableMap.MutableEntry<K, V> {
        @Suppress("UNCHECKED_CAST")
        override val value: V
            get() = held[key] as V

        override fun setValue(newValue: V): V = value.also { held[key] = newValue }

        override fun equals(other: Any?): Boolean = other is Map.Entry<*, *> && other.key == key && other.value == value

        override fun hashCode(): Int = key.hashCode() xor value.hashCode()

        override fun toString(): String = "$key=$value"
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> =
        object : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
            override val size: Int
                get() = keysInOrder.size

            override fun add(element: MutableMap.MutableEntry<K, V>): Boolean {
                put(element.key, element.value)
                return true
            }

            override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> =
                object : MutableIterator<MutableMap.MutableEntry<K, V>> {
                    private var at = 0

                    override fun hasNext(): Boolean = at < keysInOrder.size

                    override fun next(): MutableMap.MutableEntry<K, V> = Pair(keysInOrder[at++])

                    override fun remove() {
                        held.remove(keysInOrder.removeAt(--at))
                    }
                }
        }

    private fun entry(i: Int): Map.Entry<K, V>? = if (i in keysInOrder.indices) Pair(keysInOrder[i]) else null

    fun firstKey(): K = keysInOrder.first()

    fun lastKey(): K = keysInOrder.last()

    fun firstEntry(): Map.Entry<K, V>? = entry(0)

    fun lastEntry(): Map.Entry<K, V>? = entry(keysInOrder.size - 1)

    fun floorEntry(key: K): Map.Entry<K, V>? = find(key).let { entry(if (it >= 0) it else -(it + 1) - 1) }

    fun ceilingEntry(key: K): Map.Entry<K, V>? = find(key).let { entry(if (it >= 0) it else -(it + 1)) }

    fun lowerEntry(key: K): Map.Entry<K, V>? = find(key).let { entry(if (it >= 0) it - 1 else -(it + 1) - 1) }

    fun higherEntry(key: K): Map.Entry<K, V>? = find(key).let { entry(if (it >= 0) it + 1 else -(it + 1)) }

    fun floorKey(key: K): K? = floorEntry(key)?.key

    fun ceilingKey(key: K): K? = ceilingEntry(key)?.key

    fun lowerKey(key: K): K? = lowerEntry(key)?.key

    fun higherKey(key: K): K? = higherEntry(key)?.key

    fun pollFirstEntry(): Map.Entry<K, V>? =
        firstEntry()?.let { e ->
            val kept = Kept(e.key, e.value)
            remove(e.key)
            kept
        }

    private class Kept<K, V>(override val key: K, override val value: V) : Map.Entry<K, V>

    private fun part(from: Int, to: Int): TreeMap<K, V> =
        TreeMap<K, V>(order).also { out ->
            @Suppress("UNCHECKED_CAST") for (i in from until to) out[keysInOrder[i]] = held[keysInOrder[i]] as V
        }

    private fun start(key: K, inclusive: Boolean) =
        find(key).let { if (it >= 0) if (inclusive) it else it + 1 else -(it + 1) }

    fun headMap(to: K, inclusive: Boolean = false): TreeMap<K, V> = part(0, start(to, !inclusive))

    fun tailMap(from: K, inclusive: Boolean = true): TreeMap<K, V> = part(start(from, inclusive), keysInOrder.size)

    fun subMap(from: K, to: K): TreeMap<K, V> = part(start(from, true), start(to, true))

    fun subMap(from: K, first: Boolean, to: K, last: Boolean): TreeMap<K, V> =
        part(start(from, first), start(to, !last))

    fun descendingMap(): Map<K, V> =
        LinkedHashMap<K, V>().also { out ->
            @Suppress("UNCHECKED_CAST") for (k in keysInOrder.asReversed()) out[k] = held[k] as V
        }
}

typealias SortedMap<K, V> = TreeMap<K, V>

typealias NavigableMap<K, V> = TreeMap<K, V>

/** Things kept in order, each once. */
class TreeSet<T>(order: Comparator<in T>? = null) : AbstractMutableSet<T>() {
    constructor(of: Collection<T>) : this(null) {
        addAll(of)
    }

    private val held = TreeMap<T, Unit>(order)

    override val size: Int
        get() = held.size

    override fun add(element: T): Boolean = if (element in held) false else held.put(element, Unit) == null

    override fun remove(element: T): Boolean = held.remove(element) != null

    override fun contains(element: T): Boolean = held.containsKey(element)

    override fun clear() = held.clear()

    override fun iterator(): MutableIterator<T> = held.keys.iterator()

    fun first(): T = held.firstKey()

    fun last(): T = held.lastKey()

    fun floor(of: T): T? = held.floorKey(of)

    fun ceiling(of: T): T? = held.ceilingKey(of)

    fun lower(of: T): T? = held.lowerKey(of)

    fun higher(of: T): T? = held.higherKey(of)

    fun pollFirst(): T? = held.pollFirstEntry()?.key
}

typealias SortedSet<T> = TreeSet<T>

/** A few bits, on or off. */
class BitSet(size: Int = 64) {
    private var bits = LongArray((size + 63) / 64)

    fun set(at: Int) {
        if (at / 64 >= bits.size) bits = bits.copyOf(maxOf(bits.size * 2, at / 64 + 1))
        bits[at / 64] = bits[at / 64] or (1L shl (at % 64))
    }

    fun clear(at: Int) {
        if (at / 64 < bits.size) bits[at / 64] = bits[at / 64] and (1L shl (at % 64)).inv()
    }

    operator fun get(at: Int): Boolean = at / 64 < bits.size && bits[at / 64] and (1L shl (at % 64)) != 0L

    fun cardinality(): Int = bits.sumOf { it.countOneBits() }
}

/** The first out is the least. */
class PriorityQueue<T>(private val order: Comparator<in T>? = null) {
    private val heap = ArrayList<T>()

    val size: Int
        get() = heap.size

    fun isEmpty(): Boolean = heap.isEmpty()

    fun isNotEmpty(): Boolean = heap.isNotEmpty()

    @Suppress("UNCHECKED_CAST")
    private fun less(a: Int, b: Int): Boolean =
        (order?.compare(heap[a], heap[b]) ?: (heap[a] as Comparable<T>).compareTo(heap[b])) < 0

    private fun swap(a: Int, b: Int) {
        val t = heap[a]
        heap[a] = heap[b]
        heap[b] = t
    }

    fun add(what: T): Boolean {
        heap += what
        var i = heap.size - 1
        while (i > 0 && less(i, (i - 1) / 2)) {
            swap(i, (i - 1) / 2)
            i = (i - 1) / 2
        }
        return true
    }

    fun offer(what: T): Boolean = add(what)

    operator fun plusAssign(what: T) {
        add(what)
    }

    fun peek(): T? = heap.firstOrNull()

    fun poll(): T? {
        val first = heap.firstOrNull() ?: return null
        val last = heap.removeAt(heap.size - 1)
        if (heap.isNotEmpty()) {
            heap[0] = last
            var i = 0
            while (true) {
                var least = i
                for (c in 2 * i + 1..2 * i + 2) if (c < heap.size && less(c, least)) least = c
                if (least == i) break
                swap(i, least)
                i = least
            }
        }
        return first
    }

    fun clear() = heap.clear()
}

class Properties {
    private val all = HashMap<String, String>()

    fun getProperty(name: String): String? = all[name]

    fun getProperty(name: String, other: String): String = all[name] ?: other

    fun setProperty(name: String, value: String): Any? = all.put(name, value)

    operator fun set(name: String, value: String) {
        all[name] = value
    }

    fun put(name: Any, value: Any): Any? = all.put(name.toString(), value.toString())
}

object Base64 {
    class Encoder internal constructor(private val url: Boolean, private val pad: Boolean) {
        fun encodeToString(bytes: ByteArray): String = kue.base.Base64Text.encode(bytes, url, pad)

        fun encode(bytes: ByteArray): ByteArray = encodeToString(bytes).encodeToByteArray()

        fun withoutPadding(): Encoder = Encoder(url, false)
    }

    class Decoder internal constructor(private val loose: Boolean) {
        fun decode(text: String): ByteArray = kue.base.Base64Text.decode(text, loose)

        fun decode(bytes: ByteArray): ByteArray = decode(bytes.decodeToString())
    }

    fun getEncoder(): Encoder = Encoder(false, true)

    fun getUrlEncoder(): Encoder = Encoder(true, true)

    fun getMimeEncoder(): Encoder = Encoder(false, true)

    fun getDecoder(): Decoder = Decoder(false)

    fun getUrlDecoder(): Decoder = Decoder(false)

    fun getMimeDecoder(): Decoder = Decoder(true)
}

/** A country's money. */
class Currency private constructor(val currencyCode: String) {
    val symbol: String
        get() = getSymbol(Locale.getDefault())

    val defaultFractionDigits: Int
        get() = if (currencyCode in setOf("JPY", "KRW", "ISK", "HUF")) 0 else 2

    val displayName: String
        get() = NSLocale("en_GB").displayNameForKey(NSLocaleCurrencyCode, currencyCode) ?: currencyCode

    fun getSymbol(locale: Locale): String =
        when (currencyCode) {
            "GBP" -> "£"
            "EUR" -> "€"
            "USD" -> if (locale.country == "US") "$" else "US$"
            else -> NSLocale("en_GB").displayNameForKey(NSLocaleCurrencySymbol, currencyCode) ?: currencyCode
        }

    override fun equals(other: Any?): Boolean = other is Currency && other.currencyCode == currencyCode

    override fun hashCode(): Int = currencyCode.hashCode()

    override fun toString(): String = currencyCode

    companion object {
        fun getInstance(code: String): Currency = Currency(code)

        fun getInstance(locale: Locale): Currency =
            Currency(
                NSLocale("en_" + locale.country).objectForKey(NSLocaleCurrencyCode) as? String
                    ?: throw IllegalArgumentException("no money known for " + locale.country)
            )
    }
}
