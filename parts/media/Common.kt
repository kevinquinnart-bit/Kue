// v2026.12.30
package androidx.media3.common

import android.net.Uri
import android.os.Bundle

object C {
    const val TIME_UNSET = Long.MIN_VALUE + 1
    const val TIME_END_OF_SOURCE = Long.MIN_VALUE
    const val INDEX_UNSET = -1
    const val POSITION_UNSET = -1
    const val LENGTH_UNSET = -1
    const val AUDIO_SESSION_ID_UNSET = 0
    const val USAGE_MEDIA = 1
    const val USAGE_ALARM = 4
    const val AUDIO_CONTENT_TYPE_SPEECH = 1
    const val AUDIO_CONTENT_TYPE_MUSIC = 2
    const val AUDIO_CONTENT_TYPE_MOVIE = 3
    const val ENCODING_PCM_16BIT = 2
    const val ENCODING_PCM_FLOAT = 4
    const val SPATIALIZATION_BEHAVIOR_AUTO = 0
    const val SPATIALIZATION_BEHAVIOR_NEVER = 1
    const val WAKE_MODE_NONE = 0
    const val WAKE_MODE_LOCAL = 1
    const val WAKE_MODE_NETWORK = 2
    const val TRACK_TYPE_UNKNOWN = -1
    const val TRACK_TYPE_DEFAULT = 0
    const val TRACK_TYPE_AUDIO = 1
    const val TRACK_TYPE_VIDEO = 2
    const val TRACK_TYPE_TEXT = 3
    const val SELECTION_FLAG_DEFAULT = 1
    const val SELECTION_FLAG_FORCED = 2
    const val SELECTION_FLAG_AUTOSELECT = 4
    const val ROLE_FLAG_CAPTION = 64
    const val ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND = 1024
    const val VIDEO_SCALING_MODE_SCALE_TO_FIT = 1
    const val VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING = 2
    const val RESULT_END_OF_INPUT = -1
    const val RESULT_NOTHING_READ = -3
    const val LANGUAGE_UNDETERMINED = "und"
    const val CONTENT_TYPE_DASH = 0
    const val CONTENT_TYPE_SS = 1
    const val CONTENT_TYPE_HLS = 2
    const val CONTENT_TYPE_OTHER = 4
}

object MimeTypes {
    const val AUDIO_RAW = "audio/raw"
    const val AUDIO_AAC = "audio/mp4a-latm"
    const val AUDIO_AC3 = "audio/ac3"
    const val AUDIO_E_AC3 = "audio/eac3"
    const val AUDIO_E_AC3_JOC = "audio/eac3-joc"
    const val AUDIO_MPEG = "audio/mpeg"
    const val AUDIO_MP4 = "audio/mp4"
    const val VIDEO_H264 = "video/avc"
    const val VIDEO_H265 = "video/hevc"
    const val VIDEO_MP4 = "video/mp4"
    const val APPLICATION_M3U8 = "application/x-mpegURL"
    const val APPLICATION_MPD = "application/dash+xml"
    const val APPLICATION_SS = "application/vnd.ms-sstr+xml"
    const val APPLICATION_SUBRIP = "application/x-subrip"
    const val APPLICATION_TTML = "application/ttml+xml"
    const val APPLICATION_CEA608 = "application/cea-608"
    const val APPLICATION_CEA708 = "application/cea-708"
    const val APPLICATION_MP4CEA608 = "application/x-mp4-cea-608"
    const val APPLICATION_DVBSUBS = "application/dvbsubs"
    const val APPLICATION_MEDIA3_CUES = "application/x-media3-cues"
    const val TEXT_VTT = "text/vtt"
    const val TEXT_SSA = "text/x-ssa"

    fun isAudio(kind: String?): Boolean = kind?.startsWith("audio/") == true

    fun isVideo(kind: String?): Boolean = kind?.startsWith("video/") == true
}

