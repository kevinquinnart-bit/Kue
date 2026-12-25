// v2026.12.25
package okio

import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.SequenceInputStream

/** Where a request's body is written to. */
interface BufferedSink {
    fun write(bytes: ByteArray): BufferedSink

    fun write(bytes: ByteArray, at: Int, count: Int): BufferedSink

    fun writeUtf8(text: String): BufferedSink

    fun writeAll(from: Source): Long

    fun outputStream(): OutputStream

    fun flush()
}

class Buffer : BufferedSink {
    private val held = ByteArrayOutputStream()

    val size: Long
        get() = held.size().toLong()

    override fun write(bytes: ByteArray): Buffer = apply { held.write(bytes) }

    override fun write(bytes: ByteArray, at: Int, count: Int): Buffer = apply { held.write(bytes, at, count) }

    override fun writeUtf8(text: String): Buffer = apply { held.write(text.encodeToByteArray()) }

    override fun writeAll(from: Source): Long {
        val room = ByteArray(64 * 1024)
        var all = 0L
        while (true) {
            val n = from.stream.read(room, 0, room.size)
            if (n < 0) return all
            held.write(room, 0, n)
            all += n
        }
    }

    override fun outputStream(): OutputStream = held

    override fun flush() {}

    fun readByteArray(): ByteArray = held.toByteArray().also { held.reset() }

    fun readUtf8(): String = readByteArray().decodeToString()

    fun clone(): Buffer = Buffer().write(held.toByteArray())
}

open class Source internal constructor(internal val stream: InputStream) : Closeable {
    override fun close() = stream.close()
}

class BufferedSource internal constructor(from: InputStream) : Source(from) {
    /** What has been read ahead and not yet taken. */
    private var ahead = ByteArray(0)
    private val lines by lazy { BufferedReader(InputStreamReader(inputStream())) }

    /** Reads ahead until [count] bytes are waiting; false when there are fewer. */
    fun request(count: Long): Boolean {
        val room = ByteArray(64 * 1024)
        val out = ByteArrayOutputStream().apply { write(ahead) }
        while (out.size() < count) {
            val n = stream.read(room, 0, room.size)
            if (n < 0) break
            out.write(room, 0, n)
        }
        ahead = out.toByteArray()
        return ahead.size >= count
    }

    /** What has been read ahead, as a copy to look through. */
    val buffer: Buffer
        get() = Buffer().write(ahead)

    private fun taken(): ByteArray = ahead.also { ahead = ByteArray(0) }

    fun readUtf8(): String = readByteArray().decodeToString()

    fun readByteArray(): ByteArray = taken() + stream.readAllBytes()

    fun readUtf8Line(): String? = lines.readLine()

    fun exhausted(): Boolean = ahead.isEmpty() && !request(1)

    fun inputStream(): InputStream {
        val first = taken()
        return if (first.isEmpty()) stream else SequenceInputStream(ByteArrayInputStream(first), stream)
    }
}

fun InputStream.source(): Source = Source(this)

fun Source.buffer(): BufferedSource = BufferedSource(stream)
