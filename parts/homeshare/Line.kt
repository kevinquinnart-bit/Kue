// v2026.12.25
package kue.parts.smb

import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocPointerTo
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.AF_UNSPEC
import platform.posix.EAGAIN
import platform.posix.EINPROGRESS
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.IPPROTO_TCP
import platform.posix.O_NONBLOCK
import platform.posix.POLLOUT
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_SNDTIMEO
import platform.posix.TCP_NODELAY
import platform.posix.addrinfo
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.gai_strerror
import platform.posix.getaddrinfo
import platform.posix.getsockopt
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.strerror
import platform.posix.timeval

/** A line to another computer: whole messages out and whole pieces in, giving up after [quiet] ms of nothing. */
internal class Line(host: String, port: Int, wait: Int, quiet: Int) : Closeable {
    private var fd = -1

    init {
        memScoped {
            val want = alloc<addrinfo>()
            want.ai_family = AF_UNSPEC
            want.ai_socktype = SOCK_STREAM
            want.ai_protocol = IPPROTO_TCP
            val found = allocPointerTo<addrinfo>()
            val said = getaddrinfo(host, port.toString(), want.ptr, found.ptr)
            if (said != 0) throw UnknownHostException(host + ": " + gai_strerror(said)?.toKString())
            var why = "no answer"
            var at = found.value
            while (at != null && fd < 0) {
                val a = at.pointed
                val s = socket(a.ai_family, a.ai_socktype, a.ai_protocol)
                if (s >= 0) {
                    fcntl(s, F_SETFL, fcntl(s, F_GETFL) or O_NONBLOCK)
                    val now = connect(s, a.ai_addr, a.ai_addrlen)
                    val ok = now == 0 || errno == EINPROGRESS && up(s, wait)
                    if (ok) {
                        fcntl(s, F_SETFL, fcntl(s, F_GETFL) and O_NONBLOCK.inv())
                        fd = s
                    } else {
                        why = strerror(errno)?.toKString() ?: why
                        platform.posix.close(s)
                    }
                }
                at = a.ai_next
            }
            freeaddrinfo(found.value)
            if (fd < 0) throw ConnectException("$host: $why")
            val on = alloc<platform.posix.int32_tVar>()
            on.value = 1
            setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, on.ptr, sizeOf<platform.posix.int32_tVar>().convert())
            setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, on.ptr, sizeOf<platform.posix.int32_tVar>().convert())
            val limit = alloc<timeval>()
            limit.tv_sec = (quiet / 1000).convert()
            limit.tv_usec = (quiet % 1000 * 1000).convert()
            setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, limit.ptr, sizeOf<timeval>().convert())
            setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, limit.ptr, sizeOf<timeval>().convert())
        }
    }

    /** Waits for a line that is on its way to be up. */
    private fun up(s: Int, wait: Int): Boolean = memScoped {
        val p = alloc<pollfd>()
        p.fd = s
        p.events = POLLOUT.convert()
        if (poll(p.ptr, 1u, wait) <= 0) return false
        val wrong = alloc<platform.posix.int32_tVar>()
        val size = alloc<socklen_tVar>()
        size.value = sizeOf<platform.posix.int32_tVar>().convert()
        getsockopt(s, SOL_SOCKET, SO_ERROR, wrong.ptr, size.ptr)
        wrong.value == 0
    }

    private fun gone(): Nothing =
        if (errno == EAGAIN) throw SocketTimeoutException("no answer in time")
        else throw IOException(strerror(errno)?.toKString() ?: "the line went down")

    fun write(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        bytes.usePinned { p ->
            var at = 0
            while (at < bytes.size) {
                val n = send(fd, p.addressOf(at), (bytes.size - at).convert(), 0).toInt()
                if (n <= 0) gone()
                at += n
            }
        }
    }

    fun read(count: Int): ByteArray {
        val out = ByteArray(count)
        if (count == 0) return out
        out.usePinned { p ->
            var at = 0
            while (at < count) {
                val n = recv(fd, p.addressOf(at), (count - at).convert(), 0).toInt()
                if (n == 0) throw EOFException("the computer hung up")
                if (n < 0) gone()
                at += n
            }
        }
        return out
    }

    override fun close() {
        if (fd >= 0) platform.posix.close(fd)
        fd = -1
    }
}
