// v2027.1.1
package art.kquinn.kuetv

import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The sign-ins kept on this device, and everything with one in it: a provider's addresses for its channels and films
 * have the username and password in them, so the lists and what has been watched do too.
 *
 * They are locked with a key of KueTV's own, which is itself locked by the device's key store: that never gives its key
 * out, so files copied off the device say nothing anywhere else. A device whose key store doesn't work keeps them as
 * they are.
 */
internal object Safe {
    /** What locks KueTV's key: the device's key store, or a stand-in for it. */
    interface Guard {
        fun lock(key: ByteArray): ByteArray

        fun unlock(locked: ByteArray): ByteArray

        /** Whether it still has what it locked with. */
        fun holds(): Boolean

        fun forget()
    }

    private const val FILE = "safe"
    private const val LOCKED = "locked"
    private const val TRIES = 4
    private const val PAUSE_MS = 120L
    /** So many starts of KueTV in a row without the key, and it is taken as gone. */
    private const val GONE = 5
    private val MARK = byteArrayOf(0x4B, 0x75, 0x65, 0x4C)

    internal var guard: Guard = DeviceKeys

    private var app: Context? = null
    private var key: ByteArray? = null
    private val open = HashMap<String, SharedPreferences>()

    /** The device has the key but didn't give it this time: nothing locked can be read or changed until it does. */
    var shut = false
        private set

    /** Gets the key ready. Asks the key store once, which takes a moment. */
    @Synchronized
    fun ready(context: Context) {
        val now = context.applicationContext ?: context
        if (app === now) return
        app = now
        open.clear()
        shut = false
        key = fetch(now.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }

    /** The settings file called [name], locked. Used as any other. */
    @Synchronized
    fun prefs(context: Context, name: String): SharedPreferences {
        ready(context)
        open[name]?.let {
            return it
        }
        val under = (app ?: context).getSharedPreferences(name, Context.MODE_PRIVATE)
        if (key == null && !shut) return under
        return LockedPrefs(under, name, key).also { open[name] = it }
    }

    private fun fetch(kept: SharedPreferences): ByteArray? {
        val locked = kept.getString("key", null) ?: return make(kept)
        var why: Throwable? = null
        repeat(TRIES) { n ->
            if (n > 0) Thread.sleep(PAUSE_MS)
            runCatching { guard.unlock(Base64.getDecoder().decode(locked)) }
                .onSuccess {
                    if (kept.contains("missed")) kept.edit().remove("missed").apply()
                    return it
                }
                .onFailure { why = it }
        }
        val missed = kept.getInt("missed", 0) + 1
        Report.note("Safe", "the device didn't give the key, $missed in a row: " + why)
        if (missed < GONE && runCatching { guard.holds() }.getOrDefault(true)) {
            kept.edit().putInt("missed", missed).commit()
            shut = true
            return null
        }
        // What it locked can't be opened again by anything: started afresh.
        kept.edit().clear().commit()
        runCatching { guard.forget() }
        return make(kept)
    }

    private fun make(kept: SharedPreferences): ByteArray? = runCatching {
        val new = Sealed.bytes(32)
        val locked = guard.lock(new)
        check(guard.unlock(locked).contentEquals(new)) { "it didn't come back as it went in" }
        check(kept.edit().putString("key", Base64.getEncoder().encodeToString(locked)).commit())
        new
    }
        .onFailure { Report.note("Safe", "this device's key store can't be used: $it") }
        .getOrNull()

    /** [to], with what is written locked on the way; as it is on a device that can't. */
    fun into(to: OutputStream): OutputStream {
        val k = key ?: return to
        val start = Sealed.bytes(16)
        to.write(MARK)
        to.write(start)
        return CipherOutputStream(to, files(k, Cipher.ENCRYPT_MODE, start))
    }

    /** What [into] wrote to [file], or what was kept there before anything was locked. */
    fun from(file: File): InputStream {
        val stream = file.inputStream()
        try {
            if (!isLocked(file)) return stream
            val k = key ?: throw IOException("locked")
            val head = ByteArray(MARK.size + 16)
            DataInputStream(stream).readFully(head)
            return Opening(stream, files(k, Cipher.DECRYPT_MODE, head.copyOfRange(MARK.size, head.size)))
        } catch (e: Exception) {
            stream.close()
            throw e
        }
    }

    fun isLocked(file: File): Boolean =
        file.inputStream().use { s ->
            val head = ByteArray(MARK.size)
            s.read(head) == head.size && head.contentEquals(MARK)
        }

    /** Whether files written now are locked. */
    val locks: Boolean
        get() = key != null

    private fun files(key: ByteArray, mode: Int, start: ByteArray): Cipher =
        Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(mode, SecretKeySpec(Sealed.made(key, "files"), "AES"), IvParameterSpec(start))
        }

