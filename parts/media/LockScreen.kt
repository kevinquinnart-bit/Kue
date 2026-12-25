// v2026.12.25
package kue.parts.media

import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import java.io.File
import java.io.FileInputStream
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kue.base.Phone
import kue.base.toNSData
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionOptionKey
import platform.AVFAudio.AVAudioSessionInterruptionOptionShouldResume
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.MediaPlayer.MPChangePlaybackPositionCommandEvent
import platform.MediaPlayer.MPMediaItemArtwork
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyIsLiveStream
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommand
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandEvent
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.UIKit.UIImage
import platform.darwin.NSObjectProtocol

/**
 * What is playing on the lock screen and in Control Centre, with its buttons, and the headphones' and the car's own.
 * Another app taking the sound, a call, or headphones pulled out pause it, as everywhere on an iPhone.
 */
class LockScreen(private val player: Player) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val centre = MPRemoteCommandCenter.sharedCommandCenter()
    private val info = MPNowPlayingInfoCenter.defaultCenter()
    private val watches = ArrayList<NSObjectProtocol>()
    private val taken = ArrayList<Pair<MPRemoteCommand, Any>>()
    private var pictureOf: Any? = null
    private var picture: MPMediaItemArtwork? = null
    private var fetching: Job? = null

    private val told =
        object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = show()
        }

    init {
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, null)
        player.addListener(told)
        on(centre.playCommand) { player.play() }
        on(centre.pauseCommand) { player.pause() }
        on(centre.stopCommand) { player.pause() }
        on(centre.togglePlayPauseCommand) { if (player.isPlaying) player.pause() else player.play() }
        on(centre.nextTrackCommand) { player.seekToNext() }
        on(centre.previousTrackCommand) { player.seekToPrevious() }
        centre.skipForwardCommand.preferredIntervals = listOf(30)
        centre.skipBackwardCommand.preferredIntervals = listOf(15)
        on(centre.skipForwardCommand) { player.seekTo(player.currentPosition + 30_000) }
        on(centre.skipBackwardCommand) { player.seekTo((player.currentPosition - 15_000).coerceAtLeast(0)) }
        on(centre.changePlaybackPositionCommand) { e ->
            (e as? MPChangePlaybackPositionCommandEvent)?.let { player.seekTo((it.positionTime * 1000).toLong()) }
        }
        val all = NSNotificationCenter.defaultCenter
        val main = NSOperationQueue.mainQueue
        watches += all.addObserverForName(AVAudioSessionInterruptionNotification, null, main) { it?.let(::broken) }
        watches += all.addObserverForName(AVAudioSessionRouteChangeNotification, null, main) { it?.let(::moved) }
    }

    private fun on(command: MPRemoteCommand, does: (MPRemoteCommandEvent?) -> Unit) {
        val by = command.addTargetWithHandler { e ->
            Phone.onMain { does(e) }
            MPRemoteCommandHandlerStatusSuccess
        }
        by?.let { taken += command to it }
    }

    private fun number(n: NSNotification, key: String?): Long = (n.userInfo?.get(key) as? NSNumber)?.longLongValue ?: -1

    private var held = false

    /** A call, an alarm or another app has taken the sound, or given it back. */
    private fun broken(n: NSNotification) {
        val lined = player as? LinedPlayer
        if (number(n, AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan.toLong()) {
            held = player.playWhenReady
            lined?.hold(true)
        } else {
            val again =
                number(n, AVAudioSessionInterruptionOptionKey) and
                    AVAudioSessionInterruptionOptionShouldResume.toLong() != 0L
            if (held && !again) lined?.ready(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
            lined?.hold(false)
            held = false
        }
    }

    private fun moved(n: NSNotification) {
        if (
            number(n, AVAudioSessionRouteChangeReasonKey) !=
                AVAudioSessionRouteChangeReasonOldDeviceUnavailable.toLong()
        )
            return
        (player as? LinedPlayer)?.ready(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            ?: player.pause()
    }

    /** Speech is skipped through; music goes on to the next. */
    private fun speech(m: MediaMetadata): Boolean =
        m.mediaType == MediaMetadata.MEDIA_TYPE_AUDIO_BOOK ||
            m.mediaType == MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER ||
            m.mediaType == MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE ||
            player.currentMediaItem?.mediaId?.startsWith("pod:") == true

    private fun show() {
        val m = player.mediaMetadata
        if (player.currentMediaItem == null || player.playbackState == Player.STATE_IDLE && !player.playWhenReady) {
            info.nowPlayingInfo = null
            return
        }
        val talk = speech(m)
        centre.skipForwardCommand.enabled = talk
        centre.skipBackwardCommand.enabled = talk
        centre.nextTrackCommand.enabled = !talk && player.hasNextMediaItem()
        centre.previousTrackCommand.enabled = !talk && !player.isCurrentMediaItemLive
        centre.changePlaybackPositionCommand.enabled = player.isCurrentMediaItemSeekable
        fetch(m)
        val all = HashMap<Any?, Any?>()
        all[MPMediaItemPropertyTitle] = m.title?.toString().orEmpty()
        all[MPMediaItemPropertyArtist] = m.artist?.toString().orEmpty()
        m.albumTitle?.let { all[MPMediaItemPropertyAlbumTitle] = it.toString() }
        if (player.duration > 0) all[MPMediaItemPropertyPlaybackDuration] = player.duration / 1000.0
        all[MPNowPlayingInfoPropertyElapsedPlaybackTime] = player.currentPosition / 1000.0
        all[MPNowPlayingInfoPropertyPlaybackRate] =
            if (player.isPlaying) player.playbackParameters.speed.toDouble() else 0.0
        all[MPNowPlayingInfoPropertyIsLiveStream] = player.isCurrentMediaItemLive
        picture?.let { all[MPMediaItemPropertyArtwork] = it }
        info.nowPlayingInfo = all
    }

    private fun fetch(m: MediaMetadata) {
        val from: Any? = m.artworkUri ?: m.artworkData
        if (from == pictureOf) return
        pictureOf = from
        picture = null
        fetching?.cancel()
        from ?: return
        fetching =
            scope.launch(Dispatchers.IO) {
                val bytes =
                    runCatching { if (from is ByteArray) from else read(from as Uri) }.getOrNull() ?: return@launch
                val image = UIImage.imageWithData(bytes.toNSData()) ?: return@launch
                val size = image.size
                val made = MPMediaItemArtwork(size) { image }
                launch(Dispatchers.Main) {
                    if (pictureOf != from) return@launch
                    picture = made
                    show()
                }
            }
    }

    private fun read(at: Uri): ByteArray? =
        when (at.scheme) {
            "http",
            "https" -> URL(at.toString()).openStream().use { it.readAllBytes() }
            "file",
            null -> FileInputStream(File(at.path.orEmpty())).use { it.readAllBytes() }
            else -> Phone.app.contentResolver.openInputStream(at)?.use { it.readAllBytes() }
        }

    fun close() {
        player.removeListener(told)
        for (w in watches) NSNotificationCenter.defaultCenter.removeObserver(w)
        watches.clear()
        for ((c, by) in taken) c.removeTarget(by)
        taken.clear()
        scope.cancel()
        info.nowPlayingInfo = null
    }
}
