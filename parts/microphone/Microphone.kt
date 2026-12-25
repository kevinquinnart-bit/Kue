// v2026.12.25
package android.media

import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.setActive
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

object AudioFormat {
    const val CHANNEL_IN_MONO = 16
    const val CHANNEL_OUT_MONO = 4
    const val CHANNEL_OUT_STEREO = 12
    const val ENCODING_PCM_16BIT = 2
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
    private val from = engine.inputNode.outputFormatForBus(0u).sampleRate

    val state: Int
        get() = if (from > 0) STATE_INITIALIZED else 0

    val sampleRate: Int
        get() = rate

    fun startRecording() {
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryRecord, AVAudioSessionModeMeasurement, 0u, null)
        s.setActive(true, null)
        val node = engine.inputNode
        var at = 0.0
        node.installTapOnBus(0u, 4096u, null) { buffer, _ ->
            val floats = buffer?.floatChannelData?.get(0) ?: return@installTapOnBus
            val count = buffer.frameLength.toInt()
            val step = buffer.format.sampleRate / rate
            gate.lock()
            while (at < count) {
                heard.addLast((floats[at.toInt()].coerceIn(-1f, 1f) * 32767).toInt().toShort())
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
        AVAudioSession.sharedInstance().setActive(false, null)
    }

    fun release() = stop()

    companion object {
        const val STATE_INITIALIZED = 1
        const val RECORDSTATE_RECORDING = 3

        fun getMinBufferSize(rate: Int, channels: Int, kind: Int): Int = rate / 10
    }
}
