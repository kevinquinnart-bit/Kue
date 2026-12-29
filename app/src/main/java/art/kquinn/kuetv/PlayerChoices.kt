// v2026.12.28
package art.kquinn.kuetv

import android.content.Context
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Sound sync: moves the sound against the picture, for a channel or film whose sound is early or late. Positive is the
 * sound later, negative the sound earlier. Kept for each channel and film on its own.
 */
object SoundSync {
    /** The amount one press moves it by. */
    const val STEP_MS = 50
    const val MOST_MS = 2_000

    /** What the playing sound is moved by, in microseconds. Read by the sound as it plays, on its own thread. */
    @Volatile var offsetUs: Long = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("sound_sync", Context.MODE_PRIVATE)

    fun saved(context: Context, key: String): Int = prefs(context).getInt(key, 0)

    fun save(context: Context, key: String, ms: Int) {
        val edit = prefs(context).edit()
        if (ms == 0) edit.remove(key) else edit.putInt(key, ms)
        edit.apply()
    }

    /**
     * The sound's place as the picture is told it: moved on by [offsetUs]. The picture shows each frame when the sound
     * reaches it, so a place moved on shows the picture sooner, which hears the sound later. "Not known yet" is passed
     * on as it is.
     */
    fun shifted(positionUs: Long, offsetUs: Long): Long =
        if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET) positionUs else positionUs + offsetUs

    /** "On time", "Sound 150 ms later", "Sound 100 ms earlier". */
    fun words(ms: Int): String =
        when {
            ms == 0 -> "On time"
            ms > 0 -> "Sound $ms ms later"
            else -> "Sound " + (-ms) + " ms earlier"
        }
}

/**
 * Subtitles moved earlier or later. The subtitles are worked out as though the film were [offsetUs] further on, so a
 * positive offset shows them sooner. Sooner can only go as far as the stream held in hand: on a live channel, wind back
 * first. Each channel and film keeps its own.
 */
object SubtitleSync {
    /** The most it moves: two minutes either way. */
    const val MOST_MS = 120_000

    /** What the subtitles are moved by, in microseconds; positive is sooner. Read by the subtitles as they play. */
    @Volatile var offsetUs: Long = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("subtitle_sync", Context.MODE_PRIVATE)

    fun saved(context: Context, key: String): Int = prefs(context).getInt(key, 0)

    fun save(context: Context, key: String, ms: Int) {
        val edit = prefs(context).edit()
        if (ms == 0) edit.remove(key) else edit.putInt(key, ms)
        edit.apply()
    }

    /**
     * One press: half a second near on time, bigger steps further out, so a minute is a few presses (and a held key).
     */
    fun step(ms: Int): Int =
        when (abs(ms)) {
            in 0 until 5_000 -> 500
            in 5_000 until 20_000 -> 1_000
            else -> 5_000
        }

    /** "On time", "Subtitles 1.5 s sooner", "Subtitles 60 s later". */
    fun words(ms: Int): String {
        if (ms == 0) return "On time"
        val s = abs(ms) / 1000.0
        val n = if (s % 1.0 == 0.0) s.toInt().toString() else String.format(Locale.UK, "%.1f", s)
        return "Subtitles $n s " + if (ms > 0) "sooner" else "later"
    }
}

/**
 * A player error in a line for the Report: the deepest cause's kind and words, then the first places in the code it
 * passed through, so the part that stopped can be found.
 */
object ErrorDetail {
    fun words(error: Throwable): String {
        var root = error
        var steps = 0
        while (root.cause != null && root.cause !== root && steps < 8) {
            root = root.cause!!
            steps++
        }
        val where =
            root.stackTrace.take(6).joinToString(" < ") {
                it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber
            }
        return root.javaClass.name +
            (root.message?.let { " \"$it\"" } ?: "") +
            " at " +
            where.ifEmpty { "(no place given)" }
    }
}

/** Which way the sound goes: worked out here, or sent on as it came to a TV or amplifier that takes Dolby or DTS. */
@OptIn(UnstableApi::class)
object SoundPath {
    /** The sound playing is being sent on as it came: nothing here can hear it. */
    @Volatile var sentOn = false

    /** This one is to be sent on whatever is wanted here, as this device can't work it out: heard, if not here. */
    @Volatile var asItCame = false

    /** Dolby and DTS are worked out here for two-channel sound, for what works on the sound, and for subtitles. */
    fun workedOutHere(context: Context): Boolean =
        Sound.stereoOnly(context) || Sound.night(context) || VolumeBoost.get(context) > 0 || AutoSubs.on(context)

    fun plain(format: Format): Boolean = format.sampleMimeType == MimeTypes.AUDIO_RAW

    /** Not to be sent on. Asked each time something is opened, so what is switched on meanwhile counts. */
    internal fun kept(context: Context, format: Format): Boolean = !plain(format) && !asItCame && workedOutHere(context)

