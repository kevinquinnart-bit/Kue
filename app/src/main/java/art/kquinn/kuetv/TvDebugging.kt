// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.DataInputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.crypto.Cipher

/**
 * A TV's own debugging ("USB debugging" among its developer options), reached with a key of KueTV's own: on the TV
 * itself, or from the phone over the Wi-Fi. The TV asks the viewer the first time whether to allow it.
 */
internal object TvDebugging {
    /** The TV's address for KueTV on the TV itself. */
    const val THIS_TV = "127.0.0.1"

    /** Where a TV's debugging listens. */
    @Volatile internal var port = 5555

    /** KueTV's key couldn't be made or read. */
    class NoKey(cause: Throwable) : Exception(cause.message, cause)

    enum class Trust {
        /** KueTV is let in without the viewer being asked. */
        YES,
        /** The TV would ask first: not allowed yet, or not for good, or not used for so long that it was forgotten. */
        NO,
        /** Nothing answers: the TV's debugging is off, or the TV is still starting. */
        AWAY,
    }

    /** Why the last [trust] got no answer, for the report. */
    @Volatile
    var trouble = ""
        private set

    private fun file(context: Context, name: String) = File(File(context.filesDir, "tv-key").apply { mkdirs() }, name)

    private fun keys(context: Context): AdbKeyPair {
        val private = file(context, "adbkey")
        val public = file(context, "adbkey.pub")
        return try {
            if (!private.exists() || !public.exists()) AdbKeyPair.generate(private, public)
            AdbKeyPair.read(private, public)
        } catch (e: Exception) {
            throw NoKey(e)
        }
    }

    /**
     * Does [work] on the TV at [tv] and gives its answer. [seconds]: how long it may take in all, the viewer's answer
     * to the TV's question included; after that it is given up with a [TimeoutException]. Off the screen's thread.
     */
    fun <T> on(context: Context, tv: String, seconds: Long, work: (Dadb) -> T): T {
        val keys = keys(context)
        val pool = Executors.newSingleThreadExecutor()
        val job = pool.submit<T> { Dadb.create(tv, port, keys).use(work) }
        return try {
            job.get(seconds, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            job.cancel(true)
            throw e
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Whether this TV lets KueTV in, found out without the viewer noticing. KueTV signs what the TV sends it, as any
     * debugging does, and stops there if the TV doesn't know the key: only the step after that brings up the TV's
     * question. Being let in also counts as using the key, which Android forgets when it isn't used for a week. Off the
     * screen's thread.
     */
    fun trust(context: Context): Trust {
        val key = runCatching { privateKey(file(context, "adbkey").readText()) }.getOrNull()
        return runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(THIS_TV, port), 3_000)
                s.soTimeout = 5_000
                val from = DataInputStream(s.getInputStream())
                val to = s.getOutputStream()
                to.write(message(HELLO, VERSION, MOST, "host::\u0000".toByteArray()))
                val asked = answer(from)
                if (asked.command == HELLO) return Trust.YES
                if (asked.command != PROVE || asked.kind != TOKEN || key == null) return Trust.NO
                to.write(message(PROVE, SIGNATURE, 0, sign(key, asked.data)))
                if (answer(from).command == HELLO) Trust.YES else Trust.NO
            }
        }
            .getOrElse {
                trouble = it.javaClass.simpleName + ": " + it.message
                Trust.AWAY
            }
    }

    private const val HELLO = 0x4e584e43
    private const val PROVE = 0x48545541
    private const val VERSION = 0x01000000
    private const val MOST = 1024 * 1024
    private const val TOKEN = 1
    private const val SIGNATURE = 2

    private class Answer(val command: Int, val kind: Int, val data: ByteArray)

    /** A message as the TV's debugging has them: six numbers, then what it carries. */
    private fun message(command: Int, first: Int, second: Int, data: ByteArray): ByteArray =
        ByteBuffer.allocate(24 + data.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command)
            .putInt(first)
            .putInt(second)
            .putInt(data.size)
            .putInt(data.sumOf { it.toInt() and 0xff })
            .putInt(command.inv())
            .put(data)
            .array()

    private fun answer(from: DataInputStream): Answer {
        val head = ByteBuffer.wrap(ByteArray(24).also(from::readFully)).order(ByteOrder.LITTLE_ENDIAN)
        val size = head.getInt(12)
        require(size in 0..MOST) { "not the TV's debugging" }
        return Answer(head.getInt(0), head.getInt(4), ByteArray(size).also(from::readFully))
    }

    private fun privateKey(pem: String): PrivateKey {
        val body = pem.lines().filter { it.isNotBlank() && !it.startsWith("-") }.joinToString("") { it.trim() }
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
    }

    /** What goes before the TV's 20 bytes when they are signed: that they stand for a SHA-1. */
    private val SHA1 = byteArrayOf(0x30, 0x21, 0x30, 9, 6, 5, 0x2b, 0x0e, 3, 2, 0x1a, 5, 0, 4, 0x14)

    private fun sign(key: PrivateKey, token: ByteArray): ByteArray {
        val end = SHA1 + token
        // As long as the key, 2,048 bits, and filled up the way an RSA signature is.
        val whole = ByteArray(256) { 0xff.toByte() }
        whole[0] = 0
        whole[1] = 1
        whole[whole.size - end.size - 1] = 0
        end.copyInto(whole, whole.size - end.size)
        return Cipher.getInstance("RSA/ECB/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, key)
            doFinal(whole)
        }
    }
}
