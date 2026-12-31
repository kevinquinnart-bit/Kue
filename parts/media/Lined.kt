// v2026.12.31
package kue.parts.media

import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup

/** What makes the sound or the picture: one thing at a time, told of the next so that there is no gap between them. */
interface Engine {
    var told: Told?
    var volume: Float
    var speed: Float
    /** How high it sounds, whatever its speed: 1 as it is, 2 an octave up. */
    var pitch: Float
        get() = 1f
        set(to) {}
    /** Where the thing playing has got to, how long it is, and how much of it is here, in milliseconds. */
    val position: Long
    val duration: Long
    val buffered: Long
    val live: Boolean
    /** The player's number, by which sound effects are asked for. */
    var session: Int

    /** Readies [item] from [at]. What played before stops. */
    fun load(item: MediaItem, at: Long)

    /** What comes straight after; null for nothing, or to stop at the end of this one. */
    fun lineUp(next: MediaItem?)

    fun play()

    fun pause()

    fun seek(at: Long)

    /** Lets go of what is loaded. */
    fun stop()

    fun close()

    fun choose(what: TrackSelectionParameters) {}
}

/** What an engine says as it goes, always on the main thread. */
interface Told {
    fun ready()

    fun waiting()

    /** The one lined up has begun, with no gap. */
    fun moved()

    fun ended()

    fun failed(why: PlaybackException)

    /** Its length, or how much of it is here, is known better now. */
    fun known()

    fun tracks(to: Tracks) {}

    fun size(to: VideoSize) {}

    fun firstPicture() {}

    fun cues(to: CueGroup) {}

    /** What a radio station says it is playing. */
    fun named(to: MediaMetadata) {}
}

/** A line of things played by an engine, with all that listens to it. */
open class LinedPlayer(protected val engine: Engine) : Player, Told {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<Player.Listener>()
    private val events = LinkedHashSet<Int>()
    private var items: List<MediaItem> = emptyList()
    private var order = IntArray(0)
    private var index = 0
    private var at = 0L
    private var prepared = false
    private var said: MediaMetadata? = null
    private var gone = false

    init {
        engine.told = this
    }

    // What it says of itself

    override var currentTimeline: Timeline = Timeline.EMPTY
        protected set

    override var playbackState = Player.STATE_IDLE
        protected set

    override var playerError: PlaybackException? = null
        protected set

    override var currentTracks: Tracks = Tracks.EMPTY
        protected set

    override var videoSize: VideoSize = VideoSize.UNKNOWN
        protected set

    override var currentCues: CueGroup = CueGroup.EMPTY_TIME_ZERO
        protected set

    override var playlistMetadata: MediaMetadata = MediaMetadata.EMPTY
    override var audioAttributes: AudioAttributes = AudioAttributes.DEFAULT
        protected set

    override var playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        protected set

    override val mediaItemCount: Int
        get() = items.size

    override val currentMediaItemIndex: Int
        get() = index

    override val currentMediaItem: MediaItem?
        get() = items.getOrNull(index)

    override val nextMediaItemIndex: Int
        get() =
            if (items.isEmpty()) C.INDEX_UNSET
            else currentTimeline.getNextWindowIndex(index, repeatAsShown, shuffleModeEnabled)

    override val previousMediaItemIndex: Int
        get() =
            if (items.isEmpty()) C.INDEX_UNSET
            else currentTimeline.getPreviousWindowIndex(index, repeatAsShown, shuffleModeEnabled)

    /** Next and back go on to another even when one is on repeat. */
    private val repeatAsShown
        get() = if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else repeatMode

    override val mediaMetadata: MediaMetadata
        get() = said ?: currentMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY

    override val isPlaying: Boolean
        get() =
            playbackState == Player.STATE_READY &&
                playWhenReady &&
                playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

    override val isLoading: Boolean
        get() = playbackState == Player.STATE_BUFFERING

    override val currentPosition: Long
        get() = if (loaded && playbackState != Player.STATE_IDLE) engine.position else at

