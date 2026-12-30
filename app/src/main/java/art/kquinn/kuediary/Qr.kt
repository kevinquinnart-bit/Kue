// v2026.12.31
package art.kquinn.kuediary

import kotlin.math.abs

/**
 * A QR code of some words, for another phone's camera to read an entry straight off this one. Bytes, at the middle
 * level of repair, up to about a thousand letters. Pure Kotlin, tested on a computer.
 */
class Qr private constructor(private val version: Int, data: ByteArray) {
    val size = version * 4 + 17
    private val dark = Array(size) { BooleanArray(size) }
    private val fixed = Array(size) { BooleanArray(size) }

    operator fun get(x: Int, y: Int): Boolean = dark[y][x]

    init {
        patterns()
        place(repaired(data))
        val mask = (0..7).minByOrNull { m ->
            mask(m)
            format(m)
            untidy().also { mask(m) }
        }!!
        mask(mask)
        format(mask)
    }

    private fun set(x: Int, y: Int, on: Boolean) {
        dark[y][x] = on
        fixed[y][x] = true
    }

    private fun patterns() {
        for (i in 0 until size) {
            set(6, i, i % 2 == 0)
            set(i, 6, i % 2 == 0)
        }
        for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (dy in -4..4) for (dx in -4..4) {
            val x = cx + dx
            val y = cy + dy
            if (x !in 0 until size || y !in 0 until size) continue
            val d = maxOf(abs(dx), abs(dy))
            set(x, y, d != 2 && d != 4)
        }
        val at = alignment()
        for (i in at.indices) for (j in at.indices) {
            if (i == 0 && j == 0 || i == 0 && j == at.size - 1 || i == at.size - 1 && j == 0) continue
            for (dy in -2..2) for (dx in -2..2) set(at[i] + dx, at[j] + dy, maxOf(abs(dx), abs(dy)) != 1)
        }
        format(0)
        if (version >= 7) {
            var rem = version
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val on = ((bits ushr i) and 1) == 1
                val a = size - 11 + i % 3
                val b = i / 3
                set(a, b, on)
                set(b, a, on)
            }
        }
    }

    private fun alignment(): IntArray {
        if (version == 1) return IntArray(0)
        val n = version / 7 + 2
        val step = if (version == 32) 26 else (version * 4 + n * 2 + 1) / (n * 2 - 2) * 2
        val out = IntArray(n)
        out[0] = 6
        for (i in 1 until n) out[i] = size - 7 - (n - 1 - i) * step
        return out
    }

    private fun format(mask: Int) {
        // The middle level's own number is 0.
        var rem = mask
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        val bits = ((mask shl 10) or rem) xor 0x5412
        fun on(i: Int) = ((bits ushr i) and 1) == 1
        for (i in 0..5) set(8, i, on(i))
        set(8, 7, on(6))
        set(8, 8, on(7))
        set(7, 8, on(8))
        for (i in 9 until 15) set(14 - i, 8, on(i))
        for (i in 0 until 8) set(size - 1 - i, 8, on(i))
        for (i in 8 until 15) set(8, size - 15 + i, on(i))
        set(8, size - 8, true)
    }

    private fun repaired(data: ByteArray): ByteArray {
        val blocks = BLOCKS[version - 1]
        val repair = REPAIR[version - 1]
        val raw = room(version) / 8
        val short = blocks - raw % blocks
        val length = raw / blocks
        val by = divisor(repair)
        val parts = ArrayList<ByteArray>()
        var k = 0
        for (i in 0 until blocks) {
            val n = length - repair + if (i < short) 0 else 1
            val d = data.copyOfRange(k, k + n)
            k += n
            val block = d.copyOf(length + 1)
            remainder(d, by).copyInto(block, block.size - repair)
            parts += block
        }
        val out = ByteArray(raw)
        var at = 0
        for (i in 0..length) for ((j, p) in parts.withIndex()) if (i != length - repair || j >= short) out[at++] = p[i]
        return out
    }

    private fun place(bytes: ByteArray) {
        var i = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (v in 0 until size) for (j in 0..1) {
                val x = right - j
                val up = ((right + 1) and 2) == 0
                val y = if (up) size - 1 - v else v
                if (!fixed[y][x] && i < bytes.size * 8) {
                    dark[y][x] = ((bytes[i ushr 3].toInt() ushr (7 - (i and 7))) and 1) == 1
                    i++
                }
            }
            right -= 2
        }
    }

    private fun mask(m: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            if (fixed[y][x]) continue
            val turn =
                when (m) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
            if (turn) dark[y][x] = !dark[y][x]
        }
    }

    /** How hard it would be for a camera: long runs, blocks, and too much of either shade. */
    private fun untidy(): Int {
        var out = 0
        for (turned in listOf(false, true)) for (a in 0 until size) {
            var run = 0
            var last = false
            for (b in 0 until size) {
                val on = if (turned) dark[b][a] else dark[a][b]
                if (b > 0 && on == last) {
                    run++
                    if (run == 5) out += 3 else if (run > 5) out++
                } else run = 1
                last = on
            }
        }
        for (y in 0 until size - 1) for (x in 0 until size - 1) {
            val c = dark[y][x]
            if (c == dark[y][x + 1] && c == dark[y + 1][x] && c == dark[y + 1][x + 1]) out += 3
        }
        val on = dark.sumOf { row -> row.count { it } }
        val all = size * size
        return out + abs(on * 20 - all * 10) / all * 10
    }

    companion object {
        private val REPAIR =
            intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28)
        private val BLOCKS =
            intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21)

        /** How many dots version [v] has for data and repair together. */
        private fun room(v: Int): Int {
            var out = (16 * v + 128) * v + 64
            if (v >= 2) {
                val n = v / 7 + 2
                out -= (25 * n - 10) * n - 55
                if (v >= 7) out -= 36
            }
            return out
        }

        /** [text] as a code, or null when it is too long for one. */
        fun of(text: String): Qr? {
            val bytes = text.encodeToByteArray()
            for (v in 1..REPAIR.size) {
                val hold = room(v) / 8 - REPAIR[v - 1] * BLOCKS[v - 1]
                val count = if (v < 10) 8 else 16
                if (4 + count + bytes.size * 8 > hold * 8) continue
                val bits = ArrayList<Boolean>(hold * 8)
                fun put(value: Int, n: Int) {
                    for (i in n - 1 downTo 0) bits += ((value ushr i) and 1) == 1
                }
                put(4, 4)
                put(bytes.size, count)
                for (b in bytes) put(b.toInt() and 0xFF, 8)
                repeat(minOf(4, hold * 8 - bits.size)) { bits += false }
                while (bits.size % 8 != 0) bits += false
                var pad = 0xEC
                while (bits.size < hold * 8) {
                    put(pad, 8)
                    pad = pad xor 0xEC xor 0x11
                }
                val data = ByteArray(hold)
                for ((i, on) in bits.withIndex()) if (on)
                    data[i ushr 3] = (data[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
                return Qr(v, data)
            }
            return null
        }

        private fun times(a: Int, b: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((b ushr i) and 1) * a)
            }
            return z
        }

        private fun divisor(degree: Int): IntArray {
            val out = IntArray(degree)
            out[degree - 1] = 1
            var root = 1
            repeat(degree) {
                for (j in 0 until degree) {
                    out[j] = times(out[j], root)
                    if (j + 1 < degree) out[j] = out[j] xor out[j + 1]
                }
                root = times(root, 2)
            }
            return out
        }

        private fun remainder(data: ByteArray, by: IntArray): ByteArray {
            val out = IntArray(by.size)
            for (b in data) {
                val f = (b.toInt() and 0xFF) xor out[0]
                for (i in 0 until out.size - 1) out[i] = out[i + 1]
                out[out.size - 1] = 0
                for (i in out.indices) out[i] = out[i] xor times(by[i], f)
            }
            return ByteArray(out.size) { out[it].toByte() }
        }
    }
}
