// v2026.12.25
package kue.parts.films

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionParameters
import java.lang.Runnable
import kotlinx.cinterop.useContents
import kue.base.Phone
import platform.AVFoundation.AVLayerVideoGravityResize
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaCharacteristicAudible
import platform.AVFoundation.AVMediaCharacteristicLegible
import platform.AVFoundation.AVMediaSelectionGroup
import platform.AVFoundation.AVMediaSelectionOption
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerItemTrack
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.CMTimeRangeValue
import platform.AVFoundation.asset
import platform.AVFoundation.currentMediaSelection
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.mediaSelectionGroupForMediaCharacteristic
import platform.AVFoundation.mediaType
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.presentationSize
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.selectMediaOption
import platform.AVFoundation.timeControlStatus
import platform.AVFoundation.tracks
import platform.AVFoundation.volume
import platform.AVKit.AVPlayerViewController
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController
import platform.UIKit.removeFromParentViewController

/** A film or channel in a kind the iPhone's own player reads, which can also go to a corner of the screen or a TV. */
internal class AppleFilm(address: String, heads: Map<String, String>, from: Long, private val says: Shown.Says) :
    Shown {
    private val main = Handler(Looper.getMainLooper())
    private val item =
        AVPlayerItem(
            asset =
                AVURLAsset(
                    NSURL.URLWithString(address) ?: NSURL.fileURLWithPath(address),
                    mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to heads),
                )
        )
    private val player = AVPlayer(playerItem = item)
    private val page =
        AVPlayerViewController().apply {
            showsPlaybackControls = false
            allowsPictureInPicturePlayback = true
            canStartPictureInPictureAutomaticallyFromInline = true
            view.backgroundColor = UIColor.blackColor
            view.userInteractionEnabled = false
        }
    private var gone = false
    private var ready = false
    private var known = false
    private var size = 0 to 0
    private var picked: TrackSelectionParameters? = null
    private val end =
        NSNotificationCenter.defaultCenter.addObserverForName(
            AVPlayerItemDidPlayToEndTimeNotification,
            item,
            NSOperationQueue.mainQueue,
        ) {
            if (!gone) says.ended()
        }

    init {
        page.player = player
        Phone.page.addChildViewController(page)
        page.didMoveToParentViewController(Phone.page)
        if (from > 0) seek(from)
        main.post(look())
    }

    override val view: UIView
        get() = page.view

    private fun ms(seconds: Double) = if (seconds.isNaN() || seconds.isInfinite()) 0L else (seconds * 1000).toLong()

    override val position: Long
        get() = ms(CMTimeGetSeconds(player.currentTime()))

    override val duration: Long
        get() = ms(CMTimeGetSeconds(item.duration))

    override val buffered: Long
        get() =
            (item.loadedTimeRanges.lastOrNull() as? NSValue)?.CMTimeRangeValue()?.useContents {
                ms((start.value.toDouble() / start.timescale) + (duration.value.toDouble() / duration.timescale))
            } ?: position

    override val pictures: Int
        get() = 0

    override var volume: Float
        get() = player.volume
        set(to) {
            player.volume = to.coerceIn(0f, 1f)
        }

    override var speed = 1f
        set(to) {
            field = to
            if (player.rate > 0) player.rate = to
        }

    override fun play() {
        player.play()
        if (speed != 1f) player.rate = speed
    }

    override fun pause() = player.pause()

    override fun seek(at: Long) {
        ready = false
        player.seekToTime(CMTimeMakeWithSeconds(at / 1000.0, 600))
    }

    private fun look(): Runnable =
        object : Runnable {
            override fun run() {
                if (gone) return
                hear()
                main.postDelayed(this, 250)
            }
        }

    private fun hear() {
        if (item.status == AVPlayerItemStatusFailed) {
            says.failed(item.error?.localizedDescription ?: "it can't be played")
            return
        }
        if (item.status != AVPlayerItemStatusReadyToPlay) return
        if (!known) {
            known = true
            says.known()
            says.firstPicture()
            ways()
            picked?.let { choose(it) }
        }
        val wide = item.presentationSize.useContents { width.toInt() to height.toInt() }
        if (wide != size && wide.first > 0) {
            size = wide
            says.size(wide.first, wide.second)
            ways()
        }
        val state = player.timeControlStatus
        if (state == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate) {
            if (ready) {
                ready = false
                says.waiting()
            }
        } else if (!ready) {
            ready = true
            says.ready()
            if (state == AVPlayerTimeControlStatusPlaying && speed != 1f) player.rate = speed
        }
    }

    private fun group(kind: String?): AVMediaSelectionGroup? = kind?.let {
        item.asset.mediaSelectionGroupForMediaCharacteristic(it)
    }

    private fun options(of: AVMediaSelectionGroup?) = of?.options?.filterIsInstance<AVMediaSelectionOption>().orEmpty()

    private fun ways() {
        val out = ArrayList<Pair<Format, Boolean>>()
        val picture =
            item.tracks.filterIsInstance<AVPlayerItemTrack>().firstOrNull {
                it.assetTrack?.mediaType == AVMediaTypeVideo
            }
        if (size.first > 0)
            out +=
                Format.Builder()
                    .setId("0")
                    .setSampleMimeType("video/avc")
                    .setWidth(size.first)
                    .setHeight(size.second)
                    .setFrameRate(picture?.currentVideoFrameRate ?: 0f)
                    .build() to true
        for ((kind, mime) in
            listOf(AVMediaCharacteristicAudible to "audio/mp4a-latm", AVMediaCharacteristicLegible to "text/vtt")) {
            val all = group(kind)
            val now = all?.let { item.currentMediaSelection.selectedMediaOptionInMediaSelectionGroup(it) }
            options(all).forEachIndexed { i, o ->
                out +=
                    Format.Builder()
                        .setId(i.toString())
                        .setLabel(o.displayName)
                        .setLanguage(tongue(o.extendedLanguageTag))
                        .setSampleMimeType(mime)
                        .setChannelCount(if (mime.startsWith("audio")) 2 else 0)
                        .build() to (o == now)
            }
        }
        says.ways(out)
    }

    override fun choose(what: TrackSelectionParameters) {
        picked = what
        if (!known) return
        fun over(kind: Int) =
            what.overrides.values
                .firstOrNull { it.type == kind }
                ?.let { it.mediaTrackGroup.getFormat(it.trackIndices.firstOrNull() ?: 0).id?.toIntOrNull() }
        group(AVMediaCharacteristicAudible)?.let { g ->
            val all = options(g)
            val want =
                over(C.TRACK_TYPE_AUDIO)?.let { all.getOrNull(it) }
                    ?: what.preferredAudioLanguages.firstNotNullOfOrNull { l ->
                        all.firstOrNull { tongue(it.extendedLanguageTag) == tongue(l) }
                    }
            if (want != null) item.selectMediaOption(want, g)
        }
        group(AVMediaCharacteristicLegible)?.let { g ->
            val all = options(g)
            val want =
                if (C.TRACK_TYPE_TEXT in what.disabledTrackTypes) null
                else
                    over(C.TRACK_TYPE_TEXT)?.let { all.getOrNull(it) }
                        ?: what.preferredTextLanguages.firstNotNullOfOrNull { l ->
                            all.firstOrNull { tongue(it.extendedLanguageTag) == tongue(l) }
                        }
            item.selectMediaOption(want, g)
        }
        main.postDelayed({ if (!gone) ways() }, 200)
    }

    override fun shape(to: Int) {
        page.videoGravity =
            when (to) {
                1 -> AVLayerVideoGravityResize
                2 -> AVLayerVideoGravityResizeAspectFill
                else -> AVLayerVideoGravityResizeAspect
            }
    }

    override fun later(sound: Long, words: Long) {}

    override fun words(address: String) {}

    override fun close() {
        if (gone) return
        gone = true
        main.removeCallbacksAndMessages(null)
        NSNotificationCenter.defaultCenter.removeObserver(end)
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
        page.view.removeFromSuperview()
        page.removeFromParentViewController()
        page.player = null
    }
}
