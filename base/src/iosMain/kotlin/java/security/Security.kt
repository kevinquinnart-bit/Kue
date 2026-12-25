// v2026.12.25
package java.security

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Random
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kue.base.Keychain
import platform.CoreCrypto.CC_MD5
import platform.CoreCrypto.CC_SHA1
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA384
import platform.CoreCrypto.CC_SHA512
import platform.posix.arc4random
import platform.posix.arc4random_buf

open class GeneralSecurityException(message: String? = null, cause: Throwable? = null) : Exception(message, cause)

open class NoSuchAlgorithmException(message: String? = null) : GeneralSecurityException(message)

open class InvalidKeyException(message: String? = null) : GeneralSecurityException(message)

interface Key {
    val algorithm: String
    val encoded: ByteArray?
    val format: String?
}

/** A short sum that stands for some bytes. */
class MessageDigest private constructor(val algorithm: String, private val size: Int) {
    private var held = ByteArrayOutputStream()

    val digestLength: Int
        get() = size

    fun update(b: Byte) = held.write(b.toInt())

    fun update(bytes: ByteArray) = held.write(bytes)

    fun update(bytes: ByteArray, at: Int, count: Int) = held.write(bytes, at, count)

    fun reset() = held.reset()

    fun digest(bytes: ByteArray): ByteArray {
        update(bytes)
        return digest()
    }

    fun digest(): ByteArray {
        val all = held.toByteArray()
        held.reset()
        val out = ByteArray(size)
        (if (all.isEmpty()) ByteArray(1) else all).usePinned { i ->
            out.usePinned { o ->
                val from = i.addressOf(0)
                val to = o.addressOf(0).reinterpret<UByteVar>()
                when (algorithm) {
                    "MD5" -> CC_MD5(from, all.size.convert(), to)
                    "SHA-1" -> CC_SHA1(from, all.size.convert(), to)
                    "SHA-256" -> CC_SHA256(from, all.size.convert(), to)
                    "SHA-384" -> CC_SHA384(from, all.size.convert(), to)
                    else -> CC_SHA512(from, all.size.convert(), to)
                }
            }
        }
        return out
    }

    companion object {
        fun getInstance(name: String): MessageDigest =
            when (name.uppercase()) {
                "MD5" -> MessageDigest("MD5", 16)
                "SHA-1",
                "SHA1",
                "SHA" -> MessageDigest("SHA-1", 20)
                "SHA-256",
                "SHA256" -> MessageDigest("SHA-256", 32)
                "SHA-384" -> MessageDigest("SHA-384", 48)
                "SHA-512",
                "SHA512" -> MessageDigest("SHA-512", 64)
                else -> throw NoSuchAlgorithmException("$name MessageDigest not available")
            }

        fun isEqual(a: ByteArray?, b: ByteArray?): Boolean = a.contentEquals(b)
    }
}

/** Chance from the phone itself. */
class SecureRandom : Random() {
    override fun nextBits(bitCount: Int): Int = if (bitCount <= 0) 0 else (arc4random() shr (32 - bitCount)).toInt()

    override fun nextBytes(array: ByteArray): ByteArray {
        if (array.isNotEmpty()) array.usePinned { arc4random_buf(it.addressOf(0), array.size.convert()) }
        return array
    }
}

/** Keys kept in the phone's own key store. */
class KeyStore private constructor() {
    fun load(what: Any?) {}

    fun load(from: InputStream?, password: CharArray?) {}

    fun getKey(name: String, password: CharArray?): Key? =
        Keychain.read("key.$name")?.let { SecretKeySpec(it, "AES") as SecretKey }

    fun containsAlias(name: String): Boolean = Keychain.read("key.$name") != null

    fun deleteEntry(name: String) = Keychain.forget("key.$name")

    companion object {
        fun getInstance(kind: String): KeyStore = KeyStore()

        fun getDefaultType(): String = "iOSKeychain"
    }
}

object Security {
    fun addProvider(what: Any?): Int = 0

    fun removeProvider(name: String) {}

    fun insertProviderAt(what: Any?, at: Int): Int = 0
}
