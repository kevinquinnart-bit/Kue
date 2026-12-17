package art.kquinn.kuesounds

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * KueSounds' own equaliser (Kevin, 16 December 2026: the sounds "are a bit off" beside his other player). It shapes the
 * sound itself, the same on every phone. Before, it was left to Android's, which works in steps about 90 hertz wide: the
 * 31 and 62 bars shared one step, so 62 alone put up 12 decibels gave about 3; and a lifted loud song was cut off flat at
 * the top, which is heard as harshness. Here each bar gives what it shows ([ToneTest] plays tones through and measures),
 * and a peak that would go over full is eased down just before it comes instead.
 *
 * Kevin, 17 December 2026, on a rock song with Rock, Even loudness and Louder on: "very distorted noisier parts, drum
 * beats". Even loudness was a step of its own before this one and bent the tops of loud peaks over: measured on drums,
 * up to 16% of the sound at a hit was distortion. It is done here now, with no bending: one slow hand on the volume
 * ([hold]) keeps the shaped sound's own peaks under full, so the easing down is left with next to nothing to do. Louder
 * is here too: the phone's came after this, and pushed the sound over full again.
 *
 * Everything passes through it, shaped or not, a constant 5 thousandths of a second late (the look ahead at peaks); with
 * nothing to shape, every sample comes out as it went in.
 */
class Tone : BaseAudioProcessor() {
    /** The sound to play with, set from the main thread; taken up at the next piece of sound, the old one faded over. */
    @Volatile var profile: Sound.Profile = Sound.Profile()

    /**
     * Even loudness (Kevin, 25 November 2026, from CloudPlayer's "loudness normalization"): quiet songs brought up and
     * loud ones down to the same level, listening over about three seconds so it doesn't pump with the beat. A song is
     * never brought up so far that its peaks would go over full.
     */
    @Volatile var even = false

    // The hand on the volume: where it is, where it is going, the tallest peak lately and the average power.
    @Volatile private var level = 1.0
    @Volatile private var power = TARGET * TARGET
    private var going = 1.0
    private var tallest = 0.0
    private var heard = 0.0
    private var inPiece = 0
    private var ceiling = FULL
    private var slowUp = 0.0
    private var quickDown = 0.0

    /** Takes the volume [other] has got to, so a song's end carried on by a second player (crossfade) doesn't jump. */
    fun carryOn(other: Tone) {
        profile = other.profile
        even = other.even
        power = other.power
        level = other.level
    }

    /** One bell-shaped filter: the standard peaking equaliser section, [octaves] wide at half its height. */
    internal class Bell(hz: Double, gain: Double, octaves: Double, rate: Int) {
        private val b0: Double
        private val b1: Double
        private val b2: Double
        private val a1: Double
        private val a2: Double
        init {
            val a = 10.0.pow(gain / 40)
            val w = 2 * PI * hz / rate
            val alpha = sin(w) * sinh(ln(2.0) / 2 * octaves * w / sin(w))
            val a0 = 1 + alpha / a
            b0 = (1 + alpha * a) / a0
            b1 = -2 * cos(w) / a0
            b2 = (1 - alpha * a) / a0
            a1 = b1
            a2 = (1 - alpha / a) / a0
        }
        fun run(x: Double, s: DoubleArray, at: Int): Double {
            val y = b0 * x + s[at]
            s[at] = b1 * x - a1 * y + s[at + 1]
            s[at + 1] = b2 * x - a2 * y
            return y
        }
        /** What it does to a tone of [hz], in decibels. */
        fun decibels(hz: Double, rate: Int): Double {
            val w = 2 * PI * hz / rate
            fun power(p0: Double, p1: Double, p2: Double): Double {
                val re = p0 + p1 * cos(w) + p2 * cos(2 * w)
                val im = p1 * sin(w) + p2 * sin(2 * w)
                return re * re + im * im
            }
            return 10 * log10(power(b0, b1, b2) / power(1.0, a1, a2))
        }
    }

    /** The filters for one profile, with what each remembers of the sound. */
    private class Chain(val bells: List<Bell>, val level: Double, val over: Double, channels: Int) {
        val shapes = bells.isNotEmpty() || level != 1.0
        private val memory = Array(channels) { DoubleArray(bells.size * 2) }
        fun run(x: Double, channel: Int): Double {
            var y = x * level
            val m = memory[channel]
            for (i in bells.indices) y = bells[i].run(y, m, i * 2)
            return y
        }
    }