/** What is known of something that plays, for the screen and the lock screen. */
class MediaMetadata private constructor(b: Builder) {
    val title: CharSequence? = b.title
    val artist: CharSequence? = b.artist
    val albumTitle: CharSequence? = b.albumTitle
    val albumArtist: CharSequence? = b.albumArtist
    val displayTitle: CharSequence? = b.displayTitle
    val subtitle: CharSequence? = b.subtitle
    val description: CharSequence? = b.description
    val station: CharSequence? = b.station
    val genre: CharSequence? = b.genre
    val composer: CharSequence? = b.composer
    val writer: CharSequence? = b.writer
    val artworkUri: Uri? = b.artworkUri
    val artworkData: ByteArray? = b.artworkData
    val trackNumber: Int? = b.trackNumber
    val totalTrackCount: Int? = b.totalTrackCount
    val discNumber: Int? = b.discNumber
    val recordingYear: Int? = b.recordingYear
    val durationMs: Long? = b.durationMs
    val isPlayable: Boolean? = b.isPlayable
    val isBrowsable: Boolean? = b.isBrowsable
    val mediaType: Int? = b.mediaType
    val extras: Bundle? = b.extras

    fun buildUpon(): Builder = Builder(this)

    class Builder() {
        internal var title: CharSequence? = null
        internal var artist: CharSequence? = null
        internal var albumTitle: CharSequence? = null
        internal var albumArtist: CharSequence? = null
        internal var displayTitle: CharSequence? = null
        internal var subtitle: CharSequence? = null
        internal var description: CharSequence? = null
        internal var station: CharSequence? = null
        internal var genre: CharSequence? = null
        internal var composer: CharSequence? = null
        internal var writer: CharSequence? = null
        internal var artworkUri: Uri? = null
        internal var artworkData: ByteArray? = null
        internal var trackNumber: Int? = null
        internal var totalTrackCount: Int? = null
        internal var discNumber: Int? = null
        internal var recordingYear: Int? = null
        internal var durationMs: Long? = null
        internal var isPlayable: Boolean? = null
        internal var isBrowsable: Boolean? = null
        internal var mediaType: Int? = null
        internal var extras: Bundle? = null

        internal constructor(m: MediaMetadata) : this() {
            title = m.title
            artist = m.artist
            albumTitle = m.albumTitle
            albumArtist = m.albumArtist
            displayTitle = m.displayTitle
            subtitle = m.subtitle
            description = m.description
            station = m.station
            genre = m.genre
            composer = m.composer
            writer = m.writer
            artworkUri = m.artworkUri
            artworkData = m.artworkData
            trackNumber = m.trackNumber
            totalTrackCount = m.totalTrackCount
            discNumber = m.discNumber
            recordingYear = m.recordingYear
            durationMs = m.durationMs
            isPlayable = m.isPlayable
            isBrowsable = m.isBrowsable
            mediaType = m.mediaType
            extras = m.extras
        }

        fun setTitle(to: CharSequence?): Builder = apply { title = to }

        fun setArtist(to: CharSequence?): Builder = apply { artist = to }

        fun setAlbumTitle(to: CharSequence?): Builder = apply { albumTitle = to }

        fun setAlbumArtist(to: CharSequence?): Builder = apply { albumArtist = to }

        fun setDisplayTitle(to: CharSequence?): Builder = apply { displayTitle = to }

        fun setSubtitle(to: CharSequence?): Builder = apply { subtitle = to }

        fun setDescription(to: CharSequence?): Builder = apply { description = to }

        fun setStation(to: CharSequence?): Builder = apply { station = to }

        fun setGenre(to: CharSequence?): Builder = apply { genre = to }

        fun setComposer(to: CharSequence?): Builder = apply { composer = to }

        fun setWriter(to: CharSequence?): Builder = apply { writer = to }

        fun setArtworkUri(to: Uri?): Builder = apply { artworkUri = to }

