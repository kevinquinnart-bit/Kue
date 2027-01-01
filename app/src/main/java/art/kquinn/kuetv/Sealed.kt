// v2027.1.1
package art.kquinn.kuetv

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Words only whoever holds the same key can read, and that nobody can have changed on the way: AES-GCM, each with a
 * number of its own in front. What they are [about] is sealed in with them, so an answer to one question can't be
 * passed off as the answer to another.
 */
internal object Sealed {
    private const val NUMBER = 12
    private const val CHECK_BITS = 128
    private val random = SecureRandom()

    fun bytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    fun seal(key: ByteArray, plain: ByteArray, about: String): ByteArray {
        val number = bytes(NUMBER)
        return number + cipher(Cipher.ENCRYPT_MODE, key, number, about).doFinal(plain)
    }

    /** What was sealed, or null when it was with another key, about something else, or has been changed. */
    fun open(key: ByteArray, sealed: ByteArray, about: String): ByteArray? {
        if (sealed.size < NUMBER + CHECK_BITS / 8) return null
        return runCatching {
            cipher(Cipher.DECRYPT_MODE, key, sealed.copyOf(NUMBER), about).doFinal(sealed, NUMBER, sealed.size - NUMBER)
        }
            .getOrNull()
    }

    /** The same for words sent over the network, with a key as the devices keep it. */
    fun seal(key: String, text: String, about: String): String = written(seal(keyFrom(key), text.toByteArray(), about))

    fun open(key: String, sealed: String, about: String): String? =
        read(sealed)?.let { open(keyFrom(key), it, about) }?.toString(Charsets.UTF_8)

    /** Bytes as letters that can go in a web address as they are. */
    fun written(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun read(text: String): ByteArray? = runCatching { Base64.getUrlDecoder().decode(text.trim()) }.getOrNull()

    /** A key made from [secret] for one use only, named by [use]. */
    fun made(secret: ByteArray, use: String): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secret, "HmacSHA256"))
            doFinal(use.toByteArray())
        }

    private fun keyFrom(key: String) = made(key.toByteArray(), "KueTV between devices")

    private fun cipher(mode: Int, key: ByteArray, number: ByteArray, about: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(CHECK_BITS, number))
            updateAAD(about.toByteArray())
        }
}

/**
 * Two devices that have never met coming to a secret of their own, with everybody on the Wi-Fi listening: each sends
 * half ([mine]), and only with the half it keeps to itself can the other's be made into the secret (ECDH).
 */
internal class Meeting {
    private val pair: KeyPair =
        KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }

    /** The half to send. */
    val mine: String = Sealed.written(pair.public.encoded)

    /** The secret shared with whoever sent [theirs]; null when that isn't half of one. [asked] is the asker's half. */
    fun secret(theirs: String, asked: String): String? = runCatching {
        val other = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Sealed.read(theirs)))
        val shared =
            KeyAgreement.getInstance("ECDH").run {
                init(pair.private)
                doPhase(other, true)
                generateSecret()
            }
        val halves = if (asked == mine) mine + theirs else theirs + mine
        Sealed.written(Sealed.made(shared, "KueTV meeting $halves"))
    }
        .getOrNull()
}
