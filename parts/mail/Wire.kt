// v2026.12.25
package kue.parts.imap

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kue.base.nowMillis
import platform.Foundation.NSInputStream
import platform.Foundation.NSOutputStream
import platform.Foundation.NSStream
import platform.Foundation.NSStreamSocketSecurityLevelKey
import platform.Foundation.NSStreamSocketSecurityLevelNegotiatedSSL
import platform.Foundation.NSStreamStatusError
import platform.Foundation.NSStreamStatusOpen
import platform.Foundation.NSStreamStatusOpening
import platform.Foundation.NSThread
import platform.Foundation.getStreamsToHostWithName

/** A line to a mail server, locked the way a web page's is, with the server's papers checked by the iPhone. */
internal class Wire(host: String, port: Int, private val safe: Boolean, wait: Long, private val quiet: Long) :
    Closeable {
    private val from: NSInputStream
    private val to: NSOutputStream
    private val room = ByteArray(64 * 1024)
    private var at = 0
    private var end = 0
    @Volatile private var shut = false

    init {
        memScoped {
            val a = alloc<ObjCObjectVar<NSInputStream?>>()
            val b = alloc<ObjCObjectVar<NSOutputStream?>>()
            NSStream.getStreamsToHostWithName(host, port.convert(), a.ptr, b.ptr)
            from = a.value ?: throw ConnectException(host)
            to = b.value ?: throw ConnectException(host)
        }
        if (safe) from.setProperty(NSStreamSocketSecurityLevelNegotiatedSSL, NSStreamSocketSecurityLevelKey)
        from.open()
        to.open()
        val until = nowMillis() + wait
        while (to.streamStatus == NSStreamStatusOpening || from.streamStatus == NSStreamStatusOpening) {
            if (nowMillis() > until) {
                close()
                throw SocketTimeoutException("$host didn't answer")
            }
            NSThread.sleepForTimeInterval(0.02)
        }
        if (to.streamStatus != NSStreamStatusOpen) {
            val why = to.streamError?.localizedDescription ?: "no answer"
            close()
            throw ConnectException("$host: $why")
        }
    }

    private fun fill() {
        val until = nowMillis() + quiet
        // A plain read would wait for ever if the server went quiet, so it is only read once something has come.
        while (!from.hasBytesAvailable) {
            if (shut) throw IOException("shut")
            if (from.streamStatus == NSStreamStatusError)
                throw IOException(from.streamError?.localizedDescription ?: "the line went down")
            if (nowMillis() > until) throw SocketTimeoutException("no answer in time")
            NSThread.sleepForTimeInterval(0.004)
        }
        val n = room.usePinned { from.read(it.addressOf(0).reinterpret(), room.size.convert()) }.toInt()
        if (n == 0) throw EOFException("the server hung up")
        if (n < 0) throw IOException(from.streamError?.localizedDescription ?: "the line went down")
        at = 0
        end = n
    }

    fun line(): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            if (at == end) fill()
            var i = at
            while (i < end && room[i] != '\n'.code.toByte()) i++
            out.write(room, at, i - at)
            if (i < end) {
                at = i + 1
                val b = out.toByteArray()
                return if (b.isNotEmpty() && b.last() == '\r'.code.toByte()) b.copyOf(b.size - 1) else b
            }
            at = end
        }
    }

    /** Hands on the next [count] bytes as they come. */
    fun pass(count: Long, out: OutputStream) {
        var left = count
        while (left > 0) {
            if (at == end) fill()
            val n = minOf(left, (end - at).toLong()).toInt()
            out.write(room, at, n)
            at += n
            left -= n
        }
    }

    fun write(bytes: ByteArray) {
        var sent = 0
        bytes.usePinned { p ->
            while (sent < bytes.size) {
                val n = to.write(p.addressOf(sent).reinterpret(), (bytes.size - sent).convert()).toInt()
                if (n <= 0) throw IOException(to.streamError?.localizedDescription ?: "the line went down")
                sent += n
            }
        }
    }

    override fun close() {
        shut = true
        from.close()
        to.close()
    }
}
