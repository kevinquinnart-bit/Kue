// v2026.12.31
package art.kquinn.kuesounds

import android.content.Context
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How many beats a minute a song has, found by listening. Learnt from each song as it plays (nothing is fetched for it),
 * and kept, so the music can be fitted to someone's steps.
 */
object Beat {
    /** Pieces of sound a second that the beat is looked for in. */
    const val PIECES = 100

    /** [bpm], and how plain the beat is, 0 to 1. */
    data class Tempo(val bpm: Float, val sure: Float)

    // Finding it: plain Kotlin

    /**
     * The rhythm in [signal] (which comes [perSecond] times a second), between [low] and [high] a minute, those near
     * [usual] first when two fit as well. The signal is laid over itself moved along: where it matches best again and
     * again, one, two, three and four turns on, is the beat.
     */
    fun rhythm(signal: FloatArray, perSecond: Float, low: Float = 60f, high: Float = 190f, usual: Float = 118f): Tempo? {
        val n = signal.size
        val longest = (perSecond * 60 / low * 4).toInt() + 2
        if (n < longest * 1.5) return null
        val mean = signal.average().toFloat()
        val x = FloatArray(n) { signal[it] - mean }
        val whole = x.sumOf { (it * it).toDouble() } / n
        if (whole < 1e-12) return null
        val at = FloatArray(longest + 1)
        for (lag in 1..longest) {
            var s = 0.0
            for (i in 0 until n - lag) s += x[i] * x[i + lag]
            at[lag] = (s / (n - lag) / whole).toFloat()
        }
        fun here(lag: Float): Float {
            val i = lag.toInt()
            return if (i + 1 > longest) 0f else at[i] + (at[i + 1] - at[i]) * (lag - i)
        }
        var best = 0f
        var most = Float.NEGATIVE_INFINITY
        var bpm = low
        while (bpm <= high) {
            val lag = perSecond * 60 / bpm
            val off = ln(bpm / usual) / ln(2f)
            val s = (here(lag) + here(lag * 2) * 0.7f + here(lag * 3) * 0.4f + here(lag * 4) * 0.6f) * exp(-0.5f * (off / 0.75f) * (off / 0.75f))
            if (s > most) {
                most = s
                best = bpm
            }
            bpm += 0.25f
        }
        val lag = perSecond * 60 / best
        // Four turns on, the same slip in the count is a quarter as big: the top of the hill there says it finest.
        val far = (lag * 4).roundToInt()
        val top = (far - 3..far + 3).filter { it in 1 until longest }.maxByOrNull { at[it] } ?: return Tempo(best, 0f)
        val (a, b, c) = Triple(at[top - 1], at[top], at[(top + 1).coerceAtMost(longest)])
        val bend = a - 2 * b + c
        val fine = if (bend < -1e-6f) top + (0.5f * (a - c) / bend).coerceIn(-0.5f, 0.5f) else top.toFloat()
        return Tempo((perSecond * 60 * 4 / fine).takeIf { abs(it - best) < best * 0.03f } ?: best, here(lag).coerceIn(0f, 1f))
    }

    /** Sound, a sample at a time, turned into how much louder it just got, low sounds and all sounds apart. */
    class Ear(rate: Int) {
        private val each = rate / PIECES
        private val keep = 1 - exp(-2 * Math.PI.toFloat() * 180f / rate)
        private var low = 0f
        private var sumLow = 0f
        private var sumAll = 0f
        private var n = 0
        private var wasLow = 0f
        private var wasAll = 0f
        private var had = false
        private val rises = ArrayList<Float>()

        /** How many hundredths of a second have been heard. */
        val heard: Int
            get() = rises.size

        fun add(x: Float) {
            low += (x - low) * keep
            sumLow += low * low
            sumAll += x * x
            if (++n < each) return
            val l = ln(1 + 1_000 * sqrt(sumLow / each))
            val a = ln(1 + 1_000 * sqrt(sumAll / each))
            rises += if (had) (l - wasLow).coerceAtLeast(0f) * 1.4f + (a - wasAll).coerceAtLeast(0f) else 0f
            had = true
            wasLow = l
            wasAll = a
            sumLow = 0f
            sumAll = 0f
            n = 0
        }

        fun tempo(): Tempo? {
            // A little smoothed: no drummer is exact to a hundredth of a second.
            val r = rises
            val s = FloatArray(r.size) { i -> (r[i] * 2 + (if (i > 0) r[i - 1] else 0f) + (if (i + 1 < r.size) r[i + 1] else 0f)) / 4 }
            return rhythm(s, PIECES.toFloat())
        }
    }

    /** The least the beat has to stand out by before a song is said to have one. */
    const val PLAIN = 0.12f

