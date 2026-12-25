// v2026.12.25
package art.kquinn.kuephone

import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.conscrypt.Conscrypt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** KuePhone's end of Wireless debugging against another end made here from Android's own description of it. */
class AdbTest {
    @Before
    fun onAComputer() {
        Adb.tls = { k -> Adb.init(SSLContext.getInstance("TLSv1.3", Conscrypt.newProvider()), k) }
        Adb.export = { s -> Conscrypt.exportKeyingMaterial(s, Adb.LABEL, null, 64) }
    }

    private fun accepted(s: java.net.Socket, key: Adb.Key): SSLSocket =
        (Adb.tls(key).socketFactory.createSocket(s, "127.0.0.1", s.port, true) as SSLSocket).apply {
            useClientMode = false
            needClientAuth = true
            enabledProtocols = arrayOf("TLSv1.3")
            startHandshake()
        }

    @Test
    fun theKey() {
        val k = Adb.Key.made()
        assertEquals(k.own.modulus, Adb.Key.from(k.kept()).own.modulus)
        k.cert.verify(k.cert.publicKey)
        k.cert.checkValidity()
        val b = ByteBuffer.wrap(Base64.getDecoder().decode(k.public.substringBefore(' ')))
        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, b.getInt(0))
        // Times the number itself, the inverse is minus one.
        assertEquals(-1, b.getInt(4) * k.own.modulus.toInt())
        assertEquals(65537, b.getInt(520))
    }

    @Test
    fun theSameCodeOnlyGivesTheSameSecret() {
        val a = Spake(true, "123456".toByteArray())
        val b = Spake(false, "123456".toByteArray())
        assertArrayEquals(a.secret(b.message), b.secret(a.message))
        val c = Spake(false, "123457".toByteArray())
        assertFalse(a.secret(c.message).contentEquals(c.secret(a.message)))
    }

    /** One pairing with [code] at the phone's end and [typed] at KuePhone's: the key the phone was given. */
    private fun paired(code: String, typed: String): String? {
        val got = AtomicReference<String?>()
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { door ->
            val t = thread {
                runCatching {
                    door.accept().use { p ->
                        val s = accepted(p, Adb.Key.made())
                        val way = DataInputStream(s.inputStream)
                        fun read(): ByteArray {
                            way.readShort()
                            return ByteArray(way.readInt()).also { way.readFully(it) }
                        }

                        fun send(kind: Byte, b: ByteArray) {
                            s.outputStream.write(
                                byteArrayOf(1, kind) + ByteBuffer.allocate(4).putInt(b.size).array() + b
                            )
                            s.outputStream.flush()
                        }
                        val me = Spake(false, code.toByteArray() + Adb.export(s))
                        send(0, me.message)
                        val box = Adb.Box(me.secret(read()))
                        val info = box.open(read())
                        got.set(String(info, 1, info.size - 1).trimEnd('\u0000'))
                        send(1, box.shut(ByteArray(8192).also { it[0] = 1 }))
                    }
                }
            }
            try {
                Adb.pair(door.localPort, typed, KEY)
            } finally {
                t.join(5_000)
            }
        }
        return got.get()
    }

    @Test
    fun pairsWithTheRightCode() = assertEquals(KEY.public, paired("048213", "048213"))

    @Test
    fun andNotWithAnother() {
        assertThrows(Adb.WrongCode::class.java) { paired("048213", "048214") }
    }

    /** The phone's end of a shell: what it was asked to run comes back in two pieces, or it knows no such key. */
    private fun phone(known: Boolean, use: (Int) -> Unit) {
        fun put(o: java.io.OutputStream, what: String, a: Int, b: Int, d: ByteArray = ByteArray(0)) {
            val w = ByteBuffer.wrap(what.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).getInt()
            val h = ByteBuffer.allocate(24 + d.size).order(ByteOrder.LITTLE_ENDIAN)
            h.putInt(w).putInt(a).putInt(b).putInt(d.size).putInt(0).putInt(w.inv()).put(d)
            o.write(h.array())
            o.flush()
        }

        fun get(i: DataInputStream): Triple<String, Int, ByteArray> {
            val h = ByteArray(24).also { i.readFully(it) }
            val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
            return Triple(String(h, 0, 4), b.getInt(4), ByteArray(b.getInt(12)).also { i.readFully(it) })
        }
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { door ->
            thread {
                runCatching {
                    door.accept().use { p ->
                        assertEquals("CNXN", get(DataInputStream(p.inputStream)).first)
                        put(p.outputStream, "STLS", 0x01000000, 0)
                        assertEquals("STLS", get(DataInputStream(p.inputStream)).first)
                        val s = accepted(p, Adb.Key.made())
                        if (!known) return@use
                        val i = DataInputStream(s.inputStream)
                        put(s.outputStream, "CNXN", 0x01000001, 4096, "device::".toByteArray())
                        while (true) {
                            val (_, id, d) = get(i)
                            put(s.outputStream, "OKAY", 9, id)
                            put(s.outputStream, "WRTE", 9, id, d.copyOf(3))
                            assertEquals("OKAY", get(i).first)
                            put(s.outputStream, "WRTE", 9, id, d.copyOfRange(3, d.size))
                            assertEquals("OKAY", get(i).first)
                            put(s.outputStream, "CLSE", 9, id)
                            assertEquals("CLSE", get(i).first)
                        }
                    }
                }
            }
            use(door.localPort)
        }
    }

    @Test
    fun runsWhatItIsAsked() = phone(known = true) { port ->
        Adb.Shell(port, KEY).use {
            assertEquals("shell:echo hello\u0000", it.run("echo hello"))
            assertEquals("shell:id\u0000", it.run("id"))
        }
    }

    @Test
    fun saysWhenItIsNoLongerPaired() = phone(known = false) { port ->
        assertThrows(Adb.NotPaired::class.java) { Adb.Shell(port, KEY) }
    }

    @Test
    fun knowsItWhenItAnswers() {
        phone(known = true) { assertTrue(Adb.answers(it)) }
        ServerSocket(0).use { assertFalse(Adb.answers(it.localPort)) }
    }

    private companion object {
        val KEY = Adb.Key.made()
    }
}
