// v2026.12.30
package art.kquinn.kueapp

import android.content.Context
import kue.base.Phone
import kue.base.toNSData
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
import platform.MediaPlayer.MPMediaItemArtwork
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommand
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.UIKit.UIImage

/** A book being read aloud, on the lock screen and to the buttons on headphones; it goes on with the screen off. */
object ReadingService {
    private var set = false
    private var shown = ""
    private var picture: MPMediaItemArtwork? = null
    /** It was reading when a call or an alarm took the sound. */
    private var held = false

    fun start(@Suppress("UNUSED_PARAMETER") context: Context) {
        Voice.onChange = ::refresh
        if (!set) listen()
        set = true
        refresh()
    }

    private fun listen() {
        val centre = MPRemoteCommandCenter.sharedCommandCenter()
        fun on(command: MPRemoteCommand, does: () -> Unit) {
            command.addTargetWithHandler {
                Phone.onMain { does() }
                MPRemoteCommandHandlerStatusSuccess
            }
        }
        on(centre.playCommand) { Voice.resume() }
        on(centre.pauseCommand) { Voice.pause() }
        on(centre.togglePlayPauseCommand) { Voice.toggle() }
        on(centre.stopCommand) { Voice.stop() }
        on(centre.nextTrackCommand) { Voice.step(1) }
        on(centre.previousTrackCommand) { Voice.step(-1) }
        val all = NSNotificationCenter.defaultCenter
        val main = NSOperationQueue.mainQueue
        all.addObserverForName(AVAudioSessionInterruptionNotification, null, main) { n -> n?.let(::broken) }
        // Headphones pulled out: it stops rather than read to the room.
        all.addObserverForName(AVAudioSessionRouteChangeNotification, null, main) { n ->
            val gone = AVAudioSessionRouteChangeReasonOldDeviceUnavailable.toLong()
            if (n != null && number(n, AVAudioSessionRouteChangeReasonKey) == gone) Voice.pause()
        }
    }

    private fun number(n: NSNotification, key: String?): Long = (n.userInfo?.get(key) as? NSNumber)?.longLongValue ?: -1

    private fun broken(n: NSNotification) {
        if (number(n, AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan.toLong()) {
            held = Voice.speaking && !Voice.paused
            Voice.pause()
            return
        }
        val option = number(n, AVAudioSessionInterruptionOptionKey).coerceAtLeast(0)
        if (held && option and AVAudioSessionInterruptionOptionShouldResume.toLong() != 0L) Voice.resume()
        held = false
    }

    private fun refresh() {
        val info = MPNowPlayingInfoCenter.defaultCenter()
        val from = Voice.source
        if (!Voice.speaking || from == null) {
            info.nowPlayingInfo = null
            shown = ""
            return
        }
        if (Voice.bookId != shown) {
            shown = Voice.bookId
            picture =
                Shelf.coverFile(Voice.bookId)
                    .takeIf { it.exists() }
                    ?.let { UIImage.imageWithData(it.readBytes().toNSData()) }
                    ?.let { image -> MPMediaItemArtwork(image.size) { image } }
        }
        val all = HashMap<Any?, Any?>()
        all[MPMediaItemPropertyTitle] = from.title
        all[MPMediaItemPropertyArtist] = from.author.ifBlank { from.part }
        all[MPMediaItemPropertyAlbumTitle] = from.part
        all[MPNowPlayingInfoPropertyPlaybackRate] = if (Voice.paused) 0.0 else Voice.rate.toDouble()
        picture?.let { all[MPMediaItemPropertyArtwork] = it }
        info.nowPlayingInfo = all
    }
}
