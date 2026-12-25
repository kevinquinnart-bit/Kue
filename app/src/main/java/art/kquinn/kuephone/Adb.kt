// v2026.12.25
package art.kquinn.kuephone

import android.annotation.SuppressLint
import android.net.ssl.SSLSockets
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

/**
 * Android's own Wireless debugging, spoken to from the phone itself: paired once with the six digits Android shows, and
 * from then on asked to run one command. The same as a computer does it, over the phone's own inside address.
 */
object Adb {
    /** KuePhone's own key, which Android remembers once it is paired. */
    class Key(val own: RSAPrivateCrtKey) {
        val cert: X509Certificate by lazy { Der.certificate(own) }

        /** The public half as Android keeps it, with a name to know it by in its list. */
        val public: String by lazy {
            val n = own.modulus
            val word = BigInteger.ONE.shiftLeft(32)
            val b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(64)
            b.putInt(word.subtract(n.modInverse(word)).toInt())
            b.put(little(n, 256))
            b.put(little(BigInteger.ONE.shiftLeft(4096).mod(n), 256))
            b.putInt(own.publicExponent.toInt())
            Base64.getEncoder().encodeToString(b.array()) + " KuePhone@phone"
        }

        /** To be kept. */
        fun kept(): String = Base64.getEncoder().encodeToString(own.encoded)