    /** Whether what is playing is silent for being kept here. It is then to be opened again, and is sent on. */
    fun silenced(context: Context, tracks: Tracks): Boolean {
        val sounds = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (asItCame || sounds.isEmpty() || sounds.any { it.isSelected } || !workedOutHere(context)) return false
        asItCame = true
        return true
    }
}

/** The player's parts, with its sound moved by [SoundSync.offsetUs]. */
@Suppress("DEPRECATION")
@OptIn(UnstableApi::class)
class SyncedRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink? {
        val sink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(
                    arrayOf(
                        CaptionProcessor { true },
                        LevelProcessor(),
                        StyleProcessor(),
                        NightProcessor { Sound.night(context) },
                        BoostProcessor(),
                    )
                )
                .build()
        return object : ForwardingAudioSink(sink) {
            override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
                SoundSync.shifted(super.getCurrentPositionUs(sourceEnded), SoundSync.offsetUs)

            override fun supportsFormat(format: Format): Boolean =
                !SoundPath.kept(context, format) && super.supportsFormat(format)

            override fun getFormatSupport(format: Format): Int =
                if (SoundPath.kept(context, format)) AudioSink.SINK_FORMAT_UNSUPPORTED
                else super.getFormatSupport(format)

            override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
                SoundPath.sentOn = !SoundPath.plain(audioSinkConfig.format)
                super.configure(audioSinkConfig)
            }
        }
    }

    // The subtitles worked out as though the film were further on (or back) by [SubtitleSync.offsetUs].
    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val made = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, made)
        for (renderer in made) out.add(
            object : ForwardingRenderer(renderer) {
                override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
                    super.render((positionUs + SubtitleSync.offsetUs).coerceAtLeast(0L), elapsedRealtimeUs)
            }
        )
    }
}

/** One of the sounds a stream carries: a language, or a commentary, in stereo or surround. */
class SoundChoice(
    val label: String,
    val group: TrackGroup,
    val track: Int,
    val selected: Boolean,
    val language: String? = null,
)

/** The sounds in [tracks] that can be played, in the order the stream lists them. */
@OptIn(UnstableApi::class)
fun soundChoices(tracks: Tracks): List<SoundChoice> {
    val all = ArrayList<SoundChoice>()
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val f = group.getTrackFormat(i)
            all +=
                SoundChoice(
                    soundName(f.language, f.label, f.channelCount, all.size + 1),
                    group.mediaTrackGroup,
                    i,
                    group.isTrackSelected(i),
                    f.language,
                )
        }
    }
    return all
}

/** "English", "English 5.1", "Commentary", or "Sound 2" when the stream says nothing about it. */
fun soundName(language: String?, label: String?, channels: Int, number: Int): String {
    val lang =
        language
            ?.takeIf { it.isNotBlank() && it != "und" && it != C.LANGUAGE_UNDETERMINED }
            ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.UK).ifBlank { it } }
    val name = label?.takeIf { it.isNotBlank() } ?: lang ?: "Sound $number"
    val surround =
        when {
            channels >= 8 -> " 7.1"
            channels >= 6 -> " 5.1"
            else -> ""
        }
    return name + surround
}

/** The picture's shape on the screen: as made, stretched to fill, or zoomed in to fill and cropped. */
object PictureShape {
    val names = listOf("Fit", "Stretch", "Zoom")

    @OptIn(UnstableApi::class)
    fun mode(shape: Int): Int =
        when (shape) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

    fun saved(context: Context): Int =
        context.getSharedPreferences("player", Context.MODE_PRIVATE).getInt("shape", 0).coerceIn(0, names.size - 1)

    fun save(context: Context, shape: Int) {
        context.getSharedPreferences("player", Context.MODE_PRIVATE).edit().putInt("shape", shape).apply()
    }
}

/** How subtitles look: their size, colour, background and height on the screen. Kept on this device. */
object SubtitleLook {
    // Normal is the third.
    val sizes = listOf("Very small", "Small", "Normal", "Large", "Very large", "Largest")
    private val sizeScale = listOf(0.7f, 0.85f, 1.0f, 1.4f, 1.8f, 2.2f)
    val colours = listOf("White", "Yellow")
    private val colourValues = listOf(Color.WHITE, 0xFFFFE14D.toInt())
    val backgrounds = listOf("Dark band", "None, outlined letters")
    // How far up the picture each sits, as a share of its height.
    val heights = listOf("At the bottom", "A little higher", "Higher")
    private val heightUp = listOf(0.025f, 0.08f, 0.18f)

