// v2026.12.25
package java.nio

open class BufferOverflowException : RuntimeException()

open class BufferUnderflowException : RuntimeException()

/** Which end of a number comes first. */
class ByteOrder private constructor(private val name: String) {
    override fun toString(): String = name

    companion object {
        val BIG_ENDIAN = ByteOrder("BIG_ENDIAN")
        val LITTLE_ENDIAN = ByteOrder("LITTLE_ENDIAN")

        /** Every iPhone, and every Mac that runs one on its screen, has the small end first. */
        fun nativeOrder(): ByteOrder = LITTLE_ENDIAN
    }
}

/** Bytes with a place in them, read and written as numbers. */
class ByteBuffer internal constructor(private val room: ByteArray, private val from: Int, private val size: Int) :
    Comparable<ByteBuffer> {
    private var at = 0
    private var end = size
    private var mark = -1
    private var little = false

    fun capacity(): Int = size

    fun position(): Int = at

    fun position(to: Int): ByteBuffer = apply {
        if (to !in 0..end) throw IllegalArgumentException("position $to of $end")
        at = to
    }

    fun limit(): Int = end

    fun limit(to: Int): ByteBuffer = apply {
        if (to !in 0..size) throw IllegalArgumentException("limit $to of $size")
        end = to
        if (at > end) at = end
    }

    fun remaining(): Int = end - at

    fun hasRemaining(): Boolean = at < end

    fun mark(): ByteBuffer = apply { mark = at }

    fun reset(): ByteBuffer = apply { at = mark }

    fun clear(): ByteBuffer = apply {
        at = 0
        end = size
        mark = -1
    }

    fun flip(): ByteBuffer = apply {
        end = at
        at = 0
        mark = -1
    }

    fun rewind(): ByteBuffer = apply {
        at = 0
        mark = -1
    }

    fun compact(): ByteBuffer = apply {
        room.copyInto(room, from, from + at, from + end)
        at = end - at
        end = size
        mark = -1
    }

    fun order(): ByteOrder = if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN

    fun order(to: ByteOrder): ByteBuffer = apply { little = to == ByteOrder.LITTLE_ENDIAN }

    fun array(): ByteArray = room

    fun arrayOffset(): Int = from

    fun hasArray(): Boolean = true

    fun isDirect(): Boolean = false

    /** Moves on by [count] and says where that began. */
    private fun take(count: Int): Int {
        if (end - at < count) throw BufferUnderflowException()
        at += count
        return from + at - count
    }

    private fun give(count: Int): Int {
        if (end - at < count) throw BufferOverflowException()
        at += count
        return from + at - count
    }

    private fun byte(i: Int) = room[i].toInt() and 0xFF

    private fun shortAt(i: Int): Short =
        (if (little) byte(i) or (byte(i + 1) shl 8) else (byte(i) shl 8) or byte(i + 1)).toShort()

    private fun intAt(i: Int): Int =
        if (little) byte(i) or (byte(i + 1) shl 8) or (byte(i + 2) shl 16) or (byte(i + 3) shl 24)
        else (byte(i) shl 24) or (byte(i + 1) shl 16) or (byte(i + 2) shl 8) or byte(i + 3)

    private fun longAt(i: Int): Long {
        val a = intAt(i).toLong() and 0xFFFFFFFFL
        val b = intAt(i + 4).toLong() and 0xFFFFFFFFL
        return if (little) a or (b shl 32) else (a shl 32) or b
    }

    private fun short(i: Int, v: Int) {
        room[i] = (if (little) v else v shr 8).toByte()
        room[i + 1] = (if (little) v shr 8 else v).toByte()
    }

    private fun int(i: Int, v: Int) {
        for (k in 0..3) room[i + k] = (v shr (if (little) 8 * k else 24 - 8 * k)).toByte()
    }

    private fun long(i: Int, v: Long) {
        for (k in 0..7) room[i + k] = (v shr (if (little) 8 * k else 56 - 8 * k)).toByte()
    }

    fun get(): Byte = room[take(1)]

    operator fun get(i: Int): Byte = room[from + i]

    fun get(into: ByteArray): ByteBuffer = get(into, 0, into.size)

    fun get(into: ByteArray, put: Int, count: Int): ByteBuffer = apply {
        val i = take(count)
        room.copyInto(into, put, i, i + count)
    }

    fun put(b: Byte): ByteBuffer = apply { room[give(1)] = b }

    fun put(i: Int, b: Byte): ByteBuffer = apply { room[from + i] = b }

    fun put(bytes: ByteArray): ByteBuffer = put(bytes, 0, bytes.size)

    fun put(bytes: ByteArray, at: Int, count: Int): ByteBuffer = apply {
        bytes.copyInto(room, give(count), at, at + count)
    }

    fun put(other: ByteBuffer): ByteBuffer = apply {
        val n = other.remaining()
        val i = other.take(n)
        other.room.copyInto(room, give(n), i, i + n)
    }

    fun getShort(): Short = shortAt(take(2))

    fun getShort(i: Int): Short = shortAt(from + i)

    fun putShort(v: Short): ByteBuffer = apply { short(give(2), v.toInt()) }

    fun putShort(i: Int, v: Short): ByteBuffer = apply { short(from + i, v.toInt()) }

    fun getChar(): Char = getShort().toInt().toChar()

    fun getInt(): Int = intAt(take(4))

    fun getInt(i: Int): Int = intAt(from + i)

    fun putInt(v: Int): ByteBuffer = apply { int(give(4), v) }

    fun putInt(i: Int, v: Int): ByteBuffer = apply { int(from + i, v) }

    fun getLong(): Long = longAt(take(8))

    fun getLong(i: Int): Long = longAt(from + i)

    fun putLong(v: Long): ByteBuffer = apply { long(give(8), v) }

    fun putLong(i: Int, v: Long): ByteBuffer = apply { long(from + i, v) }

    fun getFloat(): Float = Float.fromBits(getInt())

    fun getFloat(i: Int): Float = Float.fromBits(getInt(i))

    fun putFloat(v: Float): ByteBuffer = putInt(v.toRawBits())

    fun putFloat(i: Int, v: Float): ByteBuffer = putInt(i, v.toRawBits())

    fun getDouble(): Double = Double.fromBits(getLong())

    fun putDouble(v: Double): ByteBuffer = putLong(v.toRawBits())

    val short: Short
        get() = getShort()

    val int: Int
        get() = getInt()

    val long: Long
        get() = getLong()

    val float: Float
        get() = getFloat()

    /** The same bytes, with places of its own. */
    fun duplicate(): ByteBuffer =
        ByteBuffer(room, from, size).also {
            it.end = end
            it.at = at
        }

    fun slice(): ByteBuffer = ByteBuffer(room, from + at, end - at)

    fun asReadOnlyBuffer(): ByteBuffer = duplicate()

    fun asShortBuffer(): ShortBuffer = ShortBuffer(slice().order(order()))

    fun asFloatBuffer(): FloatBuffer = FloatBuffer(slice().order(order()))

    override fun compareTo(other: ByteBuffer): Int {
        for (i in 0 until minOf(remaining(), other.remaining())) {
            val d = room[from + at + i].compareTo(other.room[other.from + other.at + i])
            if (d != 0) return d
        }
        return remaining() - other.remaining()
    }

    companion object {
        fun allocate(size: Int): ByteBuffer = ByteBuffer(ByteArray(size), 0, size)

        fun allocateDirect(size: Int): ByteBuffer = allocate(size)

        fun wrap(bytes: ByteArray): ByteBuffer = ByteBuffer(bytes, 0, bytes.size)

        fun wrap(bytes: ByteArray, at: Int, count: Int): ByteBuffer =
            ByteBuffer(bytes, 0, bytes.size).also { it.position(at).limit(at + count) }
    }
}