        companion object {
            fun made(): Key =
                Key(
                    KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private
                        as RSAPrivateCrtKey
                )

            fun from(kept: String): Key =
                Key(
                    KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(kept)))
                        as RSAPrivateCrtKey
                )
        }
    }

    internal fun little(n: BigInteger, size: Int): ByteArray {
        val b = n.toByteArray().reversedArray()
        return b.copyOf(maxOf(size, b.size)).copyOf(size)
    }

    // The locked line

    /** Whoever is at the other end is known by the six digits, or by having this key already: not by a certificate. */
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private object Anyone : X509ExtendedTrustManager() {
        override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) = Unit

        override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?, s: Socket?) = Unit

        override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?, e: SSLEngine?) = Unit

        override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) = Unit

        override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?, s: Socket?) = Unit

        override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?, e: SSLEngine?) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private class Mine(val key: Key) : X509ExtendedKeyManager() {
        override fun chooseClientAlias(t: Array<String>?, i: Array<Principal>?, s: Socket?) = "key"

        override fun chooseEngineClientAlias(t: Array<String>?, i: Array<Principal>?, e: SSLEngine?) = "key"

        override fun chooseServerAlias(t: String?, i: Array<Principal>?, s: Socket?) = "key"

        override fun chooseEngineServerAlias(t: String?, i: Array<Principal>?, e: SSLEngine?) = "key"

        override fun getClientAliases(t: String?, i: Array<Principal>?) = arrayOf("key")

        override fun getServerAliases(t: String?, i: Array<Principal>?) = arrayOf("key")

        override fun getCertificateChain(a: String?): Array<X509Certificate> = arrayOf(key.cert)

        override fun getPrivateKey(a: String?): PrivateKey = key.own
    }

    /** What the tests put their own in for. */
    internal var tls: (Key) -> SSLContext = { k ->
        SSLContext.getInstance("TLSv1.3").apply { init(arrayOf(Mine(k)), arrayOf(Anyone), SecureRandom()) }
    }

    internal fun init(c: SSLContext, k: Key) = c.apply { init(arrayOf(Mine(k)), arrayOf(Anyone), SecureRandom()) }

    @SuppressLint("NewApi")
    internal var export: (SSLSocket) -> ByteArray = { s ->
        SSLSockets.exportKeyingMaterial(s, LABEL, null, 64) ?: throw IOException("no shared secret")
    }
    internal const val LABEL = "adb-label\u0000"

    private fun locked(plain: Socket, key: Key): SSLSocket {
        val s = tls(key).socketFactory.createSocket(plain, HOST, plain.port, true) as SSLSocket
        s.useClientMode = true
        s.enabledProtocols = arrayOf("TLSv1.3")
        s.startHandshake()
        return s
    }

    private const val HOST = "127.0.0.1"

    private fun plain(port: Int, wait: Int): Socket =
        Socket().apply {
            connect(InetSocketAddress(HOST, port), 3_000)
            soTimeout = wait
            tcpNoDelay = true
        }

    // Pairing

    /** The digits weren't the ones on the screen, or it was closed. */
    class WrongCode : IOException("the code didn't match")

    private const val INFO = 8192

    /** Pairs [key] with this phone, whose pairing page is at [port] and shows [code]. */
    fun pair(port: Int, code: String, key: Key) {
        plain(port, 15_000).use { p ->
            locked(p, key).use { s ->
                val way = DataInputStream(s.inputStream)
                val out = DataOutputStream(s.outputStream)
                fun send(kind: Int, b: ByteArray) {
                    out.write(byteArrayOf(1, kind.toByte()) + ByteBuffer.allocate(4).putInt(b.size).array() + b)
                    out.flush()
                }

                fun read(kind: Int): ByteArray {
                    way.readByte()
                    if (way.readByte().toInt() != kind) throw IOException("an answer out of turn")
                    val n = way.readInt()
                    if (n !in 1..INFO * 2) throw IOException("an answer of $n")
                    return ByteArray(n).also { way.readFully(it) }
                }
                val me = Spake(true, code.toByteArray() + export(s))
                send(0, me.message)
                val box = Box(me.secret(read(0)))
                val mine = ByteArray(INFO)
                key.public.toByteArray().copyInto(mine, 1)
                try {
                    send(1, box.shut(mine))
                    box.open(read(1))
                } catch (e: Exception) {
                    // With the wrong digits neither end can read what the other says, and Android hangs up.
                    throw WrongCode().initCause(e)
                }
            }
        }
    }

    /** The two ends' messages after that, sealed with what they worked out. */
    internal class Box(secret: ByteArray) {
        private val key: SecretKeySpec
        private var sent = 0L
        private var got = 0L

        init {
            fun mac(k: ByteArray, b: ByteArray) =
                Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, "HmacSHA256")) }.doFinal(b)
            val of = mac(ByteArray(32), secret)
            key = SecretKeySpec(mac(of, "adb pairing_auth aes-128-gcm key".toByteArray() + 1).copyOf(16), "AES")
        }

        private fun run(mode: Int, n: Long, b: ByteArray): ByteArray {
            val iv = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(n).array()
            return Cipher.getInstance("AES/GCM/NoPadding")
                .apply { init(mode, key, GCMParameterSpec(128, iv)) }
                .doFinal(b)
        }

        fun shut(b: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, sent++, b)

        fun open(b: ByteArray): ByteArray = run(Cipher.DECRYPT_MODE, got++, b)
    }

    // Asking it to run something

    /** Android no longer knows this key: its list of paired devices was cleared. */
    class NotPaired : IOException("not paired any more")

    private const val CNXN = 0x4e584e43
    private const val STLS = 0x534c5453
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val WRTE = 0x45545257
    private const val CLSE = 0x45534c43
    private const val VERSION = 0x01000001
    private const val MOST = 256 * 1024

    private class Said(val what: Int, val a: Int, val b: Int, val data: ByteArray)

    private class Line(socket: Socket) {
        private val way = DataInputStream(socket.inputStream)
        private val out = socket.outputStream

        fun send(what: Int, a: Int, b: Int, data: ByteArray = ByteArray(0)) {
            val h = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
            h.putInt(what).putInt(a).putInt(b).putInt(data.size)
            h.putInt(data.sumOf { it.toInt() and 0xff }).putInt(what.inv()).put(data)
            out.write(h.array())
            out.flush()
        }

        fun read(): Said {
            val h = ByteArray(24).also { way.readFully(it) }
            val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
            val said = IntArray(6) { b.getInt() }
            if (said[5] != said[0].inv() || said[3] !in 0..1024 * 1024) throw IOException("not Wireless debugging")
            return Said(said[0], said[1], said[2], ByteArray(said[3]).also { way.readFully(it) })
        }
    }

    /** A line to this phone's Wireless debugging at [port], as the computer-side name for it goes: a shell. */
    class Shell(port: Int, key: Key) : Closeable {
        private val plain = plain(port, 10_000)
        private val socket: SSLSocket
        private val line: Line
        private var last = 0

        init {
            try {
                val hello = "host::features=shell_v2,cmd\u0000".toByteArray()
                Line(plain).let { l ->
                    l.send(CNXN, VERSION, MOST, hello)
                    if (l.read().what != STLS) throw IOException("not the wireless one")
                    l.send(STLS, 0x01000000, 0)
                }
                socket = locked(plain, key)
                line = Line(socket)
                try {
                    if (line.read().what != CNXN) throw NotPaired()
                } catch (e: NotPaired) {
                    throw e
                } catch (e: SocketTimeoutException) {
                    throw e
                } catch (e: IOException) {
                    throw NotPaired().initCause(e)
                }
            } catch (e: Throwable) {
                plain.close()
                throw e
            }
        }

        /** Runs [command] to its end: all it said. */
        fun run(command: String): String {
            val id = ++last
            val said = ByteArrayOutputStream()
            line.send(OPEN, id, 0, "shell:$command\u0000".toByteArray())
            while (true) {
                val m = line.read()
                if (m.b != id && m.what != CNXN) continue
                when (m.what) {
                    WRTE -> {
                        said.write(m.data)
                        line.send(OKAY, id, m.a)
                    }
                    CLSE -> {
                        line.send(CLSE, id, m.a)
                        return said.toString()
                    }
                }
            }
        }

        override fun close() {
            runCatching { socket.close() }
            plain.close()
        }
    }

    /** Whether Wireless debugging is what answers at [port]. */
    fun answers(port: Int): Boolean =
        runCatching {
            plain(port, 1_500).use { s ->
                val l = Line(s)
                l.send(CNXN, VERSION, MOST, "host::\u0000".toByteArray())
                l.read().what == STLS
            }
        }
            .getOrDefault(false)
}