    /** A locked file as it is read, a good piece at a time. */
    private class Opening(private val from: InputStream, private val cipher: Cipher) : InputStream() {
        private val piece = ByteArray(32 * 1024)
        private var ready = ByteArray(0)
        private var at = 0

        private fun more(): Boolean {
            while (at == ready.size) {
                val n = from.read(piece)
                if (n < 0) return false
                ready = cipher.update(piece, 0, n) ?: ByteArray(0)
                at = 0
            }
            return true
        }

        override fun read(): Int = if (more()) ready[at++].toInt() and 0xFF else -1

        override fun read(into: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (!more()) return -1
            val n = minOf(length, ready.size - at)
            System.arraycopy(ready, at, into, offset, n)
            at += n
            return n
        }

        override fun close() = from.close()
    }

    /**
     * A settings file whose names and values are all kept as one locked piece in [under]. With no [key] it starts empty
     * and keeps nothing, leaving what is there for when the key is back.
     */
    private class LockedPrefs(
        private val under: SharedPreferences,
        private val name: String,
        private val key: ByteArray?,
    ) : SharedPreferences {
        @Volatile private var all: Map<String, Any> = emptyMap()
        private val listeners = LinkedHashSet<OnSharedPreferenceChangeListener>()

        init {
            if (key != null) all = read(key)
        }

        private fun read(key: ByteArray): Map<String, Any> {
            val kept = under.getString(LOCKED, null)
            val loose = HashMap<String, Any>()
            for ((k, v) in under.all) if (k != LOCKED && v != null) loose[k] = v
            val opened = kept?.let { opened(key, it) }
            if (kept != null && opened == null) Report.note("Safe", "$name couldn't be opened: starting it afresh")
            val now = opened.orEmpty() + loose
            // Kept before it was locked: locked now, once it is certain that it opens again.
            if (loose.isNotEmpty()) {
                val sealed = sealed(key, now)
                if (opened(key, sealed) == now) under.edit().clear().putString(LOCKED, sealed).commit()
            }
            return now
        }

        private fun sealed(key: ByteArray, map: Map<String, Any>): String =
            Base64.getEncoder().encodeToString(Sealed.seal(key, packed(map), name))

        private fun opened(key: ByteArray, text: String): Map<String, Any>? = runCatching {
            Sealed.open(key, Base64.getDecoder().decode(text), name)?.let { unpacked(it) }
        }
            .getOrNull()

        override fun getAll(): MutableMap<String, *> = HashMap(all)

        override fun contains(key: String): Boolean = key in all

        override fun getString(key: String, other: String?): String? = all[key] as String? ?: other

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, other: MutableSet<String>?): MutableSet<String>? =
            (all[key] as Set<String>?)?.toMutableSet() ?: other

        override fun getInt(key: String, other: Int): Int = all[key] as Int? ?: other

        override fun getLong(key: String, other: Long): Long = all[key] as Long? ?: other

        override fun getFloat(key: String, other: Float): Float = all[key] as Float? ?: other

        override fun getBoolean(key: String, other: Boolean): Boolean = all[key] as Boolean? ?: other

