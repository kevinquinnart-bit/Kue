// v2026.12.29
package art.kquinn.kuetv

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dadb.AdbKeyPair
import java.io.DataInputStream
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Finding out whether the TV's debugging lets KueTV in, without the TV's question coming up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvDebuggingTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val before = TvDebugging.port
    private val private = File(app.filesDir, "tv-key/adbkey")

    @Before
    fun aKey() {
        private.parentFile?.mkdirs()
        AdbKeyPair.generate(private, File(app.filesDir, "tv-key/adbkey.pub"))
    }

    @After
    fun off() {
        TvDebugging.port = before
    }

    private class Message(val command: Int, val kind: Int, val data: ByteArray)

    private fun read(from: DataInputStream): Message {
        val head = ByteBuffer.wrap(ByteArray(24).also(from::readFully)).order(ByteOrder.LITTLE_ENDIAN)
        val data = ByteArray(head.getInt(12)).also(from::readFully)
        assertEquals("the sum of what it carries", data.sumOf { it.toInt() and 0xff }, head.getInt(16))
        assertEquals("the command turned round", head.getInt(0).inv(), head.getInt(20))
        return Message(head.getInt(0), head.getInt(4), data)
    }

    private fun message(command: Int, kind: Int, data: ByteArray): ByteArray =
        ByteBuffer.allocate(24 + data.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(command)
            .putInt(kind)
            .putInt(0)
            .putInt(data.size)
            .putInt(data.sumOf { it.toInt() and 0xff })
            .putInt(command.inv())
            .put(data)
            .array()

    /** Whether [signed] is [token] signed with KueTV's key, as a TV finds out with the public half of it. */
    private fun isKueTvs(signed: ByteArray, token: ByteArray): Boolean {
        val body = private.readLines().filter { !it.startsWith("-") }.joinToString("")
        val key =
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
                as RSAPrivateKey
        val open = BigInteger(1, signed).modPow(BigInteger.valueOf(65_537), key.modulus).toByteArray()
        val end = byteArrayOf(0x30, 0x21, 0x30, 9, 6, 5, 0x2b, 0x0e, 3, 2, 0x1a, 5, 0, 4, 0x14) + token
        return signed.size == 256 && open.takeLast(end.size) == end.toList() && open[0].toInt() == 1
    }

    /** A TV's debugging that asks for proof, or doesn't, and knows KueTV's key or not. What it saw after its answer. */
    private fun tv(asks: Boolean, knows: Boolean): CompletableFuture<String> {
        val server = ServerSocket(0, 1, InetAddress.getByName(TvDebugging.THIS_TV))
        TvDebugging.port = server.localPort
        val seen = CompletableFuture<String>()
        thread {
            runCatching {
                    server.use {
                        it.accept().use { s ->
                            s.soTimeout = 5_000
                            val from = DataInputStream(s.getInputStream())
                            val hello = read(from)
                            assertEquals(0x4e584e43, hello.command)
                            val yes = message(0x4e584e43, 0x01000000, "device::features=cmd,shell_v2".toByteArray())
                            if (!asks) {
                                s.getOutputStream().write(yes)
                                return@runCatching "let in at once"
                            }
                            val token = ByteArray(20) { i -> (i * 11 + 3).toByte() }
                            s.getOutputStream().write(message(0x48545541, 1, token))
                            val proof = read(from)
                            assertEquals(0x48545541, proof.command)
                            assertEquals("signed, not a new key", 2, proof.kind)
                            assertTrue("signed with KueTV's key", isKueTvs(proof.data, token))
                            s.getOutputStream().write(if (knows) yes else message(0x48545541, 1, token))
                            if (from.read() == -1) "nothing more" else "something more"
                        }
                    }
                }
                .fold(seen::complete, seen::completeExceptionally)
        }
        return seen
    }

    @Test
    fun aTvThatKnowsTheKeyLetsItIn() {
        val seen = tv(asks = true, knows = true)
        val trust = TvDebugging.trust(app)
        assertEquals("nothing more", seen.get(10, TimeUnit.SECONDS))
        assertEquals(TvDebugging.trouble, TvDebugging.Trust.YES, trust)
    }

    @Test
    fun aTvThatDoesntIsNotMadeToAsk() {
        val seen = tv(asks = true, knows = false)
        assertEquals(TvDebugging.Trust.NO, TvDebugging.trust(app))
        assertEquals(
            "the key itself, which brings up the question, isn't sent",
            "nothing more",
            seen.get(10, TimeUnit.SECONDS),
        )
    }

    @Test
    fun aTvThatAsksForNothing() {
        tv(asks = false, knows = false)
        assertEquals(TvDebugging.Trust.YES, TvDebugging.trust(app))
    }

    @Test
    fun nothingThere() {
        TvDebugging.port = ServerSocket(0).use { it.localPort }
        assertEquals(TvDebugging.Trust.AWAY, TvDebugging.trust(app))
    }

    @Test
    fun noKeyYet() {
        private.parentFile?.deleteRecursively()
        val seen = tv(asks = true, knows = false)
        assertEquals(TvDebugging.Trust.NO, TvDebugging.trust(app))
        assertTrue(seen.runCatching { get(10, TimeUnit.SECONDS) }.isFailure)
    }
}
