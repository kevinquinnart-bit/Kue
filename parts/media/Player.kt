// v2026.12.25
package androidx.media3.common

import android.os.Looper
import androidx.media3.common.text.CueGroup

/** The things lined up to play, as a line of windows, one each. */
class Timeline internal constructor(internal val items: List<MediaItem>, private val order: IntArray?) {
    val windowCount: Int
        get() = items.size

    val periodCount: Int
        get() = items.size

    val isEmpty: Boolean
        get() = items.isEmpty()

    fun getWindow(at: Int, into: Window): Window = into.also { it.mediaItem = items[at] }

    fun getFirstWindowIndex(shuffled: Boolean): Int =
        if (isEmpty) C.INDEX_UNSET else if (shuffled && order != null) order.first() else 0

    fun getLastWindowIndex(shuffled: Boolean): Int =
        if (isEmpty) C.INDEX_UNSET else if (shuffled && order != null) order.last() else items.size - 1

    fun getNextWindowIndex(from: Int, repeat: Int, shuffled: Boolean): Int {
        if (repeat == Player.REPEAT_MODE_ONE) return from
        if (from == getLastWindowIndex(shuffled))
            return if (repeat == Player.REPEAT_MODE_ALL) getFirstWindowIndex(shuffled) else C.INDEX_UNSET
        return if (shuffled && order != null) order[order.indexOf(from) + 1] else from + 1
    }

    fun getPreviousWindowIndex(from: Int, repeat: Int, shuffled: Boolean): Int {
        if (repeat == Player.REPEAT_MODE_ONE) return from
        if (from == getFirstWindowIndex(shuffled))
            return if (repeat == Player.REPEAT_MODE_ALL) getLastWindowIndex(shuffled) else C.INDEX_UNSET
        return if (shuffled && order != null) order[order.indexOf(from) - 1] else from - 1
    }

    class Window {
        var mediaItem: MediaItem = MediaItem.EMPTY
            internal set

        var isLive = false
        var isSeekable = true
        var durationMs = C.TIME_UNSET
        var windowStartTimeMs = C.TIME_UNSET
    }

    companion object {
        val EMPTY = Timeline(emptyList(), null)
    }
}

/** One way of a film's picture or sound, or one lot of words. */
class Format private constructor(b: Builder) {
    val id: String? = b.id
    val label: String? = b.label
    val language: String? = b.language
    val sampleMimeType: String? = b.sample
    val containerMimeType: String? = b.container
    val codecs: String? = b.codecs
    val width: Int = b.width
    val height: Int = b.height
    val frameRate: Float = b.frameRate
    val bitrate: Int = b.bitrate
    val averageBitrate: Int = b.bitrate
    val peakBitrate: Int = b.bitrate
    val channelCount: Int = b.channels
    val sampleRate: Int = b.rate
    val selectionFlags: Int = b.flags
    val roleFlags: Int = b.roles

    fun buildUpon(): Builder =
        Builder().also {
            it.id = id
            it.label = label
            it.language = language
            it.sample = sampleMimeType
            it.container = containerMimeType
            it.codecs = codecs
            it.width = width
            it.height = height
            it.frameRate = frameRate
            it.bitrate = bitrate
            it.channels = channelCount
            it.rate = sampleRate
            it.flags = selectionFlags
            it.roles = roleFlags
        }

    class Builder {
        internal var id: String? = null
        internal var label: String? = null
        internal var language: String? = null
        internal var sample: String? = null
        internal var container: String? = null
        internal var codecs: String? = null
        internal var width = NO_VALUE
        internal var height = NO_VALUE
        internal var frameRate = NO_VALUE.toFloat()
        internal var bitrate = NO_VALUE
        internal var channels = NO_VALUE
        internal var rate = NO_VALUE
        internal var flags = 0
        internal var roles = 0

        fun setId(to: String?): Builder = apply { id = to }