    override val duration: Long
        get() =
            (if (loaded) engine.duration else 0L).takeIf { it > 0 }
                ?: currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0 && !loaded }
                ?: C.TIME_UNSET

    override val bufferedPosition: Long
        get() = if (loaded) maxOf(engine.buffered, currentPosition) else at

    override val isCurrentMediaItemLive: Boolean
        get() = loaded && engine.live

    override val isCurrentMediaItemSeekable: Boolean
        get() = loaded && !engine.live && engine.duration > 0

    private var loaded = false

    override fun getMediaItemAt(at: Int): MediaItem = items[at]

    // Telling

    override fun addListener(l: Player.Listener) {
        listeners += l
    }

    override fun removeListener(l: Player.Listener) {
        listeners -= l
    }

    /** Tells every listener now, and once at the end of all that happens together that something has. */
    protected fun tell(event: Int, how: (Player.Listener) -> Unit) {
        for (l in listeners.toList()) if (l in listeners) how(l)
        if (events.isEmpty())
            main.post {
                val all = Player.Events(events.toSet())
                events.clear()
                for (l in listeners.toList()) if (l in listeners) l.onEvents(this, all)
            }
        events += event
    }

    private inline fun change(what: () -> Unit) {
        val was = isPlaying
        what()
        if (isPlaying != was) tell(Player.EVENT_IS_PLAYING_CHANGED) { it.onIsPlayingChanged(isPlaying) }
    }

    private fun state(to: Int) = change {
        if (to == playbackState) return@change
        val loadingWas = isLoading
        playbackState = to
        tell(Player.EVENT_PLAYBACK_STATE_CHANGED) { it.onPlaybackStateChanged(to) }
        if (isLoading != loadingWas) tell(Player.EVENT_IS_LOADING_CHANGED) { it.onIsLoadingChanged(isLoading) }
    }

    /** The picture, for an engine that has one. */
    val picture: Pictured?
        get() = engine as? Pictured

    // The line

    private fun line(to: List<MediaItem>) {
        val old = items.size
        items = to
        // A place in the shuffled order for each new one, at random, as Android's player does it.
        if (to.size > old)
            for (n in old until to.size) order = order.toMutableList().apply { add((0..size).random(), n) }.toIntArray()
        else if (to.size < old) order = order.filter { it < to.size }.toIntArray()
        currentTimeline = Timeline(items, order)
        tell(Player.EVENT_TIMELINE_CHANGED) {
            it.onTimelineChanged(currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        }
    }

    private fun shown(reason: Int) {
        said = null
        currentTracks = Tracks.EMPTY
        currentCues = CueGroup.EMPTY_TIME_ZERO
        tell(Player.EVENT_MEDIA_ITEM_TRANSITION) { it.onMediaItemTransition(currentMediaItem, reason) }
        tell(Player.EVENT_MEDIA_METADATA_CHANGED) { it.onMediaMetadataChanged(mediaMetadata) }
    }

    /** Readies the one at [index] from [from], if the player has been readied at all. */
    private fun load(from: Long) {
        at = if (from == C.TIME_UNSET) 0 else from.coerceAtLeast(0)
        val item = currentMediaItem
        if (!prepared || item == null) {
            loaded = false
            engine.stop()
            if (prepared) state(Player.STATE_ENDED)
            return
        }
        loaded = true
        state(Player.STATE_BUFFERING)
        engine.load(item, at)
        next()
        if (playWhenReady) engine.play() else engine.pause()
    }

    /** Tells the engine what comes after this one. */
    private fun next() {
        if (!loaded) return
        val n = if (stopsAtEnd || items.isEmpty()) C.INDEX_UNSET else after()
        engine.lineUp(if (n == C.INDEX_UNSET) null else items[n])
    }

    private fun after() = currentTimeline.getNextWindowIndex(index, repeatMode, shuffleModeEnabled)

    /** Whether each one's end stops the playing there. */
    protected var stopsAtEnd = false
        set(to) {
            field = to
            next()
        }

    override fun setMediaItems(items: List<MediaItem>, afresh: Boolean) =
        if (afresh) setMediaItems(items, 0, C.TIME_UNSET)
        else setMediaItems(items, index.coerceIn(0, maxOf(items.size - 1, 0)), currentPosition)

    override fun setMediaItems(items: List<MediaItem>, first: Int, at: Long) {
        order = IntArray(0)
        this.items = emptyList()
        index = if (first == C.INDEX_UNSET) 0 else first.coerceIn(0, maxOf(items.size - 1, 0))
        line(items.toList())
        playerError = null
        shown(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        load(at)
    }

    override fun addMediaItems(at: Int, items: List<MediaItem>) {
        if (items.isEmpty()) return
        val was = this.items.isEmpty()
        val put = at.coerceIn(0, this.items.size)
        if (!was && put <= index) index += items.size
        line(this.items.take(put) + items + this.items.drop(put))
        if (was) {
            shown(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            load(this.at)
        } else next()
    }

    override fun removeMediaItems(from: Int, to: Int) {
        val end = to.coerceAtMost(items.size)
        if (from >= end) return
        val here = index in from until end
        if (index >= end) index -= end - from else if (here) index = from
        val left = items.take(from) + items.drop(end)
        index = index.coerceIn(0, maxOf(left.size - 1, 0))
        line(left)
        if (here) {
            shown(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            load(C.TIME_UNSET)
        } else next()
    }

    override fun moveMediaItem(from: Int, to: Int) {
        if (from !in items.indices || from == to) return
        val put = to.coerceIn(0, items.size - 1)
        val all = items.toMutableList()
        val current = items.getOrNull(index)
        all.add(put, all.removeAt(from))
        index =
            when {
                index == from -> put
                from < index && put >= index -> index - 1
                from > index && put <= index -> index + 1
                else -> index
            }
        check(all.getOrNull(index) === current)
        line(all)
        next()
    }

    override fun replaceMediaItem(at: Int, item: MediaItem) {
        if (at !in items.indices) return
        val was = items[at]
        line(items.toMutableList().also { it[at] = item })
        if (at != index) return next()
        // Only what is known of it has changed: it carries on.
        if (was.localConfiguration?.uri == item.localConfiguration?.uri)
            tell(Player.EVENT_MEDIA_METADATA_CHANGED) { it.onMediaMetadataChanged(mediaMetadata) }
        else {
            shown(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            load(C.TIME_UNSET)
        }
    }

    // The buttons

    override fun prepare() {
        if (gone) return
        val again = playbackState == Player.STATE_IDLE
        prepared = true
        if (!again) return
        playerError = null
        load(at)
    }

    override var playWhenReady: Boolean
        get() = wants
        set(to) = ready(to, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

    private var wants = false

    /** Plays or pauses, saying why. */
    fun ready(to: Boolean, why: Int) = change {
        if (to == wants) return@change
        wants = to
        if (to) playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        if (loaded) if (to) engine.play() else engine.pause()
        tell(Player.EVENT_PLAY_WHEN_READY_CHANGED) { it.onPlayWhenReadyChanged(to, why) }
        // Paused at the end of one: played again, it goes on to the next.
        if (to && endedHere) {
            endedHere = false
            onward()
        }
    }

    private var endedHere = false

    /** Another app has the sound for a moment, or has given it back. */
    fun hold(on: Boolean) = change {
        val to =
            if (on) Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            else Player.PLAYBACK_SUPPRESSION_REASON_NONE
        if (to == playbackSuppressionReason) return@change
        playbackSuppressionReason = to
        if (loaded) if (on) engine.pause() else if (wants) engine.play()
        tell(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED) { it.onPlaybackSuppressionReasonChanged(to) }
    }

    override var repeatMode = Player.REPEAT_MODE_OFF
        set(to) {
            if (field == to) return
            field = to
            next()
            tell(Player.EVENT_REPEAT_MODE_CHANGED) { it.onRepeatModeChanged(to) }
        }

    override var shuffleModeEnabled = false
        set(to) {
            if (field == to) return
            field = to
            next()
            tell(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) { it.onShuffleModeEnabledChanged(to) }
        }

    override var volume: Float
        get() = engine.volume
        set(to) {
            if (engine.volume == to) return
            engine.volume = to
            tell(Player.EVENT_VOLUME_CHANGED) { it.onVolumeChanged(to) }
        }

    override var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
        set(to) {
            if (field == to) return
            field = to
            engine.speed = to.speed
            engine.pitch = to.pitch
            tell(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED) { it.onPlaybackParametersChanged(to) }
        }

    override var trackSelectionParameters: TrackSelectionParameters = TrackSelectionParameters.DEFAULT
        set(to) {
            field = to
            engine.choose(to)
            tell(Player.EVENT_TRACK_SELECTION_PARAMETERS_CHANGED) { it.onTrackSelectionParametersChanged(to) }
        }

    private fun place() = Player.PositionInfo(index, currentMediaItem, currentPosition)

    override fun seekTo(at: Long) {
        val was = place()
        endedHere = false
        this.at = if (at == C.TIME_UNSET) 0 else at.coerceAtLeast(0)
        if (loaded) {
            state(Player.STATE_BUFFERING)
            engine.seek(this.at)
            if (wants && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) engine.play()
        }
        jumped(was)
    }

    private fun jumped(was: Player.PositionInfo) =
        tell(Player.EVENT_POSITION_DISCONTINUITY) {
            it.onPositionDiscontinuity(was, place(), Player.DISCONTINUITY_REASON_SEEK)
        }

    override fun seekTo(index: Int, at: Long) {
        if (index == this.index || index !in items.indices) {
            if (index == this.index) seekTo(at)
            return
        }
        val was = place()
        endedHere = false
        this.index = index
        shown(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
        load(at)
        jumped(was)
    }

    override fun seekToDefaultPosition() = seekTo(0)

    override fun stop() {
        at = currentPosition
        prepared = false
        loaded = false
        engine.stop()
        state(Player.STATE_IDLE)
    }

    override fun release() {
        if (gone) return
        stop()
        gone = true
        engine.close()
        listeners.clear()
    }

    // What the engine says

    override fun ready() {
        if (loaded) state(Player.STATE_READY)
    }

    override fun waiting() {
        if (loaded && playbackState != Player.STATE_ENDED) state(Player.STATE_BUFFERING)
    }

    override fun moved() {
        val n = after()
        if (n == C.INDEX_UNSET) return
        val again = n == index
        index = n
        at = 0
        shown(if (again) Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT else Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        next()
    }

    override fun ended() {
        val more = after() != C.INDEX_UNSET
        if (stopsAtEnd) {
            endedHere = more
            ready(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        } else if (more) return onward()
        if (more) return
        at = engine.duration.coerceAtLeast(0)
        state(Player.STATE_ENDED)
    }

    /** On to the next by itself, when it couldn't be lined up without a gap. */
    private fun onward() {
        val n = after()
        if (n == C.INDEX_UNSET) return
        index = n
        shown(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        load(C.TIME_UNSET)
    }

    override fun failed(why: PlaybackException) {
        at = currentPosition
        prepared = false
        loaded = false
        playerError = why
        state(Player.STATE_IDLE)
        tell(Player.EVENT_PLAYER_ERROR) {
            it.onPlayerErrorChanged(why)
            it.onPlayerError(why)
        }
    }

    override fun known() =
        tell(Player.EVENT_TIMELINE_CHANGED) {
            it.onTimelineChanged(currentTimeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        }

    override fun tracks(to: Tracks) {
        currentTracks = to
        tell(Player.EVENT_TRACKS_CHANGED) { it.onTracksChanged(to) }
    }

    override fun size(to: VideoSize) {
        if (to == videoSize) return
        videoSize = to
        tell(Player.EVENT_VIDEO_SIZE_CHANGED) { it.onVideoSizeChanged(to) }
    }

    override fun firstPicture() = tell(Player.EVENT_RENDERED_FIRST_FRAME) { it.onRenderedFirstFrame() }

    override fun cues(to: CueGroup) {
        currentCues = to
        tell(Player.EVENT_CUES) { it.onCues(to) }
    }

    override fun named(to: MediaMetadata) {
        said = to
        tell(Player.EVENT_MEDIA_METADATA_CHANGED) { it.onMediaMetadataChanged(to) }
    }
}
