// v2026.12.30
package androidx.media3.exoplayer

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import kue.parts.media.Engine
import kue.parts.media.Engines
import kue.parts.media.LinedPlayer

interface Renderer

fun interface RenderersFactory {
    fun createRenderers(
        handler: Handler,
        video: Any?,
        audio: AudioRendererEventListener,
        text: Any?,
        metadata: MetadataOutput,
    ): Array<out Renderer>
}

/** A player with the settings Android's own has, over whichever engine the app's parts bring. */
interface ExoPlayer : Player {
    val audioSessionId: Int
    var skipSilenceEnabled: Boolean
    var pauseAtEndOfMediaItems: Boolean
    var preloadConfiguration: PreloadConfiguration

    /** What is on: the picture's and the sound's own details, as far as they are known. */
    val videoFormat: Format?
    val audioFormat: Format?
    val videoDecoderCounters: DecoderCounters?

    /** The iPhone's players say nothing of the sound. */
    val audioDecoderCounters: DecoderCounters?
        get() = null

    fun setVideoEffects(to: List<Effect>)

    fun addAnalyticsListener(to: AnalyticsListener)

    fun removeAnalyticsListener(to: AnalyticsListener)

    fun setAudioSessionId(to: Int)

    fun setAudioAttributes(to: AudioAttributes, focus: Boolean)

    fun setHandleAudioBecomingNoisy(to: Boolean)

    fun setWakeMode(to: Int)

    class PreloadConfiguration(val targetPreloadDurationUs: Long) {
        companion object {
            val DEFAULT = PreloadConfiguration(0)
        }
    }

    class Builder(private val context: Context, private val renderers: RenderersFactory? = null) {
        private var sources: MediaSource.Factory = DefaultMediaSourceFactory(context)
        private var attributes = AudioAttributes.DEFAULT
        private var focus = false

        fun setMediaSourceFactory(to: MediaSource.Factory): Builder = apply { sources = to }

        fun setAudioAttributes(to: AudioAttributes, focus: Boolean): Builder = apply {
            attributes = to
            this.focus = focus
        }

        fun setHandleAudioBecomingNoisy(to: Boolean): Builder = this

        fun setWakeMode(to: Int): Builder = this

        fun setSeekBackIncrementMs(to: Long): Builder = this

        fun setSeekForwardIncrementMs(to: Long): Builder = this

        fun setLooper(to: Looper): Builder = this

        fun setLoadControl(to: LoadControl): Builder = this

        fun build(): ExoPlayer {
            val made =
                renderers?.createRenderers(
                    Handler(Looper.getMainLooper()),
                    null,
                    object : AudioRendererEventListener {},
                    null,
                    object : MetadataOutput {},
                )
            return Exo(Engines.make(sources.way, made.orEmpty().toList())).also {
                it.setAudioAttributes(attributes, focus)
            }
        }
    }
}

private class Exo(engine: Engine) : LinedPlayer(engine), ExoPlayer {
    override var audioSessionId = ++sessions
        private set

    init {
        engine.session = audioSessionId
    }

    override var skipSilenceEnabled = false
    override var preloadConfiguration = ExoPlayer.PreloadConfiguration.DEFAULT

    override var pauseAtEndOfMediaItems: Boolean
        get() = stopsAtEnd
        set(to) {
            stopsAtEnd = to
        }

    private fun on(type: Int): Format? =
        currentTracks.groups.firstOrNull { it.type == type && it.isSelected }?.getTrackFormat(0)

    override val videoFormat: Format?
        get() = on(C.TRACK_TYPE_VIDEO)

    override val audioFormat: Format?
        get() = on(C.TRACK_TYPE_AUDIO)

    override val videoDecoderCounters: DecoderCounters?
        get() = picture?.pictures?.takeIf { it > 0 }?.let { DecoderCounters(it) }

    override fun setVideoEffects(to: List<Effect>) {}

    override fun addAnalyticsListener(to: AnalyticsListener) {}

    override fun removeAnalyticsListener(to: AnalyticsListener) {}

    override fun setAudioSessionId(to: Int) {
        audioSessionId = to
        engine.session = to
    }

    override fun setAudioAttributes(to: AudioAttributes, focus: Boolean) {
        audioAttributes = to
    }

    override fun setHandleAudioBecomingNoisy(to: Boolean) {}

    override fun setWakeMode(to: Int) {}

    private companion object {
        var sessions = 0
    }
}
