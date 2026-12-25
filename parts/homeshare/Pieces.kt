// v2026.12.25
package kue.parts.smb

/** Numbers and letters put one after another, small end first, as Windows keeps them. */
internal class Put(size: Int = 256) {
    private var room = ByteArray(size)
    var size = 0
        private set

    private fun more(n: Int) {
        if (size + n > room.size) room = room.copyOf(maxOf(room.size * 2, size + n))
    }

    fun b(v: Int): Put = apply {
        more(1)
        room[size++] = v.toByte()
    }

    fun s(v: Int): Put = b(v).b(v shr 8)

    fun i(v: Int): Put = s(v).s(v shr 16)

    fun l(v: Long): Put = i(v.toInt()).i((v shr 32).toInt())

    fun put(v: ByteArray): Put = apply {
        more(v.size)
        v.copyInto(room, size)
        size += v.size
    }

    fun zero(n: Int): Put = put(ByteArray(n))

    fun bytes(): ByteArray = room.copyOf(size)
}

internal fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

internal fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)

internal fun ByteArray.i32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)

internal fun ByteArray.i64(at: Int): Long = (i32(at).toLong() and 0xFFFFFFFFL) or (i32(at + 4).toLong() shl 32)

/** Letters as Windows keeps them: two bytes each. */
internal fun String.wide(): ByteArray =
    ByteArray(length * 2) { if (it % 2 == 0) this[it / 2].code.toByte() else (this[it / 2].code shr 8).toByte() }

internal fun ByteArray.narrow(at: Int, count: Int): String =
    CharArray(count / 2) { u16(at + it * 2).toChar() }.concatToString()
