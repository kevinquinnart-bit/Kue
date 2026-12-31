// v2026.12.31
package art.kquinn.kuetools

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Listening: what note is played, what a hum is, and which alarm is chirping. Pure Kotlin, tested on a computer. */
object Hear {
    /**
     * The note in [x] taken at [rate] a second, in Hz, or null when there is none to speak of. By the YIN method: how
     * far along the sound has to be moved to lie on top of itself.
     */
    fun pitch(x: ShortArray, rate: Int, low: Double = 35.0, high: Double = 1500.0): Double? {
        val most = (rate / low).toInt().coerceAtMost(x.size / 2)
        val least = (rate / high).toInt().coerceAtLeast(2)
        val n = x.size - most
        var power = 0.0
        for (i in 0 until n) power += x[i].toDouble() * x[i]
        // Too quiet to say.
        if (sqrt(power / n) < 60) return null
        val d = DoubleArray(most + 1)
        var sum = 0.0
        for (lag in 1..most) {
            var s = 0.0
            for (i in 0 until n) {
                val v = (x[i] - x[i + lag]).toDouble()
                s += v * v
            }
            sum += s
            d[lag] = if (sum == 0.0) 1.0 else s * lag / sum
        }
        var lag = least
        while (lag < most && d[lag] > 0.15) lag++
        if (lag >= most) return null
        while (lag + 1 < most && d[lag + 1] < d[lag]) lag++
        // Between the samples: the bottom of the curve through the three round it.
        val a = d[lag - 1]
        val b = d[lag]
        val c = d[lag + 1]
        val under = a - 2 * b + c
        val shift = if (abs(under) < 1e-12) 0.0 else (a - c) / (2 * under)
        return rate / (lag + shift)
    }

    private val NAMES = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    /** The nearest note to [hz]: its name, its octave, and how far off it is in hundredths of a semitone. */
    fun note(hz: Double, a: Double = 440.0): Triple<String, Int, Int> {
        val n = 69 + 12 * log2(hz / a)
        val near = n.roundToInt()
        return Triple(NAMES[Math.floorMod(near, 12)], near / 12 - 1, ((n - near) * 100).roundToInt())
    }

    /** The Hz of piano key [midi] (69 is the A the rest are tuned to). */
    fun hz(midi: Int, a: Double = 440.0): Double = a * 2.0.pow((midi - 69) / 12.0)

    /** Each instrument's strings, the lowest first, as piano keys. */
    val STRINGS =
        listOf(
            "Guitar" to listOf(40, 45, 50, 55, 59, 64),
            "Ukulele" to listOf(67, 60, 64, 69),
            "Bass" to listOf(28, 33, 38, 43),
            "Violin" to listOf(55, 62, 69, 76),
            "Mandolin" to listOf(55, 62, 69, 76),
            "Banjo" to listOf(67, 50, 55, 59, 62),
            "Any note" to emptyList(),
        )

    /** How strong each pitch is in [x] (as many as a power of two): half as many values, each rate / size apart. */
    fun spectrum(x: DoubleArray): DoubleArray {
        val n = x.size
        val re = DoubleArray(n) { x[it] * (0.5 - 0.5 * cos(2 * PI * it / (n - 1))) }
        val im = DoubleArray(n)
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) re[i] = re[j].also { re[j] = re[i] }
        }
        var len = 2
        while (len <= n) {
            val turn = -2 * PI / len
            for (i in 0 until n step len) for (k in 0 until len / 2) {
                val c = cos(turn * k)
                val s = sin(turn * k)
                val a = i + k
                val b = a + len / 2
                val r = re[b] * c - im[b] * s
                val m = re[b] * s + im[b] * c
                re[b] = re[a] - r
                im[b] = im[a] - m
                re[a] += r
                im[a] += m
            }
            len = len shl 1
        }
        return DoubleArray(n / 2) { hypot(re[it], im[it]) }
    }

    /** The strongest pitch in [spectrum] between [low] and [high] Hz, and what part of all the sound it is. */
    fun peak(spectrum: DoubleArray, rate: Double, low: Double, high: Double): Pair<Double, Double> {
        val each = rate / (spectrum.size * 2)
        val from = (low / each).toInt().coerceAtLeast(1)
        val to = (high / each).toInt().coerceAtMost(spectrum.size - 2)
        if (to <= from) return 0.0 to 0.0
        val at = (from..to).maxBy { spectrum[it] }
        val all = (1 until spectrum.size).sumOf { spectrum[it] * spectrum[it] }
        if (all == 0.0) return 0.0 to 0.0
        val here = (maxOf(1, at - 2)..minOf(spectrum.size - 1, at + 2)).sumOf { spectrum[it] * spectrum[it] }
        val a = spectrum[at - 1]
        val b = spectrum[at]
        val c = spectrum[at + 1]
        val under = a - 2 * b + c
        val shift = if (abs(under) < 1e-12) 0.0 else (a - c) / (2 * under)
        return (at + shift.coerceIn(-0.5, 0.5)) * each to here / all
    }

    /** What a steady sound at [hz] most likely is, for finding what is making it. */
    fun hum(hz: Double): String {
        fun near(v: Double) = abs(hz - v) < 3
        return when {
            near(50.0) || near(100.0) || near(150.0) || near(200.0) -> "Mains hum: a transformer, a fridge, a charger or a light."
            near(60.0) || near(120.0) || near(180.0) -> "Mains hum, as in America: a transformer or a charger."
            hz < 80 -> "Very deep: a boiler, a fan, traffic or a pump."
            hz < 400 -> "Low: a motor, a fan or a pump turning."
            hz < 2000 -> "Middling: a voice, a kettle or a machine."
            hz < 5000 -> "High: an alarm, a chirping battery or brakes."
            else -> "Very high: electronics whining, or a mosquito."
        }
    }

    fun db(rms: Double): Double = 20 * log10((rms / 32768.0).coerceAtLeast(1e-6)) + 90
}

