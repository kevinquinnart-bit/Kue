// v2026.12.30
package java.util.zip

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.io.SequenceInputStream
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NEED_DICT
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

open class ZipException(message: String? = null) : IOException(message)

class CRC32 {
    private var now = 0xFFFFFFFFu

    val value: Long
        get() = now.inv().toLong()

    fun update(b: Int) {
        now = table[((now xor b.toUInt()) and 0xFFu).toInt()] xor (now shr 8)
    }

    fun update(bytes: ByteArray) = update(bytes, 0, bytes.size)

    fun update(bytes: ByteArray, at: Int, count: Int) {
        for (i in at until at + count) update(bytes[i].toInt())
    }

    fun reset() {
        now = 0xFFFFFFFFu
    }

    private companion object {
        val table =
            UIntArray(256) { n ->
                var c = n.toUInt()
                repeat(8) { c = if (c and 1u != 0u) 0xEDB88320u xor (c shr 1) else c shr 1 }
                c
            }
    }
}

/** Squeezed bytes let out as they are read. [bits] is zlib's: -15 is bare, 47 finds a zlib or gzip start by itself. */
open class InflaterInputStream internal constructor(from: InputStream, bits: Int) : FilterInputStream(from) {
    constructor(from: InputStream) : this(from, 47)

    constructor(from: InputStream, by: Inflater, room: Int = 0) : this(from, by.bits)

    private var z: z_stream? = nativeHeap.alloc<z_stream>()
    private val room = ByteArray(64 * 1024)
    internal var at = 0
    internal var end = 0
    protected var over = false

    init {
        val s = z!!
        s.zalloc = null
        s.zfree = null
        s.opaque = null
        s.next_in = null
        s.avail_in = 0u
        if (inflateInit2_(s.ptr, bits, ZLIB_VERSION, sizeOf<z_stream>().toInt()) != Z_OK) throw ZipException("no room")
    }

    /** What was read ahead and not used, for whoever reads on after the end. */
    internal fun left(): ByteArray = room.copyOfRange(at, end)

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        val s = z ?: throw IOException("closed")
        while (!over) {
            if (this.at >= end) {
                end = maxOf(`in`.read(room, 0, room.size), 0)
                this.at = 0
                if (end == 0) throw EOFException("Unexpected end of ZLIB input stream")
            }
            var got = 0
            var said = Z_OK
            room.usePinned { r ->
                into.usePinned { o ->
                    s.next_in = r.addressOf(this.at).reinterpret()
                    s.avail_in = (end - this.at).convert()
                    s.next_out = o.addressOf(at).reinterpret()
                    s.avail_out = count.convert()
                    said = inflate(s.ptr, Z_NO_FLUSH)
                    this.at = end - s.avail_in.toInt()
                    got = count - s.avail_out.toInt()
                }
            }
            if (said == Z_STREAM_END) over = true
            else if (said != Z_OK && said != Z_BUF_ERROR) throw ZipException("bad squeezed bytes")
            if (got > 0) return got
        }
        return -1
    }

    override fun available(): Int = if (over) 0 else 1

    override fun markSupported(): Boolean = false

    /** Lets go of its own room, and leaves what it reads from open. */
    internal fun drop() {
        z?.let {
            inflateEnd(it.ptr)
            nativeHeap.free(it)
        }
        z = null
    }

    override fun close() {
        drop()
        `in`.close()
    }
}

class GZIPInputStream(from: InputStream) : InflaterInputStream(from, 31)

/** Lets squeezed bytes out by hand. [bare]: they have no zlib start or end of their own. */
class Inflater(bare: Boolean = false) {
    internal val bits = if (bare) -15 else 15
    private var z: z_stream? = nativeHeap.alloc<z_stream>()
    private var room = ByteArray(0)
    private var at = 0
    private var over = false
    private var wants = false

    init {
        val s = z!!
        s.zalloc = null
        s.zfree = null
        s.opaque = null
        s.next_in = null
        s.avail_in = 0u
        if (inflateInit2_(s.ptr, bits, ZLIB_VERSION, sizeOf<z_stream>().toInt()) != Z_OK)
            throw ZipException("no room")
    }

