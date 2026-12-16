package art.kquinn.kuesounds

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Plays sound through the equaliser and measures what comes out (16 December 2026). */
class ToneTest {
    private fun tone(hz: Double, rate: Int, height: Double, seconds: Double = 1.5) =
        ShortArray((rate * seconds).toInt() * 2) { i -> (height * sin(2 * PI * hz * (i / 2) / rate)).roundToInt().toShort() }

    /** [sound] (left and right in turn) through the equaliser in uneven pieces, as the player sends it; [then] half way. */
    private fun through(sound: ShortArray, rate: Int, p: Sound.Profile, then: Sound.Profile? = null): ShortArray {
        val t = Tone()
        t.profile = p
        t.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        t.flush()
        val out = ArrayList<Short>(sound.size)
        fun take() { val b = t.output; while (b.remaining() >= 2) out.add(b.getShort()) }
        var at = 0
        var n = 0
        while (at < sound.size) {
            if (then != null && at > sound.size / 2) t.profile = then
            val size = minOf(listOf(2_304, 1_152, 34, 8_192, 2)[n++ % 5], sound.size - at)
            val b = ByteBuffer.allocateDirect(size * 2).order(ByteOrder.nativeOrder())
            for (i in 0 until size) b.putShort(sound[at + i])
            b.flip()
            t.queueInput(b)
            assertEquals(0, b.remaining())
            take()
            at += size
        }
        t.queueEndOfStream()
        take()
        assertTrue(t.isEnded)
        return out.toShortArray()
    }

    /** How much louder the middle of [b] is than that of [a], in decibels. */
    private fun lift(a: ShortArray, b: ShortArray): Double {
        fun power(s: ShortArray) = sqrt((s.size / 3 until s.size * 5 / 6).sumOf { s[it].toDouble() * s[it] })
        return 20 * log10(power(b) / power(a))
    }

    private fun setting(name: String) = Sound.Profile(eqOn = true, preset = Sound.presets.indexOfFirst { it.name == name })

    @Test fun everyBarOfEverySettingGivesWhatItShows() {
        for (rate in listOf(44_100, 48_000)) for (p in Sound.presets) {
            val heard = Sound.bands.map { hz -> tone(hz.toDouble(), rate, 3_000.0).let { lift(it, through(it, rate, setting(p.name))) } }
            println("tone $rate ${p.name.padEnd(20)} shows ${p.db.toList()} heard ${heard.map { (it * 100).roundToInt() / 100.0 }}")
            heard.forEachIndexed { i, v -> assertEquals("${p.name} ${Sound.bandNames[i]} at $rate", p.db[i].toDouble(), v, 0.1) }
        }
    }

    @Test fun oneBarAloneMovesItsOwnPitchOnly() {
        for (b in Sound.bands.indices) {
            val p = Sound.Profile(eqOn = true, preset = Sound.OWN, own = List(10) { if (it == b) 12f else 0f })
            Sound.bands.forEachIndexed { i, hz ->
                val x = tone(hz.toDouble(), 44_100, 3_000.0)
                assertEquals("bar ${Sound.bandNames[b]} at $hz", if (i == b) 12.0 else 0.0, lift(x, through(x, 44_100, p)), 0.15)
            }
        }
    }

    @Test fun nothingToShapeComesOutAsItWentIn() {
        val r = java.util.Random(4)
        val x = ShortArray(60_000) { (r.nextInt(65_536) - 32_768).toShort() }
        assertArrayEquals(x, through(x, 44_100, Sound.Profile()))
        assertArrayEquals(x, through(x, 44_100, setting("Flat")))
        // Shorter than the look ahead as well.
        assertArrayEquals(x.copyOf(100), through(x.copyOf(100), 44_100, Sound.Profile()))
    }

    // A loud song lifted: the peaks are eased down, not cut off flat (a run of samples stuck at full).
    @Test fun loudSongsAreNotCutOffFlat() {
        val x = ShortArray(44_100 * 4) { i ->
            val t = (i / 2) / 44_100.0
            (32_767 * (0.6 * sin(2 * PI * 62 * t) + 0.4 * sin(2 * PI * 4_000 * t))).roundToInt().toShort()
        }
        for (name in listOf("Bass boost", "Rock", "Soul and R&B", "Acoustic")) {
            val y = through(x, 44_100, setting(name))
            var run = 0
            var longest = 0
            for (i in y.indices step 2) { if (abs(y[i].toInt()) >= 32_760) run++ else run = 0; longest = maxOf(longest, run) }
            println("loud $name: longest flat top $longest samples, overall ${(lift(x, y) * 10).roundToInt() / 10.0} dB")
            assertTrue("$name flat for $longest", longest <= 2)
        }
    }

    @Test fun preAmpMovesTheWholeSound() {
        val x = tone(1_000.0, 44_100, 3_000.0)
        for (db in listOf(-12f, -5f, 6f)) assertEquals(db.toDouble(), lift(x, through(x, 44_100, setting("Flat").copy(preamp = db))), 0.05)
    }

    // Changing the setting as it plays makes no click: no step bigger than the tone's own steepest.
    @Test fun changingMakesNoClick() {
        val x = tone(100.0, 44_100, 8_000.0)
        val y = through(x, 44_100, setting("Bass boost"), setting("Vocal"))
        assertEquals(x.size, y.size)
        val steepest = 8_000 * 10.0.let { Math.pow(it, 6.0 / 20) } * 2 * PI * 100 / 44_100
        for (i in 2 until y.size) assertTrue("step at $i", abs(y[i] - y[i - 2]) < steepest * 1.5 + 4)
    }

    @Test fun parametricAndVoiceBoost() {
        val x = tone(300.0, 44_100, 3_000.0)
        val p = Sound.Profile(eqOn = true, parametric = true, peaks = listOf(Sound.Peak(300, -8f, 1f)))
        assertEquals(-8.0, lift(x, through(x, 44_100, p)), 0.1)
        val v = tone(2_500.0, 44_100, 3_000.0)
        assertEquals(6.0, lift(v, through(v, 44_100, Sound.Profile(voiceBoost = 100))), 0.2)
    }
}
