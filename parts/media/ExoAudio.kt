// v2026.12.25
package androidx.media3.exoplayer.audio

import android.content.Context
import android.os.Handler
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

interface AudioRendererEventListener

interface AudioSink {
    val shapes: List<AudioProcessor>

    companion object {
        const val CURRENT_POSITION_NOT_SET = Long.MIN_VALUE
    }
}

class DefaultAudioSink private constructor(override val shapes: List<AudioProcessor>) : AudioSink {
    class Builder(context: Context) {
        private var shapes: List<AudioProcessor> = emptyList()

        fun setAudioProcessors(to: Array<AudioProcessor>): Builder = apply { shapes = to.toList() }

        fun setEnableFloatOutput(to: Boolean): Builder = this

        fun setEnableAudioTrackPlaybackParams(to: Boolean): Builder = this

        fun build(): DefaultAudioSink = DefaultAudioSink(shapes)
    }
}

class MediaCodecAudioRenderer(
    context: Context,
    by: MediaCodecSelector,
    handler: Handler?,
    told: AudioRendererEventListener?,
    val sink: AudioSink,
) : Renderer
