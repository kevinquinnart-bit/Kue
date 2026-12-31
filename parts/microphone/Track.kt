// v2026.12.31
package android.media

import kotlin.concurrent.Volatile
import kotlinx.cinterop.get
import kotlinx.cinterop.set
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioPlayerNodeBufferInterrupts
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.Foundation.NSThread

/**
 * Sound the app makes itself, as numbers: all of it at once and played when asked ([MODE_STATIC]), or handed over as it
 * goes, each piece waiting until there is room for it ([MODE_STREAM]). It goes along with whatever else is playing.
 */
class AudioTrack private constructor(how: Builder) {
    private val rate = how.form.sampleRate
    private val channels = if (how.form.channelMask == AudioFormat.CHANNEL_OUT_STEREO) 2 else 1
    private val still = how.mode == MODE_STATIC

    /** How much waits to be heard at most, a frame being one number for each channel. */
    private val room = how.size / 2 / channels
    private val engine = AVAudioEngine()
    private val node = AVAudioPlayerNode()
    private val form = AVAudioFormat(standardFormatWithSampleRate = rate.toDouble(), channels = channels.toUInt())
    private var whole: AVAudioPCMBuffer? = null
    private var given = 0L
    @Volatile private var on = false
    @Volatile private var over = false

    init {
        engine.attachNode(node)
        engine.connect(node, engine.mainMixerNode, form)
    }

    val state: Int
        get() = if (over) STATE_UNINITIALIZED else STATE_INITIALIZED

    val playState: Int
        get() = if (on) PLAYSTATE_PLAYING else PLAYSTATE_STOPPED

    fun play() {
        if (over) return
        begin()
        val w = whole ?: return
        if (still && on) node.scheduleBuffer(w, null, AVAudioPlayerNodeBufferInterrupts, null)
    }

    private fun begin() {
        val s = AVAudioSession.sharedInstance()
        // While the microphone is open the iPhone is set for both already.
        if (s.category != AVAudioSessionCategoryPlayAndRecord)
            s.setCategory(AVAudioSessionCategoryPlayback, AVAudioSessionCategoryOptionMixWithOthers, null)
        s.setActive(true, null)
        node.stop()
        given = 0
        engine.prepare()
        on = engine.startAndReturnError(null)
        if (on) node.play()
    }

    /** How many of [from] were taken: all of them, or none once it is let go of. */
    fun write(from: ShortArray, at: Int, count: Int): Int {
        if (over) return ERROR_INVALID_OPERATION
        val frames = count / channels
        val b = AVAudioPCMBuffer(form, frames.toUInt())
        b.frameLength = frames.toUInt()
        val sides = b.floatChannelData ?: return ERROR
        for (c in 0 until channels) {
            val side = sides[c]!!
            for (i in 0 until frames) side[i] = from[at + i * channels + c] / 32768f
        }
        if (still) {
            whole = b
            return count
        }
        // Headphones put in or taken out stop the iPhone's engine: it goes on from here.
        if (on && !engine.running) begin()
        if (!on) return ERROR_INVALID_OPERATION
        node.scheduleBuffer(b, null)
        given += frames
        while (!over && on && engine.running) {
            val left = given - heard() - room
            if (left <= 0) break
            NSThread.sleepForTimeInterval(minOf(left.toDouble() / rate, 0.05))
        }
        return count
    }

    private fun heard(): Long {
        val t = node.lastRenderTime ?: return 0
        return node.playerTimeForNodeTime(t)?.sampleTime ?: 0
    }

    fun pause() {
        if (on) node.pause()
    }

    fun flush() {}

    fun stop() {
        if (!on) return
        on = false
        node.stop()
        engine.stop()
    }

    fun release() {
        over = true
        stop()
    }

    class Builder {
        internal var form = AudioFormat.Builder().build()
        internal var size = 0
        internal var mode = MODE_STREAM

        fun setAudioAttributes(to: AudioAttributes): Builder = this

        fun setAudioFormat(to: AudioFormat): Builder = apply { form = to }

        fun setBufferSizeInBytes(to: Int): Builder = apply { size = to }

        fun setTransferMode(to: Int): Builder = apply { mode = to }

        fun build(): AudioTrack = AudioTrack(this)
    }

    companion object {
        const val MODE_STATIC = 0
        const val MODE_STREAM = 1
        const val STATE_UNINITIALIZED = 0
        const val STATE_INITIALIZED = 1
        const val PLAYSTATE_STOPPED = 1
        const val PLAYSTATE_PLAYING = 3
        const val ERROR = -1
        const val ERROR_INVALID_OPERATION = -3

        /** A twentieth of a second. */
        fun getMinBufferSize(rate: Int, channels: Int, kind: Int): Int =
            rate / 20 * 2 * (if (channels == AudioFormat.CHANNEL_OUT_STEREO) 2 else 1)
    }
}
