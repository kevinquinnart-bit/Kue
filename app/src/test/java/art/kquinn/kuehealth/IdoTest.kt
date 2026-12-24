// v2026.12.24
package art.kquinn.kuehealth

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdoTest {
    private fun bytes(hex: String) =
        hex.filter { !it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Word for word what VeryFit itself sent in a published recording. */
    @Test
    fun asksAsVeryFitDoes() {
        assertArrayEquals(
            bytes("33 DA AD DA AD 01 10 00 04 00 30 00 00 01 01 00 00 D5 E1"),
            Ido.today(Ido.OXYGEN, 0x30, stop = false),
        )
        assertArrayEquals(
            bytes("33 DA AD DA AD 01 10 00 04 00 31 00 01 01 01 00 00 E5 F3"),
            Ido.today(Ido.OXYGEN, 0x31, stop = true),
        )
    }

    /** A recorded answer: 6 steps, 3 metres, 52 beats a minute. */
    @Test
    fun theDaySoFar() {
        val n = Ido.now(bytes("02 a0 06 00 00 00 18 00 00 00 03 00 00 00 00 00 00 00 34"))!!
        assertEquals(6L, n.steps)
        assertEquals(3L, n.metres)
        assertEquals(52, n.bpm)
        assertNull(Ido.now(bytes("02 05 06")))
    }

    /** An answer laid out as the watch does, cut into pieces of [cut]. */
    private fun pieces(
        type: Int,
        seq: Int,
        items: Int,
        head: ByteArray,
        data: ByteArray,
        cut: Int = 20,
    ): List<ByteArray> {
        fun two(n: Int) = byteArrayOf(n.toByte(), (n shr 8).toByte())
        val body =
            byteArrayOf(0, type.toByte(), 1, 0, 0) +
                two(items) +
                two(head.size) +
                two(data.size) +
                two(0) +
                byteArrayOf(0) +
                head +
                data
        val all = bytes("DA AD DA AD 01") + two(body.size + 13) + two(4) + two(seq) + body + two(0)
        return all.toList().chunked(cut).map { byteArrayOf(0x33) + it.toByteArray() }
    }

    private fun answer(p: List<ByteArray>): Ido.Answer {
        val g = Ido.Gather()
        for (b in p.dropLast(1)) g.add(b)?.let {
            return it
        }
        return g.add(p.last())!!
    }

    @Test
    fun heartInPieces() {
        // from 00:00:10, resting 58.
        val head = bytes("EA 07 0C 17 0A 00 00 00 00 3A") + ByteArray(15)
        val a = answer(pieces(Ido.HEART, 7, 3, head, bytes("05 3C 05 00 FF 41")))
        assertEquals(7, a.seq)
        assertEquals(3, a.items)
        assertFalse(a.stop)
        val h = Ido.heart(a)!!
        assertEquals(LocalDate.of(2026, 12, 23), h.date)
        // The empty one in the middle still takes its time.
        assertEquals(listOf(15L to 60, 275L to 65), h.list.map { it.second to it.value })
        assertNull(Ido.total(a))
    }

    /** Two pairs over what it says there are: what fills up the last piece is not a reading. */
    @Test
    fun onlyAsManyAsItSays() {
        val head = bytes("EA 07 0C 17 0A 00 00 00 00 3A") + ByteArray(15)
        fun read(items: Int, hex: String) = Ido.heart(answer(pieces(Ido.HEART, 7, items, head, bytes(hex))))!!.list
        assertEquals(listOf(60, 65), read(2, "05 3C 05 41 01 27 00 00").map { it.value })
        assertEquals(listOf(60, 65, 39), read(0, "05 3C 05 41 01 27").map { it.value })
        // Far from it: it counts something else, so all of them are kept.
        assertEquals(12, read(2, "05 3C".repeat(12)).size)
    }

    @Test
    fun dayTotals() {
        val head = bytes("01 EA 07 0C 17 00 00 0F 5C 02 00 00 00 00 00 00 B3 01 00 00 00 00 00 00 00 00 4F 01")
        val t = Ido.total(answer(pieces(Ido.DAY, 9, 0, head, ByteArray(0))))!!
        assertEquals(604L, t.steps)
        assertEquals(435L, t.metres)
        assertEquals(335, t.kcal)
    }

    /** Two quarter hours, laid out as an IDW19 does; not believed when they don't add up. */
    private fun day(total: Int): Ido.Answer {
        val head =
            bytes("00 EA 07 0C 17 00 00 0F") +
                byteArrayOf(total.toByte(), 0, 0, 0) +
                bytes("00 00 00 00 3C 00 00 00 00 00 00 00 02 00 0C 00 00 00 00 00 00 00 00 00")
        return answer(
            pieces(Ido.DAY, 5, 2, head, bytes("00 00 00 00 00 00 00 00 13 00" + "00 50 00 00 0C 00 3C 00 26 00"))
        )
    }

    @Test
    fun quarterHours() {
        val p = Ido.slots(day(0x50))!!.list.single()
        assertEquals(listOf(15, 15, 80, 12, 60), listOf(p.minute, p.length, p.steps, p.kcal, p.metres))
        assertNull(Ido.slots(day(0x51)))
    }

    @Test
    fun aNight() {
        val head = bytes("00 00 EA 07 0C 16 17 1E EA 07 0C 17 06 0F") + ByteArray(26)
        val s = Ido.slept(answer(pieces(Ido.SLEEP, 2, 3, head, bytes("02 78 03 3C 01 05"))))!!
        assertEquals(LocalDateTime.of(2026, 12, 22, 23, 30), s.start)
        assertEquals(LocalDateTime.of(2026, 12, 23, 6, 15), s.end)
        assertEquals(listOf(2 to 120, 3 to 60, 1 to 5), s.stages)
        assertNull("an empty one", Ido.slept(answer(pieces(Ido.SLEEP, 2, 0, ByteArray(40), ByteArray(0)))))
    }

    /** "Had it" is answered by a heading alone. */
    @Test
    fun hadIt() {
        val g = Ido.Gather()
        val a = g.add(bytes("33 DA AD DA AD 01 19 00 04 00 01 01 01 08 01 00 00 49 00 24 00 00 00 00 00 00"))!!
        assertTrue(a.stop)
        assertEquals(0x101, a.seq)
        assertEquals(Ido.DAY, a.type)
        // Asking for a saved day differs only in the one byte, and its check number.
        val x = Ido.today(Ido.DAY, 1, stop = false)
        val y = Ido.today(Ido.DAY, 1, stop = false, saved = true)
        assertEquals(listOf(14), (0 until 17).filter { x[it] != y[it] })
    }

    @Test
    fun oxygenIsInMinutes() {
        val head = bytes("EA 07 0C 17 82 05 00 00")
        val o = Ido.oxygen(answer(pieces(Ido.OXYGEN, 3, 1, head, bytes("00 62"))))!!
        assertEquals(1410L * 60, o.list.single().second)
        assertEquals(98, o.list.single().value)
    }

    /** Nonsense, a broken-off answer and an empty one are nothing, never a crash. */
    @Test
    fun oddAnswers() {
        assertNull(Ido.Gather().add(bytes("33 00 01 02")))
        assertNull(Ido.Gather().add(ByteArray(0)))
        val p = pieces(Ido.HEART, 1, 9, ByteArray(25), ByteArray(18) { 1 })
        val g = Ido.Gather()
        assertNull(g.add(p[0]))
        assertNull(g.add(p[1]))
        // A new answer begins before the last one ended.
        assertNotNull(p.mapNotNull { g.add(it) }.singleOrNull())
        assertNull(Ido.heart(answer(p)))
    }

    /** Bluetooth's own heart rate message, as any make sends it. */
    @Test
    fun anyMakesHeartRate() {
        assertEquals(72, HeartService.beat(bytes("00 48")))
        assertEquals(150, HeartService.beat(bytes("01 96 00")))
        assertEquals(61, HeartService.beat(bytes("16 3D 20 03")))
        assertNull("not on a wrist", HeartService.beat(bytes("04 48")))
        assertNull(HeartService.beat(bytes("00 00")))
        assertNull(HeartService.beat(ByteArray(0)))
        assertEquals(85, HeartService.level(bytes("55")))
        assertNull(HeartService.level(null))
    }

    @Test
    fun watchNames() {
        for (n in listOf("IDW19", "ID208BT", "ID205L", "IDS02", "idw20")) assertTrue(n, Ido.named(n))
        for (n in listOf(null, "", "Sam's buds", "Idea 5", "Galaxy Watch")) assertFalse("$n", Ido.named(n))
    }
}