        fun setArtworkData(to: ByteArray?, kind: Int?): Builder = apply { artworkData = to }

        fun setTrackNumber(to: Int?): Builder = apply { trackNumber = to }

        fun setTotalTrackCount(to: Int?): Builder = apply { totalTrackCount = to }

        fun setDiscNumber(to: Int?): Builder = apply { discNumber = to }

        fun setRecordingYear(to: Int?): Builder = apply { recordingYear = to }

        fun setDurationMs(to: Long?): Builder = apply { durationMs = to }

        fun setIsPlayable(to: Boolean?): Builder = apply { isPlayable = to }

        fun setIsBrowsable(to: Boolean?): Builder = apply { isBrowsable = to }

        fun setMediaType(to: Int?): Builder = apply { mediaType = to }

        fun setExtras(to: Bundle?): Builder = apply { extras = to }

        fun build(): MediaMetadata = MediaMetadata(this)
    }

    companion object {
        val EMPTY = Builder().build()
        const val PICTURE_TYPE_FRONT_COVER = 3
        const val MEDIA_TYPE_MIXED = 0
        const val MEDIA_TYPE_MUSIC = 1
        const val MEDIA_TYPE_AUDIO_BOOK_CHAPTER = 2
        const val MEDIA_TYPE_PODCAST_EPISODE = 3
        const val MEDIA_TYPE_RADIO_STATION = 4
        const val MEDIA_TYPE_VIDEO = 6
        const val MEDIA_TYPE_TV_CHANNEL = 7
        const val MEDIA_TYPE_ALBUM = 10
        const val MEDIA_TYPE_ARTIST = 11
        const val MEDIA_TYPE_GENRE = 12
        const val MEDIA_TYPE_PLAYLIST = 13
        const val MEDIA_TYPE_AUDIO_BOOK = 15
        const val MEDIA_TYPE_PODCAST = 16
        const val MEDIA_TYPE_FOLDER_MIXED = 20
    }
}

/** Something to play: where it is, and what is known of it. */
class MediaItem private constructor(b: Builder) {
    val mediaId: String = b.id
    val localConfiguration: LocalConfiguration? =
        b.uri?.let { LocalConfiguration(it, b.mimeType, b.tag, b.subtitles, b.key) }
    val mediaMetadata: MediaMetadata = b.metadata
    val requestMetadata: RequestMetadata = b.asked
    val clippingConfiguration: ClippingConfiguration = b.clip
    val liveConfiguration: LiveConfiguration = b.live

    class LocalConfiguration
    internal constructor(
        val uri: Uri,
        val mimeType: String?,
        val tag: Any?,
        val subtitleConfigurations: List<SubtitleConfiguration>,
        val customCacheKey: String?,
    )

    /** Words shown over a film, from a file of their own. */
    class SubtitleConfiguration private constructor(b: Builder) {
        val uri: Uri = b.uri
        val mimeType: String? = b.kind
        val language: String? = b.language
        val label: String? = b.label
        val id: String? = b.id
        val selectionFlags: Int = b.flags

        class Builder(internal val uri: Uri) {
            internal var kind: String? = null
            internal var language: String? = null
            internal var label: String? = null
            internal var id: String? = null
            internal var flags = 0

            fun setMimeType(to: String?): Builder = apply { kind = to }

            fun setLanguage(to: String?): Builder = apply { language = to }

            fun setLabel(to: String?): Builder = apply { label = to }

            fun setId(to: String?): Builder = apply { id = to }

            fun setSelectionFlags(to: Int): Builder = apply { flags = to }

            fun setRoleFlags(to: Int): Builder = this

            fun build(): SubtitleConfiguration = SubtitleConfiguration(this)
        }
    }

    class RequestMetadata private constructor(val mediaUri: Uri?, val searchQuery: String?, val extras: Bundle?) {
        class Builder {
            private var uri: Uri? = null
            private var query: String? = null
            private var extras: Bundle? = null

