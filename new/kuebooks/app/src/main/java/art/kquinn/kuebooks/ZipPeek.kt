// v2026.12.29
package art.kquinn.kuebooks

import java.io.IOException
import java.util.zip.Inflater

/**
 * Takes single files out of a zip without having all of it, so a book's cover can be had from a Drive without
 * downloading the book. [size] is the zip's length; [read] hands over part of it: from where, and how many bytes.
 */
class ZipPeek(private val size: Long, private val read: (from: Long, count: Int) -> ByteArray) {
    class Entry(val name: String, internal val packed: Boolean, internal val length: Int, internal val at: Long)

    /** Every file in the zip, by its name. */
    val entries: Map<String, Entry> by lazy { list() }

    private fun ByteArray.two(at: Int) = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.four(at: Int) = two(at).toLong() or (two(at + 2).toLong() shl 16)

    private fun list(): Map<String, Entry> {
        val tail = read(maxOf(0, size - TAIL), minOf(size, TAIL.toLong()).toInt())
        val end =
            (tail.size - END_LENGTH downTo 0).firstOrNull { tail.four(it) == END_MARK }
                ?: throw IOException("not a zip")
        val length = tail.four(end + 12)
        val at = tail.four(end + 16)
        if (length > MOST || at + length > size) throw IOException("a zip too large to look into")
        val inTail = at - (size - tail.size)
        val list =
            if (inTail >= 0) tail.copyOfRange(inTail.toInt(), (inTail + length).toInt()) else read(at, length.toInt())
        val out = LinkedHashMap<String, Entry>()
        var i = 0
        while (i + LIST_LENGTH <= list.size && list.four(i) == LIST_MARK) {
            val nameLength = list.two(i + 28)
            val name = String(list, i + LIST_LENGTH, nameLength, Charsets.UTF_8)
            val how = list.two(i + 10)
            val packedLength = list.four(i + 20)
            if (!name.endsWith('/') && (how == STORED || how == DEFLATED) && packedLength <= MOST)
                out[name] = Entry(name, how == DEFLATED, packedLength.toInt(), list.four(i + 42))
            i += LIST_LENGTH + nameLength + list.two(i + 30) + list.two(i + 32)
        }
        return out
    }

    /** What is in the file called [name]; null when there is none. */
    fun bytes(name: String): ByteArray? {
        val e = entries[name] ?: entries.values.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        // The file's own header has room of an unknown length in it: a little more is read than is likely needed.
        val guess = HEAD_LENGTH + e.name.toByteArray().size + SPARE + e.length
        var part = read(e.at, minOf(guess.toLong(), size - e.at).toInt())
        if (part.size < HEAD_LENGTH || part.four(0) != HEAD_MARK) throw IOException("a broken zip")
        val from = HEAD_LENGTH + part.two(26) + part.two(28)
        if (from + e.length > part.size) part = read(e.at, from + e.length)
        if (!e.packed) return part.copyOfRange(from, from + e.length)
        val inflater = Inflater(true)
        try {
            inflater.setInput(part, from, e.length)
            var out = ByteArray(maxOf(e.length * 3, 4_096))
            var n = 0
            while (!inflater.finished()) {
                val got = inflater.inflate(out, n, out.size - n)
                n += got
                if (n > MOST) throw IOException("too large")
                if (n == out.size) out = out.copyOf(out.size * 2)
                else if (got == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            }
            return out.copyOf(n)
        } finally {
            inflater.end()
        }
    }

    private companion object {
        const val TAIL = 65_557
        const val SPARE = 128
        /** Nothing larger than this is taken out. */
        const val MOST = 16_000_000L

        const val STORED = 0
        const val DEFLATED = 8
        const val END_MARK = 0x06054b50L
        const val END_LENGTH = 22
        const val LIST_MARK = 0x02014b50L
        const val LIST_LENGTH = 46
        const val HEAD_MARK = 0x04034b50L
        const val HEAD_LENGTH = 30
    }
}
