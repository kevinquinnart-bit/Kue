// v2026.12.31
package androidx.media3.transformer

import android.content.Context
import androidx.media3.common.MediaItem
import java.io.File
import kue.base.Films
import kue.base.Phone
import kue.base.Picked
import platform.AVFoundation.AVAsset
import platform.AVFoundation.AVAssetExportPresetHighestQuality
import platform.AVFoundation.AVAssetExportPresetPassthrough
import platform.AVFoundation.AVAssetExportSession
import platform.AVFoundation.AVAssetExportSessionStatusCompleted
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMutableComposition
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.asset
import platform.AVFoundation.addMutableTrackWithMediaType
import platform.AVFoundation.duration
import platform.AVFoundation.preferredTransform
import platform.AVFoundation.timeRange
import platform.AVFoundation.tracksWithMediaType
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeMake
import platform.Foundation.NSURL

class Composition internal constructor()

class ExportResult internal constructor()

class ExportException internal constructor(message: String) : Exception(message)

/** What is made from a video: the part of it asked for, with its sound or without. */
class EditedMediaItem private constructor(internal val item: MediaItem, internal val quiet: Boolean) {
    class Builder(private val item: MediaItem) {
        private var quiet = false

        fun setRemoveAudio(yes: Boolean): Builder = apply { quiet = yes }

        fun build(): EditedMediaItem = EditedMediaItem(item, quiet)
    }
}

/** Makes a video of its own from part of another, as good as the first: its pictures are taken over, not made again. */
class Transformer private constructor(private val told: List<Listener>) {
    interface Listener {
        fun onCompleted(comp: Composition, r: ExportResult) {}

        fun onError(comp: Composition, r: ExportResult, e: ExportException) {}
    }

    class Builder(context: Context) {
        private val told = ArrayList<Listener>()

        fun addListener(to: Listener): Builder = apply { told += to }

        fun build(): Transformer = Transformer(told.toList())
    }

    private var going: AVAssetExportSession? = null
    private var over = false

    fun start(what: EditedMediaItem, path: String) {
        val uri = what.item.uri
        val asked = Films.way?.invoke(uri) { got -> Phone.onMain { begin(got?.asset, what, path) } } == true
        if (!asked) begin(Picked.url(uri)?.let { AVURLAsset(uRL = it, options = null) }, what, path)
    }

    private fun wrong(why: String) {
        if (!over) for (l in told) l.onError(Composition(), ExportResult(), ExportException(why))
        over = true
    }

    private fun begin(from: AVAsset?, what: EditedMediaItem, path: String) {
        if (over) return
        if (from == null) return wrong("the video couldn't be opened")
        val long = CMTimeGetSeconds(from.duration)
        val clip = what.item.clip
        val start = (clip?.startPositionMs ?: 0L) / 1000.0
        val end = clip?.endPositionMs?.takeIf { it > 0 }?.let { it / 1000.0 }?.coerceAtMost(long) ?: long
        val part = CMTimeRangeMake(CMTimeMakeWithSeconds(start, 600), CMTimeMakeWithSeconds((end - start).coerceAtLeast(0.1), 600))
        var source = from
        if (what.quiet) {
            // The pictures alone, the same way up.
            val seen = from.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: return wrong("no pictures in it")
            val alone = AVMutableComposition.composition()
            val track = alone.addMutableTrackWithMediaType(AVMediaTypeVideo, 0) ?: return wrong("no room for its pictures")
            if (!track.insertTimeRange(part, seen, CMTimeMake(0, 1), null)) return wrong("its pictures couldn't be taken out")
            track.preferredTransform = seen.preferredTransform
            source = alone
        }
        make(source, if (what.quiet) null else part, path, AVAssetExportPresetPassthrough)
    }

    private fun make(
        from: AVAsset,
        part: kotlinx.cinterop.CValue<platform.CoreMedia.CMTimeRange>?,
        path: String,
        how: String?,
    ) {
        File(path).delete()
        val e = AVAssetExportSession.exportSessionWithAsset(from, how ?: AVAssetExportPresetHighestQuality!!)
        if (e == null) {
            if (how == AVAssetExportPresetPassthrough) make(from, part, path, AVAssetExportPresetHighestQuality) else wrong("this video can't be cut")
            return
        }
        going = e
        e.outputURL = NSURL.fileURLWithPath(path)
        e.outputFileType = AVFileTypeMPEG4
        if (part != null) e.timeRange = part
        e.exportAsynchronouslyWithCompletionHandler {
            val ok = e.status == AVAssetExportSessionStatusCompleted
            val why = e.error?.localizedDescription ?: "it was stopped"
            Phone.onMain {
                if (over) return@onMain
                if (ok) {
                    over = true
                    for (l in told) l.onCompleted(Composition(), ExportResult())
                } else if (how == AVAssetExportPresetPassthrough) make(from, part, path, AVAssetExportPresetHighestQuality)
                else wrong(why)
            }
        }
    }

    fun cancel() {
        over = true
        going?.cancelExport()
    }
}
