// v2026.12.25
package java.io

import java.nio.charset.Charset
import kue.base.Charsets
import kue.base.Utf8Reader

interface Closeable : AutoCloseable

interface Flushable {
    fun flush()
}

interface Serializable

open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
    constructor(cause: Throwable?) : this(cause?.toString(), cause)
}

open class FileNotFoundException(message: String? = null) : IOException(message)

open class EOFException(message: String? = null) : IOException(message)

open class InterruptedIOException(message: String? = null) : IOException(message)

open class UncheckedIOException(message: String?, cause: IOException?) : RuntimeException(message, cause)

open class UnsupportedEncodingException(message: String? = null) : IOException(message)

/** Bytes to be read, one lot after another. */
abstract class InputStream : Closeable {
    abstract fun read(): Int

    open fun read(into: ByteArray): Int = read(into, 0, into.size)

    open fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        val first = read()
        if (first < 0) return -1
        into[at] = first.toByte()
        var n = 1
        while (n < count) {
            val b = read()
            if (b < 0) break
            into[at + n] = b.toByte()
            n++
        }
        return n
    }

    open fun skip(count: Long): Long {
        val room = ByteArray(minOf(count, 8192L).toInt().coerceAtLeast(1))
        var left = count
        while (left > 0) {
            val n = read(room, 0, minOf(left, room.size.toLong()).toInt())
            if (n < 0) break
            left -= n
        }
        return count - left
    }

    open fun available(): Int = 0

    open fun mark(limit: Int) {}

    open fun reset() {
        throw IOException("mark/reset not supported")
    }

    open fun markSupported(): Boolean = false

    open fun readAllBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        val room = ByteArray(64 * 1024)
        while (true) {
            val n = read(room, 0, room.size)
            if (n < 0) break
            out.write(room, 0, n)
        }
        return out.toByteArray()
    }

    open fun readNBytes(count: Int): ByteArray {
        val room = ByteArray(count)
        var n = 0
        while (n < count) {
            val got = read(room, n, count - n)
            if (got < 0) break
            n += got
        }
        return if (n == count) room else room.copyOf(n)
    }

    override fun close() {}
}

open class FilterInputStream(protected val `in`: InputStream) : InputStream() {
    override fun read(): Int = `in`.read()

    override fun read(into: ByteArray, at: Int, count: Int): Int = `in`.read(into, at, count)

    override fun skip(count: Long): Long = `in`.skip(count)

    override fun available(): Int = `in`.available()

    override fun mark(limit: Int) = `in`.mark(limit)

    override fun reset() = `in`.reset()

    override fun markSupported(): Boolean = `in`.markSupported()

    override fun close() = `in`.close()
}

open class ByteArrayInputStream(private val bytes: ByteArray, from: Int = 0, count: Int = bytes.size - from) :
    InputStream() {
    private var at = from
    private val end = minOf(from + count, bytes.size)
    private var marked = from

    override fun read(): Int = if (at >= end) -1 else bytes[at++].toInt() and 0xFF

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        if (this.at >= end) return -1
        val n = minOf(count, end - this.at)
        bytes.copyInto(into, at, this.at, this.at + n)
        this.at += n
        return n
    }

    override fun skip(count: Long): Long {
        val n = minOf(count, (end - at).toLong()).coerceAtLeast(0)
        at += n.toInt()
        return n
    }

    override fun available(): Int = end - at

    override fun mark(limit: Int) {
        marked = at
    }

    override fun reset() {
        at = marked
    }

    override fun markSupported(): Boolean = true
}

open class BufferedInputStream(from: InputStream, size: Int = 64 * 1024) : FilterInputStream(from) {
    private var room = ByteArray(size)
    private var at = 0
    private var end = 0
    private var marked = -1

    private fun more(): Boolean {
        if (marked < 0) {
            at = 0
            end = 0
        } else if (end == room.size) {
            if (marked > 0) {
                room.copyInto(room, 0, marked, end)
                at -= marked
                end -= marked
                marked = 0
            } else room = room.copyOf(room.size * 2)
        }
        val n = `in`.read(room, end, room.size - end)
        if (n <= 0) return false
        end += n
        return true
    }

    override fun read(): Int = if (at < end || more()) room[at++].toInt() and 0xFF else -1

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        if (this.at >= end) {
            if (marked < 0 && count >= room.size) return `in`.read(into, at, count)
            if (!more()) return -1
        }
        val n = minOf(count, end - this.at)
        room.copyInto(into, at, this.at, this.at + n)
        this.at += n
        return n
    }

    override fun skip(count: Long): Long {
        val here = minOf(count, (end - at).toLong())
        at += here.toInt()
        return if (here == count) here else here + super.skip(count - here)
    }

    override fun available(): Int = end - at + `in`.available()

    override fun mark(limit: Int) {
        marked = at
    }

    override fun reset() {
        if (marked < 0) throw IOException("not marked")
        at = marked
    }

    override fun markSupported(): Boolean = true
}