/**
 * Two ends that know the same short code work out a long secret from it, and nobody listening can. As Android's own
 * pairing does it (BoringSSL's SPAKE2 on edwards25519), or the two would never agree.
 */
internal class Spake(private val client: Boolean, code: ByteArray, random: SecureRandom = SecureRandom()) {
    private val own: BigInteger
    private val word: BigInteger
    private val hashed = sha(code)
    val message: ByteArray

    init {
        val r = ByteArray(64).also { random.nextBytes(it) }
        own = number(r).mod(L).shiftLeft(3)
        // Made a multiple of eight by adding the order, as theirs is.
        var w = number(hashed).mod(L)
        for (n in 0..2) if (w.testBit(n)) w = w.add(L.shiftLeft(n))
        word = w
        message = Point.BASE.times(own).plus((if (client) M else N).times(word)).bytes()
    }

    fun secret(theirs: ByteArray): ByteArray {
        val q = Point.of(theirs).plus((if (client) N else M).times(word).minus())
        val shared = q.times(own).bytes()
        val d = MessageDigest.getInstance("SHA-512")
        for (b in
            listOf(
                CLIENT,
                SERVER,
                if (client) message else theirs,
                if (client) theirs else message,
                shared,
                hashed,
            )) {
            d.update(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(b.size.toLong()).array())
            d.update(b)
        }
        return d.digest()
    }

