// v2026.12.25
package androidx.media3.exoplayer

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kue.base.Films
import kue.base.Phone
import kue.base.Picked
import kue.base.copyTo
import kue.base.nowMillis
import kue.base.outputStream
import kue.parts.aloud
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSURL

/** Plays one thing at a time with the iPhone's own player. */
class ExoPlayer private constructor() {
    class Builder(context: Context) {
        fun build(): ExoPlayer = ExoPlayer()
    }

    val self = AVPlayer()
    private val scope = MainScope()
    private var getting: Job? = null
    private var lent: File? = null
    private var item: MediaItem? = null

    var playWhenReady = false
        set(on) {
            field = on
            if (on) {
                aloud()
                self.play()
            } else self.pause()
        }

    val isPlaying: Boolean
        get() = self.rate > 0f

    val currentPosition: Long
        get() = (CMTimeGetSeconds(self.currentTime()) * 1000).toLong()

    val duration: Long
        get() =
            self.currentItem?.duration?.let { CMTimeGetSeconds(it) }?.takeIf { it > 0 }?.let { (it * 1000).toLong() }
                ?: 0

    fun setMediaItem(to: MediaItem) {
        item = to
    }

    fun prepare() {
        val uri = item?.uri ?: return
        getting?.cancel()
        if (Films.way?.invoke(uri) { got -> Phone.onMain { if (got != null && item?.uri == uri) show(got) } } == true)
            return
        getting = scope.launch {
            val url = withContext(Dispatchers.IO) { address(uri) } ?: return@launch
            show(AVPlayerItem(uRL = url))
        }
    }

    private fun show(what: AVPlayerItem) {
        self.replaceCurrentItemWithPlayerItem(what)
        if (playWhenReady) self.play()
    }

    /** One of the phone's own videos is lent as a file while it plays. */
    private fun address(uri: Uri): NSURL? {
        if (uri.scheme != "content") return Picked.url(uri)
        val f = File(Phone.app.cacheDir, "play-" + nowMillis() + ".mov")
        ContentResolver.phone.openInputStream(uri)?.use { from -> f.outputStream().use { from.copyTo(it) } }
            ?: return null
        lent = f
        return NSURL.fileURLWithPath(f.path)
    }

    fun play() {
        playWhenReady = true
    }

    fun pause() {
        playWhenReady = false
    }

    fun seekTo(at: Long) = self.seekToTime(CMTimeMakeWithSeconds(at / 1000.0, 600))

    fun release() {
        getting?.cancel()
        item = null
        self.pause()
        self.replaceCurrentItemWithPlayerItem(null)
        lent?.delete()
        lent = null
    }
}
