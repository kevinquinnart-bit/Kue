// v2026.12.30
package java.nio.channels

import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.posix.fstat
import platform.posix.pread
import platform.posix.stat

/** A file already open, read at any place in it. Whoever opened it shuts it. */
class FileChannel internal constructor(private val fd: Int) {
    fun size(): Long = memScoped {
        val s = alloc<stat>()
        if (fstat(fd, s.ptr) != 0) throw IOException("no length")
        s.st_size
    }

    /** Fills [room] from the place [from]; answers how many bytes there were, -1 at the end. */
    fun read(room: ByteBuffer, from: Long): Int {
        val count = room.remaining()
        if (count == 0) return 0
        val some = ByteArray(count)
        val n = some.usePinned { pread(fd, it.addressOf(0), count.convert(), from) }.toInt()
        if (n < 0) throw IOException("reading failed")
        if (n == 0) return -1
        room.put(some, 0, n)
        return n
    }
}