    /** A point on the curve, as x, y, z and x·y. */
    private class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger) {
        fun plus(o: Point): Point {
            val a = y.subtract(x).multiply(o.y.subtract(o.x)).mod(P)
            val b = y.add(x).multiply(o.y.add(o.x)).mod(P)
            val c = t.multiply(D2).mod(P).multiply(o.t).mod(P)
            val d = z.multiply(o.z).shiftLeft(1).mod(P)
            val e = b.subtract(a)
            val f = d.subtract(c)
            val g = d.add(c)
            val h = b.add(a)
            return Point(
                e.multiply(f).mod(P),
                g.multiply(h).mod(P),
                f.multiply(g).mod(P),
                e.multiply(h).mod(P),
            )
        }

        fun minus() = Point(P.subtract(x).mod(P), y, z, P.subtract(t).mod(P))

        fun times(n: BigInteger): Point {
            var r = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)
            for (i in n.bitLength() - 1 downTo 0) {
                r = r.plus(r)
                if (n.testBit(i)) r = r.plus(this)
            }
            return r
        }

        fun bytes(): ByteArray {
            val i = z.modInverse(P)
            val b = Adb.little(y.multiply(i).mod(P), 32)
            if (x.multiply(i).mod(P).testBit(0)) b[31] = (b[31].toInt() or 0x80).toByte()
            return b
        }

        companion object {
            fun of(b: ByteArray): Point {
                if (b.size != 32) throw IOException("not a point")
                val odd = b[31].toInt() and 0x80 != 0
                val y = number(b.copyOf().also { it[31] = (it[31].toInt() and 0x7f).toByte() }).mod(P)
                val yy = y.multiply(y).mod(P)
                val u = yy.subtract(BigInteger.ONE).mod(P)
                val v = yy.multiply(D).add(BigInteger.ONE).mod(P)
                val xx = u.multiply(v.modInverse(P)).mod(P)
                var x = xx.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P)
                if (x.multiply(x).mod(P) != xx) x = x.multiply(ROOT).mod(P)
                if (x.multiply(x).mod(P) != xx) throw IOException("not on the curve")
                if (x.testBit(0) != odd) x = P.subtract(x).mod(P)
                return Point(x, y, BigInteger.ONE, x.multiply(y).mod(P))
            }

            val BASE by lazy { of(hex("58" + "66".repeat(31))) }
        }
    }

    companion object {
        private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
        private val L = BigInteger.ONE.shiftLeft(252).add(BigInteger("27742317777372353535851937790883648493"))
        private val D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
        private val D2 = D.shiftLeft(1).mod(P)
        private val ROOT = BigInteger.TWO.modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)
        private val M by lazy { Point.of(hex("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e")) }
        private val N by lazy { Point.of(hex("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778")) }
        private val CLIENT = "adb pair client\u0000".toByteArray()
        private val SERVER = "adb pair server\u0000".toByteArray()

        private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-512").digest(b)

        private fun number(little: ByteArray) = BigInteger(1, little.reversedArray())

        private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}

/** A certificate for a key of KuePhone's own, signed by itself: Android looks only at the key in it. */
internal object Der {
    private fun of(tag: Int, b: ByteArray): ByteArray {
        val n = b.size
        val size =
            when {
                n < 128 -> byteArrayOf(n.toByte())
                n < 256 -> byteArrayOf(0x81.toByte(), n.toByte())
                else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
            }
        return byteArrayOf(tag.toByte()) + size + b
    }

    private fun list(vararg b: ByteArray) = of(0x30, b.fold(ByteArray(0)) { a, x -> a + x })

    private fun name(vararg b: Int) = of(6, ByteArray(b.size) { b[it].toByte() })

    fun certificate(own: RSAPrivateCrtKey): X509Certificate {
        val rsa = list(name(0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 1, 1, 0x0b), of(5, ByteArray(0)))
        fun part(n: Int, tag: Int, s: String) = of(0x31, list(name(0x55, 4, n), of(tag, s.toByteArray())))
        val who = list(part(6, 0x13, "US"), part(10, 0x0c, "Android"), part(3, 0x0c, "Adb"))
        val key =
            list(
                list(name(0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 1, 1, 1), of(5, ByteArray(0))),
                of(
                    3,
                    byteArrayOf(0) +
                        list(of(2, own.modulus.toByteArray()), of(2, own.publicExponent.toByteArray())),
                ),
            )
        // For as long as a phone lasts, whatever its clock says.
        val from = list(of(0x17, "200101000000Z".toByteArray()), of(0x17, "491231235959Z".toByteArray()))
        val body = list(of(0xa0, of(2, byteArrayOf(2))), of(2, byteArrayOf(1)), rsa, who, from, who, key)
        val sign = Signature.getInstance("SHA256withRSA").apply { initSign(own) }.apply { update(body) }.sign()
        val all = list(body, rsa, of(3, byteArrayOf(0) + sign))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(all)) as X509Certificate
    }
}
