// v2026.12.31
package android.media

import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothA2DP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.setActive
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

class AudioFormat private constructor(val sampleRate: Int, val channelMask: Int, val encoding: Int) {
    class Builder {
        private var rate = 44_100
        private var channels = CHANNEL_OUT_MONO
        private var kind = ENCODING_PCM_16BIT

        fun setSampleRate(to: Int): Builder = apply { rate = to }

        fun setChannelMask(to: Int): Builder = apply { channels = to }

        fun setEncoding(to: Int): Builder = apply { kind = to }

        fun build(): AudioFormat = AudioFormat(rate, channels, kind)
    }

    companion object {
        const val CHANNEL_IN_MONO = 16
        const val CHANNEL_IN_STEREO = 12
        const val CHANNEL_OUT_MONO = 4
        const val CHANNEL_OUT_STEREO = 12
        const val ENCODING_PCM_16BIT = 2
    }
}

object MediaRecorder {
    object AudioSource {
        const val DEFAULT = 0
        const val MIC = 1
        const val VOICE_RECOGNITION = 6
        const val UNPROCESSED = 9
    }
}

/** What the microphone hears, as numbers, in one channel at the rate asked for. */
class AudioRecord(source: Int, private val rate: Int, channels: Int, kind: Int, size: Int) {
    private val engine = AVAudioEngine()
    private val gate = NSCondition()
    private val heard = ArrayDeque<Short>()
    private var on = false
    private var was: String? = null
    private val from = engine.inputNode.outputFormatForBus(0u).sampleRate

    val state: Int
        get() = if (from > 0) STATE_INITIALIZED else 0

    val sampleRate: Int
        get() = rate

    fun startRecording() {
        val s = AVAudioSession.sharedInstance()
        was = s.category?.takeIf { it != AVAudioSessionCategoryRecord && it != AVAudioSessionCategoryPlayAndRecord }
        if (sounds)
            s.setCategory(
                AVAudioSessionCategoryPlayAndRecord,
                AVAudioSessionModeMeasurement,
                AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetoothA2DP,
                null,
            )
        else s.setCategory(AVAudioSessionCategoryRecord, AVAudioSessionModeMeasurement, 0u, null)
        s.setActive(true, null)
        val node = engine.inputNode
        var at = 0.0
        node.installTapOnBus(0u, 4096u, null) { buffer, _ ->
            val floats = buffer?.floatChannelData?.get(0) ?: return@installTapOnBus
            val count = buffer.frameLength.toInt()
            val step = buffer.format.sampleRate / rate
            gate.lock()
            while (at < count) {
                // Between two of the iPhone's own readings, as far along as the rate asked for falls.
                val i = at.toInt()
                val a = floats[i]
                val v = a + (floats[minOf(i + 1, count - 1)] - a) * (at - i).toFloat()
                heard.addLast((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
                at += step
            }
            at -= count
            while (heard.size > rate * 2) heard.removeFirst()
            gate.broadcast()
            gate.unlock()
        }
        engine.prepare()
        on = engine.startAndReturnError(null)
        if (!on) throw IllegalStateException("the microphone couldn't be opened")
    }

    /** Waits up to a second for enough to have been heard. */
    fun read(into: ShortArray, at: Int, count: Int): Int {
        val end = NSDate.dateWithTimeIntervalSinceNow(1.0)
        gate.lock()
        while (on && heard.size < count) if (!gate.waitUntilDate(end)) break
        val n = minOf(count, heard.size)
        for (i in 0 until n) into[at + i] = heard.removeFirst()
        gate.unlock()
        return n
    }

    fun stop() {
        if (!on) return
        on = false
        engine.inputNode.removeTapOnBus(0u)
        engine.stop()
        // What the app plays is heard again: an iPhone set only to listen makes no sound.
        val s = AVAudioSession.sharedInstance()
        s.setActive(false, null)
        s.setCategory(was ?: AVAudioSessionCategoryPlayback, null)
    }

    fun release() = stop()

    companion object {
        const val STATE_INITIALIZED = 1
        const val RECORDSTATE_RECORDING = 3

        /** Set by an app that makes sounds of its own while it listens, as a tuner does. */
        var sounds = false

        fun getMinBufferSize(rate: Int, channels: Int, kind: Int): Int = rate / 10
    }
}