    /** Words made here, shown in the same place and look as a stream's own subtitles. */
    @OptIn(UnstableApi::class)
    fun show(view: SubtitleView?, words: String) {
        view?.setCues(if (words.isEmpty()) emptyList() else listOf(Cue.Builder().setText(words).build()))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun get(context: Context, what: String, default: Int = 0): Int = prefs(context).getInt("subs.$what", default)

    fun set(context: Context, what: String, value: Int) {
        prefs(context).edit().putInt("subs.$what", value).apply()
        Choices.touch()
    }

    /** Kept under new names since the lists grew; a size or place chosen before looks the same as it did. */
    fun size(context: Context) = get(context, "size2", get(context, "size", 0) + 2).coerceIn(0, sizes.size - 1)

    fun colour(context: Context) = get(context, "colour").coerceIn(0, colours.size - 1)

    fun background(context: Context) = get(context, "background").coerceIn(0, backgrounds.size - 1)

    fun height(context: Context) = get(context, "height2", get(context, "height") * 2).coerceIn(0, heights.size - 1)

    /** Puts the chosen look on a player's subtitles. */
    @OptIn(UnstableApi::class)
    fun apply(context: Context, view: SubtitleView) {
        view.setApplyEmbeddedStyles(false)
        view.setApplyEmbeddedFontSizes(false)
        val band = background(context) == 0
        view.setStyle(
            CaptionStyleCompat(
                colourValues[colour(context)],
                if (band) 0xCC000000.toInt() else Color.TRANSPARENT,
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                null,
            )
        )
        view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * sizeScale[size(context)])
        view.setBottomPaddingFraction(heightUp[height(context)])
    }
}

/** The sleep timer: when what is playing stops by itself. Not kept: it is for this sitting only. */
object SleepTimer {
    val minutes = listOf(0, 15, 30, 45, 60, 90, 120)

    /** When it stops, or 0 with no timer set. */
    var endAtMs by mutableLongStateOf(0L)

    /** The next choice along: off, 15 minutes … 2 hours, then off again. */
    fun next(now: Long = System.currentTimeMillis()) {
        val left = if (endAtMs == 0L) 0 else ((endAtMs - now) / 60_000L).toInt()
        val after = minutes.firstOrNull { it > left + 1 } ?: 0
        endAtMs = if (after == 0) 0L else now + after * 60_000L
    }

    fun words(now: Long = System.currentTimeMillis()): String {
        if (endAtMs == 0L) return "Off"
        val left = ((endAtMs - now + 59_999L) / 60_000L).coerceAtLeast(0)
        return left.toString() + " min · stops at " + SimpleDateFormat("HH:mm", Locale.UK).format(Date(endAtMs))
    }
}

/** The sound language last chosen in a player's Options, tried first on every channel and film after. */
object SoundLanguage {
    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun get(context: Context): String = prefs(context).getString("soundLang", "en").orEmpty().ifBlank { "en" }

    fun set(context: Context, language: String?) {
        if (language.isNullOrBlank() || language == "und") return
        prefs(context).edit().putString("soundLang", language).apply()
    }
}

/**
 * What the picture being played is: its size, frames a second and how much data it takes, as far as the stream says.
 */
object PictureDetails {
    fun words(f: Format?): String {
        if (f == null || f.width <= 0 || f.height <= 0) return "not known yet"
        val kind =
            when {
                f.height >= 2000 || f.width >= 3800 -> "4K"
                f.height >= 1000 || f.width >= 1900 -> "Full HD"
                f.height >= 700 || f.width >= 1270 -> "HD"
                else -> "SD"
            }
        val parts = mutableListOf(kind + " " + f.width + "×" + f.height)
        if (f.frameRate > 0f) {
            val r = f.frameRate
            parts +=
                (if (abs(r - Math.round(r)) < 0.05f) Math.round(r).toString()
                else String.format(Locale.UK, "%.2f", r)) + " a second"
        }
        listOf(f.bitrate, f.averageBitrate, f.peakBitrate)
            .firstOrNull { it > 0 }
            ?.let {
                parts += String.format(Locale.UK, "%.1f Mbit/s", it / 1_000_000.0)
            }
        return parts.joinToString(" · ")
    }
}

/** The speeds a film or episode can play at. Not kept: each one starts at normal speed. */
object PlaySpeed {
    val speeds = floatArrayOf(1f, 1.25f, 1.5f, 2f, 0.5f, 0.75f)

    fun words(speed: Float): String =
        if (speed == 1f) "normal" else (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

    fun next(speed: Float): Float {
        val i = speeds.indexOfFirst { abs(it - speed) < 0.01f }
        return speeds[(i + 1) % speeds.size]
    }
}

/**
 * KueTV asks the TV for the sound each time it comes on screen, so another app still playing behind it (Fire TV's
 * aerial player, a channel's own app) is told to stop. Without this the two played over each other. Held while KueTV is
 * in front; let go when it leaves.
 */
object SoundFocus {
    private var request: AudioFocusRequest? = null

    fun take(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val r =
            request
                ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setOnAudioFocusChangeListener {}
                    .build()
                    .also { request = it }
        runCatching { am.requestAudioFocus(r) }
    }

    fun drop(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        request?.let { r -> runCatching { am.abandonAudioFocusRequest(r) } }
    }
}

/**
 * A view for what plays, without the player library's own buttons and bars. KueTV draws its own, and making those takes
 * as long as all the rest of it.
 */
internal fun pictureView(context: Context): PlayerView =
    LayoutInflater.from(context).inflate(R.layout.player_picture, null) as PlayerView
