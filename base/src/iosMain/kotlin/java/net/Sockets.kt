// v2026.12.31
package java.net

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections
import java.util.Enumeration
import kotlin.concurrent.Volatile
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocPointerTo
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.AF_INET
import platform.posix.AF_UNSPEC
import platform.posix.EAGAIN
import platform.posix.EINPROGRESS
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.IPPROTO_TCP
import platform.posix.O_NONBLOCK
import platform.posix.POLLIN
import platform.posix.POLLOUT
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_KEEPALIVE
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_REUSEADDR
import platform.posix.TCP_NODELAY
import platform.posix.addrinfo
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getsockname
import platform.posix.getsockopt
import platform.posix.int32_tVar
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr_in
import platform.posix.socklen_tVar
import platform.posix.strerror
import platform.posix.timeval

/** Another computer's address, and its name when it was asked for by one. */
open class InetAddress internal constructor(private val name: String?, private val bytes: ByteArray) {
    val address: ByteArray
        get() = bytes.copyOf()

    val hostAddress: String
        get() = bytes.joinToString(".") { (it.toInt() and 0xFF).toString() }

    val hostName: String
        get() = name ?: hostAddress

    private fun at(i: Int) = bytes[i].toInt() and 0xFF

    val isLoopbackAddress: Boolean
        get() = at(0) == 127

    /** Whether it is one of the home network's own. */
    val isSiteLocalAddress: Boolean
        get() = at(0) == 10 || at(0) == 192 && at(1) == 168 || at(0) == 172 && at(1) in 16..31

    val isLinkLocalAddress: Boolean
        get() = at(0) == 169 && at(1) == 254

    val isAnyLocalAddress: Boolean
        get() = bytes.all { it.toInt() == 0 }

    override fun equals(other: Any?): Boolean = other is InetAddress && other.bytes.contentEquals(bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = (name ?: "") + "/" + hostAddress

    companion object {
        internal fun of(name: String?, n: UInt): InetAddress =
            Inet4Address(name, ByteArray(4) { (n shr (8 * it)).toByte() })

        fun getByAddress(bytes: ByteArray): InetAddress = Inet4Address(null, bytes)

        fun getByAddress(name: String?, bytes: ByteArray): InetAddress = Inet4Address(name, bytes)

        fun getLoopbackAddress(): InetAddress = Inet4Address("localhost", byteArrayOf(127, 0, 0, 1))

        fun getByName(host: String): InetAddress = getAllByName(host).first()

        fun getAllByName(host: String): Array<InetAddress> {
            val parts = host.split('.').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
            if (parts.size == 4 && host.count { it == '.' } == 3)
                return arrayOf(Inet4Address(null, ByteArray(4) { parts[it].toByte() }))
            return memScoped {
                val want = alloc<addrinfo>()
                want.ai_family = AF_INET
                want.ai_socktype = SOCK_STREAM
                val found = allocPointerTo<addrinfo>()
                if (getaddrinfo(host, null, want.ptr, found.ptr) != 0) throw UnknownHostException(host)
                val out = ArrayList<InetAddress>()
                var a = found.value
                while (a != null) {
                    a.pointed.ai_addr?.let { out += of(host, it.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr) }
                    a = a.pointed.ai_next
                }
                freeaddrinfo(found.value)
                if (out.isEmpty()) throw UnknownHostException(host)
                out.toTypedArray()
            }
        }
    }
}

class Inet4Address internal constructor(name: String?, bytes: ByteArray) : InetAddress(name, bytes)

abstract class SocketAddress

class InetSocketAddress(val hostName: String, val port: Int) : SocketAddress() {
    constructor(port: Int) : this("0.0.0.0", port)

    constructor(address: InetAddress?, port: Int) : this(address?.hostAddress ?: "0.0.0.0", port)

    val hostString: String
        get() = hostName

    val address: InetAddress?
        get() = runCatching { InetAddress.getByName(hostName) }.getOrNull()

    override fun equals(other: Any?): Boolean =
        other is InetSocketAddress && other.hostName == hostName && other.port == port

    override fun hashCode(): Int = hostName.hashCode() * 31 + port

    override fun toString(): String = "$hostName:$port"
}

internal fun why(): String = strerror(errno)?.toKString() ?: "error $errno"

/** The two bytes of a port the other way round, as the network has them. */
internal fun turned(port: Int): Int = ((port and 0xFF) shl 8) or ((port shr 8) and 0xFF)

internal fun tell(fd: Int, level: Int, what: Int, value: Int) = memScoped {
    val v = alloc<int32_tVar>()
    v.value = value
    setsockopt(fd, level, what, v.ptr, sizeOf<int32_tVar>().convert())
    Unit
}

private fun ready(fd: Int, what: Int, wait: Int): Boolean = memScoped {
    val p = alloc<pollfd>()
    p.fd = fd
    p.events = what.convert()
    poll(p.ptr, 1u, wait) > 0
}

internal fun portOf(fd: Int): Int = memScoped {
    val a = alloc<sockaddr_in>()
    val size = alloc<socklen_tVar>()
    size.value = sizeOf<sockaddr_in>().convert()
    if (getsockname(fd, a.ptr.reinterpret(), size.ptr) != 0) -1 else turned(a.sin_port.toInt())
}

/** A line to another computer. */
class Socket() : Closeable {
    @Volatile private var fd = -1
    private var to: InetSocketAddress? = null