    fun setInput(bytes: ByteArray) = setInput(bytes, 0, bytes.size)

    fun setInput(bytes: ByteArray, from: Int, count: Int) {
        room = bytes.copyOfRange(from, from + count)
        at = 0
    }

    fun finished(): Boolean = over

    fun needsInput(): Boolean = at >= room.size

    fun needsDictionary(): Boolean = wants

    fun inflate(into: ByteArray): Int = inflate(into, 0, into.size)

    fun inflate(into: ByteArray, from: Int, count: Int): Int {
        val s = z ?: throw IllegalStateException("Inflater has been closed")
        if (over || count == 0 || at >= room.size) return 0
        var got = 0
        var said = Z_OK
        room.usePinned { r ->
            into.usePinned { o ->
                s.next_in = r.addressOf(at).reinterpret()
                s.avail_in = (room.size - at).convert()
                s.next_out = o.addressOf(from).reinterpret()
                s.avail_out = count.convert()
                said = inflate(s.ptr, Z_NO_FLUSH)
                at = room.size - s.avail_in.toInt()
                got = count - s.avail_out.toInt()
            }
        }
        when (said) {
            Z_STREAM_END -> over = true
            Z_NEED_DICT -> wants = true
            Z_OK,
            Z_BUF_ERROR -> {}
            else -> throw DataFormatException("bad squeezed bytes")
        }
        return got
    }

    fun end() {
        z?.let {
            inflateEnd(it.ptr)
            nativeHeap.free(it)
        }
        z = null
    }
}

class DataFormatException(message: String? = null) : Exception(message)

/** How hard something is to be squeezed: 1, quickly, to 9, small. [bare]: with no zlib start or end of its own. */
class Deflater(internal val level: Int = DEFAULT_COMPRESSION, bare: Boolean = false) {
    internal val bits = if (bare) -15 else 15

    fun end() {}

    companion object {
        const val DEFAULT_COMPRESSION = -1
        const val NO_COMPRESSION = 0
        const val BEST_SPEED = 1
        const val BEST_COMPRESSION = 9
    }
}

