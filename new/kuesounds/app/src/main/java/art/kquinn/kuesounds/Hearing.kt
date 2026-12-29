// v2026.12.24
package art.kquinn.kuesounds

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Listens to a song that nothing else gives a sound setting for. For half a minute, from a few seconds in, it measures
 * how much of the sound is bass, middle and treble, how steady the beat is and how much it swells and falls, then picks
 * the setting: Dance, Rock, Classical, Acoustic, Vocal or Pop. Kept with the song (Sound.keepHeard), so each song is
 * listened to once.
 */
object Hearing {
    /**
     * The song being listened to, or "" for none. Set by the player; cleared once heard or when another song comes on.
     */
    @Volatile var wanted: String = ""

    /** Told the song and the setting's name once heard. Called on the sound's own thread. */
    @Volatile var onHeard: ((id: String, preset: String) -> Unit)? = null

    @Volatile private var rate = 44100
    @Volatile private var channels = 2
    private var meter: Meter? = null

    /** The sound's shape, from the player as it starts each song. */
    fun configure(sampleRate: Int, channelCount: Int) {
        rate = sampleRate.coerceAtLeast(8000)
        channels = channelCount.coerceAtLeast(1)
    }

    /** Sound on its way out (16-bit, interleaved), read without being changed or moved on. */
    fun feed(buffer: ByteBuffer) {
        val id = wanted
        if (id.isEmpty()) return
        val m = meter?.takeIf { it.id == id && it.rate == rate } ?: Meter(id, rate).also { meter = it }
        val start = buffer.position()
        val frames = buffer.remaining() / 2 / channels
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += buffer.getShort(start + (f * channels + c) * 2)
            if (m.add(sum / channels / 32768f)) {
                wanted = ""
                meter = null
                onHeard?.invoke(id, choose(m.heard()))
                return
            }
        }
    }

    /**
     * What was measured: shares of bass (under 200 Hz) and treble (over 4 kHz), how steady the beat (0 to 1), and the
     * swell of two-second stretches in decibels.
     */
    data class Heard(val bass: Float, val treble: Float, val beat: Float, val swell: Float) {
        val middle: Float
            get() = 1f - bass - treble
    }

    /**
     * The setting for what was heard. A steady beat with much bass is Dance; a steady beat with bright treble is Rock;
     * big swells with no steady beat are an orchestra, Classical; little bass or treble with no steady beat is
     * Acoustic; mostly middle is a voice, Vocal; anything else Pop.
     */
    fun choose(h: Heard): String =
        when {
            h.beat >= 0.25f && h.bass >= 0.5f -> "Dance"
            h.beat >= 0.25f && h.treble >= 0.06f -> "Rock"
            h.swell >= 5f && h.beat < 0.25f -> "Classical"
            h.beat < 0.25f && h.bass < 0.3f && h.treble < 0.08f -> "Acoustic"
            h.middle >= 0.55f -> "Vocal"
            else -> "Pop"
        }

    /**
     * Measures sound a sample at a time: bass and treble split off by two simple filters, in pieces of 25 milliseconds,
     * from [SKIP] seconds in (past a quiet start) for [LISTEN] seconds.
     */
    class Meter(val id: String, val rate: Int) {
        private val piece = rate / 40
        private val skip = rate * SKIP
        private val wanted = LISTEN * 40
        private val lowA = (2 * Math.PI * 200 / rate).let { (it / (it + 1)).toFloat() }
        private val highA = (1 / (1 + 2 * Math.PI * 4000 / rate)).toFloat()
        private var low = 0f
        private var highY = 0f
        private var lastX = 0f
        private var seen = 0
        private var inPiece = 0
        private var eAll = 0.0
        private var eLow = 0.0
        private var eHigh = 0.0
        private val all = ArrayList<Float>(wanted)
        private val lows = ArrayList<Float>(wanted)
        private val highs = ArrayList<Float>(wanted)

        /** One sample, -1 to 1. True once enough has been heard. */
        fun add(x: Float): Boolean {
            low += lowA * (x - low)
            highY = highA * (highY + x - lastX)
            lastX = x
            if (seen < skip) {
                seen++
                return false
            }
            eAll += x * x
            eLow += low * low
            eHigh += highY * highY
            if (++inPiece >= piece) {
                all += eAll.toFloat()
                lows += eLow.toFloat()
                highs += eHigh.toFloat()
                eAll = 0.0
                eLow = 0.0
                eHigh = 0.0
                inPiece = 0
            }
            return all.size >= wanted
        }

        fun heard(): Heard = measure(all, lows, highs)
    }

    /**
     * The measures from each piece's energy: all of it, the bass and the treble. The swell is how much the loudness of
     * two-second stretches differs, so an orchestra rising and falling counts and a plucked note dying away doesn't.
     * The beat is how much more the clear rises in loudness (over 3 decibels a piece, so a singer's wobble isn't one)
     * repeat at one pace between 60 and 180 a minute than at the others.
     */
    fun measure(all: List<Float>, lows: List<Float>, highs: List<Float>): Heard {
        val total = all.sum().coerceAtLeast(1e-9f)
        val bass = (lows.sum() / total).coerceIn(0f, 1f)
        val treble = (highs.sum() / total).coerceIn(0f, 1f - bass)
        fun db(e: Double) = (10 * log10(e + 1e-9)).toFloat()
        val blocks = all.chunked(80).filter { it.size == 80 }.map { db(it.average()) }
        val bMean = if (blocks.isEmpty()) 0f else blocks.average().toFloat()
        val swell = if (blocks.isEmpty()) 0f else sqrt(blocks.map { (it - bMean) * (it - bMean) }.average()).toFloat()
        val each = all.map { db(it.toDouble()) }
        val rises = FloatArray(each.size) { i -> if (i == 0) 0f else (each[i] - each[i - 1] - 3f).coerceAtLeast(0f) }
        if (rises.all { it == 0f }) return Heard(bass, treble, 0f, abs(swell))
        val avg = rises.average().toFloat()
        val r = FloatArray(rises.size) { rises[it] - avg }
        fun at(lag: Int): Float {
            var s = 0f
            for (i in lag until r.size) s += r[i] * r[i - lag]
            return s
        }
        val zero = at(0)
        val paces = (13..40).map { at(it) }
        val beat = if (zero <= 0f) 0f else (paces.max() - paces.average().toFloat()) / zero
        return Heard(bass, treble, beat.coerceIn(0f, 1f), abs(swell))
    }

    const val SKIP = 5
    const val LISTEN = 30
}