class SequenceInputStream(private val first: InputStream, private val second: InputStream) : InputStream() {
    private var onSecond = false

    override fun read(): Int {
        if (!onSecond) {
            val b = first.read()
            if (b >= 0) return b
            onSecond = true
        }
        return second.read()
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (!onSecond) {
            val n = first.read(into, at, count)
            if (n >= 0) return n
            onSecond = true
        }
        return second.read(into, at, count)
    }

    override fun close() {
        first.close()
        second.close()
    }
}

/** Bytes to be written, one lot after another. */
abstract class OutputStream : Closeable, Flushable {
    abstract fun write(b: Int)

    open fun write(bytes: ByteArray) = write(bytes, 0, bytes.size)

    open fun write(bytes: ByteArray, at: Int, count: Int) {
        for (i in at until at + count) write(bytes[i].toInt())
    }

    override fun flush() {}

    override fun close() {}
}

open class FilterOutputStream(protected val out: OutputStream) : OutputStream() {
    override fun write(b: Int) = out.write(b)

    override fun write(bytes: ByteArray, at: Int, count: Int) = out.write(bytes, at, count)

    override fun flush() = out.flush()

    override fun close() {
        flush()
        out.close()
    }
}

open class ByteArrayOutputStream(size: Int = 1024) : OutputStream() {
    private var room = ByteArray(size.coerceAtLeast(16))
    private var count = 0

    private fun make(more: Int) {
        if (count + more > room.size) room = room.copyOf(maxOf(room.size * 2, count + more))
    }

    override fun write(b: Int) {
        make(1)
        room[count++] = b.toByte()
    }

    override fun write(bytes: ByteArray, at: Int, count: Int) {
        make(count)
        bytes.copyInto(room, this.count, at, at + count)
        this.count += count
    }

    fun toByteArray(): ByteArray = room.copyOf(count)

    fun size(): Int = count

    fun reset() {
        count = 0
    }

    fun writeTo(out: OutputStream) = out.write(room, 0, count)

    override fun toString(): String = room.decodeToString(0, count)

    fun toString(charset: String): String = kue.base.String(toByteArray(), Charset.forName(charset))
}

open class BufferedOutputStream(out: OutputStream, size: Int = 64 * 1024) : FilterOutputStream(out) {
    private val room = ByteArray(size)
    private var count = 0

    private fun send() {
        if (count > 0) out.write(room, 0, count)
        count = 0
    }

    override fun write(b: Int) {
        if (count == room.size) send()
        room[count++] = b.toByte()
    }

    override fun write(bytes: ByteArray, at: Int, count: Int) {
        if (count >= room.size) {
            send()
            out.write(bytes, at, count)
            return
        }
        if (this.count + count > room.size) send()
        bytes.copyInto(room, this.count, at, at + count)
        this.count += count
    }

    override fun flush() {
        send()
        out.flush()
    }
}

/** Whole numbers and words written as Java's DataOutputStream does, biggest byte first. */
class DataOutputStream(out: OutputStream) : FilterOutputStream(out) {
    fun writeByte(v: Int) = write(v)

    fun writeShort(v: Int) {
        write(v shr 8)
        write(v)
    }

    fun writeInt(v: Int) {
        writeShort(v ushr 16)
        writeShort(v)
    }

    fun writeLong(v: Long) {
        writeInt((v ushr 32).toInt())
        writeInt(v.toInt())
    }

    fun writeFloat(v: Float) = writeInt(v.toRawBits())

    fun writeUTF(text: String) {
        val b = text.encodeToByteArray()
        writeShort(b.size)
        write(b)
    }
}

class DataInputStream(from: InputStream) : FilterInputStream(from) {
    private fun one(): Int = read().also { if (it < 0) throw EOFException() }

    fun readByte(): Byte = one().toByte()

    fun readUnsignedByte(): Int = one()

    fun readShort(): Short = readUnsignedShort().toShort()

    fun readUnsignedShort(): Int = (one() shl 8) or one()

    fun readInt(): Int = (readUnsignedShort() shl 16) or readUnsignedShort()

    fun readLong(): Long = (readInt().toLong() shl 32) or (readInt().toLong() and 0xFFFFFFFFL)

    fun readFloat(): Float = Float.fromBits(readInt())

