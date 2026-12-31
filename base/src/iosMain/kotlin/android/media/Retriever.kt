// v2026.12.31
package android.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.Closeable
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.cinterop.useContents
import kue.base.Films
import kue.base.Picked
import kue.base.toBytes
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataCommonIdentifierAlbumName
import platform.AVFoundation.AVMetadataCommonIdentifierArtist
import platform.AVFoundation.AVMetadataCommonIdentifierArtwork
import platform.AVFoundation.AVMetadataCommonIdentifierCreationDate
import platform.AVFoundation.AVMetadataCommonIdentifierCreator
import platform.AVFoundation.AVMetadataCommonIdentifierTitle
import platform.AVFoundation.AVMetadataCommonIdentifierType
import platform.AVFoundation.AVMetadataIdentifierID3MetadataBand
import platform.AVFoundation.AVMetadataIdentifierID3MetadataComposer
import platform.AVFoundation.AVMetadataIdentifierID3MetadataPartOfASet
import platform.AVFoundation.AVMetadataIdentifierID3MetadataTrackNumber
import platform.AVFoundation.AVMetadataIdentifieriTunesMetadataAlbumArtist
import platform.AVFoundation.AVMetadataIdentifieriTunesMetadataComposer
import platform.AVFoundation.AVMetadataIdentifieriTunesMetadataDiscNumber
import platform.AVFoundation.AVMetadataIdentifieriTunesMetadataTrackNumber
import platform.AVFoundation.AVMetadataIdentifieriTunesMetadataUserGenre
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.asset
import platform.AVFoundation.commonMetadata
import platform.AVFoundation.dataValue
import platform.AVFoundation.dateValue
import platform.AVFoundation.duration
import platform.AVFoundation.metadata
import platform.AVFoundation.naturalSize
import platform.AVFoundation.stringValue
import platform.AVFoundation.tracksWithMediaType
import platform.CoreGraphics.CGImageRelease
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL
import platform.Foundation.timeIntervalSince1970
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/** A file read from anywhere, a piece at a time. */
abstract class MediaDataSource : Closeable {
    abstract fun getSize(): Long

    /** Fills [buffer]: how many bytes came, or -1 at the end. */
    abstract fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int
}

/** What a song or video file says of itself. */
class MediaMetadataRetriever : Closeable {
    private var asset: AVAsset? = null
    private var said: Details? = null

    /** The details of a file that isn't on the phone, read out of only the parts of it that hold them. */
    interface Details {
        val picture: ByteArray?

        fun words(key: Int): String?
    }

    fun setDataSource(source: MediaDataSource) {
        said = reader?.invoke(source) ?: throw IllegalArgumentException("nothing can be read from it")
    }

    fun setDataSource(path: String) = open(NSURL.fileURLWithPath(path))

    /** One of the phone's own videos is asked of the phone: not on the page's own thread, as that can take a while. */
    fun setDataSource(context: Context, uri: Uri) {
        val done = dispatch_semaphore_create(0)
        val asked =
            Films.way?.invoke(uri) { got ->
                asset = got?.asset
                dispatch_semaphore_signal(done)
            } == true
        if (!asked) return open(Picked.url(uri))
        dispatch_semaphore_wait(done, DISPATCH_TIME_FOREVER)
        if (asset == null) throw IllegalArgumentException("the phone doesn't have it")
    }

    fun setDataSource(address: String, heads: Map<String, String>) = open(NSURL.URLWithString(address))

    private fun open(url: NSURL?) {
        asset = AVURLAsset(uRL = url ?: throw IllegalArgumentException("no such file"), options = null)
    }

    private val all: List<AVMetadataItem> by lazy {
        val a = asset
        if (a == null) emptyList() else (a.commonMetadata + a.metadata).filterIsInstance<AVMetadataItem>()
    }

    private fun item(vararg names: String?): AVMetadataItem? {
        for (n in names) all.firstOrNull { n != null && it.identifier == n }
            ?.let {
                return it
            }
        return null
    }

    private fun words(vararg names: String?): String? = item(*names)?.stringValue?.takeIf { it.isNotBlank() }

    private fun size(): Pair<Int, Int>? =
        (asset?.tracksWithMediaType(AVMediaTypeVideo)?.firstOrNull() as? AVAssetTrack)?.naturalSize?.useContents {
            width.toInt() to height.toInt()
        }

    fun extractMetadata(key: Int): String? = said?.words(key) ?: if (said != null) null else own(key)

