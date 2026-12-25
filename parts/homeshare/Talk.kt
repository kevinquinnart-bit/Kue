// v2026.12.25
package kue.parts.smb

import java.io.Closeable
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The computer said no: [code] is Windows' own number for why. */
class SmbNo(val code: Int, what: String) : IOException(what + " (0x" + code.toUInt().toString(16) + ")")

internal class Answer(val code: Int, val all: ByteArray)

/** One conversation with a computer about its shared folders, in the way Windows, Macs and home boxes all know. */
internal class Talk(val host: String, port: Int, wait: Int, quiet: Int) : Closeable {
    private val line = Line(host, port, wait, quiet)
    private var number = 0L
    private var session = 0L
    private var key: ByteArray? = null
    var most = 65536
        private set

    init {
        val asked =
            Put()
                .s(36)
                .s(2)
                .s(1)
                .s(0)
                .i(0)
                .put(ByteArray(16).also { SecureRandom().nextBytes(it) })
                .l(0)
                .s(0x0202)
                .s(0x0210)
                .bytes()
        val said = ask(NEGOTIATE, asked, 0).all
        most = minOf(said.i32(64 + 32), said.i32(64 + 36), 65536).coerceAtLeast(4096)
    }

    /** Sends one message and waits for its answer. */
    fun ask(what: Int, body: ByteArray, tree: Int, fine: Set<Int> = emptySet()): Answer {
        val id = number++
        val head =
            Put(64 + body.size)
                .put(byteArrayOf(0xFE.toByte(), 'S'.code.toByte(), 'M'.code.toByte(), 'B'.code.toByte()))
                .s(64)
                .s(if (what == NEGOTIATE) 0 else 1)
                .i(0)
                .s(what)
                .s(64)
                .i(if (key != null) SIGNED else 0)
                .i(0)
                .l(id)
                .i(0)
                .i(tree)
                .l(session)
                .zero(16)
                .put(body)
                .bytes()
        key?.let { k ->
            val sum =
                Mac.getInstance("HmacSHA256").run {
                    init(SecretKeySpec(k, "HmacSHA256"))
                    doFinal(head)
                }
            sum.copyInto(head, 48, 0, 16)
        }
        line.write(byteArrayOf(0, (head.size shr 16).toByte(), (head.size shr 8).toByte(), head.size.toByte()) + head)
        while (true) {
            val size = line.read(4)
            val all = line.read((size.u8(1) shl 16) or (size.u8(2) shl 8) or size.u8(3))
            if (all.size < 64 || all.i64(24) != id) continue
            val code = all.i32(8)
            // It is still thinking: the real answer comes later.
            if (code == PENDING) continue
            if (what == SESSION) session = all.i64(40)
            if (code != 0 && code !in fine) throw SmbNo(code, WORDS[what] ?: "the computer said no")
            return Answer(code, all)
        }
    }

    fun signIn(user: String, password: String, domain: String) {
        val who = SignIn(user, password, domain)
        fun send(blob: ByteArray) =
            ask(SESSION, Put().s(25).b(0).b(1).i(1).i(0).s(88).s(blob.size).l(0).put(blob).bytes(), 0, setOf(MORE))
        val first = send(Wrap.first(who.hello())).all
        val asked =
            Wrap.inside(first.copyOfRange(first.u16(68), first.u16(68) + first.u16(70)))
                ?: throw IOException("the computer signs in some other way")
        val last = send(Wrap.next(who.answer(asked)))
        if (last.code == MORE) throw SmbNo(last.code, "the sign-in didn't finish")
        // A guest's messages aren't signed.
        if (last.all.u16(66) and 1 == 0) key = who.key
    }

    fun tree(share: String): Int {
        val path = "\\\\$host\\$share".wide()
        return ask(TREE, Put().s(9).s(0).s(72).s(path.size).put(path).bytes(), 0).all.i32(36)
    }

    override fun close() {
        runCatching { if (session != 0L) ask(LOGOFF, Put().s(4).s(0).bytes(), 0) }
        line.close()
    }

    companion object {
        const val NEGOTIATE = 0
        const val SESSION = 1
        const val LOGOFF = 2
        const val TREE = 3
        const val LEAVE = 4
        const val CREATE = 5
        const val CLOSE = 6
        const val READ = 8
        const val WRITE = 9
        const val LIST = 14
        const val ASK = 16
        const val SET = 17
        const val PENDING = 0x103
        const val MORE = 0xC0000016.toInt()
        const val NO_MORE_FILES = 0x80000006.toInt()
        const val END_OF_FILE = 0xC0000011.toInt()
        const val NO_SUCH_FILE = 0xC000000F.toInt()
        const val NAME_NOT_FOUND = 0xC0000034.toInt()
        const val PATH_NOT_FOUND = 0xC000003A.toInt()
        const val NAME_COLLISION = 0xC0000035.toInt()
        const val IS_FOLDER = 0xC00000BA.toInt()
        const val NOT_A_FOLDER = 0xC0000103.toInt()
        private const val SIGNED = 8
        private val WORDS =
            mapOf(
                SESSION to "the name or password was turned down",
                TREE to "no such shared folder",
                CREATE to "that couldn't be opened",
                READ to "that couldn't be read",
                WRITE to "that couldn't be saved",
            )
    }
}