/**
 * Finding the alarm with the flat battery. A chirp is short, high and one pure note, with quiet either side; each one
 * heard is put against the room the person says they are in. The loudest room has the alarm in it, and the time between
 * chirps says when to be ready for the next. Pure Kotlin, tested.
 */
class Chirps {
    data class Chirp(val at: Long, val hz: Double, val db: Int, val room: String)

    val heard = ArrayList<Chirp>()
    private var began = 0L
    private var loud = 0.0
    private var note = 0.0
    private var floor = 30.0

    /**
     * What was in the air at [at] ms: the strongest pitch between 2 and 5 kHz, what part of the sound it was, and how
     * loud it all was. Gives back the chirp when one has just ended.
     */
    fun feed(at: Long, hz: Double, part: Double, db: Double, room: String): Chirp? {
        val on = part > 0.45 && db > floor + 8
        if (on) {
            if (began == 0L) {
                began = at
                loud = db
                note = hz
            }
            if (db > loud) {
                loud = db
                note = hz
            }
            return null
        }
        // How quiet it is otherwise, followed slowly.
        floor += (db - floor) * 0.02
        if (began == 0L) return null
        val long = at - began
        began = 0L
        // Longer than half a second is music, a voice or the alarm itself. Two close together are one.
        if (long !in 15..500 || heard.lastOrNull()?.let { at - it.at < 4_000 } == true) return null
        return Chirp(at, note, loud.roundToInt(), room).also { heard += it }
    }

    /** How long there is between chirps, in ms, when it can be told: the shortest usual gap. */
    fun every(): Long? {
        val gaps = heard.zipWithNext { a, b -> b.at - a.at }.filter { it in 5_000..400_000 }.sorted()
        if (gaps.isEmpty()) return null
        // One missed doubles a gap, so it goes by the shorter ones.
        val short = gaps.filter { it < gaps.first() * 1.4 }
        return short[short.size / 2]
    }

    /** When to expect the next one. */
    fun next(now: Long): Long? {
        val e = every() ?: return null
        var t = heard.last().at
        while (t <= now) t += e
        return t
    }

    /** The rooms it was heard in, the loudest first, each at its loudest. */
    fun rooms(): List<Pair<String, Int>> =
        heard.groupBy { it.room }.map { (r, l) -> r to l.maxOf { it.db } }.sortedByDescending { it.second }
}

/** How much something shakes, and how fast it turns: a washing machine's spin. Pure Kotlin, tested. */
object Shake {
    /**
     * [x] is how hard it was pushed, taken at [rate] a second: the strength (the usual size of it, in m/s²) and the
     * turns a minute of the strongest beat in it.
     */
    fun read(x: DoubleArray, rate: Double): Pair<Double, Int> {
        val mean = x.average()
        val y = DoubleArray(x.size) { x[it] - mean }
        val strength = sqrt(y.sumOf { it * it } / y.size)
        val (hz, part) = Hear.peak(Hear.spectrum(y), rate, 1.0, rate / 2)
        return strength to if (strength > 0.05 && part > 0.2) (hz * 60).roundToInt() else 0
    }

    fun words(strength: Double): String =
        when {
            strength < 0.03 -> "Still"
            strength < 0.15 -> "Barely moving"
            strength < 0.6 -> "Humming along"
            strength < 2.0 -> "Shaking"
            strength < 5.0 -> "Shaking hard: check it's level"
            else -> "Shaking very hard: stop it and look"
        }
}

/** What light is good for. Pure Kotlin. */
object Light {
    fun words(lux: Float): String =
        when {
            lux < 5 -> "Dark: right for sleeping"
            lux < 50 -> "Dim: a hall or a film"
            lux < 150 -> "Soft: a living room"
            lux < 300 -> "Fair: a kitchen or bathroom"
            lux < 750 -> "Good for reading and desk work"
            lux < 1500 -> "Bright: close work, sewing, make-up"
            lux < 10_000 -> "Very bright: by a window"
            else -> "Daylight outdoors"
        }

    fun plants(lux: Float): String =
        when {
            lux < 250 -> "Too dark for most plants"
            lux < 1000 -> "Low light: snake plant, ivy, peace lily"
            lux < 5000 -> "Bright, no sun: most house plants"
            lux < 15_000 -> "Very bright: herbs, succulents"
            else -> "Full sun: cacti, tomatoes"
        }
}
