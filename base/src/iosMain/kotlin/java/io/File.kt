// v2026.12.30
package java.io

import java.net.URI
import java.nio.channels.FileChannel
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kue.base.housed
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSFileSystemSize
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.posix.O_APPEND
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_RDWR
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.R_OK
import platform.posix.SEEK_CUR
import platform.posix.SEEK_SET
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.W_OK
import platform.posix.access
import platform.posix.closedir
import platform.posix.errno
import platform.posix.fsync
import platform.posix.ftruncate
import platform.posix.lseek
import platform.posix.mkdir
import platform.posix.opendir
import platform.posix.readdir
import platform.posix.rename
import platform.posix.rmdir
import platform.posix.stat
import platform.posix.strerror
import platform.posix.unlink

fun interface FileFilter {
    fun accept(file: File): Boolean
}

fun interface FilenameFilter {
    fun accept(folder: File, name: String): Boolean
}

/** A file or folder by its path. */
open class File(path: String) : Comparable<File> {
    constructor(parent: File?, child: String) : this(if (parent == null) child else parent.path + "/" + child)

    constructor(parent: String?, child: String) : this(if (parent == null) child else "$parent/$child")

    constructor(uri: URI) : this(uri.path)

    val path: String = tidy(path)

    val name: String
        get() = path.substringAfterLast('/')

    val parent: String?
        get() =
            when (val i = path.lastIndexOf('/')) {
                -1 -> null
                0 -> if (path.length > 1) "/" else null
                else -> path.substring(0, i)
            }

    val parentFile: File?
        get() = parent?.let { File(it) }

    val isAbsolute: Boolean
        get() = path.startsWith("/")

    val absolutePath: String
        get() = if (isAbsolute) path else NSFileManager.defaultManager.currentDirectoryPath + "/" + path

    val absoluteFile: File
        get() = File(absolutePath)

    val canonicalPath: String
        get() {
            val out = ArrayList<String>()
            for (p in absolutePath.split('/')) {
                if (p == "..") out.removeLastOrNull() else if (p.isNotEmpty() && p != ".") out += p
            }
            return "/" + out.joinToString("/")
        }

    val canonicalFile: File
        get() = File(canonicalPath)

    private fun <T> look(or: T, use: (stat) -> T): T = memScoped {
        val s = alloc<stat>()
        if (stat(path, s.ptr) == 0) use(s) else or
    }

    fun exists(): Boolean = look(false) { true }

    val isFile: Boolean
        get() = look(false) { (it.st_mode.toInt() and S_IFMT) == S_IFREG }

    val isDirectory: Boolean
        get() = look(false) { (it.st_mode.toInt() and S_IFMT) == S_IFDIR }

    val isHidden: Boolean
        get() = name.startsWith(".")

    fun length(): Long = look(0L) { it.st_size }

    fun lastModified(): Long = look(0L) { it.st_mtimespec.tv_sec * 1000L + it.st_mtimespec.tv_nsec / 1_000_000L }

    fun setLastModified(time: Long): Boolean =
        NSFileManager.defaultManager.setAttributes(
            mapOf<Any?, Any?>(NSFileModificationDate to NSDate.dateWithTimeIntervalSince1970(time / 1000.0)),
            path,
            null,
        )

    fun canRead(): Boolean = access(path, R_OK) == 0

    fun canWrite(): Boolean = access(path, W_OK) == 0

    fun delete(): Boolean = if (isDirectory) rmdir(path) == 0 else unlink(path) == 0

    fun deleteOnExit() {}

    fun mkdir(): Boolean = mkdir(path, 0x1EDu.convert()) == 0

    fun mkdirs(): Boolean {
        if (exists()) return false
        if (mkdir()) return true
        val up = parentFile ?: return false
        return (up.mkdirs() || up.exists()) && mkdir()
    }

    fun renameTo(to: File): Boolean = rename(path, to.path) == 0

    fun createNewFile(): Boolean {
        val fd = platform.posix.open(path, O_CREAT or O_WRONLY or platform.posix.O_EXCL, 0x1A4)
        if (fd < 0) return false
        platform.posix.close(fd)
        return true
    }

    fun list(): Array<String>? {
        val dir = opendir(path) ?: return null
        val out = ArrayList<String>()
        while (true) {
            val e = readdir(dir) ?: break
            val n = e.pointed.d_name.toKString()
            if (n != "." && n != "..") out += n
        }
        closedir(dir)
        return out.toTypedArray()
    }

    fun list(filter: FilenameFilter): Array<String>? = list()?.filter { filter.accept(this, it) }?.toTypedArray()

    fun listFiles(): Array<File>? = list()?.map { File(this, it) }?.toTypedArray()

    fun listFiles(filter: FileFilter): Array<File>? = listFiles()?.filter { filter.accept(it) }?.toTypedArray()

    fun listFiles(filter: FilenameFilter): Array<File>? =
        listFiles()?.filter { filter.accept(this, it.name) }?.toTypedArray()

    private fun room(which: String?): Long =
        (NSFileManager.defaultManager.attributesOfFileSystemForPath(path, null)?.get(which) as? NSNumber)?.longLongValue
            ?: 0L

    val usableSpace: Long
        get() = room(NSFileSystemFreeSize)