    /**
     * How fast to play a song of [bpm] so that its beats and [steps] a minute fall together: a step to each beat, to
     * every other beat, or two to each. The one that changes the song least.
     */
    fun speedFor(bpm: Float, steps: Float): Float = listOf(1f, 2f, 0.5f).map { steps / (bpm * it) }.minBy { abs(ln(it)) }

    /** The most a song is quickened or slowed, so that it still sounds itself. */
    const val STRETCH = 0.1f

    fun fits(bpm: Float, steps: Float) = abs(speedFor(bpm, steps) - 1) <= STRETCH

    // Learning it as songs play

    private const val FROM = 12 * PIECES
    private const val FOR = 45 * PIECES
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var app: Context

    @Volatile private var rate = 44_100
    @Volatile private var channels = 2
    @Volatile private var wanted = ""
    private var ear: Ear? = null
    private var earOf = ""

    var changes = 0
        private set

    private fun prefs() = app.getSharedPreferences("beats", Context.MODE_PRIVATE)

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** What is known of a song's beat: null when it hasn't been listened to, 0 when it has none to speak of. */
    fun of(id: String): Float? = if (!::app.isInitialized) null else prefs().getFloat(id, -1f).takeIf { it >= 0 }

    fun all(): Map<String, Float> = if (!::app.isInitialized) emptyMap() else prefs().all.mapNotNull { (k, v) -> (v as? Float)?.let { k to it } }.toMap()

    fun keep(id: String, t: Tempo?) {
        prefs().edit().putFloat(id, if (t == null || t.sure < PLAIN) 0f else (t.bpm * 10).roundToInt() / 10f).apply()
        changes++
    }

    /** The person knows better: tapped along to it. */
    fun set(id: String, bpm: Float) {
        prefs().edit().putFloat(id, bpm).apply()
        changes++
    }

    /** A song came on: listened to if it hasn't been. */
    fun listenTo(id: String) {
        wanted = if (::app.isInitialized && of(id) == null) id else ""
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        rate = sampleRate.coerceAtLeast(8_000)
        channels = channelCount.coerceAtLeast(1)
    }

    /** Sound on its way out (16-bit, interleaved), read without being changed or moved on. On the sound's own thread. */
    fun feed(buffer: ByteBuffer) {
        val id = wanted
        if (id.isEmpty()) return
        if (earOf != id || ear == null) {
            ear = Ear(rate)
            earOf = id
        }
        val e = ear!!
        val start = buffer.position()
        val frames = buffer.remaining() / 2 / channels
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += buffer.getShort(start + (f * channels + c) * 2)
            e.add(sum / channels / 32_768f)
        }
        // Past a quiet start, then three quarters of a minute. The working out is done off this thread.
        if (e.heard >= FROM + FOR) {
            wanted = ""
            ear = null
            worker.execute { runCatching { keep(id, e.tempo()) } }
        }
    }

    /** The beat found from the song itself without it being played: from the phone, or half a minute of it fetched. */
    fun find(t: Track): Tempo? = SoundMatch.sound(t, (t.durationMs / 3_000).toInt().coerceIn(0, 60), 30) { samples, n, r, ch ->
        val e = Ear(r)
        for (f in 0 until n / ch) {
            var sum = 0f
            for (c in 0 until ch) sum += samples[f * ch + c]
            e.add(sum / ch / 32_768f)
        }
        e.tempo()
    }.also { keep(t.id, it) }
}

/** Steps a minute, from how the phone moves in a pocket or a hand. Plain Kotlin. */
class Cadence {
    private val times = ArrayDeque<Long>()
    private val sizes = ArrayDeque<Float>()

    /** The phone's movement at [ms]: how hard it is pulled, all ways together. */
    fun add(ms: Long, x: Float, y: Float, z: Float) {
        times += ms
        sizes += sqrt(x * x + y * y + z * z)
        while (times.isNotEmpty() && ms - times.first() > WINDOW) {
            times.removeFirst()
            sizes.removeFirst()
        }
    }

    /** Steps a minute over the last few seconds, or 0 standing still. */
    fun steps(): Float {
        if (times.size < 50 || times.last() - times.first() < WINDOW * 0.7) return 0f
        // Evenly spaced, whatever the phone gave.
        val from = times.first()
        val n = ((times.last() - from) / 20).toInt()
        val even = FloatArray(n)
        var j = 0
        for (i in 0 until n) {
            val at = from + i * 20
            while (j < times.size - 1 && times[j + 1] <= at) j++
            even[i] = sizes[j]
        }
        val mean = even.average().toFloat()
        val move = sqrt(even.sumOf { ((it - mean) * (it - mean)).toDouble() } / n).toFloat()
        if (move < 0.6f) return 0f
        val t = Beat.rhythm(even, 50f, 70f, 210f, 135f) ?: return 0f
        return if (t.sure < 0.25f) 0f else t.bpm
    }

    private companion object {
        const val WINDOW = 7_000L
    }
}