    constructor(host: String, port: Int) : this() {
        connect(InetSocketAddress(host, port), 0)
    }

    constructor(address: InetAddress, port: Int) : this() {
        connect(InetSocketAddress(address, port), 0)
    }

    internal constructor(taken: Int, from: InetSocketAddress) : this() {
        fd = taken
        to = from
        begun()
    }

    @Volatile
    var isClosed = false
        private set

    val isConnected: Boolean
        get() = to != null

    val inetAddress: InetAddress?
        get() = to?.address

    val port: Int
        get() = to?.port ?: 0

    val localPort: Int
        get() = if (fd < 0) -1 else portOf(fd)

    val remoteSocketAddress: SocketAddress?
        get() = to

    var keepAlive: Boolean = false
        set(on) {
            field = on
            if (fd >= 0) tell(fd, SOL_SOCKET, SO_KEEPALIVE, if (on) 1 else 0)
        }

    var tcpNoDelay: Boolean = true

    /** How long a read waits, in thousandths of a second; 0 waits for ever. */
    var soTimeout: Int = 0
        set(to) {
            field = to
            if (fd >= 0) limit()
        }

    private fun limit() = memScoped {
        val t = alloc<timeval>()
        t.tv_sec = (soTimeout / 1000).convert()
        t.tv_usec = (soTimeout % 1000 * 1000).convert()
        setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, t.ptr, sizeOf<timeval>().convert())
        Unit
    }

    private fun begun() {
        tell(fd, SOL_SOCKET, SO_NOSIGPIPE, 1)
        tell(fd, IPPROTO_TCP, TCP_NODELAY, 1)
        if (soTimeout > 0) limit()
    }

    fun connect(address: SocketAddress, wait: Int = 0) {
        val a = address as InetSocketAddress
        memScoped {
            val want = alloc<addrinfo>()
            want.ai_family = AF_UNSPEC
            want.ai_socktype = SOCK_STREAM
            val found = allocPointerTo<addrinfo>()
            if (getaddrinfo(a.hostName, a.port.toString(), want.ptr, found.ptr) != 0)
                throw UnknownHostException(a.hostName)
            var said: IOException = ConnectException("no answer")
            var at = found.value
            while (at != null && fd < 0) {
                val one = at.pointed
                val s = platform.posix.socket(one.ai_family, one.ai_socktype, one.ai_protocol)
                if (s >= 0) {
                    fcntl(s, F_SETFL, fcntl(s, F_GETFL) or O_NONBLOCK)
                    val now = platform.posix.connect(s, one.ai_addr, one.ai_addrlen)
                    if (now == 0 || errno == EINPROGRESS && ready(s, POLLOUT, if (wait > 0) wait else -1) && up(s)) {
                        fcntl(s, F_SETFL, fcntl(s, F_GETFL) and O_NONBLOCK.inv())
                        fd = s
                    } else {
                        said =
                            if (errno == EINPROGRESS) SocketTimeoutException("no answer in time")
                            else ConnectException(why())
                        platform.posix.close(s)
                    }
                }
                at = one.ai_next
            }
            freeaddrinfo(found.value)
            if (fd < 0) throw said
        }
        to = a
        begun()
    }

    private fun up(s: Int): Boolean = memScoped {
        val wrong = alloc<int32_tVar>()
        val size = alloc<socklen_tVar>()
        size.value = sizeOf<int32_tVar>().convert()
        getsockopt(s, SOL_SOCKET, SO_ERROR, wrong.ptr, size.ptr)
        wrong.value == 0
    }

    fun getInputStream(): InputStream = input

    fun getOutputStream(): OutputStream = output

    val inputStream: InputStream
        get() = input

    val outputStream: OutputStream
        get() = output

    private val input =
        object : InputStream() {
            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xFF
            }

            override fun read(into: ByteArray, at: Int, count: Int): Int {
                if (count == 0) return 0
                if (isClosed) throw SocketException("Socket closed")
                val n = into.usePinned { platform.posix.recv(fd, it.addressOf(at), count.convert(), 0) }.toInt()
                if (n > 0) return n
                if (n == 0) return -1
                if (errno == EAGAIN) throw SocketTimeoutException("Read timed out")
                throw SocketException(why())
            }

            override fun available(): Int = if (fd >= 0 && ready(fd, POLLIN, 0)) 1 else 0