            fun setMediaUri(to: Uri?): Builder = apply { uri = to }

            fun setSearchQuery(to: String?): Builder = apply { query = to }

            fun setExtras(to: Bundle?): Builder = apply { extras = to }

            fun build(): RequestMetadata = RequestMetadata(uri, query, extras)
        }

        companion object {
            val EMPTY = Builder().build()
        }
    }

    class ClippingConfiguration private constructor(val startPositionMs: Long, val endPositionMs: Long) {
        class Builder {
            private var from = 0L
            private var to = C.TIME_END_OF_SOURCE

            fun setStartPositionMs(at: Long): Builder = apply { from = at }

            fun setEndPositionMs(at: Long): Builder = apply { to = at }

            fun build(): ClippingConfiguration = ClippingConfiguration(from, to)
        }

        companion object {
            val UNSET = Builder().build()
        }
    }

    class LiveConfiguration private constructor(val targetOffsetMs: Long) {
        class Builder {
            private var offset = C.TIME_UNSET

            fun setTargetOffsetMs(to: Long): Builder = apply { offset = to }

            fun setMinPlaybackSpeed(to: Float): Builder = this

            fun setMaxPlaybackSpeed(to: Float): Builder = this

            fun setMinOffsetMs(to: Long): Builder = this

            fun setMaxOffsetMs(to: Long): Builder = this

            fun build(): LiveConfiguration = LiveConfiguration(offset)
        }

        companion object {
            val UNSET = Builder().build()
        }
    }

    fun buildUpon(): Builder = Builder(this)

    override fun equals(other: Any?): Boolean =
        other is MediaItem &&
            other.mediaId == mediaId &&
            other.localConfiguration?.uri == localConfiguration?.uri &&
            other.mediaMetadata === mediaMetadata

    override fun hashCode(): Int = mediaId.hashCode() * 31 + (localConfiguration?.uri?.hashCode() ?: 0)

    class Builder() {
        internal var id = ""
        internal var uri: Uri? = null
        internal var mimeType: String? = null
        internal var tag: Any? = null
        internal var key: String? = null
        internal var metadata = MediaMetadata.EMPTY
        internal var asked = RequestMetadata.EMPTY
        internal var clip = ClippingConfiguration.UNSET
        internal var live = LiveConfiguration.UNSET
        internal var subtitles: List<SubtitleConfiguration> = emptyList()

        internal constructor(m: MediaItem) : this() {
            id = m.mediaId
            uri = m.localConfiguration?.uri
            mimeType = m.localConfiguration?.mimeType
            tag = m.localConfiguration?.tag
            key = m.localConfiguration?.customCacheKey
            subtitles = m.localConfiguration?.subtitleConfigurations.orEmpty()
            metadata = m.mediaMetadata
            asked = m.requestMetadata
            clip = m.clippingConfiguration
            live = m.liveConfiguration
        }

        fun setMediaId(to: String): Builder = apply { id = to }

        fun setUri(to: Uri?): Builder = apply { uri = to }

        fun setUri(to: String?): Builder = apply { uri = to?.let { Uri.parse(it) } }

        fun setMimeType(to: String?): Builder = apply { mimeType = to }

        fun setTag(to: Any?): Builder = apply { tag = to }

        fun setCustomCacheKey(to: String?): Builder = apply { key = to }

        fun setMediaMetadata(to: MediaMetadata): Builder = apply { metadata = to }

        fun setRequestMetadata(to: RequestMetadata): Builder = apply { asked = to }

        fun setClippingConfiguration(to: ClippingConfiguration): Builder = apply { clip = to }

        fun setLiveConfiguration(to: LiveConfiguration): Builder = apply { live = to }

        fun setSubtitleConfigurations(to: List<SubtitleConfiguration>): Builder = apply { subtitles = to }

        fun build(): MediaItem = MediaItem(this)
    }

