// v2026.12.24
package art.kquinn.kuetv

/**
 * Joins a live MPEG-TS channel back onto a copy without repeating any of it.
 *
 * When the connection to the provider drops and is made again, most providers start the new connection with the last
 * few seconds they have already sent. Added to the copy as they come, those seconds play twice: the picture jumps back
 * and plays a bit again. This passes the stream on in whole 188-byte packets and notes the newest presentation time
 * (PTS) seen on each stream. After [rejoin], each stream's packets are left out until one starts a frame newer than the
 * last kept, the picture's first, then sound and the rest. A stream that starts again on a new timeline (far behind the
 * last time), or anything that is not MPEG-TS, passes straight on.
 */
class TsRejoin(
    /** The most left out after one rejoin before giving up and passing everything (about a minute of HD). */
    private val mostLeftOut: Long = 48L * 1024 * 1024
) {
    private val carry = ByteArray(PACKET)
    private var carried = 0
    private val newest = HashMap<Int, Long>()
    private val held = HashSet<Int>()
    private var lead = -1
    private var leadIsPicture = false
    private var leaving = false
    private var notTs = false
    private var unmatched = 0L
    private var firstLeftOutPts = -1L

    /** After the last rejoin: how much was left out, in bytes and in seconds of the picture. */
    var leftOutBytes = 0L
        private set

    var leftOutSeconds = 0.0
        private set

    // The running number each part of the channel carries on its packets: a jump means packets were lost on the way,
    // which is what breaks the picture into blocks.
    private val counters = HashMap<Int, Int>()
    /** Goes up by one for each packet run found missing. */
    var losses = 0
        private set

    private fun count(p: ByteArray, at: Int) {
        val pid = ((p[at + 1].toInt() and 0x1F) shl 8) or (p[at + 2].toInt() and 0xFF)
        val control = (p[at + 3].toInt() shr 4) and 3
        // Padding carries no number, and a packet with nothing in it doesn't move it on.
        if (pid == 0x1FFF || control and 1 == 0) return
        val now = p[at + 3].toInt() and 15
        val restarted = control and 2 != 0 && p[at + 4].toInt() and 0xFF > 0 && p[at + 5].toInt() and 0x80 != 0
        val last = counters.put(pid, now)
        if (p[at + 1].toInt() and 0x80 != 0 || (last != null && !restarted && now != last && now != (last + 1) and 15))
            losses++
    }

    /** The connection is being made again: what comes next starts a new stream from the provider. */
    fun rejoin() {
        carried = 0
        counters.clear()
        leftOutBytes = 0
        leftOutSeconds = 0.0
        firstLeftOutPts = -1
        if (notTs || lead < 0) return
        leaving = true
        held.clear()
        held += newest.keys
    }

    /** Takes [length] bytes that arrived and passes on to [out] what belongs in the copy. */
    fun feed(bytes: ByteArray, length: Int, out: (ByteArray, Int, Int) -> Unit) {
        if (notTs) {
            out(bytes, 0, length)
            return
        }
        var at = 0
        // Finish a packet started in the last piece.
        if (carried > 0) {
            val need = PACKET - carried
            val n = minOf(need, length)
            System.arraycopy(bytes, 0, carry, carried, n)
            carried += n
            at = n
            if (carried < PACKET) return
            carried = 0
            if (carry[0] == SYNC) packet(carry, 0, out) else unmatched += PACKET
        }
        // Whole packets straight from what arrived, as one run while they are all kept.
        var runFrom = -1
        while (at + PACKET <= length) {
            if (bytes[at] != SYNC) {
                if (runFrom >= 0) {
                    out(bytes, runFrom, at - runFrom)
                    runFrom = -1
                }
                at++
                if (++unmatched > NOT_TS_AFTER && newest.isEmpty()) {
                    notTs = true
                    out(bytes, at, length - at)
                    return
                }
                continue
            }
            if (keep(bytes, at)) {
                if (runFrom < 0) runFrom = at
            } else if (runFrom >= 0) {
                out(bytes, runFrom, at - runFrom)
                runFrom = -1
            }
            at += PACKET
        }
        if (runFrom >= 0) out(bytes, runFrom, at - runFrom)
        val rest = length - at
        if (rest > 0) {
            System.arraycopy(bytes, at, carry, 0, rest)
            carried = rest
        }
    }

    private fun packet(bytes: ByteArray, at: Int, out: (ByteArray, Int, Int) -> Unit) {
        if (keep(bytes, at)) out(bytes, at, PACKET)
    }

    /** Whether the packet at [at] goes into the copy; notes its time if so. */
    private fun keep(p: ByteArray, at: Int): Boolean {
        count(p, at)
        val pid = ((p[at + 1].toInt() and 0x1F) shl 8) or (p[at + 2].toInt() and 0xFF)
        val start = p[at + 1].toInt() and 0x40 != 0
        val control = (p[at + 3].toInt() shr 4) and 3
        var pts = -1L
        var stream = -1
        if (start && control and 1 != 0) {
            var s = at + 4
            if (control and 2 != 0) s += 1 + (p[at + 4].toInt() and 0xFF)
            if (s + 14 <= at + PACKET && p[s].toInt() == 0 && p[s + 1].toInt() == 0 && p[s + 2].toInt() == 1) {
                stream = p[s + 3].toInt() and 0xFF
                val hasPts = stream in 0xBD..0xEF && (p[s + 7].toInt() and 0x80) != 0
                // Decoding time when given (B-frames make the presentation time go back and forth), else presentation.
                val hasDts = hasPts && (p[s + 7].toInt() and 0x40) != 0 && s + 19 <= at + PACKET
                if (hasPts) pts = readPts(p, if (hasDts) s + 14 else s + 9)
            }
        }
        if (leaving) {
            if (pts >= 0 && pid in held) {
                val before = newest[pid]!!
                val ahead = signed(pts - before)
                if (pid == lead && firstLeftOutPts < 0 && ahead <= 0) firstLeftOutPts = pts
                when {
                    // A new timeline: the provider started the channel again. Nothing here repeats.
                    ahead < -NEW_TIMELINE -> {
                        held.clear()
                        leaving = false
                    }
                    ahead > 0 && (pid == lead || lead !in held) -> held -= pid
                }
            }
            val keep = !leaving || (lead !in held && pid !in held)
            if (leaving && lead !in held && held.isEmpty()) finishLeaving()
            if (!keep) {
                leftOutBytes += PACKET
                if (leftOutBytes > mostLeftOut) {
                    held.clear()
                    finishLeaving()
                }
                return false
            }
        }
        if (pts >= 0) {
            newest[pid] = pts
            val picture = stream in 0xE0..0xEF
            if (lead < 0 || (picture && !leadIsPicture)) {
                lead = pid
                leadIsPicture = picture
            }
        }
        return true
    }

    private fun finishLeaving() {
        if (!leaving) return
        leaving = false
        val last = newest[lead]
        if (firstLeftOutPts >= 0 && last != null) leftOutSeconds = maxOf(0L, signed(last - firstLeftOutPts)) / 90_000.0
    }

    companion object {
        const val PACKET = 188
        private const val SYNC = 0x47.toByte()
        private const val WRAP = 1L shl 33
        private const val NEW_TIMELINE = 60L * 90_000
        private const val NOT_TS_AFTER = 64L * 1024

        private fun signed(d: Long): Long {
            val m = ((d % WRAP) + WRAP) % WRAP
            return if (m >= WRAP / 2) m - WRAP else m
        }

        internal fun readPts(p: ByteArray, i: Int): Long =
            ((p[i].toLong() shr 1) and 7 shl 30) or
                ((p[i + 1].toLong() and 0xFF) shl 22) or
                (((p[i + 2].toLong() and 0xFF) shr 1) shl 15) or
                ((p[i + 3].toLong() and 0xFF) shl 7) or
                ((p[i + 4].toLong() and 0xFF) shr 1)
    }
}
