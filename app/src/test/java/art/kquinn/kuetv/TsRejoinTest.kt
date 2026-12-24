// v2026.12.24
package art.kquinn.kuetv

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// v1: the copy leaves out what a provider sends again after a drop.
class TsRejoinTest {
    private val video = 0x100
    private val audio = 0x101

    /** One TS packet: a PES start with [pts] when given, else a carry-on packet; [tag] marks the payload. */
    private fun packet(pid: Int, pts: Long?, tag: Int, picture: Boolean): ByteArray {
        val p = ByteArray(188) { 0xFF.toByte() }
        p[0] = 0x47
        p[1] = (((if (pts != null) 0x40 else 0) or (pid shr 8)) and 0xFF).toByte()
        p[2] = (pid and 0xFF).toByte()
        p[3] = 0x10
        var i = 4
        if (pts != null) {
            byteArrayOf(0, 0, 1, (if (picture) 0xE0 else 0xC0).toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5)
                .copyInto(p, i)
            i += 9
            p[i] = (0x21 or ((pts shr 29) and 0x0E).toInt()).toByte()
            p[i + 1] = (pts shr 22).toByte()
            p[i + 2] = (((pts shr 14) and 0xFE) or 1).toByte()
            p[i + 3] = (pts shr 7).toByte()
            p[i + 4] = (((pts shl 1) and 0xFE) or 1).toByte()
            i += 5
        }
        p[i] = (tag shr 8).toByte()
        p[i + 1] = tag.toByte()
        return p
    }

    /** Frames [from] until [to] (in 40 ms steps): a picture start and carry-on, then a sound start. */
    private fun frames(from: Int, to: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for (f in from until to) {
            val pts = 900_000L + f * 3_600L
            out.write(packet(video, pts, f * 10, true))
            out.write(packet(video, null, f * 10 + 1, true))
            out.write(packet(audio, pts, f * 10 + 2, false))
        }
        return out.toByteArray()
    }

    private fun tags(bytes: ByteArray): List<Int> =
        (0 until bytes.size / 188).map { k ->
            val p = bytes.copyOfRange(k * 188, k * 188 + 188)
            val start = p[1].toInt() and 0x40 != 0
            val i = if (start) 4 + 14 else 4
            ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
        }

    /** Feeds in awkward pieces, as a network does. */
    private fun run(r: TsRejoin, bytes: ByteArray, into: ByteArrayOutputStream) {
        var at = 0
        var step = 1000
        while (at < bytes.size) {
            val n = minOf(step, bytes.size - at)
            r.feed(bytes.copyOfRange(at, at + n), n) { b, o, l -> into.write(b, o, l) }
            at += n
            step = if (step == 1000) 333 else 1000
        }
    }

    @Test
    fun repeatedSecondsAreLeftOut() {
        val r = TsRejoin()
        val copy = ByteArrayOutputStream()
        run(r, frames(0, 100), copy)
        r.rejoin()
        // The provider starts the new connection 3 seconds back (75 frames of 40 ms) and carries on.
        run(r, frames(25, 150), copy)
        val expected = (0 until 150).flatMap { listOf(it * 10, it * 10 + 1, it * 10 + 2) }
        assertEquals(expected, tags(copy.toByteArray()))
        assertTrue(r.leftOutSeconds in 2.5..3.5)
    }

    @Test
    fun aGapIsNotFilled() {
        val r = TsRejoin()
        val copy = ByteArrayOutputStream()
        run(r, frames(0, 50), copy)
        r.rejoin()
        run(r, frames(80, 100), copy)
        assertEquals(70 * 3 * 188, copy.size())
        assertEquals(0L, r.leftOutBytes)
    }

    @Test
    fun aRestartedTimelinePassesStraightOn() {
        val r = TsRejoin()
        val copy = ByteArrayOutputStream()
        run(r, frames(5000, 5050), copy)
        r.rejoin()
        // The channel was started again by the provider: its times begin from scratch, far behind.
        run(r, frames(0, 20), copy)
        assertEquals(70 * 3 * 188, copy.size())
    }

    @Test
    fun notTsPassesUnchanged() {
        val r = TsRejoin()
        val copy = ByteArrayOutputStream()
        val text = ByteArray(200_000) { 'a'.code.toByte() }
        run(r, text, copy)
        assertTrue(copy.size() >= 200_000 - 70_000)
    }
}
