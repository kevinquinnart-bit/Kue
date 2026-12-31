// v2026.12.31
package art.kquinn.kuevault

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Sealed files: locked on the phone with a password only the person knows, before they go anywhere. Whoever keeps the
 * file (Google, a cloud, the PC) sees a jumble with a jumbled name. Plain Kotlin and the phone's own ciphers.
 *
 * The password becomes a key by PBKDF2 (HMAC-SHA256) with a random salt. Each file has a key of its own, made from that
 * key and a salt of its own, and is locked in pieces with AES-256-GCM, each piece numbered and the last one marked, so a
 * piece can't be changed, moved, left off or put in from another file without it showing. What is needed to try a
 * password is at the start of every file, so any one of them can be opened on a new phone with nothing else kept.
 */
class Seal private constructor(private val master: ByteArray, private val head: Head) {
    /** The start of a sealed file: nothing secret. */
    data class Head(val salt: String, val times: Int, val check: String)

    private fun mac(what: String, more: ByteArray = ByteArray(0)): ByteArray = mac(master, what, more)

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)) }

    /** A name nobody else can read, short enough for any drive. */
    fun name(plain: String): String {
        var fits = plain
        val end = plain.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.let { ".$it" }.orEmpty()
        while (fits.toByteArray().size > 130) fits = fits.removeSuffix(end).dropLast(1) + end
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val c = cipher(Cipher.ENCRYPT_MODE, mac("name"), nonce)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + c.doFinal(fits.toByteArray())) + END
    }

    /** The name again, or null when it isn't one of this seal's. */
    fun unname(sealed: String): String? =
        runCatching {
                val b = Base64.getUrlDecoder().decode(sealed.removeSuffix(END))
                String(cipher(Cipher.DECRYPT_MODE, mac("name"), b.copyOf(12)).doFinal(b, 12, b.size - 12))
            }
            .getOrNull()

    private fun nonce(n: Int, last: Boolean): ByteArray = ByteBuffer.allocate(12).putInt(0).putInt(n).putInt(if (last) 1 else 0).array()

    fun lock(from: InputStream, to: OutputStream) {
        val salt = ByteArray(32).also { random.nextBytes(it) }
        val b = Base64.getDecoder()
        to.write(MARK)
        to.write(b.decode(head.salt))
        to.write(ByteBuffer.allocate(4).putInt(head.times).array())
        to.write(b.decode(head.check))
        to.write(salt)
        val key = mac("file", salt)
        var now = piece(from, PIECE)
        var n = 0
        while (true) {
            // One is read ahead, to know which is the last.
            val next = if (now.size == PIECE) piece(from, PIECE) else ByteArray(0)
            val last = next.isEmpty()
            to.write(cipher(Cipher.ENCRYPT_MODE, key, nonce(n++, last)).doFinal(now))
            if (last) break
            now = next
        }
    }

    /** Opens what [lock] made. Anything changed, cut short or added on is an error, never a wrong file. */
    fun open(from: InputStream, to: OutputStream) {
        val h = head(from)
        if (h.check != head.check) throw IOException("sealed with another password")
        val salt = piece(from, 32)
        if (salt.size != 32) throw IOException("cut short")
        val key = mac("file", salt)
        var now = piece(from, PIECE + TAG)
        var n = 0
        while (true) {
            val next = if (now.size == PIECE + TAG) piece(from, PIECE + TAG) else ByteArray(0)
            val last = next.isEmpty()
            to.write(
                try {
                    cipher(Cipher.DECRYPT_MODE, key, nonce(n++, last)).doFinal(now)
                } catch (e: Exception) {
                    throw IOException("it has been changed since it was sealed")
                }
            )
            if (last) break
            now = next
        }
    }

    /** Whether this is the seal that [h]'s file was made with. */
    fun fits(h: Head) = h == head

    /** The key and its head, to be kept under the phone's own lock. */
    fun kept(): String = listOf(Base64.getEncoder().encodeToString(master), head.salt, head.times, head.check).joinToString("|")

    /**
     * The key in two halves, each no use at all alone: one is random, the other is the key mixed with it. For two people
     * who would only ever put them together if they had to.
     */
    fun halves(): Pair<String, String> {
        val a = ByteArray(32).also { random.nextBytes(it) }
        val b = ByteArray(32) { (master[it].toInt() xor a[it].toInt()).toByte() }
        return written(a) to written(b)
    }

    companion object {
        const val END = ".kueseal"
        private val MARK = "KUESEAL1".toByteArray()
        private const val PIECE = 64 * 1024
        private const val TAG = 16
        private const val TIMES = 600_000
        private val random = SecureRandom()

        private fun mac(master: ByteArray, what: String, more: ByteArray = ByteArray(0)): ByteArray =
            Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(master, "HmacSHA256"))
                update(what.toByteArray())
                doFinal(more)
            }

        private fun piece(from: InputStream, most: Int): ByteArray {
            val b = ByteArray(most)
            var n = 0
            while (n < most) {
                val r = from.read(b, n, most - n)
                if (r < 0) break
                n += r
            }
            return if (n == most) b else b.copyOf(n)
        }

        private fun key(password: String, salt: ByteArray, times: Int): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, times, 256)).encoded

        fun make(password: String, times: Int = TIMES): Seal {
            val salt = ByteArray(16).also { random.nextBytes(it) }
            val k = key(password, salt, times)
            val b = Base64.getEncoder()
            return Seal(k, Head(b.encodeToString(salt), times, b.encodeToString(mac(k, "check").copyOf(16))))
        }

        /** The start of a sealed file. */
        fun head(from: InputStream): Head {
            val d = DataInputStream(from)
            try {
                val m = ByteArray(MARK.size).also { d.readFully(it) }
                if (!m.contentEquals(MARK)) throw IOException("not a sealed file")
                val b = Base64.getEncoder()
                val salt = b.encodeToString(ByteArray(16).also { d.readFully(it) })
                val times = d.readInt()
                return Head(salt, times, b.encodeToString(ByteArray(16).also { d.readFully(it) }))
            } catch (e: java.io.EOFException) {
                throw IOException("not a sealed file")
            }
        }

        private fun tried(k: ByteArray, h: Head): Seal? = Seal(k, h).takeIf { MessageDigest.isEqual(mac(k, "check").copyOf(16), Base64.getDecoder().decode(h.check)) }

        /** The seal that made [h]'s file, or null when the password isn't the one. */
        fun from(password: String, h: Head): Seal? = if (h.times !in 1..5_000_000) null else tried(key(password, Base64.getDecoder().decode(h.salt), h.times), h)

        /** The same from the two halves, in either order. */
        fun from(a: String, b: String, h: Head): Seal? {
            val x = read(a) ?: return null
            val y = read(b) ?: return null
            return tried(ByteArray(32) { (x[it].toInt() xor y[it].toInt()).toByte() }, h)
        }

        fun from(kept: String): Seal? = runCatching { kept.split('|').let { (k, s, t, c) -> tried(Base64.getDecoder().decode(k), Head(s, t.toInt(), c)) } }.getOrNull()

        // A half on paper: letters and numbers in fives, with none that look like another, and a check for slips

        private const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

        private fun written(half: ByteArray): String {
            val all = half + MessageDigest.getInstance("SHA-256").digest(half).copyOf(3)
            val out = StringBuilder()
            var bits = 0
            var n = 0
            for (x in all) {
                bits = (bits shl 8) or (x.toInt() and 255)
                n += 8
                while (n >= 5) {
                    out.append(LETTERS[(bits shr (n - 5)) and 31])
                    n -= 5
                }
                bits = bits and ((1 shl n) - 1)
            }
            return out.chunked(4).joinToString(" ")
        }

        /** A half as typed or scanned, or null when a letter is wrong or missing. */
        fun read(text: String): ByteArray? {
            val t = text.uppercase().replace('O', '0').replace('I', '1').replace('L', '1').filter { it.isLetterOrDigit() }
            if (t.length != 56) return null
            val out = ByteArrayOutputStream()
            var bits = 0
            var n = 0
            for (c in t) {
                val v = LETTERS.indexOf(c)
                if (v < 0) return null
                bits = (bits shl 5) or v
                n += 5
                if (n >= 8) {
                    out.write((bits shr (n - 8)) and 255)
                    n -= 8
                }
                bits = bits and ((1 shl n) - 1)
            }
            val b = out.toByteArray()
            val half = b.copyOf(32)
            return half.takeIf { MessageDigest.getInstance("SHA-256").digest(half).copyOf(3).contentEquals(b.copyOfRange(32, 35)) }
        }
    }
}

