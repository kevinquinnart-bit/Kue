// v2026.12.25
package okio

import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream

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
}

open class Source internal constructor(internal val stream: InputStream) : Closeable {
    override fun close() = stream.close()
}

class BufferedSource internal constructor(from: InputStream) : Source(from) {
    private val lines by lazy { BufferedReader(InputStreamReader(from)) }

    fun readUtf8(): String = stream.readAllBytes().decodeToString()

    fun readByteArray(): ByteArray = stream.readAllBytes()

    fun readUtf8Line(): String? = lines.readLine()

    fun exhausted(): Boolean = stream.available() == 0

    fun inputStream(): InputStream = stream
}

fun InputStream.source(): Source = Source(this)

fun Source.buffer(): BufferedSource = BufferedSource(stream)