        fun setLabel(to: String?): Builder = apply { label = to }

        fun setLanguage(to: String?): Builder = apply { language = to }

        fun setSampleMimeType(to: String?): Builder = apply { sample = to }

        fun setContainerMimeType(to: String?): Builder = apply { container = to }

        fun setCodecs(to: String?): Builder = apply { codecs = to }

        fun setWidth(to: Int): Builder = apply { width = to }

        fun setHeight(to: Int): Builder = apply { height = to }

        fun setFrameRate(to: Float): Builder = apply { frameRate = to }

        fun setAverageBitrate(to: Int): Builder = apply { bitrate = to }

        fun setPeakBitrate(to: Int): Builder = apply { bitrate = to }

        fun setChannelCount(to: Int): Builder = apply { channels = to }

        fun setSampleRate(to: Int): Builder = apply { rate = to }

        fun setSelectionFlags(to: Int): Builder = apply { flags = to }

        fun setRoleFlags(to: Int): Builder = apply { roles = to }

        fun build(): Format = Format(this)
    }

    companion object {
        const val NO_VALUE = -1
    }
}

class TrackGroup(val id: String, vararg formats: Format) {
    private val all = formats.toList()

    constructor(vararg formats: Format) : this("", *formats)

    val length: Int
        get() = all.size

    val type: Int
        get() =
            all.firstOrNull()?.sampleMimeType.let {
                if (MimeTypes.isAudio(it)) C.TRACK_TYPE_AUDIO
                else if (MimeTypes.isVideo(it)) C.TRACK_TYPE_VIDEO else C.TRACK_TYPE_TEXT
            }

    fun getFormat(at: Int): Format = all[at]
}

/** The ways of picture, sound and words the thing playing has, and which are on. */
class Tracks(val groups: List<Group>) {
    class Group(val mediaTrackGroup: TrackGroup, private val on: BooleanArray, val type: Int = mediaTrackGroup.type) {
        val length: Int
            get() = mediaTrackGroup.length

        val isSelected: Boolean
            get() = on.any { it }

        val isSupported: Boolean
            get() = true

        fun getTrackFormat(at: Int): Format = mediaTrackGroup.getFormat(at)

        fun isTrackSelected(at: Int): Boolean = on[at]

        fun isTrackSupported(at: Int): Boolean = true

        fun isTrackSupported(at: Int, allowTooMuch: Boolean): Boolean = true
    }

    val isEmpty: Boolean
        get() = groups.isEmpty()

    fun containsType(type: Int): Boolean = groups.any { it.type == type }

    fun isTypeSelected(type: Int): Boolean = groups.any { it.type == type && it.isSelected }

    fun isTypeSupported(type: Int): Boolean = containsType(type)

    companion object {
        val EMPTY = Tracks(emptyList())
    }
}

class TrackSelectionOverride(val mediaTrackGroup: TrackGroup, val trackIndices: List<Int>) {
    constructor(group: TrackGroup, at: Int) : this(group, listOf(at))

    val type: Int
        get() = mediaTrackGroup.type
}

/** What the person wants of the ways a film has. */
open class TrackSelectionParameters internal constructor(b: Builder) {
    val preferredAudioLanguages: List<String> = b.audio
    val preferredTextLanguages: List<String> = b.text
    val disabledTrackTypes: Set<Int> = b.off.toSet()
    val overrides: Map<TrackGroup, TrackSelectionOverride> = b.overrides.toMap()
    val maxVideoHeight: Int = b.height
    val maxVideoWidth: Int = b.width
    val maxVideoBitrate: Int = b.bitrate

    open fun buildUpon(): Builder =
        Builder().also {
            it.audio = preferredAudioLanguages
            it.text = preferredTextLanguages
            it.off += disabledTrackTypes
            it.overrides += overrides
            it.height = maxVideoHeight
            it.width = maxVideoWidth
            it.bitrate = maxVideoBitrate
        }

