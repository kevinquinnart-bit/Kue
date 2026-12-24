// v2026.12.24
package art.kquinn.kuehealth

// The words VeryFit watches speak over Bluetooth, for reading them without VeryFit.

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/**
 * What a VeryFit (IDO) watch is asked and how its answers are laid out, worked out from the public notes of people who
 * own one (id208-reader, wristlink and toobur-veryfit-research on GitHub). Only questions are here: nothing that pairs,
 * resets or changes a watch. Numbers are least significant byte first.
 */
object Ido {
    /** The watch's own service, what is written to, and where it answers ("0AF6" and so on, in full). */
    fun uuid(short: Int): UUID = UUID.fromString("%08x-0000-1000-8000-00805f9b34fb".format(short))

    const val SERVICE = 0x0AF0
    const val ASK = 0x0AF6
    const val ASK_BULK = 0x0AF1
    const val ANSWER = 0x0AF7
    const val ANSWER_BULK = 0x0AF2

    val INFO = byteArrayOf(0x02, 0x01)
    val BATTERY = byteArrayOf(0x02, 0x05)
    val LIVE = byteArrayOf(0x02, 0xA0.toByte())

    const val OXYGEN = 0x01
    const val HEART = 0x03
    const val SLEEP = 0x07
    const val DAY = 0x08

    private val HELLO = byteArrayOf(0xDA.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0xAD.toByte())

    /** The check number on the end of a long message (CRC-16, 0x1021, from 0xFFFF). */
    fun check(b: ByteArray, from: Int, to: Int): Int {
        var c = 0xFFFF
        for (i in from until to) {
            c = c xor ((b[i].toInt() and 0xFF) shl 8)
            repeat(8) { c = if (c and 0x8000 != 0) ((c shl 1) xor 0x1021) and 0xFFFF else (c shl 1) and 0xFFFF }
        }
        return c
    }

    /**
     * Asks for one [type] of reading ([stop] false), or says it has been had ([stop] true). Today's, and the watch
     * keeps its place in the days it has saved; or, [saved], the oldest whole day it has saved, which it moves on from
     * once told it has been had. So that is only said when the day is safely kept.
     */
    fun today(type: Int, seq: Int, stop: Boolean, saved: Boolean = false): ByteArray {
        val p = ByteArray(19)
        p[0] = 0x33
        HELLO.copyInto(p, 1)
        p[5] = 0x01
        p[6] = 0x10
        p[8] = 0x04
        p[10] = seq.toByte()
        p[11] = (seq shr 8).toByte()
        p[12] = if (stop) 1 else 0
        p[13] = type.toByte()
        p[14] = if (saved) 0 else 1
        val c = check(p, 1, 17)
        p[17] = c.toByte()
        p[18] = (c shr 8).toByte()
        return p
    }

    fun u8(b: ByteArray, i: Int): Int = if (i in b.indices) b[i].toInt() and 0xFF else 0

    fun u16(b: ByteArray, i: Int): Int = u8(b, i) or (u8(b, i + 1) shl 8)

    fun u32(b: ByteArray, i: Int): Long = u16(b, i).toLong() or (u16(b, i + 2).toLong() shl 16)

    fun starts(b: ByteArray): Boolean =
        b.size >= 12 && b[0] == 0x33.toByte() && HELLO.indices.all { b[1 + it] == HELLO[it] }

    /** One type's answer: which question it is for, its heading and its readings. */
    class Answer(
        val seq: Int,
        val stop: Boolean,
        val type: Int,
        val items: Int,
        val head: ByteArray,
        val data: ByteArray,
    )

    /** Puts a long answer back together from the pieces it comes in. */
    class Gather {
        private var got = ByteArray(0)

        /** A piece as it came. Null until the whole answer is here. */
        fun add(piece: ByteArray): Answer? {
            if (starts(piece)) got = piece.copyOfRange(1, piece.size)
            else if (got.isNotEmpty() && piece.isNotEmpty() && piece[0] == 0x33.toByte())
                got += piece.copyOfRange(1, piece.size)
            else return null
            // Told apart from any other long message by its number, 4.
            if (u16(got, 7) != 4) {
                got = ByteArray(0)
                return null
            }
            if (got.size < BODY + COMMON) return null
            // "Had it" is answered with the same heading and nothing under it.
            if (u8(got, BODY) == 1)
                return Answer(u16(got, 9), true, u8(got, BODY + 1), u16(got, BODY + 5), ByteArray(0), ByteArray(0))
                    .also { got = ByteArray(0) }
            val head = u16(got, BODY + 7)
            val size = u32(got, BODY + 9)
            if (size > 60_000) {
                got = ByteArray(0)
                return null
            }
            val end = BODY + COMMON + head + size.toInt()
            // Its check number comes after; a watch that leaves it off is still understood.
            if (got.size < end) return null
            val a =
                Answer(
                    u16(got, 9),
                    u8(got, BODY) == 1,
                    u8(got, BODY + 1),
                    u16(got, BODY + 5),
                    got.copyOfRange(BODY + COMMON, BODY + COMMON + head),
                    got.copyOfRange(BODY + COMMON + head, end),
                )
            got = ByteArray(0)
            return a
        }
    }

