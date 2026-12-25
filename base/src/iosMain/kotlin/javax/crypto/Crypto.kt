// v2026.12.25
package javax.crypto

import android.security.keystore.KeyGenParameterSpec
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.Key
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import java.security.spec.KeySpec
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kue.base.Keychain
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgMD5
import platform.CoreCrypto.kCCHmacAlgSHA1
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCHmacAlgSHA512
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA1
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCPRFHmacAlgSHA512
import platform.posix.size_tVar

open class BadPaddingException(message: String? = null) : GeneralSecurityException(message)

open class AEADBadTagException(message: String? = null) : BadPaddingException(message)

open class IllegalBlockSizeException(message: String? = null) : GeneralSecurityException(message)

interface SecretKey : Key {
    override val encoded: ByteArray
}

private fun aes(how: UInt, options: UInt, key: ByteArray, iv: ByteArray?, bytes: ByteArray): ByteArray {
    val out = ByteArray(bytes.size + 16)
    memScoped {
        val moved = alloc<size_tVar>()
        val said = key.usePinned { k ->
            (iv ?: ByteArray(16)).usePinned { v ->
                (if (bytes.isEmpty()) ByteArray(1) else bytes).usePinned { i ->
                    out.usePinned { o ->
                        CCCrypt(
                            how,
                            kCCAlgorithmAES,
                            options,
                            k.addressOf(0),
                            key.size.convert(),
                            v.addressOf(0),
                            i.addressOf(0),
                            bytes.size.convert(),
                            o.addressOf(0),
                            out.size.convert(),
                            moved.ptr,
                        )
                    }
                }
            }
        }
        if (said != 0) throw BadPaddingException("couldn't be unlocked ($said)")
        return out.copyOf(moved.value.toInt())
    }
}

/** AES in its GCM way: locked, and sealed so that a change shows. */
private object Gcm {
    private fun load(b: ByteArray, at: Int): Pair<ULong, ULong> {
        var hi = 0UL
        var lo = 0UL
        for (i in 0 until 16) {
            val v = if (at + i < b.size) (b[at + i].toInt() and 0xFF).toULong() else 0UL
            if (i < 8) hi = (hi shl 8) or v else lo = (lo shl 8) or v
        }
        return hi to lo
    }

    /** Four bits at a time, from a table made for the key. */
    private class Hash(h: Pair<ULong, ULong>) {
        private val hi = ULongArray(16)
        private val lo = ULongArray(16)
        private val rest =
            ulongArrayOf(
                0x0000u,
                0x1c20u,
                0x3840u,
                0x2460u,
                0x7080u,
                0x6ca0u,
                0x48c0u,
                0x54e0u,
                0xe100u,
                0xfd20u,
                0xd940u,
                0xc560u,
                0x9180u,
                0x8da0u,
                0xa9c0u,
                0xb5e0u,
            )
        var yh = 0UL
        var yl = 0UL

        init {
            var vh = h.first
            var vl = h.second
            hi[8] = vh
            lo[8] = vl
            var i = 4
            while (i > 0) {
                val t = (vl and 1UL) * 0xe1000000UL
                vl = (vh shl 63) or (vl shr 1)
                vh = (vh shr 1) xor (t shl 32)
                hi[i] = vh
                lo[i] = vl
                i = i shr 1
            }
            i = 2
            while (i < 16) {
                for (j in 1 until i) {
                    hi[i + j] = hi[i] xor hi[j]
                    lo[i + j] = lo[i] xor lo[j]
                }
                i *= 2
            }
        }

        fun add(xh: ULong, xl: ULong) {
            val ah = yh xor xh
            val al = yl xor xl
            var zh = 0UL
            var zl = 0UL
            for (n in 0 until 32) {
                val word = if (n < 16) al else ah
                val four = ((word shr (4 * (n % 16))) and 15UL).toInt()
                if (n > 0) {
                    val r = (zl and 15UL).toInt()
                    zl = (zh shl 60) or (zl shr 4)
                    zh = (zh shr 4) xor (rest[r] shl 48)
                }
                zh = zh xor hi[four]
                zl = zl xor lo[four]
            }
            yh = zh
            yl = zl
        }

        fun add(b: ByteArray, count: Int = b.size) {
            var i = 0
            while (i < count) {
                val (h, l) = load(if (count < b.size && i + 16 > count) b.copyOf(count) else b, i)
                add(h, l)
                i += 16
            }
        }