/** The seals this phone knows, kept under its own lock, and the putting in and opening of sealed files. */
object Sealer {
    private const val ID = "seals"

    /** The first is what new files are sealed with; others opened files sealed with an older password. */
    var known by mutableStateOf<List<Seal>>(emptyList())
        private set

    /** The page stays open until then without asking for the phone's own lock again. */
    var openTill = 0L

    private var read = false

    fun init(context: Context) {
        if (read) return
        read = true
        known = Secrets.read(context, ID)?.lines()?.mapNotNull { Seal.from(it) }.orEmpty()
        // Nothing opened stays about in the open from one use to the next.
        runCatching { File(context.cacheDir, "open/sealed").deleteRecursively() }
    }

    fun keep(context: Context, seal: Seal, first: Boolean) {
        val rest = known.filter { it.kept() != seal.kept() }
        known = if (first) listOf(seal) + rest else rest + seal
        runCatching { Secrets.keep(context, ID, known.joinToString("\n") { it.kept() }) }.onFailure { Report.note("seal not kept: " + it.javaClass.simpleName) }
    }

    fun forget(context: Context) {
        known = emptyList()
        Secrets.forget(context, ID)
        runCatching { File(context.cacheDir, "open/sealed").deleteRecursively() }
    }

    private var made: Pair<Seal, Pair<String, String>>? = null