    open class Builder {
        internal var audio: List<String> = emptyList()
        internal var text: List<String> = emptyList()
        internal val off = HashSet<Int>()
        internal val overrides = LinkedHashMap<TrackGroup, TrackSelectionOverride>()
        internal var height = Int.MAX_VALUE
        internal var width = Int.MAX_VALUE
        internal var bitrate = Int.MAX_VALUE

        fun setPreferredAudioLanguage(to: String?): Builder = apply { audio = listOfNotNull(to) }

        fun setPreferredAudioLanguages(vararg to: String): Builder = apply { audio = to.toList() }

        fun setPreferredTextLanguage(to: String?): Builder = apply { text = listOfNotNull(to) }

        fun setPreferredTextLanguages(vararg to: String): Builder = apply { text = to.toList() }

        fun setPreferredTextRoleFlags(to: Int): Builder = this

        fun setSelectUndeterminedTextLanguage(to: Boolean): Builder = this

        fun setIgnoredTextSelectionFlags(to: Int): Builder = this

        fun setTrackTypeDisabled(type: Int, to: Boolean): Builder = apply { if (to) off += type else off -= type }

        fun setOverrideForType(to: TrackSelectionOverride): Builder = apply {
            clearOverridesOfType(to.type)
            overrides[to.mediaTrackGroup] = to
        }

        fun addOverride(to: TrackSelectionOverride): Builder = apply { overrides[to.mediaTrackGroup] = to }

        fun clearOverrides(): Builder = apply { overrides.clear() }

        fun clearOverridesOfType(type: Int): Builder = apply {
            overrides.keys.filter { it.type == type }.forEach { overrides.remove(it) }
        }

        fun setMaxVideoSize(w: Int, h: Int): Builder = apply {
            width = w
            height = h
        }

        fun setMaxVideoSizeSd(): Builder = setMaxVideoSize(1279, 719)

        fun clearVideoSizeConstraints(): Builder = setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)

        fun setMaxVideoBitrate(to: Int): Builder = apply { bitrate = to }

        /** The iPhone brings the sound down to as many speakers as it has. */
        fun setMaxAudioChannelCount(to: Int): Builder = this

        fun setForceHighestSupportedBitrate(to: Boolean): Builder = this

        fun setForceLowestBitrate(to: Boolean): Builder = this

        open fun build(): TrackSelectionParameters = TrackSelectionParameters(this)
    }

    companion object {
        val DEFAULT = Builder().build()
    }
}

/** Something that plays a line of things. */
interface Player {
    val applicationLooper: Looper
        get() = Looper.getMainLooper()

    val mediaItemCount: Int
    val currentMediaItemIndex: Int
    val nextMediaItemIndex: Int
    val previousMediaItemIndex: Int
    val currentMediaItem: MediaItem?
    val currentTimeline: Timeline
    val mediaMetadata: MediaMetadata
    var playlistMetadata: MediaMetadata
    var playWhenReady: Boolean
    val playbackState: Int
    val playbackSuppressionReason: Int
    val isPlaying: Boolean
    val isLoading: Boolean
    var repeatMode: Int
    var shuffleModeEnabled: Boolean
    var volume: Float
    var playbackParameters: PlaybackParameters
    val currentPosition: Long
    val duration: Long
    val bufferedPosition: Long
    val playerError: PlaybackException?
    val currentTracks: Tracks
    var trackSelectionParameters: TrackSelectionParameters
    val videoSize: VideoSize
    val currentCues: CueGroup
    val isCurrentMediaItemLive: Boolean
    val isCurrentMediaItemSeekable: Boolean
    val audioAttributes: AudioAttributes

    val contentPosition: Long
        get() = currentPosition

    val contentDuration: Long
        get() = duration

    val contentBufferedPosition: Long
        get() = bufferedPosition

    val totalBufferedDuration: Long
        get() = (bufferedPosition - currentPosition).coerceAtLeast(0)

