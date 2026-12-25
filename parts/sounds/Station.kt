// v2026.12.25
package kue.parts.sounds

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.lang.Runnable
import kue.base.Phone
import kue.parts.media.Told
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.setActive
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemMetadataOutput
import platform.AVFoundation.AVPlayerItemMetadataOutputPushDelegateProtocol
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemTrack
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVTimedMetadataGroup
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addOutput
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.stringValue
import platform.AVFoundation.timeControlStatus
import platform.AVFoundation.volume
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSURL
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

/** A radio station, played as it comes, with what it says it is playing. */
internal class Station(private val item: MediaItem, way: DataSource.Way, private val told: () -> Told?) {
    private val main = Handler(Looper.getMainLooper())
    private val player: AVPlayer
    private val heard = Heard()
    private var ready = false
    private var gone = false

    init {
        val spec = way.turn(DataSpec(item.localConfiguration?.uri ?: Uri.EMPTY, way.headers))
        val asset =
            AVURLAsset(
                NSURL.URLWithString(spec.uri.toString())!!,
                mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to spec.httpRequestHeaders),
            )
        val thing = AVPlayerItem(asset)
        val names = AVPlayerItemMetadataOutput(null)
        names.setDelegate(heard, dispatch_get_main_queue())
        thing.addOutput(names)
        player = AVPlayer(thing)
        main.post(look())
    }

    var volume: Float
        get() = player.volume
        set(to) {
            player.volume = to
        }

    var speed = 1f

    val position: Long
        get() = (CMTimeGetSeconds(player.currentTime()) * 1000).let { if (it.isNaN()) 0 else it.toLong() }

    val duration = 0L

    fun play() {
        AVAudioSession.sharedInstance().setActive(true, null)
        player.play()
    }

    fun pause() = player.pause()

    /** A station can't be moved about in: it carries on from now. */
    fun seek(at: Long) {
        told()?.ready()
    }

    fun close() {
        gone = true
        main.removeCallbacksAndMessages(null)
        player.pause()
        player.replaceCurrentItemWithPlayerItem(null)
    }

    private fun look(): Runnable =
        object : Runnable {
            override fun run() {
                if (gone) return
                val at = player.currentItem
                if (at?.status == AVPlayerItemStatusFailed) {
                    gone = true
                    val why = at.error?.localizedDescription ?: "the station can't be played"
                    told()
                        ?.failed(
                            PlaybackException(why, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
                        )
                    return
                }
                val on = player.timeControlStatus == AVPlayerTimeControlStatusPlaying
                if (on != ready) {
                    ready = on
                    if (on) told()?.ready() else if (player.rate > 0) told()?.waiting()
                }
                main.postDelayed(this, 300)
            }
        }

    /** "Artist - Song", as most stations send it. */
    private fun named(text: String) {
        val m = item.mediaMetadata.buildUpon()
        val song = text.trim()
        if (song.isEmpty()) return
        told()?.named(m.setTitle(song).build())
    }

    private inner class Heard : NSObject(), AVPlayerItemMetadataOutputPushDelegateProtocol {
        override fun metadataOutput(
            output: AVPlayerItemMetadataOutput,
            didOutputTimedMetadataGroups: List<*>,
            fromPlayerItemTrack: AVPlayerItemTrack?,
        ) {
            val all = didOutputTimedMetadataGroups.filterIsInstance<AVTimedMetadataGroup>().flatMap { it.items }
            val name = all.filterIsInstance<AVMetadataItem>().firstNotNullOfOrNull { it.stringValue } ?: return
            Phone.onMain { if (!gone) named(name) }
        }
    }
}