    /** The two halves of the key: the same two for as long as KueVault is running, so that both get printed from one pair. */
    fun pair(): Pair<String, String>? {
        val s = known.firstOrNull() ?: return null
        made?.takeIf { it.first === s }?.let { return it.second }
        return s.halves().also { made = s to it }
    }

    /** Its real name, when this phone knows the seal. */
    fun name(item: Store.Item): String? = known.firstNotNullOfOrNull { it.unname(item.name) }

    /** What to call [item] in passing. */
    fun shown(item: Store.Item): String = if (item.section != Section.SEALED) item.name else name(item) ?: "a sealed file"

    /** Locks the file at [uri] here, and only then sends it. */
    fun putIn(context: Context, store: Store, uri: Uri, name: String, progress: (Int) -> Unit): Store.Item {
        val seal = known.firstOrNull() ?: throw IOException("no seal")
        val folder = File(context.cacheDir, "in").apply { mkdirs() }
        val tmp = File(folder, "seal" + System.nanoTime())
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException("couldn't be opened")).buffered().use { i -> tmp.outputStream().buffered().use { seal.lock(i, it) } }
            return store.upload(context, Section.SEALED, Uri.fromFile(tmp), seal.name(name), "application/octet-stream", tmp.length(), progress)
        } finally {
            tmp.delete()
        }
    }

    /** The file itself out of the sealed [file], in KueVault's own space on the phone. */
    fun open(context: Context, file: File, name: String): File {
        val h = file.inputStream().use { Seal.head(it) }
        val seal = known.firstOrNull { it.fits(h) } ?: throw IOException("sealed with another password")
        val folder = File(context.cacheDir, "open/sealed/" + System.nanoTime()).apply { mkdirs() }
        val out = File(folder, name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        try {
            file.inputStream().buffered().use { i -> out.outputStream().buffered().use { seal.open(i, it) } }
        } catch (e: Exception) {
            out.delete()
            throw e
        }
        return out
    }
}