    val bufferedPercentage: Int
        get() = if (duration <= 0) 0 else (bufferedPosition * 100 / duration).toInt().coerceIn(0, 100)

    val currentLiveOffset: Long
        get() = C.TIME_UNSET

    val isCurrentMediaItemDynamic: Boolean
        get() = isCurrentMediaItemLive

    val isPlayingAd: Boolean
        get() = false

    val currentPeriodIndex: Int
        get() = currentMediaItemIndex

    fun getMediaItemAt(at: Int): MediaItem

    fun hasNextMediaItem(): Boolean = nextMediaItemIndex != C.INDEX_UNSET

    fun hasPreviousMediaItem(): Boolean = previousMediaItemIndex != C.INDEX_UNSET

    fun addListener(l: Listener)

    fun removeListener(l: Listener)

    fun setMediaItem(item: MediaItem) = setMediaItems(listOf(item))

    fun setMediaItem(item: MediaItem, at: Long) = setMediaItems(listOf(item), 0, at)

    fun setMediaItem(item: MediaItem, afresh: Boolean) = setMediaItems(listOf(item), afresh)

    fun setMediaItems(items: List<MediaItem>) = setMediaItems(items, true)

    fun setMediaItems(items: List<MediaItem>, afresh: Boolean)

    fun setMediaItems(items: List<MediaItem>, first: Int, at: Long)

    fun addMediaItem(item: MediaItem) = addMediaItems(listOf(item))

    fun addMediaItem(at: Int, item: MediaItem) = addMediaItems(at, listOf(item))

    fun addMediaItems(items: List<MediaItem>) = addMediaItems(Int.MAX_VALUE, items)

    fun addMediaItems(at: Int, items: List<MediaItem>)

    fun moveMediaItem(from: Int, to: Int)

    fun replaceMediaItem(at: Int, item: MediaItem)

    fun removeMediaItem(at: Int) = removeMediaItems(at, at + 1)

    fun removeMediaItems(from: Int, to: Int)

    fun clearMediaItems() = removeMediaItems(0, Int.MAX_VALUE)

    fun prepare()

    fun play() {
        playWhenReady = true
    }

    fun pause() {
        playWhenReady = false
    }

    fun stop()

    fun release()

    fun seekTo(at: Long)

    fun seekTo(index: Int, at: Long)

    fun seekToDefaultPosition()

    fun seekToDefaultPosition(index: Int) = seekTo(index, C.TIME_UNSET)

    fun seekToNextMediaItem() {
        if (hasNextMediaItem()) seekToDefaultPosition(nextMediaItemIndex)
    }

    fun seekToPreviousMediaItem() {
        if (hasPreviousMediaItem()) seekToDefaultPosition(previousMediaItemIndex)
    }

    fun seekToNext() = seekToNextMediaItem()

    /** Back to the start, or to the one before when this one has only just begun. */
    fun seekToPrevious() {
        if (hasPreviousMediaItem() && currentPosition <= 3_000) seekToPreviousMediaItem() else seekTo(0)
    }

    fun seekBack() = seekTo((currentPosition - 5_000).coerceAtLeast(0))

    fun seekForward() = seekTo((currentPosition + 15_000).coerceAtMost(duration.coerceAtLeast(0)))

    fun setPlaybackParameters(to: PlaybackParameters) {
        playbackParameters = to
    }

    fun setPlaybackSpeed(to: Float) {
        playbackParameters = playbackParameters.withSpeed(to)
    }

    fun isCommandAvailable(command: Int): Boolean = true

    fun clearVideoSurface() {}

    class Events internal constructor(private val all: Set<Int>) {
        fun contains(event: Int): Boolean = event in all

        fun containsAny(vararg events: Int): Boolean = events.any { it in all }

        fun size(): Int = all.size

        fun get(at: Int): Int = all.elementAt(at)
    }