/** Squeezes what is written. */
open class DeflaterOutputStream internal constructor(out: OutputStream, bits: Int, level: Int) :
    FilterOutputStream(out) {
    constructor(out: OutputStream) : this(out, 15, 6)

    constructor(out: OutputStream, by: Deflater, room: Int = 0) : this(out, by.bits, by.level)

    private var z: z_stream? = nativeHeap.alloc<z_stream>()
    private val room = ByteArray(64 * 1024)

    init {
        val s = z!!
        s.zalloc = null
        s.zfree = null
        s.opaque = null
        if (deflateInit2_(s.ptr, level, Z_DEFLATED, bits, 8, 0, ZLIB_VERSION, sizeOf<z_stream>().toInt()) != Z_OK)
            throw ZipException("no room")
    }

    private fun squeeze(bytes: ByteArray, at: Int, count: Int, how: Int) {
        val s = z ?: throw IOException("closed")
        (if (bytes.isEmpty()) ByteArray(1) else bytes).usePinned { i ->
            s.next_in = i.addressOf(at).reinterpret()
            s.avail_in = count.convert()
            while (true) {
                var said = Z_OK
                val got = room.usePinned { o ->
                    s.next_out = o.addressOf(0).reinterpret()
                    s.avail_out = room.size.convert()
                    said = deflate(s.ptr, how)
                    room.size - s.avail_out.toInt()
                }
                if (got > 0) out.write(room, 0, got)
                if (if (how == Z_FINISH) said == Z_STREAM_END else s.avail_in == 0u && got < room.size) break
            }
        }
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(bytes: ByteArray, at: Int, count: Int) {
        if (count > 0) squeeze(bytes, at, count, Z_NO_FLUSH)
    }

    open fun finish() {
        val s = z ?: return
        squeeze(ByteArray(0), 0, 0, Z_FINISH)
        deflateEnd(s.ptr)
        nativeHeap.free(s)
        z = null
    }

    override fun flush() = out.flush()

    override fun close() {
        finish()
        out.close()
    }
}

class GZIPOutputStream(out: OutputStream) : DeflaterOutputStream(out, 31, 6)

open class ZipEntry(val name: String) {
    var size: Long = -1
    var compressedSize: Long = -1
    var crc: Long = -1
    var time: Long = -1
    var method: Int = DEFLATED
    var flags: Int = 0
    var stamp: Int = 0
    var extra: ByteArray? = null
    var comment: String? = null
    internal var at = 0L

    val isDirectory: Boolean
        get() = name.endsWith("/")

    override fun toString(): String = name

    companion object {
        const val STORED = 0
        const val DEFLATED = 8

        internal fun time(date: Int, time: Int): Long = runCatching {
            LocalDateTime.of(
                    LocalDate.of(1980 + (date shr 9), (date shr 5) and 15, date and 31),
                    LocalTime.of(time shr 11, (time shr 5) and 63, minOf((time and 31) * 2, 59)),
                )
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }
            .getOrDefault(-1)
    }
}

private fun ByteArray.two(at: Int) = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

private fun ByteArray.four(at: Int) = two(at).toLong() or (two(at + 2).toLong() shl 16)

private fun ByteArray.eight(at: Int) = four(at) or (four(at + 4) shl 32)

/** A zip read from its start to its end, one file after another. */
class ZipInputStream(from: InputStream, private val names: Charset = Charset.forName("UTF-8")) : InputStream() {
    private var from: InputStream = from
    private var inside: InputStream? = null
    private var squeezed: InflaterInputStream? = null
    private var entry: ZipEntry? = null
    private var after = false

    private fun full(count: Int): ByteArray? = from.readNBytes(count).takeIf { it.size == count }

    val nextEntry: ZipEntry?
        get() {
            closeEntry()
            val head = full(30) ?: return null
            if (head.four(0) != 0x04034b50L) return null
            val flags = head.two(6)
            val name = full(head.two(26)) ?: return null
            val extra = full(head.two(28)) ?: return null
            val e = ZipEntry(if (flags and 0x800 != 0) name.decodeToString() else names.decode(name))
            e.method = head.two(8)
            e.time = ZipEntry.time(head.two(12), head.two(10))
            after = flags and 8 != 0
            if (!after) {
                e.crc = head.four(14)
                e.compressedSize = head.four(18)
                e.size = head.four(22)
            }
            var i = 0
            while (i + 4 <= extra.size) {
                val n = extra.two(i + 2)
                if (extra.two(i) == 1 && n >= 16 && e.size == 0xFFFFFFFFL) {
                    e.size = extra.eight(i + 4)
                    e.compressedSize = extra.eight(i + 12)
                }
                i += 4 + n
            }
            entry = e
            if (e.method == ZipEntry.DEFLATED) {
                val z = InflaterInputStream(from, -15)
                squeezed = z
                inside = z
            } else {
                if (after) throw ZipException("a stored file of unknown length")
                val source = from
                var left = e.size
                inside =
                    object : InputStream() {
                        override fun read(): Int = if (left <= 0) -1 else source.read().also { left-- }

                        override fun read(into: ByteArray, at: Int, count: Int): Int {
                            if (left <= 0) return -1
                            val n = source.read(into, at, minOf(count.toLong(), left).toInt())
                            if (n > 0) left -= n
                            return n
                        }
                    }
            }
            return e
        }

    fun closeEntry() {
        val now = inside ?: return
        val room = ByteArray(64 * 1024)
        while (now.read(room, 0, room.size) >= 0) {}
        inside = null
        squeezed?.let { z ->
            // The next file starts among what was read ahead.
            val left = z.left()
            z.drop()
            if (left.isNotEmpty()) from = SequenceInputStream(ByteArrayInputStream(left), from)
        }
        squeezed = null
        if (after) {
            val sign = full(4) ?: return
            val signed = sign.four(0) == 0x08074b50L
            full(if (signed) 12 else 8)
        }
        after = false
        entry = null
    }

    override fun read(): Int = inside?.read() ?: -1

    override fun read(into: ByteArray, at: Int, count: Int): Int = inside?.read(into, at, count) ?: -1

    override fun close() {
        squeezed?.drop()
        from.close()
    }
}

/** A zip on the phone, its files found from the list at its end. */
class ZipFile(private val file: File) : Closeable {
    constructor(path: String) : this(File(path))

    private val raw = RandomAccessFile(file, "r")
    private val all = LinkedHashMap<String, ZipEntry>()

    init {
        try {
            list()
        } catch (e: Throwable) {
            raw.close()
            throw e as? IOException ?: ZipException(e.message)
        }
    }

    private fun part(at: Long, count: Int): ByteArray {
        val b = ByteArray(count)
        raw.seek(at)
        raw.readFully(b)
        return b
    }

    private fun list() {
        val size = raw.length()
        val tail = part(maxOf(0, size - 66000), minOf(size, 66000L).toInt())
        var i = tail.size - 22
        while (i >= 0 && tail.four(i) != 0x06054b50L) i--
        if (i < 0) throw ZipException("not a zip")
        var count = tail.two(i + 10).toLong()
        var length = tail.four(i + 12)
        var start = tail.four(i + 16)
        if (start == 0xFFFFFFFFL || count == 0xFFFFL) {
            val find = part(size - tail.size + i - 20, 20)
            if (find.four(0) == 0x07064b50L) {
                val big = part(find.eight(8), 56)
                count = big.eight(32)
                length = big.eight(40)
                start = big.eight(48)
            }
        }
        val b = part(start, length.toInt())
        var at = 0
        repeat(count.toInt()) {
            if (at + 46 > b.size || b.four(at) != 0x02014b50L) return
            val n = b.two(at + 28)
            val x = b.two(at + 30)
            val c = b.two(at + 32)
            val e = ZipEntry(b.decodeToString(at + 46, at + 46 + n))
            e.flags = b.two(at + 8)
            e.method = b.two(at + 10)
            e.stamp = b.two(at + 12)
            e.time = ZipEntry.time(b.two(at + 14), b.two(at + 12))
            e.crc = b.four(at + 16)
            e.extra = b.copyOfRange(at + 46 + n, at + 46 + n + x)
            e.compressedSize = b.four(at + 20)
            e.size = b.four(at + 24)
            e.at = b.four(at + 42)
            var p = at + 46 + n
            while (p + 4 <= at + 46 + n + x) {
                val l = b.two(p + 2)
                if (b.two(p) == 1) {
                    var q = p + 4
                    if (e.size == 0xFFFFFFFFL) {
                        e.size = b.eight(q)
                        q += 8
                    }
                    if (e.compressedSize == 0xFFFFFFFFL) {
                        e.compressedSize = b.eight(q)
                        q += 8
                    }
                    if (e.at == 0xFFFFFFFFL) e.at = b.eight(q)
                }
                p += 4 + l
            }
            all[e.name] = e
            at += 46 + n + x + c
        }
    }

    fun entries(): Entries = Entries(all.values.iterator())

    class Entries internal constructor(private val of: Iterator<ZipEntry>) : Iterator<ZipEntry> {
        fun hasMoreElements(): Boolean = of.hasNext()

        fun nextElement(): ZipEntry = of.next()

        override fun hasNext(): Boolean = of.hasNext()

        override fun next(): ZipEntry = of.next()

        fun toList(): List<ZipEntry> = of.asSequence().toList()
    }

    fun size(): Int = all.size

    fun getEntry(name: String): ZipEntry? = all[name] ?: all["$name/"]

    fun getInputStream(entry: ZipEntry): InputStream =
        if (entry.method == ZipEntry.DEFLATED) InflaterInputStream(bare(entry), -15) else bare(entry)

    /** A file's bytes as the zip keeps them: squeezed, and locked when it is. */
    fun bare(entry: ZipEntry): InputStream {
        val source = RandomAccessFile(file, "r")
        val head = ByteArray(30)
        source.seek(entry.at)
        source.readFully(head)
        source.seek(entry.at + 30 + head.two(26) + head.two(28))
        var left = entry.compressedSize
        return object : InputStream() {
            override fun read(): Int = if (left <= 0) -1 else source.read().also { left-- }

            override fun read(into: ByteArray, at: Int, count: Int): Int {
                if (left <= 0) return -1
                val n = source.read(into, at, minOf(count.toLong(), left).toInt())
                if (n > 0) left -= n
                return n
            }

            override fun close() = source.close()
        }
    }

    /** What is squeezed in a zip, opened out again. */
    fun open(squeezed: InputStream): InputStream = InflaterInputStream(squeezed, -15)

    override fun close() = raw.close()
}

/** Makes a zip, one file after another. */
class ZipOutputStream(private val sink: OutputStream) : OutputStream() {
    private class Done(val entry: ZipEntry, val name: ByteArray, val at: Long, val stamp: Long)

    private val done = ArrayList<Done>()
    private var sent = 0L
    private var now: ZipEntry? = null
    private var started = 0L
    private var squeezer: DeflaterOutputStream? = null
    private val sum = CRC32()
    private var plain = 0L
    private val counted =
        object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(bytes: ByteArray, at: Int, count: Int) {
                sink.write(bytes, at, count)
                sent += count
            }
        }

    private fun put(vararg parts: Pair<Long, Int>) {
        for ((v, n) in parts) counted.write(ByteArray(n) { (v shr (8 * it)).toByte() })
    }

    fun setLevel(level: Int) {}

    fun putNextEntry(entry: ZipEntry) {
        closeEntry()
        val at = LocalDateTime.now()
        val stamp =
            (((at.year - 1980L) shl 9 or (at.monthValue.toLong() shl 5) or at.dayOfMonth.toLong()) shl 16) or
                (at.hour.toLong() shl 11 or (at.minute.toLong() shl 5) or (at.second / 2).toLong())
        val name = entry.name.encodeToByteArray()
        done += Done(entry, name, sent, stamp)
        put(0x04034b50L to 4, 20L to 2, 0x808L to 2, 8L to 2, stamp to 4, 0L to 4, 0L to 4, 0L to 4)
        put(name.size.toLong() to 2, 0L to 2)
        counted.write(name)
        now = entry
        started = sent
        sum.reset()
        plain = 0
        squeezer = DeflaterOutputStream(counted, -15, 6)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(bytes: ByteArray, at: Int, count: Int) {
        val z = squeezer ?: throw ZipException("no current ZIP entry")
        z.write(bytes, at, count)
        sum.update(bytes, at, count)
        plain += count
    }

    fun closeEntry() {
        val e = now ?: return
        squeezer?.finish()
        squeezer = null
        e.crc = sum.value
        e.size = plain
        e.compressedSize = sent - started
        put(0x08074b50L to 4, e.crc to 4, e.compressedSize to 4, e.size to 4)
        now = null
    }

    fun finish() {
        closeEntry()
        val start = sent
        for (d in done) {
            put(0x02014b50L to 4, 20L to 2, 20L to 2, 0x808L to 2, 8L to 2, d.stamp to 4, d.entry.crc to 4)
            put(d.entry.compressedSize to 4, d.entry.size to 4, d.name.size.toLong() to 2, 0L to 2, 0L to 2, 0L to 2)
            put(0L to 2, 0L to 4, d.at to 4)
            counted.write(d.name)
        }
        val size = sent - start
        put(
            0x06054b50L to 4,
            0L to 2,
            0L to 2,
            done.size.toLong() to 2,
            done.size.toLong() to 2,
            size to 4,
            start to 4,
            0L to 2,
        )
        done.clear()
    }

    override fun flush() = sink.flush()

    override fun close() {
        finish()
        sink.close()
    }
}