    fun readFully(into: ByteArray) {
        var n = 0
        while (n < into.size) {
            val got = read(into, n, into.size - n)
            if (got < 0) throw EOFException()
            n += got
        }
    }

    fun readUTF(): String = ByteArray(readUnsignedShort()).also { readFully(it) }.decodeToString()
}

/** Letters to be read. */
abstract class Reader : Closeable {
    open fun read(): Int {
        val one = CharArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].code
    }

    open fun read(into: CharArray): Int = read(into, 0, into.size)

    abstract fun read(into: CharArray, at: Int, count: Int): Int

    open fun ready(): Boolean = true

    override fun close() {}
}

open class StringReader(private val text: String) : Reader() {
    private var at = 0

    override fun read(into: CharArray, at: Int, count: Int): Int {
        if (this.at >= text.length) return -1
        val n = minOf(count, text.length - this.at)
        for (i in 0 until n) into[at + i] = text[this.at + i]
        this.at += n
        return n
    }
}

open class InputStreamReader(from: InputStream, charset: Charset = Charsets.UTF_8) : Reader() {
    constructor(from: InputStream, charset: String) : this(from, Charset.forName(charset))

    private val inside: Reader = Utf8Reader.of(from, charset)

    override fun read(into: CharArray, at: Int, count: Int): Int = inside.read(into, at, count)

    override fun close() = inside.close()
}

open class BufferedReader(private val from: Reader, size: Int = 8192) : Reader() {
    private val room = CharArray(size)
    private var at = 0
    private var end = 0

    private fun more(): Boolean {
        val n = from.read(room, 0, room.size)
        at = 0
        end = maxOf(n, 0)
        return n > 0
    }

    override fun read(): Int = if (at < end || more()) room[at++].code else -1

    override fun read(into: CharArray, at: Int, count: Int): Int {
        if (this.at >= end && !more()) return -1
        val n = minOf(count, end - this.at)
        room.copyInto(into, at, this.at, this.at + n)
        this.at += n
        return n
    }

    fun readLine(): String? {
        if (at >= end && !more()) return null
        val line = StringBuilder()
        while (true) {
            var i = at
            while (i < end && room[i] != '\n' && room[i] != '\r') i++
            line.appendRange(room, at, i)
            if (i < end) {
                at = i + 1
                if (room[i] == '\r' && (at < end || more()) && room[at] == '\n') at++
                return line.toString()
            }
            if (!more()) return line.toString()
        }
    }

    override fun close() = from.close()
}

/** Letters to be written. */
abstract class Writer : Closeable, Flushable, Appendable {
    abstract fun write(text: String)

    open fun write(c: Int) = write(c.toChar().toString())

    open fun write(text: String, at: Int, count: Int) = write(text.substring(at, at + count))

    open fun write(text: CharArray) = write(text.concatToString())

    override fun append(value: Char): Writer {
        write(value.toString())
        return this
    }

    override fun append(value: CharSequence?): Writer {
        write(value.toString())
        return this
    }

    override fun append(value: CharSequence?, startIndex: Int, endIndex: Int): Writer {
        write(value.toString().substring(startIndex, endIndex))
        return this
    }

    override fun flush() {}

    override fun close() {}
}

open class StringWriter : Writer() {
    private val text = StringBuilder()

    override fun write(text: String) {
        this.text.append(text)
    }

    override fun toString(): String = text.toString()
}

open class OutputStreamWriter(private val out: OutputStream, private val charset: Charset = Charsets.UTF_8) : Writer() {
    constructor(out: OutputStream, charset: String) : this(out, Charset.forName(charset))

    override fun write(text: String) = out.write(charset.encode(text))

    override fun flush() = out.flush()

    override fun close() {
        flush()
        out.close()
    }
}

open class BufferedWriter(private val out: Writer, private val size: Int = 8192) : Writer() {
    private val room = StringBuilder()

    override fun write(text: String) {
        room.append(text)
        if (room.length >= size) send()
    }

    private fun send() {
        if (room.isNotEmpty()) out.write(room.toString())
        room.clear()
    }

    fun newLine() = write("\n")

    override fun flush() {
        send()
        out.flush()
    }

    override fun close() {
        flush()
        out.close()
    }
}

open class PrintWriter(private val out: Writer) : Writer() {
    constructor(out: OutputStream) : this(OutputStreamWriter(out))

    override fun write(text: String) = out.write(text)

    fun print(what: Any?) = write(what.toString())

    fun println(what: Any?) = write(what.toString() + "\n")

    fun println() = write("\n")

    override fun flush() = out.flush()

    override fun close() = out.close()
}
