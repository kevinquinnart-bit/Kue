// v2026.12.25
package net.lingala.zip4j.model

import java.util.zip.ZipEntry
import net.lingala.zip4j.model.enums.EncryptionMethod

/** One file in a zip, as its list of contents tells it. */
class FileHeader internal constructor(internal val of: ZipEntry) {
    val fileName: String
        get() = of.name

    val isDirectory: Boolean
        get() = of.isDirectory

    val compressedSize: Long
        get() = of.compressedSize

    val uncompressedSize: Long
        get() = of.size

    val isEncrypted: Boolean
        get() = of.flags and 1 != 0

    val encryptionMethod: EncryptionMethod
        get() =
            if (!isEncrypted) EncryptionMethod.NONE
            else if (of.method == 99) EncryptionMethod.AES else EncryptionMethod.ZIP_STANDARD

    /** The newer lock's own note: how long its key is, and how the file was squeezed before it was locked. */
    internal val note: Pair<Int, Int>?
        get() {
            val x = of.extra ?: return null
            fun two(at: Int) = (x[at].toInt() and 0xFF) or ((x[at + 1].toInt() and 0xFF) shl 8)
            var at = 0
            while (at + 4 <= x.size) {
                if (two(at) == 0x9901) return x[at + 8].toInt() to two(at + 9)
                at += 4 + two(at + 2)
            }
            return null
        }
}
