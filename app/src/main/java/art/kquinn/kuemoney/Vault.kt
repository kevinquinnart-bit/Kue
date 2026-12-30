// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Locked storage. Each kind of data is one file in the app's private folder, sealed with AES-256-GCM under a key that
 * never leaves the phone's Keystore. A copy of the files on their own (a backup, a rooted phone) can't be read.
 */
object Vault {
    private const val KEY = "kuemoney-data"
    private const val MAGIC = "KMB1"

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let {
            return it
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun seal(plain: String): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    private fun open(data: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return String(c.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
    }

    private fun dir(context: Context) = File(context.applicationContext.filesDir, "vault").apply { mkdirs() }

    /** Writes [text] locked, whole or not at all (a new file, then swapped in). */
    @Synchronized
    fun write(context: Context, name: String, text: String) {
        val f = File(dir(context), "$name.enc")
        val tmp = File(dir(context), "$name.tmp")
        tmp.writeBytes(seal(text))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    /** Whether something is kept under [name], even if it can't be opened. */
    fun has(context: Context, name: String): Boolean = File(dir(context), "$name.enc").exists()

    /** The text kept under [name]; null when there is none or it can't be opened. */
    @Synchronized
    fun read(context: Context, name: String): String? {
        val f = File(dir(context), "$name.enc")
        if (!f.exists()) return null
        return runCatching { open(f.readBytes()) }
            .getOrElse {
                Report.note("couldn't open $name: " + it.javaClass.simpleName)
                null
            }
    }

    // Backup files, locked with a password

    private fun passwordKey(password: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, salt, 210_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    /** [plain] locked with [password]: "KMB1", 16 bytes of salt, 12 of nonce, then the sealed text. */
    fun lockWith(plain: String, password: CharArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, passwordKey(password, salt), GCMParameterSpec(128, iv))
        return MAGIC.toByteArray() + salt + iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    /** The text in a backup file; null when the password is wrong or it isn't a KueMoney backup. */
    fun unlockWith(data: ByteArray, password: CharArray): String? = runCatching {
        if (data.size < 4 + 16 + 12 + 16 || String(data, 0, 4) != MAGIC) return null
        val salt = data.copyOfRange(4, 20)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, passwordKey(password, salt), GCMParameterSpec(128, data, 20, 12))
        String(c.doFinal(data, 32, data.size - 32), Charsets.UTF_8)
    }
        .getOrNull()
}