    val freeSpace: Long
        get() = room(NSFileSystemFreeSize)

    val totalSpace: Long
        get() = room(NSFileSystemSize)

    fun toURI(): URI = URI("file://" + kue.base.escapePath(absolutePath))

    override fun compareTo(other: File): Int = path.compareTo(other.path)

    override fun equals(other: Any?): Boolean = other is File && other.path == path

    override fun hashCode(): Int = path.hashCode()

    override fun toString(): String = path

    companion object {
        const val separator = "/"
        const val separatorChar = '/'
        const val pathSeparator = ":"

        private fun tidy(path: String): String {
            var p = housed(path)
            while ("//" in p) p = p.replace("//", "/")
            return if (p.length > 1) p.trimEnd('/').ifEmpty { "/" } else p
        }

        fun createTempFile(start: String, end: String?, folder: File? = null): File =
            File(folder ?: File(NSTemporaryDirectory()), start + NSUUID().UUIDString.take(8) + (end ?: ".tmp")).also {
                it.createNewFile()
            }
    }
}

private fun trouble(file: File): Nothing {
    val why = strerror(errno)?.toKString() ?: "error"
    throw FileNotFoundException(file.path + " ($why)")
}

private fun opened(file: File): Int {
    if (file.isDirectory) throw FileNotFoundException(file.path + " (Is a directory)")
    return platform.posix.open(file.path, O_RDONLY).also { if (it < 0) trouble(file) }
}

open class FileInputStream private constructor(private var fd: Int) : InputStream() {
    constructor(file: File) : this(opened(file))

    constructor(path: String) : this(File(path))

    constructor(of: FileDescriptor) : this(of.fd)

    /** The same file, read at any place in it. */
    val channel: FileChannel
        get() = FileChannel(fd)

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        val n = into.usePinned { platform.posix.read(fd, it.addressOf(at), count.convert()) }.toInt()
        if (n < 0) throw IOException("reading failed")
        return if (n == 0) -1 else n
    }

    override fun skip(count: Long): Long {
        lseek(fd, count, SEEK_CUR)
        return count
    }

    override fun available(): Int = memScoped {
        val s = alloc<stat>()
        platform.posix.fstat(fd, s.ptr)
        (s.st_size - lseek(fd, 0, SEEK_CUR)).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    }

    override fun close() {
        if (fd >= 0) platform.posix.close(fd)
        fd = -1
    }
}

class FileDescriptor internal constructor(internal val fd: Int) {
    fun sync() {
        fsync(fd)
    }
}

open class FileOutputStream(file: File, append: Boolean = false) : OutputStream() {
    constructor(path: String, append: Boolean = false) : this(File(path), append)

    private var handle =
        platform.posix.open(file.path, O_CREAT or O_WRONLY or (if (append) O_APPEND else O_TRUNC), 0x1A4)

    init {
        if (handle < 0) trouble(file)
    }

    val fd: FileDescriptor
        get() = FileDescriptor(handle)

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(bytes: ByteArray, at: Int, count: Int) {
        put(handle, bytes, at, count)
    }

    override fun close() {
        if (handle >= 0) platform.posix.close(handle)
        handle = -1
    }
}

private fun put(fd: Int, bytes: ByteArray, at: Int, count: Int) {
    if (count == 0) return
    bytes.usePinned {
        var done = 0
        while (done < count) {
            val n = platform.posix.write(fd, it.addressOf(at + done), (count - done).convert()).toInt()
            if (n < 0) throw IOException(strerror(errno)?.toKString() ?: "writing failed")
            done += n
        }
    }
}

/** A file read and written at any place in it. */
class RandomAccessFile(file: File, mode: String) : Closeable {
    constructor(path: String, mode: String) : this(File(path), mode)

    private var fd = platform.posix.open(file.path, if ("w" in mode) O_RDWR or O_CREAT else O_RDONLY, 0x1A4)

    init {
        if (fd < 0) trouble(file)
    }

    val filePointer: Long
        get() = lseek(fd, 0, SEEK_CUR)

    fun seek(to: Long) {
        lseek(fd, to, SEEK_SET)
    }

    fun length(): Long = memScoped {
        val s = alloc<stat>()
        platform.posix.fstat(fd, s.ptr)
        s.st_size
    }

    fun setLength(size: Long) {
        ftruncate(fd, size)
    }

    fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    fun read(into: ByteArray): Int = read(into, 0, into.size)

    fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        val n = into.usePinned { platform.posix.read(fd, it.addressOf(at), count.convert()) }.toInt()
        if (n < 0) throw IOException("reading failed")
        return if (n == 0) -1 else n
    }

    fun readFully(into: ByteArray) = readFully(into, 0, into.size)

    fun readFully(into: ByteArray, at: Int, count: Int) {
        var n = 0
        while (n < count) {
            val got = read(into, at + n, count - n)
            if (got < 0) throw EOFException()
            n += got
        }
    }

    fun write(bytes: ByteArray) = put(fd, bytes, 0, bytes.size)

    fun write(bytes: ByteArray, at: Int, count: Int) = put(fd, bytes, at, count)

    fun write(b: Int) = put(fd, byteArrayOf(b.toByte()), 0, 1)

    override fun close() {
        if (fd >= 0) platform.posix.close(fd)
        fd = -1
    }
}