    private const val BODY = 11
    private const val COMMON = 14

    /** The day so far, as the watch's face shows it. */
    class Now(val steps: Long, val metres: Long, val bpm: Int?)

    fun now(b: ByteArray): Now? =
        if (b.size < 18 || b[0] != LIVE[0] || b[1] != LIVE[1]) null
        else Now(u32(b, 2), u32(b, 10), u8(b, 18).takeIf { it in 30..230 })

    /** Battery, per cent. */
    fun battery(b: ByteArray): Int? =
        if (b.size < 7 || b[0] != BATTERY[0] || b[1] != BATTERY[1]) null else u8(b, 6).takeIf { it in 1..100 }

    private fun date(b: ByteArray, at: Int): LocalDate? =
        if (u16(b, at) !in 2018..2060) null
        else runCatching { LocalDate.of(u16(b, at), u8(b, at + 2), u8(b, at + 3)) }.getOrNull()

    /** A day's totals. */
    class Total(val date: LocalDate, val steps: Long, val metres: Long, val kcal: Int)

    fun total(a: Answer): Total? =
        if (a.type != DAY || a.head.size < 28) null
        else date(a.head, 1)?.let { Total(it, u32(a.head, 8), u32(a.head, 16), u16(a.head, 26)) }

    /** One reading in a day: seconds after midnight, and its number. */
    class Point(val second: Long, val value: Int)

    class Points(val date: LocalDate, val list: List<Point>)

    /** A quarter of an hour (or so): the minute of the day it began, how long it is, and what was done in it. */
    class Slot(val minute: Int, val length: Int, val steps: Int, val kcal: Int, val metres: Int)

    class Slots(val date: LocalDate, val list: List<Slot>)

    /** The day in pieces. On the IDW19 they add up to its totals exactly; if ever they don't, they aren't believed. */
    fun slots(a: Answer): Slots? {
        val t = total(a) ?: return null
        val length = u8(a.head, 7).takeIf { it in 1..60 } ?: return null
        val first = u16(a.head, 5)
        val list =
            (0 until a.data.size / 10).map { i ->
                (i * 10).let { o ->
                    Slot(first + i * length, length, u16(a.data, o + 1), u16(a.data, o + 4), u16(a.data, o + 6))
                }
            }
        return if (list.sumOf { it.steps.toLong() } == t.steps && list.all { it.minute < 1440 })
            Slots(t.date, list.filter { it.steps > 0 })
        else null
    }

    const val AWAKE = 1
    const val LIGHT = 2
    const val DEEP = 3
    const val REM = 4

    /** A sleep: when it began and ended by the watch's clock, and its stages in order with their minutes. */
    class Slept(val start: LocalDateTime, val end: LocalDateTime, val stages: List<Pair<Int, Int>>)

    fun slept(a: Answer): Slept? {
        if (a.type != SLEEP || a.head.size < 14) return null
        fun at(i: Int) =
            date(a.head, i)?.let { d -> runCatching { d.atTime(u8(a.head, i + 4), u8(a.head, i + 5)) }.getOrNull() }
        val start = at(2) ?: return null
        val end = at(8) ?: return null
        if (Duration.between(start, end).toMinutes() !in 10..(20 * 60)) return null
        val stages =
            (0 until a.data.size / 2).map { u8(a.data, it * 2) to u8(a.data, it * 2 + 1) }.filter { it.second > 0 }
        return Slept(start, end, if (stages.all { it.first in AWAKE..REM }) stages else emptyList())
    }

    /** Heart rate: each reading so many seconds after the one before. Some watches put one byte before the date. */
    fun heart(a: Answer): Points? {
        if (a.type != HEART) return null
        val at = if (date(a.head, 0) != null) 0 else 1
        val day = date(a.head, at) ?: return null
        return Points(day, points(counted(a), u32(a.head, at + 4), 1, 30..230))
    }

    /** Blood oxygen: the same, in minutes. */
    fun oxygen(a: Answer): Points? {
        if (a.type != OXYGEN) return null
        val at = if (date(a.head, 0) != null) 0 else 1
        val day = date(a.head, at) ?: return null
        return Points(day, points(counted(a), u32(a.head, at + 4) * 60, 60, 50..100))
    }

    /** As many pairs as the watch says there are: a few more after them only fill up its last piece. */
    private fun counted(a: Answer): ByteArray =
        if (a.items > 0 && a.data.size / 2 - a.items in 1..8) a.data.copyOf(a.items * 2) else a.data

    private fun points(d: ByteArray, start: Long, unit: Int, real: IntRange): List<Point> {
        var t = start
        val out = ArrayList<Point>()
        for (i in 0 until d.size / 2) {
            t += u8(d, i * 2) * unit
            val v = u8(d, i * 2 + 1)
            // Past midnight: not a time in this day, so the rest isn't guessed at.
            if (t >= 86_400) break
            if (v in real) out += Point(t, v)
        }
        return out
    }

    /** Whether a Bluetooth name is one of these watches': "IDW19", "ID208BT", "IDS02". */
    fun named(name: String?): Boolean =
        name != null && Regex("^ID[A-Z]?\\d{2,3}[A-Z]*\\b.*", RegexOption.IGNORE_CASE).matches(name.trim())
}
