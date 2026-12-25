// v2026.12.24.2
package art.kquinn.kuetv

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.TsExtractor
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Carrying on part way through a recording. The player looks for the recording's clock around the place; where one big
 * picture filled all it looked at, it gave up and started minutes too early, loading everything up to the place.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceInRecordingTest {
    private val minutes = 6
    private val recording by lazy { recording() }

    @Test
    fun everyPlaceIsFound() {
        val away = places().map { abs(firstSoundFrom(InHand.extractors(), it) - it) / 1_000_000 }
        assertTrue("within two seconds of every place, not $away", away.all { it <= 2 })
    }

    @Test
    fun thePlayersOwnWayMissesSome() {
        val missed = places().count { abs(firstSoundFrom(DefaultExtractorsFactory(), it) - it) > 5_000_000 }
        assertTrue("$missed missed: if none, KueTV's own look isn't needed any more", missed > 0)
    }

    @Test
    fun whatIsHeldSuitsTheDevice() {
        val mb = 1_048_576L
        assertEquals("a TV with 1.7 GB", 36L, InHand.most(1_765 * mb, 512 * mb) / mb)
        assertEquals("a quarter of what KueTV may use, at most", 25L, InHand.most(8_000 * mb, 100 * mb) / mb)
        assertEquals("a phone with 8 GB", 128L, InHand.most(8_000 * mb, 512 * mb) / mb)
    }

    private fun places() = (40..minutes * 60 - 20 step 11).map { it * 1_000_000L }

    /** The time of the first sound that comes after going to [placeUs]. */
    private fun firstSoundFrom(factory: DefaultExtractorsFactory, placeUs: Long): Long {
        val out = Sound()
        val extractor = factory.createExtractors().first { it.underlyingImplementation is TsExtractor }
        extractor.init(out)
        val position = PositionHolder()
        var input = from(0)
        fun step() {
            when (extractor.read(input, position)) {
                Extractor.RESULT_SEEK -> input = from(position.position)
                Extractor.RESULT_END_OF_INPUT -> error("the end came first, looking for $placeUs")
            }
        }
        while (out.places == null || out.times.isEmpty()) step()
        val at = out.places!!.getSeekPoints(placeUs).first.position
        extractor.seek(at, placeUs)
        input = from(at)
        out.times.clear()
        while (out.times.isEmpty()) step()
        return out.times.first()
    }

    private fun from(at: Long): DefaultExtractorInput {
        var next = at.toInt()
        val reader = DataReader { buffer, offset, length ->
            val n = minOf(length, recording.size - next)
            if (n <= 0) C.RESULT_END_OF_INPUT
            else {
                recording.copyInto(buffer, offset, next, next + n)
                next += n
                n
            }
        }
        return DefaultExtractorInput(reader, at, recording.size.toLong())
    }

    /** Keeps the times of the sound, and the map of places. */
    private class Sound : ExtractorOutput {
        val times = ArrayList<Long>()
        var places: SeekMap? = null

        override fun track(id: Int, type: Int): TrackOutput =
            object : TrackOutput {
                private val scratch = ByteArray(64 * 1024)

                override fun format(format: Format) = Unit

                override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, part: Int): Int =
                    input.read(scratch, 0, minOf(length, scratch.size))

                override fun sampleData(data: ParsableByteArray, length: Int, part: Int) = data.skipBytes(length)

                override fun sampleMetadata(
                    timeUs: Long,
                    flags: Int,
                    size: Int,
                    offset: Int,
                    cryptoData: TrackOutput.CryptoData?,
                ) {
                    if (type == C.TRACK_TYPE_AUDIO) times += timeUs
                }
            }

        override fun endTracks() = Unit

        override fun seekMap(seekMap: SeekMap) {
            places = seekMap
        }
    }

    /**
     * A recording as the cloud recorder keeps one: a clock on each picture and none inside it, five pictures a second,
     * one of 200 KB every ten seconds, and sound between them.
     */
    private fun recording(): ByteArray {
        val out = ByteArrayOutputStream()
        val counts = HashMap<Int, Int>()
        fun packet(pid: Int, start: Boolean, clock: Long?, body: ByteArray, from: Int): Int {
            val head = if (clock != null) 8 else 0
            val room = 184 - head
            val left = body.size - from
            val stuff = if (left < room) room - left else 0
            val p = ByteArray(188) { -1 }
            p[0] = 0x47
            p[1] = ((if (start) 0x40 else 0) or (pid shr 8)).toByte()
            p[2] = pid.toByte()
            val n = counts.merge(pid, 1, Int::plus)!! - 1 and 15
            val extra = head > 0 || stuff > 0
            p[3] = ((if (extra) 0x30 else 0x10) or n).toByte()
            var at = 4
            if (extra) {
                val length = head + stuff - 1
                p[4] = length.toByte()
                if (length > 0) p[5] = if (clock != null) 0x10 else 0
                if (clock != null) {
                    p[6] = (clock shr 25).toByte()
                    p[7] = (clock shr 17).toByte()
                    p[8] = (clock shr 9).toByte()
                    p[9] = (clock shr 1).toByte()
                    p[10] = ((clock and 1 shl 7) or 0x7e).toByte()
                    p[11] = 0
                }
                at += length + 1
            }
            val take = 188 - at
            body.copyInto(p, at, from, from + take)
            out.write(p)
            return take
        }
        fun section(pid: Int, bytes: ByteArray) {
            val whole = byteArrayOf(0) + bytes + checksum(bytes)
            packet(pid, true, null, whole + ByteArray(184 - whole.size) { -1 }, 0)
        }
        fun stream(pid: Int, id: Int, time: Long, clock: Long?, body: ByteArray) {
            val t = time and 0x1ffffffffL
            val head =
                byteArrayOf(
                    0,
                    0,
                    1,
                    id.toByte(),
                    0,
                    0,
                    0x80.toByte(),
                    0x80.toByte(),
                    5,
                    (0x21 or (t shr 29 and 0xe).toInt()).toByte(),
                    (t shr 22).toByte(),
                    ((t shr 14).toInt() or 1).toByte(),
                    (t shr 7).toByte(),
                    ((t shl 1).toInt() or 1).toByte(),
                )
            if (id == 0xc0)
                (body.size + 8).let {
                    head[4] = (it shr 8).toByte()
                    head[5] = it.toByte()
                }
            val whole = head + body
            var at = 0
            while (at < whole.size) at += packet(pid, at == 0, clock.takeIf { at == 0 }, whole, at)
        }
        // The list of programmes, and what this one is made of: an H.264 picture carrying the clock, and MPEG sound.
        val programmes = byteArrayOf(0, 0xb0.toByte(), 13, 0, 1, 0xc1.toByte(), 0, 0, 0, 1, 0xf0.toByte(), 0)
        val parts =
            byteArrayOf(2, 0xb0.toByte(), 23, 0, 1, 0xc1.toByte(), 0, 0, 0xe1.toByte(), 0, 0xf0.toByte(), 0) +
                byteArrayOf(0x1b, 0xe1.toByte(), 0, 0xf0.toByte(), 0, 3, 0xe1.toByte(), 1, 0xf0.toByte(), 0)
        // One piece of 48 kHz stereo sound: 24 thousandths of a second in 384 bytes.
        val sound = ByteArray(384) { 0x55 }.also { byteArrayOf(-1, 0xfd.toByte(), 0x84.toByte(), 0).copyInto(it) }
        val begins = 3_600_000_000L
        for (i in 0 until minutes * 60 * 5) {
            if (i % 10 == 0) {
                section(0, programmes)
                section(0x1000, parts)
            }
            val time = begins + i * 18_000L
            stream(0x100, 0xe0, time, time - 60_000, ByteArray(if (i % 50 == 0) 200_000 else 3_000) { 0x55 })
            stream(0x101, 0xc0, time, null, sound)
        }
        return out.toByteArray()
    }

    /** The check at the end of each list in a recording (MPEG's CRC-32). */
    private fun checksum(bytes: ByteArray): ByteArray {
        var crc = -1
        for (b in bytes) {
            crc = crc xor (b.toInt() shl 24)
            repeat(8) { crc = if (crc < 0) crc shl 1 xor 0x04c11db7 else crc shl 1 }
        }
        return byteArrayOf((crc shr 24).toByte(), (crc shr 16).toByte(), (crc shr 8).toByte(), crc.toByte())
    }
}