        fun bytes(): ByteArray =
            ByteArray(16) { (if (it < 8) yh shr (56 - 8 * it) else yl shr (120 - 8 * it)).toByte() }
    }

    fun run(lock: Boolean, key: ByteArray, iv: ByteArray, extra: ByteArray, input: ByteArray): ByteArray {
        val h = load(aes(kCCEncrypt, kCCOptionECBMode, key, null, ByteArray(16)), 0)
        val first =
            if (iv.size == 12) iv + byteArrayOf(0, 0, 0, 1)
            else
                Hash(h).run {
                    add(iv)
                    add(0UL, iv.size.toULong() * 8UL)
                    bytes()
                }
        val body =
            if (lock) input
            else input.copyOf((input.size - 16).also { if (it < 0) throw AEADBadTagException("too short") })
        // The counter's blocks, all at once: the first one is for the seal.
        val blocks = ByteArray(16 * ((body.size + 15) / 16 + 1))
        val start =
            ((first[12].toInt() and 0xFF) shl 24) or
                ((first[13].toInt() and 0xFF) shl 16) or
                ((first[14].toInt() and 0xFF) shl 8) or
                (first[15].toInt() and 0xFF)
        for (n in 0 until blocks.size / 16) {
            first.copyInto(blocks, n * 16, 0, 12)
            val c = start + n
            for (i in 0 until 4) blocks[n * 16 + 12 + i] = (c shr (24 - 8 * i)).toByte()
        }
        val stream = aes(kCCEncrypt, kCCOptionECBMode, key, null, blocks)
        val out = ByteArray(body.size + if (lock) 16 else 0)
        for (i in body.indices) out[i] = (body[i].toInt() xor stream[16 + i].toInt()).toByte()
        val sum = Hash(h)
        sum.add(extra)
        if (lock) sum.add(out, body.size) else sum.add(body)
        sum.add(extra.size.toULong() * 8UL, body.size.toULong() * 8UL)
        val seal = sum.bytes()
        for (i in 0 until 16) seal[i] = (seal[i].toInt() xor stream[i].toInt()).toByte()
        if (lock) seal.copyInto(out, body.size)
        else {
            var wrong = 0
            for (i in 0 until 16) wrong = wrong or (seal[i].toInt() xor input[body.size + i].toInt())
            if (wrong != 0) throw AEADBadTagException("mac check in GCM failed")
        }
        return out
    }
}

/** Locks and unlocks bytes with a key. */
class Cipher private constructor(private val way: String) {
    private var mode = 0
    private var key = ByteArray(0)
    private var extra = ByteArray(0)
    private val held = ByteArrayOutputStream()
    var iv: ByteArray = ByteArray(0)
        private set

    fun init(mode: Int, key: Key) = init(mode, key, null as AlgorithmParameterSpec?)

    fun init(mode: Int, key: Key, spec: AlgorithmParameterSpec?) {
        this.mode = mode
        this.key = key.encoded ?: throw InvalidKeyException("no key")
        extra = ByteArray(0)
        held.reset()
        iv =
            when (spec) {
                is GCMParameterSpec -> spec.iV
                is IvParameterSpec -> spec.iV
                else -> ByteArray(if ("GCM" in way) 12 else 16).also { SecureRandom().nextBytes(it) }
            }
    }

    fun init(mode: Int, key: Key, spec: AlgorithmParameterSpec?, chance: SecureRandom?) = init(mode, key, spec)

    fun updateAAD(bytes: ByteArray) {
        extra += bytes
    }

    fun update(bytes: ByteArray): ByteArray {
        held.write(bytes)
        return ByteArray(0)
    }

    fun update(bytes: ByteArray, at: Int, count: Int): ByteArray {
        held.write(bytes, at, count)
        return ByteArray(0)
    }

    fun doFinal(): ByteArray = doFinal(ByteArray(0))

    fun doFinal(bytes: ByteArray, at: Int, count: Int): ByteArray = doFinal(bytes.copyOfRange(at, at + count))

