// v2026.12.25
package kue.parts.smb

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kue.base.nowMillis

/** Windows' own way of proving a password without sending it (NTLM, version 2). */
internal class SignIn(private val user: String, private val password: String, private val domain: String) {
    /** What every message after signing in is signed with. */
    var key = ByteArray(16)
        private set

    private fun md5(key: ByteArray, what: ByteArray): ByteArray =
        Mac.getInstance("HmacMD5").run {
            init(SecretKeySpec(key, "HmacMD5"))
            doFinal(what)
        }

    fun hello(): ByteArray = Put().put(NAME).i(1).i(FLAGS).zero(16).bytes()

    /** The answer to the computer's challenge. */
    fun answer(asked: ByteArray): ByteArray {
        val flags = asked.i32(20)
        val challenge = asked.copyOfRange(24, 32)
        val told = asked.copyOfRange(asked.i32(44), asked.i32(44) + asked.u16(40))
        val owner = md5(Md4.of(password.wide()), (user.uppercase() + domain).wide())
        val mine = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val blob = Put().b(1).b(1).zero(6).put(time(told)).put(mine).zero(4).put(told).zero(4).bytes()
        val proof = md5(owner, challenge + blob)
        key = md5(owner, proof)
        val answer = proof + blob
        val (d, u, w) = listOf(domain.wide(), user.wide(), "IPHONE".wide())
        val out = Put().put(NAME).i(3)
        var at = 64
        fun part(size: Int) {
            out.s(size).s(size).i(at)
            at += size
        }
        // Nothing in the oldest kind of answer, and no key of its own sent: the key above is used as it is.
        val old = ByteArray(24)
        val order = listOf(old, answer, d, u, w)
        order.forEach { part(it.size) }
        out.s(0).s(0).i(at).i(flags and FLAGS)
        order.forEach { out.put(it) }
        return out.bytes()
    }

    /** The computer's own clock when it gave it, as a clock that differs is turned down. */
    private fun time(told: ByteArray): ByteArray {
        var at = 0
        while (at + 4 <= told.size) {
            val kind = told.u16(at)
            val size = told.u16(at + 2)
            if (kind == 0) break
            if (kind == 7 && size == 8) return told.copyOfRange(at + 4, at + 12)
            at += 4 + size
        }
        return Put().l((nowMillis() + 11_644_473_600_000L) * 10_000L).bytes()
    }

    companion object {
        val NAME = "NTLMSSP".encodeToByteArray() + 0
        private const val FLAGS = 0x20888215
    }
}

/** An old sum that Windows still keeps passwords by. */
internal object Md4 {
    fun of(what: ByteArray): ByteArray {
        val bits = what.size * 8L
        val pad = (55 - what.size % 64 + 64) % 64
        val all = Put(what.size + 72).put(what).b(0x80).zero(pad).l(bits).bytes()
        var a = 0x67452301
        var b = 0xEFCDAB89.toInt()
        var c = 0x98BADCFE.toInt()
        var d = 0x10325476
        val x = IntArray(16)
        for (block in 0 until all.size / 64) {
            for (i in 0 until 16) x[i] = all.i32(block * 64 + i * 4)
            val (a0, b0, c0, d0) = intArrayOf(a, b, c, d).toList()
            fun turn(sum: Int, by: Int) {
                val n = sum.rotateLeft(by)
                a = d
                d = c
                c = b
                b = n
            }
            for (i in 0 until 16) turn(a + ((b and c) or (b.inv() and d)) + x[i], ONE[i % 4])
            for (i in 0 until 16) turn(
                a + ((b and c) or (b and d) or (c and d)) + x[i % 4 * 4 + i / 4] + 0x5A827999,
                TWO[i % 4],
            )
            for (i in 0 until 16) turn(a + (b xor c xor d) + x[ORDER[i]] + 0x6ED9EBA1, THREE[i % 4])
            a += a0
            b += b0
            c += c0
            d += d0
        }
        return Put(16).i(a).i(b).i(c).i(d).bytes()
    }

    private val ONE = intArrayOf(3, 7, 11, 19)
    private val TWO = intArrayOf(3, 5, 9, 13)
    private val THREE = intArrayOf(3, 9, 11, 15)
    private val ORDER = intArrayOf(0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15)
}

/** The wrapping Windows and others expect round a sign-in. */
internal object Wrap {
    private fun part(kind: Int, inside: ByteArray): ByteArray {
        val out = Put(inside.size + 6).b(kind)
        when {
            inside.size < 128 -> out.b(inside.size)
            inside.size < 256 -> out.b(0x81).b(inside.size)
            else -> out.b(0x82).b(inside.size shr 8).b(inside.size)
        }
        return out.put(inside).bytes()
    }

    private val NEGOTIATED = byteArrayOf(0x06, 0x06, 0x2B, 0x06, 0x01, 0x05, 0x05, 0x02)
    private val WINDOWS = byteArrayOf(0x06, 0x0A, 0x2B, 0x06, 0x01, 0x04, 0x01, 0x82.toByte(), 0x37, 0x02, 0x02, 0x0A)

    fun first(hello: ByteArray): ByteArray =
        part(
            0x60,
            NEGOTIATED + part(0xA0, part(0x30, part(0xA0, part(0x30, WINDOWS)) + part(0xA2, part(0x04, hello)))),
        )

    fun next(answer: ByteArray): ByteArray = part(0xA1, part(0x30, part(0xA2, part(0x04, answer))))

    /** The sign-in's own message, found inside its wrapping. */
    fun inside(all: ByteArray): ByteArray? {
        val name = SignIn.NAME
        for (i in 0..all.size - name.size) if (name.indices.all { all[i + it] == name[it] })
            return all.copyOfRange(i, all.size)
        return null
    }
}
