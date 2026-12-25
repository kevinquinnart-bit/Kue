// v2026.12.25
package androidx.media3.common.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Something the sound goes through on its way out. */
interface AudioProcessor {
    data class AudioFormat(val sampleRate: Int, val channelCount: Int, val encoding: Int) {
        val bytesPerFrame: Int = channelCount * (if (encoding == 4) 4 else 2)

        companion object {
            val NOT_SET = AudioFormat(-1, -1, -1)
        }
    }

    fun configure(inputAudioFormat: AudioFormat): AudioFormat

    fun isActive(): Boolean

    fun queueInput(inputBuffer: ByteBuffer)

    fun queueEndOfStream()

    fun getOutput(): ByteBuffer

    fun isEnded(): Boolean

    fun flush()

    fun reset()

    companion object {
        val EMPTY_BUFFER: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}

abstract class BaseAudioProcessor : AudioProcessor {
    protected var inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        private set

    protected var outputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        private set

    private var nextIn = AudioProcessor.AudioFormat.NOT_SET
    private var nextOut = AudioProcessor.AudioFormat.NOT_SET
    private var room = AudioProcessor.EMPTY_BUFFER
    private var out = AudioProcessor.EMPTY_BUFFER
    private var over = false

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        nextIn = inputAudioFormat
        nextOut = onConfigure(inputAudioFormat)
        return if (isActive()) nextOut else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun isActive(): Boolean = nextOut != AudioProcessor.AudioFormat.NOT_SET

    override fun queueEndOfStream() {
        over = true
        onQueueEndOfStream()
    }

    override fun getOutput(): ByteBuffer = out.also { out = AudioProcessor.EMPTY_BUFFER }

    override fun isEnded(): Boolean = over && out === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        out = AudioProcessor.EMPTY_BUFFER
        over = false
        inputAudioFormat = nextIn
        outputAudioFormat = nextOut
        onFlush()
    }

    override fun reset() {
        flush()
        room = AudioProcessor.EMPTY_BUFFER
        nextIn = AudioProcessor.AudioFormat.NOT_SET
        nextOut = AudioProcessor.AudioFormat.NOT_SET
        inputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        outputAudioFormat = AudioProcessor.AudioFormat.NOT_SET
        onReset()
    }

    protected fun replaceOutputBuffer(count: Int): ByteBuffer {
        if (room.capacity() < count) room = ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder())
        else room.clear()
        out = room
        return room
    }

    protected fun hasPendingOutput(): Boolean = out.hasRemaining()

    protected open fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        AudioProcessor.AudioFormat.NOT_SET

    protected open fun onQueueEndOfStream() {}

    protected open fun onFlush() {}

    protected open fun onReset() {}
}