    private fun own(key: Int): String? =
        when (key) {
            METADATA_KEY_TITLE -> words(AVMetadataCommonIdentifierTitle)
            METADATA_KEY_ARTIST -> words(AVMetadataCommonIdentifierArtist)
            METADATA_KEY_ALBUM -> words(AVMetadataCommonIdentifierAlbumName)
            METADATA_KEY_ALBUMARTIST ->
                words(AVMetadataIdentifieriTunesMetadataAlbumArtist, AVMetadataIdentifierID3MetadataBand)
            METADATA_KEY_COMPOSER ->
                words(
                    AVMetadataIdentifierID3MetadataComposer,
                    AVMetadataIdentifieriTunesMetadataComposer,
                    AVMetadataCommonIdentifierCreator,
                )
            METADATA_KEY_GENRE -> words(AVMetadataCommonIdentifierType, AVMetadataIdentifieriTunesMetadataUserGenre)
            METADATA_KEY_CD_TRACK_NUMBER ->
                words(AVMetadataIdentifierID3MetadataTrackNumber)
                    ?: item(AVMetadataIdentifieriTunesMetadataTrackNumber)?.dataValue?.toBytes()?.let(::place)
            METADATA_KEY_DISC_NUMBER ->
                words(AVMetadataIdentifierID3MetadataPartOfASet)
                    ?: item(AVMetadataIdentifieriTunesMetadataDiscNumber)?.dataValue?.toBytes()?.let(::place)
            METADATA_KEY_DATE -> date()
            METADATA_KEY_YEAR -> date()?.take(4)
            METADATA_KEY_DURATION ->
                asset
                    ?.duration
                    ?.let { CMTimeGetSeconds(it) }
                    ?.takeIf { it > 0 }
                    ?.let { (it * 1000).toLong().toString() }
            METADATA_KEY_VIDEO_WIDTH -> size()?.first?.toString()
            METADATA_KEY_VIDEO_HEIGHT -> size()?.second?.toString()
            else -> null
        }

    /** A song's place in its album is kept as numbers in four bytes: the third and fourth are the place. */
    private fun place(b: ByteArray): String? =
        if (b.size < 4) null else ((b[2].toInt() and 0xFF) * 256 + (b[3].toInt() and 0xFF)).toString()

    private fun date(): String? {
        val i = item(AVMetadataCommonIdentifierCreationDate) ?: return null
        val at = i.dateValue?.timeIntervalSince1970
        // Written the way Android writes it.
        return if (at == null) i.stringValue
        else
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
                .format(Instant.ofEpochMilli((at * 1000).toLong()).atZone(ZoneOffset.UTC).toLocalDateTime()) + ".000Z"
    }

    val embeddedPicture: ByteArray?
        get() = said?.picture ?: item(AVMetadataCommonIdentifierArtwork)?.dataValue?.toBytes()

    /** The picture at [at] millionths of a second in, or near it; [how] can ask for that very one. */
    fun getFrameAtTime(at: Long = 0, how: Int = OPTION_CLOSEST_SYNC): Bitmap? {
        val from = AVAssetImageGenerator(asset ?: return null).apply { appliesPreferredTrackTransform = true }
        if (how == OPTION_CLOSEST) {
            from.requestedTimeToleranceBefore = CMTimeMake(0, 1)
            from.requestedTimeToleranceAfter = CMTimeMake(0, 1)
        }
        val image = from.copyCGImageAtTime(CMTimeMakeWithSeconds(at / 1e6, 600), null, null) ?: return null
        return BitmapFactory.drawn(image).also { CGImageRelease(image) }
    }

    fun release() {
        asset = null
        said = null
    }

    override fun close() = release()

    companion object {
        /** How a file elsewhere is read, for the apps that have a part for it. */
        var reader: ((MediaDataSource) -> Details)? = null
        const val OPTION_PREVIOUS_SYNC = 0
        const val OPTION_NEXT_SYNC = 1
        const val OPTION_CLOSEST_SYNC = 2
        const val OPTION_CLOSEST = 3
        const val METADATA_KEY_CD_TRACK_NUMBER = 0
        const val METADATA_KEY_ALBUM = 1
        const val METADATA_KEY_ARTIST = 2
        const val METADATA_KEY_COMPOSER = 4
        const val METADATA_KEY_DATE = 5
        const val METADATA_KEY_GENRE = 6
        const val METADATA_KEY_TITLE = 7
        const val METADATA_KEY_YEAR = 8
        const val METADATA_KEY_DURATION = 9
        const val METADATA_KEY_ALBUMARTIST = 13
        const val METADATA_KEY_DISC_NUMBER = 14
        const val METADATA_KEY_VIDEO_WIDTH = 18
        const val METADATA_KEY_VIDEO_HEIGHT = 19
        const val METADATA_KEY_BITRATE = 20
    }
}