    private var rate = 44_100
    private var channels = 2
    private var builtFor: Sound.Profile? = null
    private var chain: Chain? = null
    private var old: Chain? = null
    private var fadeLeft = 0

    // The look ahead: the last [ahead] frames held back, and how far each had to be turned down.
    private var ahead = 1
    private var held = DoubleArray(0)
    private var floor = DoubleArray(0)
    private var eased = DoubleArray(0)
    private var sum = 0.0
    private var place = 0
    private var filled = 0
    private var hand = 1.0
    private var letGo = 0.0
    private var keepFor = 0
    private var lowInHold = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    private fun clear() {
        rate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        ahead = max(1, rate / 200)
        held = DoubleArray(ahead * channels)
        floor = DoubleArray(ahead) { 1.0 }
        eased = DoubleArray(ahead) { 1.0 }
        sum = ahead.toDouble()
        place = 0
        filled = 0
        hand = 1.0
        lowInHold = false
        // Held a twentieth of a second, then let go of over about a third: slow enough not to flutter with a low note.
        letGo = 1 - exp(-1.0 / (rate * 0.3))
        keepFor = 0
        slowUp = 1 - exp(-1.0 / (rate * 3.0))
        quickDown = 1 - exp(-1.0 / (rate * 0.25))
        // The level carries on from one song to the next; its peaks are heard afresh.
        going = level
        tallest = 0.0
        heard = 0.0
        inPiece = 0
        builtFor = null
        chain = null
        old = null
        fadeLeft = 0
    }

    override fun onFlush() {
        if (inputAudioFormat.sampleRate > 0) clear()
    }

    override fun onReset() {
        held = DoubleArray(0)
        filled = 0
    }

