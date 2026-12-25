// v2026.12.25
package net.lingala.zip4j

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile as Zip
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader

/** A zip whose files may be locked with a password, by the older lock or the newer. */
class ZipFile(file: File) : Closeable {
    private val zip = Zip(file)
    private var password = CharArray(0)

    val fileHeaders: List<FileHeader> = zip.entries().toList().map { FileHeader(it) }

    fun setPassword(to: CharArray) {
        password = to
    }

    fun getInputStream(of: FileHeader): InputStream {
        if (!of.isEncrypted) return zip.getInputStream(of.of)
        val bare = zip.bare(of.of)
        try {
            val note = of.note
            val open =
                if (note != null) Newer(bare, password, note.first, of.compressedSize) else Older(bare, password, of.of)
            val how = note?.second ?: of.of.method
            val out = if (how == ZipEntry.DEFLATED) zip.open(open) else open
            // The older lock lets a wrong password through now and then; the file's own sum then tells.
            return if (note != null) out else Summed(out, of.of.crc)
        } catch (e: Throwable) {
            bare.close()
            throw e
        }
    }

    override fun close() = zip.close()
}

/** Reads through, and says at the end when what came isn't what was put in. */
private class Summed(private val from: InputStream, private val sum: Long) : InputStream() {
    private val seen = CRC32()

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        val n = from.read(into, at, count)
        if (n > 0) seen.update(into, at, n)
        else if (n < 0 && seen.value != sum) throw ZipException("Wrong Password", ZipException.Type.WRONG_PASSWORD)
        return n
    }

    override fun close() = from.close()
}

/** The lock zips have had from the start. */
private class Older(private val from: InputStream, password: CharArray, of: ZipEntry) : InputStream() {
    private var a = 0x12345678
    private var b = 0x23456789
    private var c = 0x34567890

    init {
        for (l in password.concatToString().encodeToByteArray()) turn(l.toInt() and 0xFF)
        var last = 0
        repeat(12) { last = read() }
        val right = if (of.flags and 8 != 0) of.stamp shr 8 else (of.crc shr 24).toInt()
        if (last != right and 0xFF) throw ZipException("Wrong Password", ZipException.Type.WRONG_PASSWORD)
    }

    private fun mix(sum: Int, with: Int): Int = (sum ushr 8) xor TABLE[(sum xor with) and 0xFF]

    private fun turn(plain: Int) {
        a = mix(a, plain)
        b = (b + (a and 0xFF)) * 134775813 + 1
        c = mix(c, b ushr 24)
    }

    override fun read(): Int {
        val got = from.read()
        if (got < 0) return -1
        val t = (c or 2) and 0xFFFF
        val plain = got xor (((t * (t xor 1)) ushr 8) and 0xFF)
        turn(plain)
        return plain
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        val n = from.read(into, at, count)
        for (i in at until at + maxOf(n, 0)) {
            val t = (c or 2) and 0xFFFF
            val plain = (into[i].toInt() and 0xFF) xor (((t * (t xor 1)) ushr 8) and 0xFF)
            turn(plain)
            into[i] = plain.toByte()
        }
        return n
    }

    override fun close() = from.close()

    companion object {
        private val TABLE =
            IntArray(256) { n ->
                var v = n
                repeat(8) { v = if (v and 1 != 0) (v ushr 1) xor 0xEDB88320.toInt() else v ushr 1 }
                v
            }
    }
}

/** The newer lock (AES), whose seal is checked at the end. */
private class Newer(private val from: InputStream, password: CharArray, strength: Int, size: Long) : InputStream() {
    private val cipher = Cipher.getInstance("AES/ECB/NoPadding")
    private val seal = Mac.getInstance("HmacSHA1")
    private var left: Long
    private var number = 1L
    private var block = ByteArray(0)
    private var used = 0
    private var checked = false

    init {
        val length = 8 + strength * 8
        val salt = full(length / 2)
        val check = full(2)
        val keys =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                .generateSecret(PBEKeySpec(password, salt, 1000, (length * 2 + 2) * 8))
                .encoded
        if (check[0] != keys[length * 2] || check[1] != keys[length * 2 + 1])
            throw ZipException("Wrong Password", ZipException.Type.WRONG_PASSWORD)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.copyOf(length), "AES"))
        seal.init(SecretKeySpec(keys.copyOfRange(length, length * 2), "HmacSHA1"))
        left = size - salt.size - 2 - 10
    }

    private fun full(count: Int): ByteArray {
        val out = ByteArray(count)
        var at = 0
        while (at < count) {
            val n = from.read(out, at, count - at)
            if (n <= 0) throw ZipException("cut short")
            at += n
        }
        return out
    }

    /** The next stretch of what the file is mixed with: a count, locked. */
    private fun more() {
        val counts = ByteArray(4096)
        for (i in 0 until 256) {
            var n = number++
            for (j in 0 until 8) {
                counts[i * 16 + j] = n.toByte()
                n = n shr 8
            }
        }
        block = cipher.doFinal(counts)
        used = 0
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 1) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (left <= 0) {
            if (!checked) {
                checked = true
                val said = full(10)
                val sum = seal.doFinal()
                if (said.indices.any { said[it] != sum[it] })
                    throw ZipException("damaged", ZipException.Type.CHECKSUM_MISMATCH)
            }
            return -1
        }
        val n = from.read(into, at, minOf(count.toLong(), left).toInt())
        if (n <= 0) throw ZipException("cut short")
        left -= n
        seal.update(into, at, n)
        for (i in at until at + n) {
            if (used == block.size) more()
            into[i] = (into[i].toInt() xor block[used++].toInt()).toByte()
        }
        return n
    }

    override fun close() = from.close()
}