            override fun close() = this@Socket.close()
        }

    private val output =
        object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(from: ByteArray, at: Int, count: Int) {
                if (count == 0) return
                if (isClosed) throw SocketException("Socket closed")
                from.usePinned { p ->
                    var done = 0
                    while (done < count) {
                        val n = platform.posix.send(fd, p.addressOf(at + done), (count - done).convert(), 0).toInt()
                        if (n <= 0) throw SocketException(why())
                        done += n
                    }
                }
            }

            override fun close() = this@Socket.close()
        }

    fun shutdownOutput() {
        if (fd >= 0) shutdown(fd, 1)
    }

    fun shutdownInput() {
        if (fd >= 0) shutdown(fd, 0)
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        if (fd >= 0) {
            shutdown(fd, 2)
            platform.posix.close(fd)
        }
        fd = -1
    }
}

/** Waits for other computers to call. */
class ServerSocket(port: Int, most: Int = 50, only: InetAddress? = null) : Closeable {
    private val fd: Int = platform.posix.socket(AF_INET, SOCK_STREAM, 0)

    @Volatile
    var isClosed = false
        private set

    var soTimeout = 0
    var reuseAddress = true

    init {
        if (fd < 0) throw SocketException(why())
        tell(fd, SOL_SOCKET, SO_REUSEADDR, 1)
        val ok = memScoped {
            val a = alloc<sockaddr_in>()
            a.sin_len = sizeOf<sockaddr_in>().convert()
            a.sin_family = AF_INET.convert()
            a.sin_port = turned(port).toUShort()
            a.sin_addr.s_addr =
                only?.address?.foldIndexed(0u) { i, n, b -> n or ((b.toInt() and 0xFF).toUInt() shl (8 * i)) } ?: 0u
            platform.posix.bind(fd, a.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) == 0 &&
                platform.posix.listen(fd, most) == 0
        }
        if (!ok) {
            val said = why()
            platform.posix.close(fd)
            throw BindException(said)
        }
    }

    val localPort: Int = portOf(fd)

    /** The next one to call. It looks up twice a second, so that closing it from elsewhere ends the wait. */
    fun accept(): Socket {
        var waited = 0
        while (true) {
            if (isClosed) throw SocketException("Socket closed")
            if (ready(fd, POLLIN, 500)) {
                val s = memScoped {
                    val a = alloc<sockaddr_in>()
                    val size = alloc<socklen_tVar>()
                    size.value = sizeOf<sockaddr_in>().convert()
                    val n = platform.posix.accept(fd, a.ptr.reinterpret(), size.ptr)
                    if (n < 0) null
                    else
                        Socket(
                            n,
                            InetSocketAddress(InetAddress.of(null, a.sin_addr.s_addr), turned(a.sin_port.toInt())),
                        )
                }
                if (s != null) return s
            }
            waited += 500
            if (soTimeout in 1..waited) throw SocketTimeoutException("Accept timed out")
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        platform.posix.close(fd)
    }
}

class BindException(message: String? = null) : SocketException(message)

/** An address the phone has on a network: the one that reaches everything there, and how much of it all of them share. */
class InterfaceAddress
internal constructor(val address: InetAddress, val broadcast: InetAddress?, val networkPrefixLength: Short)

/** One of the phone's ways to a network: the Wi-Fi, the mobile line. */
class NetworkInterface
private constructor(val name: String, private val flags: Int, val interfaceAddresses: List<InterfaceAddress>) {
    val displayName: String
        get() = name

    val isUp: Boolean
        get() = flags and 1 != 0

    val isLoopback: Boolean
        get() = flags and 8 != 0

    val isVirtual: Boolean
        get() = false

    val inetAddresses: Enumeration<InetAddress>
        get() = Collections.enumeration(interfaceAddresses.map { it.address })

    companion object {
        fun getNetworkInterfaces(): Enumeration<NetworkInterface> {
            val found = LinkedHashMap<String, Pair<Int, ArrayList<InterfaceAddress>>>()
            memScoped {
                val all = allocPointerTo<ifaddrs>()
                if (getifaddrs(all.ptr) != 0) return@memScoped
                var one = all.value
                while (one != null) {
                    val i = one.pointed
                    val name = i.ifa_name?.toKString().orEmpty()
                    val mine = found.getOrPut(name) { i.ifa_flags.toInt() to ArrayList() }
                    val a = i.ifa_addr
                    if (a != null && a.pointed.sa_family.toInt() == AF_INET) {
                        val at = a.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr
                        val mask = i.ifa_netmask?.reinterpret<sockaddr_in>()?.pointed?.sin_addr?.s_addr ?: UInt.MAX_VALUE
                        val all = if (mine.first and 2 != 0) InetAddress.of(null, at or mask.inv()) else null
                        mine.second += InterfaceAddress(InetAddress.of(null, at), all, mask.countOneBits().toShort())
                    }
                    one = i.ifa_next
                }
                freeifaddrs(all.value)
            }
            return Collections.enumeration(found.map { (n, v) -> NetworkInterface(n, v.first, v.second) })
        }
    }
}