        override fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {
            synchronized(listeners) { listeners += listener }
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {
            synchronized(listeners) { listeners -= listener }
        }

        override fun edit(): SharedPreferences.Editor = Edit()

        private inner class Edit : SharedPreferences.Editor {
            private val set = LinkedHashMap<String, Any?>()
            private var clear = false

            private fun put(key: String, value: Any?) = apply { set[key] = value }

            override fun putString(key: String, value: String?) = put(key, value)

            override fun putStringSet(key: String, values: MutableSet<String>?) = put(key, values?.toSet())

            override fun putInt(key: String, value: Int) = put(key, value)

            override fun putLong(key: String, value: Long) = put(key, value)

            override fun putFloat(key: String, value: Float) = put(key, value)

            override fun putBoolean(key: String, value: Boolean) = put(key, value)

            override fun remove(key: String) = put(key, null)

            override fun clear() = apply { clear = true }

            override fun commit(): Boolean = keep()?.commit() ?: true

            override fun apply() {
                keep()?.apply()
            }

            /** Makes the changes; what is then to be written, if anything is. */
            private fun keep(): SharedPreferences.Editor? {
                val changed = HashSet<String>()
                val write =
                    synchronized(this@LockedPrefs) {
                        val was = all
                        val now = if (clear) HashMap() else HashMap(was)
                        for ((k, v) in set) if (v == null) now.remove(k) else now[k] = v
                        for (k in was.keys + now.keys) if (was[k] != now[k]) changed += k
                        if (changed.isEmpty()) return null
                        all = now
                        this@LockedPrefs.key?.let { under.edit().putString(LOCKED, sealed(it, now)) }
                    }
                synchronized(listeners) { listeners.toList() }
                    .forEach { l -> changed.forEach { l.onSharedPreferenceChanged(this@LockedPrefs, it) } }
                return write
            }
        }
    }

    /** Names and values one after the other: each name, a letter for the kind of value, and the value. */
    internal fun packed(map: Map<String, Any>): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        val text: (String) -> Unit = { t ->
            val b = t.toByteArray()
            out.writeInt(b.size)
            out.write(b)
        }
        out.writeInt(map.size)
        for ((k, v) in map) {
            text(k)
            when (v) {
                is String -> {
                    out.writeByte('s'.code)
                    text(v)
                }
                is Int -> {
                    out.writeByte('i'.code)
                    out.writeInt(v)
                }
                is Long -> {
                    out.writeByte('l'.code)
                    out.writeLong(v)
                }
                is Float -> {
                    out.writeByte('f'.code)
                    out.writeFloat(v)
                }
                is Boolean -> {
                    out.writeByte('b'.code)
                    out.writeBoolean(v)
                }
                is Set<*> -> {
                    out.writeByte('t'.code)
                    out.writeInt(v.size)
                    v.forEach { text(it as String) }
                }
                else -> throw IllegalArgumentException(v.javaClass.name)
            }
        }
        return bytes.toByteArray()
    }

    internal fun unpacked(bytes: ByteArray): Map<String, Any> {
        val from = DataInputStream(ByteArrayInputStream(bytes))
        val text = {
            val b = ByteArray(from.readInt())
            from.readFully(b)
            b.toString(Charsets.UTF_8)
        }
        val out = HashMap<String, Any>()
        repeat(from.readInt()) {
            val name = text()
            out[name] =
                when (val kind = from.readByte().toInt().toChar()) {
                    's' -> text()
                    'i' -> from.readInt()
                    'l' -> from.readLong()
                    'f' -> from.readFloat()
                    'b' -> from.readBoolean()
                    't' -> HashSet<String>().apply { repeat(from.readInt()) { add(text()) } }
                    else -> throw IOException("no such kind: $kind")
                }
        }
        return out
    }

    /** The device's own key store. Its key never leaves it: KueTV's goes in to be locked and unlocked. */
    private object DeviceKeys : Guard {
        private const val STORE = "AndroidKeyStore"
        private const val NAME = "kuetv-safe"
        private const val WAY = "AES/GCM/NoPadding"

        private fun store() = KeyStore.getInstance(STORE).apply { load(null) }

        private fun key(): SecretKey = store().getKey(NAME, null) as SecretKey? ?: make()

        private fun make(): SecretKey =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
                init(
                    KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                generateKey()
            }

        override fun lock(key: ByteArray): ByteArray =
            Cipher.getInstance(WAY).run {
                init(Cipher.ENCRYPT_MODE, key())
                iv + doFinal(key)
            }

        override fun unlock(locked: ByteArray): ByteArray {
            val key = store().getKey(NAME, null) as SecretKey? ?: throw IOException("the key store has no key")
            return Cipher.getInstance(WAY).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, locked, 0, 12))
                doFinal(locked, 12, locked.size - 12)
            }
        }

        override fun holds(): Boolean = store().containsAlias(NAME)

        override fun forget() = store().deleteEntry(NAME)
    }
}
