// v2026.12.30
package art.kquinn.kuebooks

import android.os.ParcelFileDescriptor
import java.io.File
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry

/** Comics packed as RAR, 7z or tar, which Android has no way into: their pictures are taken out once, to be read. */
internal object Packed {
    /** The pictures in [file], in the order they are read, kept in a folder of [cache]. */
    fun pictures(file: File, cache: File): List<File> {
        val dir = File(cache, "comics/" + file.nameWithoutExtension + "-" + file.length())
        val whole = File(dir, "whole")
        if (!whole.exists()) {
            dir.deleteRecursively()
            dir.mkdirs()
            val names = unpack(file, dir)
            whole.writeText(names.joinToString("\n"))
        }
        return whole.readLines().filter { it.isNotEmpty() }.map { File(dir, it) }
    }

    private fun unpack(file: File, dir: File): List<String> {
        val taken = ArrayList<Pair<String, String>>()
        val archive = Archive.readNew()
        try {
            Archive.setCharset(archive, "UTF-8".toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenFileName(archive, file.path.toByteArray(), BLOCK)
            while (true) {
                val entry = Archive.readNextHeader(archive)
                if (entry == 0L) break
                val name =
                    ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.toString(Charsets.ISO_8859_1)
                if (name == null || !Rules.isPicture(name) || name.contains("__MACOSX")) continue
                val kept = "%05d.%s".format(taken.size, name.substringAfterLast('.').lowercase())
                ParcelFileDescriptor.open(
                        File(dir, kept),
                        ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY,
                    )
                    .use { Archive.readDataIntoFd(archive, it.fd) }
                taken += name to kept
            }
        } finally {
            Archive.readFree(archive)
        }
        return taken.sortedBy { Rules.natural(it.first) }.map { it.second }
    }

    private const val BLOCK = 65_536L
}