    fun doFinal(bytes: ByteArray): ByteArray {
        val all = if (held.size() == 0) bytes else held.toByteArray() + bytes
        held.reset()
        val lock = mode == ENCRYPT_MODE
        val how = if (lock) kCCEncrypt else kCCDecrypt
        return when {
            "GCM" in way -> Gcm.run(lock, key, iv, extra, all)
            "ECB" in way ->
                aes(how, kCCOptionECBMode or if ("NoPadding" in way) 0u else kCCOptionPKCS7Padding, key, null, all)
            else -> aes(how, if ("NoPadding" in way) 0u else kCCOptionPKCS7Padding, key, iv, all)
        }
    }

    companion object {
        const val ENCRYPT_MODE = 1
        const val DECRYPT_MODE = 2

        fun getInstance(way: String): Cipher =
            if (way.startsWith("AES")) Cipher(way)
            else throw NoSuchAlgorithmException("Cannot find any provider supporting $way")
    }
}

class Mac private constructor(private val name: String, private val size: Int) {
    private var key = ByteArray(0)
    private val held = ByteArrayOutputStream()

    val macLength: Int
        get() = size

    fun init(key: Key) {
        this.key = key.encoded ?: throw InvalidKeyException("no key")
        held.reset()
    }

    fun update(b: Byte) = held.write(b.toInt())

    fun update(bytes: ByteArray) = held.write(bytes)

    fun update(bytes: ByteArray, at: Int, count: Int) = held.write(bytes, at, count)

    fun doFinal(bytes: ByteArray): ByteArray {
        update(bytes)
        return doFinal()
    }

    fun doFinal(): ByteArray {
        val all = held.toByteArray()
        held.reset()
        val out = ByteArray(size)
        val way =
            when (size) {
                16 -> kCCHmacAlgMD5
                20 -> kCCHmacAlgSHA1
                64 -> kCCHmacAlgSHA512
                else -> kCCHmacAlgSHA256
            }
        (if (key.isEmpty()) ByteArray(1) else key).usePinned { k ->
            (if (all.isEmpty()) ByteArray(1) else all).usePinned { i ->
                out.usePinned { o ->
                    CCHmac(way, k.addressOf(0), key.size.convert(), i.addressOf(0), all.size.convert(), o.addressOf(0))
                }
            }
        }
        return out
    }

    companion object {
        fun getInstance(name: String): Mac =
            when (name.uppercase()) {
                "HMACMD5" -> Mac(name, 16)
                "HMACSHA1" -> Mac(name, 20)
                "HMACSHA256" -> Mac(name, 32)
                "HMACSHA512" -> Mac(name, 64)
                else -> throw NoSuchAlgorithmException("Algorithm $name not available")
            }
    }
}

/** Makes a key; one for the phone's key store is kept there under its name. */
class KeyGenerator private constructor(private val algorithm: String) {
    private var name: String? = null
    private var bits = 256

    fun init(bits: Int) {
        this.bits = bits
    }

    fun init(spec: AlgorithmParameterSpec) {
        name = (spec as? KeyGenParameterSpec)?.keystoreAlias
    }

    fun generateKey(): SecretKey {
        val raw = ByteArray(bits / 8).also { SecureRandom().nextBytes(it) }
        name?.let {
            if (!Keychain.keep("key.$it", raw)) throw GeneralSecurityException("the phone's key store said no")
        }
        return SecretKeySpec(raw, algorithm)
    }

    companion object {
        fun getInstance(algorithm: String, store: String = ""): KeyGenerator = KeyGenerator(algorithm)
    }
}

/** Makes a key out of a password. */
class SecretKeyFactory private constructor(private val name: String) {
    fun generateSecret(spec: KeySpec): SecretKey {
        val s = spec as PBEKeySpec
        val out = ByteArray(s.keyLength / 8)
        val way =
            if ("512" in name) kCCPRFHmacAlgSHA512 else if ("256" in name) kCCPRFHmacAlgSHA256 else kCCPRFHmacAlgSHA1
        val word = s.password.concatToString()
        s.salt.usePinned { salt ->
            out.usePinned { o ->
                CCKeyDerivationPBKDF(
                    kCCPBKDF2,
                    word,
                    word.encodeToByteArray().size.convert(),
                    salt.addressOf(0).reinterpret(),
                    s.salt.size.convert(),
                    way,
                    s.iterationCount.convert(),
                    o.addressOf(0).reinterpret(),
                    out.size.convert(),
                )
            }
        }
        return SecretKeySpec(out, name)
    }

    companion object {
        fun getInstance(name: String): SecretKeyFactory = SecretKeyFactory(name)
    }
}