    companion object {
        val EMPTY = Builder().build()

        fun fromUri(uri: Uri): MediaItem = Builder().setUri(uri).build()

        fun fromUri(uri: String): MediaItem = Builder().setUri(uri).build()
    }
}

class AudioAttributes private constructor(val usage: Int, val contentType: Int, val spatializationBehavior: Int) {
    class Builder {
        private var usage = C.USAGE_MEDIA
        private var kind = 0
        private var spatial = C.SPATIALIZATION_BEHAVIOR_AUTO

        fun setUsage(to: Int): Builder = apply { usage = to }

        fun setContentType(to: Int): Builder = apply { kind = to }

        fun setSpatializationBehavior(to: Int): Builder = apply { spatial = to }

        fun build(): AudioAttributes = AudioAttributes(usage, kind, spatial)
    }

    companion object {
        val DEFAULT = Builder().build()
    }
}

data class PlaybackParameters(val speed: Float, val pitch: Float = 1f) {
    fun withSpeed(to: Float): PlaybackParameters = copy(speed = to)

    companion object {
        val DEFAULT = PlaybackParameters(1f)
    }
}

data class VideoSize(val width: Int, val height: Int, val pixelWidthHeightRatio: Float = 1f) {
    companion object {
        val UNKNOWN = VideoSize(0, 0)
    }
}

open class PlaybackException(message: String?, cause: Throwable?, val errorCode: Int) : Exception(message, cause) {
    val errorCodeName: String
        get() = nameOf(errorCode)

    companion object {
        const val ERROR_CODE_UNSPECIFIED = 1000
        const val ERROR_CODE_REMOTE_ERROR = 1001
        const val ERROR_CODE_BEHIND_LIVE_WINDOW = 1002
        const val ERROR_CODE_TIMEOUT = 1003
        const val ERROR_CODE_IO_UNSPECIFIED = 2000
        const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED = 2001
        const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002
        const val ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE = 2003
        const val ERROR_CODE_IO_BAD_HTTP_STATUS = 2004
        const val ERROR_CODE_IO_FILE_NOT_FOUND = 2005
        const val ERROR_CODE_IO_NO_PERMISSION = 2006
        const val ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED = 2007
        const val ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE = 2008
        const val ERROR_CODE_PARSING_CONTAINER_MALFORMED = 3001
        const val ERROR_CODE_PARSING_MANIFEST_MALFORMED = 3002
        const val ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED = 3003
        const val ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED = 3004
        const val ERROR_CODE_DECODER_INIT_FAILED = 4001
        const val ERROR_CODE_DECODING_FAILED = 4003
        const val ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES = 4004
        const val ERROR_CODE_DECODING_FORMAT_UNSUPPORTED = 4005
        const val ERROR_CODE_AUDIO_TRACK_INIT_FAILED = 5001
        const val ERROR_CODE_AUDIO_TRACK_WRITE_FAILED = 5002
        const val ERROR_CODE_DRM_UNSPECIFIED = 6000

        fun nameOf(code: Int): String =
            when (code) {
                ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED"
                ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"
                ERROR_CODE_IO_BAD_HTTP_STATUS -> "ERROR_CODE_IO_BAD_HTTP_STATUS"
                ERROR_CODE_IO_FILE_NOT_FOUND -> "ERROR_CODE_IO_FILE_NOT_FOUND"
                ERROR_CODE_IO_UNSPECIFIED -> "ERROR_CODE_IO_UNSPECIFIED"
                ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"
                ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "ERROR_CODE_PARSING_CONTAINER_MALFORMED"
                ERROR_CODE_DECODING_FAILED -> "ERROR_CODE_DECODING_FAILED"
                ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"
                ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "ERROR_CODE_AUDIO_TRACK_INIT_FAILED"
                ERROR_CODE_BEHIND_LIVE_WINDOW -> "ERROR_CODE_BEHIND_LIVE_WINDOW"
                else -> "ERROR_CODE_$code"
            }
    }
}
