// v2026.12.24
package art.kquinn.kuesounds

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays sound through the equaliser and measures what comes out. */
class ToneTest {
    private fun tone(hz: Double, rate: Int, height: Double, seconds: Double = 1.5) =
        ShortArray((rate * seconds).toInt() * 2) { i ->
            (height * sin(2 * PI * hz * (i / 2) / rate)).roundToInt().toShort()
        }

    /**
     * [sound] (left and right in turn) through the equaliser in uneven pieces, as the player sends it; [then] half way.
     */
    private fun through(
        sound: ShortArray,
        rate: Int,
        p: Sound.Profile,
        then: Sound.Profile? = null,
        even: Boolean = false,
    ): ShortArray {
        val t = Tone()
        t.profile = p
        t.even = even
        t.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        @Suppress("DEPRECATION") t.flush()
        val out = ArrayList<Short>(sound.size)
        fun take() {
            val b = t.output
            while (b.remaining() >= 2) out.add(b.getShort())
        }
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

    private fun setting(name: String) =
        Sound.Profile(eqOn = true, preset = Sound.presets.indexOfFirst { it.name == name })

    @Test
    fun everyBarOfEverySettingGivesWhatItShows() {
        for (rate in listOf(44_100, 48_000)) for (p in Sound.presets) {
            val heard =
                Sound.bands.map { hz ->
                    tone(hz.toDouble(), rate, 3_000.0).let { lift(it, through(it, rate, setting(p.name))) }
                }
            println(
                "tone $rate ${p.name.padEnd(20)} shows ${p.db.toList()} heard ${heard.map { (it * 100).roundToInt() / 100.0 }}"
            )
            heard.forEachIndexed { i, v ->
                assertEquals("${p.name} ${Sound.bandNames[i]} at $rate", p.db[i].toDouble(), v, 0.1)
            }
        }
    }

    @Test
    fun oneBarAloneMovesItsOwnPitchOnly() {
        for (b in Sound.bands.indices) {
            val p = Sound.Profile(eqOn = true, preset = Sound.OWN, own = List(10) { if (it == b) 12f else 0f })
            Sound.bands.forEachIndexed { i, hz ->
                val x = tone(hz.toDouble(), 44_100, 3_000.0)
                assertEquals(
                    "bar ${Sound.bandNames[b]} at $hz",
                    if (i == b) 12.0 else 0.0,
                    lift(x, through(x, 44_100, p)),
                    0.15,
                )
            }
        }
    }

    @Test
    fun nothingToShapeComesOutAsItWentIn() {
        val r = Random(4)
        val x = ShortArray(60_000) { (r.nextInt(65_536) - 32_768).toShort() }
        assertArrayEquals(x, through(x, 44_100, Sound.Profile()))
        assertArrayEquals(x, through(x, 44_100, setting("Flat")))
        // Shorter than the look ahead as well.
        assertArrayEquals(x.copyOf(100), through(x.copyOf(100), 44_100, Sound.Profile()))
    }

    // A loud song lifted: the peaks are eased down, not cut off flat (a run of samples stuck at full).
    @Test
    fun loudSongsAreNotCutOffFlat() {
        val x =
            ShortArray(44_100 * 4) { i ->
                val t = (i / 2) / 44_100.0
                (32_767 * (0.6 * sin(2 * PI * 62 * t) + 0.4 * sin(2 * PI * 4_000 * t))).roundToInt().toShort()
            }
        for (name in listOf("Bass boost", "Rock", "Soul and R&B", "Acoustic")) {
            val y = through(x, 44_100, setting(name))
            var run = 0
            var longest = 0
            for (i in y.indices step 2) {
                if (abs(y[i].toInt()) >= 32_760) run++ else run = 0
                longest = maxOf(longest, run)
            }
            println(
                "loud $name: longest flat top $longest samples, overall ${(lift(x, y) * 10).roundToInt() / 10.0} dB"
            )
            assertTrue("$name flat for $longest", longest <= 2)
        }
    }

    @Test
    fun preAmpMovesTheWholeSound() {
        val x = tone(1_000.0, 44_100, 3_000.0)
        for (db in listOf(-12f, -5f, 6f)) assertEquals(
            db.toDouble(),
            lift(x, through(x, 44_100, setting("Flat").copy(preamp = db))),
            0.05,
        )
    }

    // Changing the setting as it plays makes no click: no step bigger than the tone's own steepest.
    @Test
    fun changingMakesNoClick() {
        val x = tone(100.0, 44_100, 8_000.0)
        val y = through(x, 44_100, setting("Bass boost"), setting("Vocal"))
        assertEquals(x.size, y.size)
        val steepest = 8_000 * 10.0.let { Math.pow(it, 6.0 / 20) } * 2 * PI * 100 / 44_100
        for (i in 2 until y.size) assertTrue("step at $i", abs(y[i] - y[i - 2]) < steepest * 1.5 + 4)
    }

    @Test
    fun parametricAndVoiceBoost() {
        val x = tone(300.0, 44_100, 3_000.0)
        val p = Sound.Profile(eqOn = true, parametric = true, peaks = listOf(Sound.Peak(300, -8f, 1f)))
        assertEquals(-8.0, lift(x, through(x, 44_100, p)), 0.1)
        val v = tone(2_500.0, 44_100, 3_000.0)
        assertEquals(6.0, lift(v, through(v, 44_100, Sound.Profile(voiceBoost = 100))), 0.2)
    }

    /**
     * A band playing quietly for four seconds, then with a kick and a snare whose hits reach full, [seconds] in all.
     */
    private fun drums(band: Double, rate: Int = 44_100, seconds: Int = 14): ShortArray {
        val r = Random(7)
        var rush = 0.0
        val v =
            DoubleArray(rate * seconds) { i ->
                val t = i / rate.toDouble()
                var y =
                    band *
                        (0.6 * sin(2 * PI * 82.4 * t) +
                            0.35 * sin(2 * PI * 329.6 * t) +
                            0.3 * sin(2 * PI * 493.9 * t) +
                            0.2 * sin(2 * PI * 1_318 * t))
                if (t > 4) {
                    val kick = t % 1.0
                    y += 0.8 * sin(2 * PI * (55 * kick + 9 * (1 - Math.exp(-kick * 30)))) * Math.exp(-kick * 9)
                    if (kick >= 0.5) {
                        rush += 0.35 * (r.nextDouble() * 2 - 1 - rush)
                        y += (0.675 * rush + 0.35 * sin(2 * PI * 190 * (kick - 0.5))) * Math.exp(-(kick - 0.5) * 16)
                    }
                }
                y
            }
        val top = v.maxOf { abs(it) }
        return ShortArray(v.size * 2) { (v[it / 2] / top * 32_700).roundToInt().toShort() }
    }

    /**
     * The share of [y] that isn't [clean] at some volume, in each hundredth of a second from [from] to [to], the worst
     * and all.
     */
    private fun distortion(clean: ShortArray, y: ShortArray, from: Int, to: Int): Pair<Double, Double> {
        val w = 882
        var worst = 0.0
        var off = 0.0
        var all = 0.0
        for (at in from * 88_200 until to * 88_200 - w step w) {
            var a = 0.0
            var b = 0.0
            for (i in at until at + w) {
                a += clean[i].toDouble() * y[i]
                b += clean[i].toDouble() * clean[i]
            }
            val g = a / b
            var e = 0.0
            for (i in at until at + w) {
                val d = y[i] - g * clean[i]
                e += d * d
            }
            worst = maxOf(worst, sqrt(e / (g * g * b)))
            off += e
            all += g * g * b
        }
        return worst * 100 to sqrt(off / all) * 100
    }

    // With Rock, Even loudness and Louder at 10%.
    @Test
    fun drumsStayClean() {
        for (band in listOf(0.05, 0.12, 0.25, 0.6)) {
            val x = drums(band)
            // The same song played a quarter as loud has room for anything Rock lifts: that is how it should sound.
            val clean = through(ShortArray(x.size) { (x[it] / 4).toShort() }, 44_100, setting("Rock"))
            val y = through(x, 44_100, setting("Rock").copy(louder = 10), even = true)
            val (atFirst, _) = distortion(clean, y, 4, 6)
            val (after, whole) = distortion(clean, y, 6, 13)
            println(
                "drums over a band at $band: first hits $atFirst %, worst after $after %, all $whole %, tallest ${y.maxOf { abs(it.toInt()) }}"
            )
            assertTrue("first hits $atFirst", atFirst < 4)
            assertTrue("after $after", after < 3)
            assertTrue("all $whole", whole < 0.3)
            assertTrue(y.all { abs(it.toInt()) < 30_000 })
        }
    }

    @Test
    fun evenLoudnessMeetsInTheMiddle() {
        fun level(height: Double): Double {
            val y = through(tone(440.0, 44_100, height, 20.0), 44_100, Sound.Profile(), even = true)
            return sqrt((y.size * 9 / 10 until y.size).sumOf { y[it].toDouble() * y[it] } / (y.size / 10)) / 32_768
        }
        val quiet = level(3_500.0)
        val loud = level(16_000.0)
        println("even loudness: quiet to $quiet, loud to $loud")
        assertEquals(0.16, quiet, 0.015)
        assertEquals(0.16, loud, 0.015)
    }

    @Test
    fun louderIsLouder() {
        val x = tone(1_000.0, 44_100, 3_000.0)
        for (n in listOf(10, 50, 100)) assertEquals(
            n * 0.08,
            lift(x, through(x, 44_100, Sound.Profile(louder = n))),
            0.05,
        )
    }
}
