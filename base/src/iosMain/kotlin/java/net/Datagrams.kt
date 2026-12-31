// v2026.12.31
package java.net

import java.io.Closeable
import kotlin.concurrent.Volatile
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.AF_INET
import platform.posix.EAGAIN
import platform.posix.SOCK_DGRAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_BROADCAST
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_REUSEADDR
import platform.posix.SO_REUSEPORT
import platform.posix.errno
import platform.posix.setsockopt
import platform.posix.sockaddr_in
import platform.posix.socklen_tVar
import platform.posix.timeval

/** A short message to another computer or from one, and which. */
class DatagramPacket(val data: ByteArray, val offset: Int, var length: Int) {
    internal val room = length
    private var where: InetAddress? = null

    var address: InetAddress
        get() = where ?: throw IllegalStateException("no address")
        set(to) {
            where = to
        }

    var port: Int = -1

    constructor(bytes: ByteArray, count: Int) : this(bytes, 0, count)

    constructor(bytes: ByteArray, count: Int, to: InetAddress, port: Int) : this(bytes, 0, count) {
        address = to
        this.port = port
    }

    constructor(bytes: ByteArray, count: Int, to: SocketAddress) : this(bytes, 0, count) {
        val a = to as InetSocketAddress
        address = InetAddress.getByName(a.hostName)
        port = a.port
    }
}

/** Sends short messages and hears them, with no line held open to anybody. */
open class DatagramSocket(port: Int = 0) : Closeable {
    private val fd = platform.posix.socket(AF_INET, SOCK_DGRAM, 0)

    @Volatile
    var isClosed = false
        private set

    init {
        if (fd < 0) throw SocketException(why())
        tell(fd, SOL_SOCKET, SO_NOSIGPIPE, 1)
        tell(fd, SOL_SOCKET, SO_REUSEADDR, 1)
        tell(fd, SOL_SOCKET, SO_REUSEPORT, 1)
        val ok = memScoped {
            val a = alloc<sockaddr_in>()
            a.sin_len = sizeOf<sockaddr_in>().convert()
            a.sin_family = AF_INET.convert()
            a.sin_port = turned(port).toUShort()
            a.sin_addr.s_addr = 0u
            platform.posix.bind(fd, a.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) == 0
        }
        if (!ok) {
            val said = why()
            platform.posix.close(fd)
            throw BindException(said)
        }
    }

    val localPort: Int
        get() = if (isClosed) -1 else portOf(fd)

    var broadcast: Boolean = false
        set(on) {
            field = on
            tell(fd, SOL_SOCKET, SO_BROADCAST, if (on) 1 else 0)
        }

    var reuseAddress: Boolean = true

    /** How long [receive] waits, in thousandths of a second; 0 waits for ever. */
    var soTimeout: Int = 0
        set(to) {
            field = to
            memScoped {
                val t = alloc<timeval>()
                t.tv_sec = (to / 1000).convert()
                t.tv_usec = (to % 1000 * 1000).convert()
                setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, t.ptr, sizeOf<timeval>().convert())
            }
        }

    fun send(packet: DatagramPacket) {
        if (isClosed) throw SocketException("Socket closed")
        val where = packet.address.address
        val sent = memScoped {
            val a = alloc<sockaddr_in>()
            a.sin_len = sizeOf<sockaddr_in>().convert()
            a.sin_family = AF_INET.convert()
            a.sin_port = turned(packet.port).toUShort()
            a.sin_addr.s_addr = where.foldIndexed(0u) { i, n, b -> n or ((b.toInt() and 0xFF).toUInt() shl (8 * i)) }
            packet.data.usePinned {
                platform.posix.sendto(
                    fd,
                    if (packet.length > 0) it.addressOf(packet.offset) else null,
                    packet.length.convert(),
                    0,
                    a.ptr.reinterpret(),
                    sizeOf<sockaddr_in>().convert(),
                )
            }
        }
        if (sent < 0) throw SocketException(why())
    }

    fun receive(packet: DatagramPacket) {
        if (isClosed) throw SocketException("Socket closed")
        memScoped {
            val a = alloc<sockaddr_in>()
            val size = alloc<socklen_tVar>()
            size.value = sizeOf<sockaddr_in>().convert()
            val n = packet.data.usePinned {
                platform.posix.recvfrom(
                    fd,
                    it.addressOf(packet.offset),
                    packet.room.convert(),
                    0,
                    a.ptr.reinterpret(),
                    size.ptr,
                )
            }
            if (n < 0) {
                if (errno == EAGAIN) throw SocketTimeoutException("Receive timed out")
                throw SocketException(why())
            }
            packet.length = n.toInt()
            packet.address = InetAddress.of(null, a.sin_addr.s_addr)
            packet.port = turned(a.sin_port.toInt())
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        platform.posix.close(fd)
    }
}

/** On an iPhone only what is sent to it alone is heard: Apple lets few apps hear what is sent to many. */
class MulticastSocket(port: Int = 0) : DatagramSocket(port)