    class PositionInfo(val mediaItemIndex: Int, val mediaItem: MediaItem?, val positionMs: Long)

    interface Listener {
        fun onEvents(player: Player, events: Events) {}

        fun onTimelineChanged(timeline: Timeline, reason: Int) {}

        fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {}

        fun onTracksChanged(tracks: Tracks) {}

        fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {}

        fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {}

        fun onIsLoadingChanged(isLoading: Boolean) {}

        fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {}

        fun onPlaybackStateChanged(playbackState: Int) {}

        fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {}

        fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {}

        fun onIsPlayingChanged(isPlaying: Boolean) {}

        fun onRepeatModeChanged(repeatMode: Int) {}

        fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {}

        fun onPlayerError(error: PlaybackException) {}

        fun onPlayerErrorChanged(error: PlaybackException?) {}

        fun onPositionDiscontinuity(oldPosition: PositionInfo, newPosition: PositionInfo, reason: Int) {}

        fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {}

        fun onAudioSessionIdChanged(audioSessionId: Int) {}

        fun onVolumeChanged(volume: Float) {}

        fun onVideoSizeChanged(videoSize: VideoSize) {}

        fun onRenderedFirstFrame() {}

        fun onSurfaceSizeChanged(width: Int, height: Int) {}

        fun onCues(cueGroup: CueGroup) {}
    }

    companion object {
        const val STATE_IDLE = 1
        const val STATE_BUFFERING = 2
        const val STATE_READY = 3
        const val STATE_ENDED = 4
        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2
        const val PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST = 1
        const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS = 2
        const val PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY = 3
        const val PLAY_WHEN_READY_CHANGE_REASON_REMOTE = 4
        const val PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM = 5
        const val PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG = 6
        const val PLAYBACK_SUPPRESSION_REASON_NONE = 0
        const val PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS = 1
        const val MEDIA_ITEM_TRANSITION_REASON_REPEAT = 0
        const val MEDIA_ITEM_TRANSITION_REASON_AUTO = 1
        const val MEDIA_ITEM_TRANSITION_REASON_SEEK = 2
        const val MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED = 3
        const val TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED = 0
        const val TIMELINE_CHANGE_REASON_SOURCE_UPDATE = 1
        const val DISCONTINUITY_REASON_AUTO_TRANSITION = 0
        const val DISCONTINUITY_REASON_SEEK = 1
        const val EVENT_TIMELINE_CHANGED = 0
        const val EVENT_MEDIA_ITEM_TRANSITION = 1
        const val EVENT_TRACKS_CHANGED = 2
        const val EVENT_IS_LOADING_CHANGED = 3
        const val EVENT_PLAYBACK_STATE_CHANGED = 4
        const val EVENT_PLAY_WHEN_READY_CHANGED = 5
        const val EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED = 6
        const val EVENT_IS_PLAYING_CHANGED = 7
        const val EVENT_REPEAT_MODE_CHANGED = 8
        const val EVENT_SHUFFLE_MODE_ENABLED_CHANGED = 9
        const val EVENT_PLAYER_ERROR = 10
        const val EVENT_POSITION_DISCONTINUITY = 11
        const val EVENT_PLAYBACK_PARAMETERS_CHANGED = 12
        const val EVENT_MEDIA_METADATA_CHANGED = 14
        const val EVENT_TRACK_SELECTION_PARAMETERS_CHANGED = 19
        const val EVENT_VOLUME_CHANGED = 22
        const val EVENT_VIDEO_SIZE_CHANGED = 25
        const val EVENT_RENDERED_FIRST_FRAME = 26
        const val EVENT_CUES = 27
        const val COMMAND_PLAY_PAUSE = 1
        const val COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM = 5
        const val COMMAND_SEEK_TO_PREVIOUS = 7
        const val COMMAND_SEEK_TO_NEXT = 9
    }
}