class ShortBuffer internal constructor(private val of: ByteBuffer) {
    fun remaining(): Int = of.remaining() / 2

    fun hasRemaining(): Boolean = remaining() > 0

    fun get(): Short = of.getShort()

    operator fun get(i: Int): Short = of.getShort(i * 2)

    fun get(into: ShortArray): ShortBuffer = get(into, 0, into.size)

    fun get(into: ShortArray, at: Int, count: Int): ShortBuffer = apply {
        for (i in 0 until count) into[at + i] = of.getShort()
    }

    fun put(v: Short): ShortBuffer = apply { of.putShort(v) }

    fun put(from: ShortArray): ShortBuffer = apply { for (v in from) of.putShort(v) }

    fun put(from: ShortArray, at: Int, count: Int): ShortBuffer = apply {
        for (i in 0 until count) of.putShort(from[at + i])
    }
}

class FloatBuffer internal constructor(private val of: ByteBuffer) {
    fun remaining(): Int = of.remaining() / 4

    fun hasRemaining(): Boolean = remaining() > 0

    fun get(): Float = of.getFloat()

    operator fun get(i: Int): Float = of.getFloat(i * 4)

    fun get(into: FloatArray): FloatBuffer = apply { for (i in into.indices) into[i] = of.getFloat() }

    fun put(v: Float): FloatBuffer = apply { of.putFloat(v) }

    fun put(from: FloatArray): FloatBuffer = apply { for (v in from) of.putFloat(v) }
}