    private fun takeUp() {
        val p = profile
        if (fadeLeft > 0 || p == builtFor) return
        // Louder goes up to 8 decibels. The first two it and the pre-amp add never squash a peak; beyond that they may.
        val boost = (if (p.eqOn) p.preamp.toDouble() else 0.0) + p.louder.coerceIn(0, 100) * 0.08
        val next = Chain(bells(p, rate), if (boost == 0.0) 1.0 else 10.0.pow(boost / 20), 10.0.pow(max(0.0, boost - 2) / 20), channels)
        tallest = 0.0
        old = chain
        chain = next
        // Twenty-odd thousandths of a second from the old sound to the new, so a change is never heard as a click.
        fadeLeft = if (old == null) 0 else FADE
        builtFor = p
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frames = inputBuffer.remaining() / (2 * channels)
        if (frames == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val out = replaceOutputBuffer(frames * 2 * channels)
        val frame = DoubleArray(channels)
        for (f in 0 until frames) {
            if (f % 256 == 0) takeUp()
            val now = chain!!
            for (c in 0 until channels) {
                val x = inputBuffer.getShort().toDouble()
                heard += x * x
                var y = now.run(x, c)
                val o = old
                if (fadeLeft > 0 && o != null) {
                    val t = fadeLeft.toDouble() / FADE
                    y = y * (1 - t) + o.run(x, c) * t
                }
                frame[c] = y
            }
            if (fadeLeft > 0 && --fadeLeft == 0) old = null
            hold(frame)
            push(frame, out)
        }
        // A stray part of a frame at the end is left out: the sound always comes in whole frames.
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    /**
     * The hand on the volume, over the shaped sound: to Even loudness's level when that is on, but never so high that the
     * tallest peak of the last while goes over the ceiling. Down in a quarter of a second, up over three, so it is only
     * ever a change of volume and never bends the sound.
     */
    private fun hold(frame: DoubleArray) {
        for (v in frame) tallest = max(tallest, abs(v))
        if (++inPiece == PIECE) {
            val keep = exp(-PIECE / (rate * 3.0))
            power = power * keep + heard / (PIECE * channels) / (FULL * FULL) * (1 - keep)
            heard = 0.0
            inPiece = 0
            val now = chain!!
            // A little under full when anything is done to the sound, as headphones can break up on a peak right at it.
            ceiling = if (even || now.shapes) FULL * 0.89 else FULL
            val wanted = if (even) (TARGET / sqrt(power.coerceAtLeast(1e-7))).coerceIn(MOST_DOWN, MOST_UP) else 1.0
            going = if (tallest > 0) min(wanted, ceiling * now.over / tallest) else wanted
            tallest *= exp(-PIECE / (rate * 20.0))
        }
        if (level != going) {
            level += (going - level) * (if (going < level) quickDown else slowUp)
            if (abs(going - level) < 1e-5) level = going
        }
        if (level != 1.0) for (c in frame.indices) frame[c] *= level
    }

    /** The end of the sound: what is still held back comes out. */
    override fun onQueueEndOfStream() {
        val left = filled
        if (left == 0) return
        val out = replaceOutputBuffer(left * 2 * channels)
        val quiet = DoubleArray(channels)
        // The first [ahead] - [left] only fill the hold of a sound shorter than the look ahead.
        repeat(ahead - left) { push(quiet, null) }
        repeat(left) { push(quiet, out) }
        filled = 0
        out.flip()
    }

    /**
     * Takes one frame in and lets the one from [ahead] frames ago out. How far down that one goes is the lowest any frame
     * in between needs, spread evenly over the look ahead, so it is already all the way down when the peak comes.
     */
    private fun push(frame: DoubleArray, out: ByteBuffer?) {
        var peak = 0.0
        for (v in frame) peak = max(peak, abs(v))
        val need = if (peak > ceiling) ceiling / peak else 1.0
        if (keepFor > 0) keepFor-- else if (hand < 1.0) hand += (1 - hand) * letGo
        if (hand > 0.99999) hand = 1.0
        if (need < 1.0 && need <= hand) {
            hand = need
            keepFor = rate / 20
        }
        // The frame held longest, out, at the turn-down worked out for it up to now.
        val gain = if (sum >= ahead - 1e-9) 1.0 else sum / ahead
        val from = place * channels
        if (filled == ahead) {
            if (out != null) for (c in 0 until channels) out.putShort((held[from + c] * gain).roundToInt().coerceIn(-32768, 32767).toShort())
        } else filled++
        for (c in 0 until channels) held[from + c] = frame[c]
        floor[place] = hand
        var least = 1.0
        if (hand < 1.0 || lowInHold) {
            for (v in floor) if (v < least) least = v
            lowInHold = least < 1.0
        }
        sum += least - eased[place]
        eased[place] = least
        place = (place + 1) % ahead
        // Added up afresh once round, so tiny rounding never builds up.
        if (place == 0) sum = eased.sum()
    }

    companion object {
        private const val FULL = 32_768.0
        private const val FADE = 1_024

        /** How many frames the hand on the volume listens to at a time. */
        private const val PIECE = 256

        /** The level Even loudness aims for (a share of full, as average power), and the most it goes up and down. */
        private const val TARGET = 0.16
        private const val MOST_UP = 2.8
        private const val MOST_DOWN = 0.4

        /** How wide each bar reaches, in octaves at half its height: enough to meet its neighbours smoothly. */
        private const val BAR = 1.3

        /** The filters that make [p]'s sound: its bars or its parametric points, and voice boost. */
        internal fun bells(p: Sound.Profile, rate: Int): List<Bell> = buildList {
            if (p.eqOn && p.parametric) {
                for (k in p.peaks) if (k.gain != 0f && k.hz < rate * 0.45) add(Bell(k.hz.toDouble(), k.gain.toDouble(), k.width.toDouble().coerceIn(0.1, 6.0), rate))
            } else if (p.eqOn && p.levels.any { it != 0f }) addAll(bars(p.levels, rate))
            if (p.voiceBoost > 0) {
                // Voices lifted where the ear picks out words, low rumble taken down.
                val v = p.voiceBoost.coerceIn(0, 100) / 100.0
                add(Bell(2_500.0, 6 * v, 2.0, rate))
                add(Bell(70.0, -6 * v, 1.6, rate))
            }
        }

        /**
         * Ten filters that together give [levels] at the ten bars. Each one also lifts its neighbours a little, so their
         * own strengths are worked out round and round until the sum at every bar is what the bar shows.
         */
        private fun bars(levels: List<Float>, rate: Int): List<Bell> {
            val at = Sound.bands.indices.filter { Sound.bands[it] < rate * 0.45 }
            val strength = DoubleArray(at.size) { levels[at[it]].toDouble() }
            var made = emptyList<Bell>()
            repeat(30) {
                made = at.indices.map { i -> Bell(Sound.bands[at[i]].toDouble(), strength[i], BAR, rate) }
                var off = 0.0
                for (i in at.indices) {
                    val hz = Sound.bands[at[i]].toDouble()
                    val short = levels[at[i]] - made.sumOf { it.decibels(hz, rate) }
                    off = max(off, abs(short))
                    strength[i] = (strength[i] + 0.7 * short).coerceIn(-24.0, 24.0)
                }
                if (off < 0.01) return made
            }
            return made
        }
    }
}
