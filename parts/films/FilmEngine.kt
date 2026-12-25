// v2026.12.25
package kue.parts.films

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kue.parts.media.Engine
import kue.parts.media.Pictured
import kue.parts.media.Told
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth

/** How films look and sound, as chosen in the app's settings; taken up by the next one played. */
object FilmLook {
    /** VLC for everything, even what the iPhone's own player could show. */
    var alwaysVlc: () -> Boolean = { false }

    /** What VLC is started with: smoothing, night sound, how subtitles look. */
    var options: () -> List<String> = { emptyList() }

    /** Sound and words later than the picture, in millionths of a second; asked for as it plays. */
    var later: () -> Pair<Long, Long> = { 0L to 0L }

    /** How much louder than full: 1 is as it comes. Only VLC can go above it. */
    var louder: () -> Float = { 1f }
}

/** Plays films and channels: with the iPhone's own player when it can read them, and with VLC when it can't. */
class FilmEngine(private val way: DataSource.Way) : Engine, Pictured {
    override var told: Told? = null
    override var session = 0
    private val main = Handler(Looper.getMainLooper())
    private val box = UIView().apply { backgroundColor = UIColor.blackColor }
    private var one: Shown? = null
    private var bridged: String? = null
    private var item: MediaItem? = null
    private var wants = false
    private var picked: TrackSelectionParameters? = null
    private var shape = 0
    private var delays = 0L to 0L
    private var opened = 0

    override val view: UIView
        get() = box

    override var volume = 1f
        set(to) {
            field = to
            one?.volume = to * FilmLook.louder()
        }

    override var speed = 1f
        set(to) {
            field = to
            one?.speed = to
        }

    override val position: Long
        get() = one?.position ?: 0

    override val duration: Long
        get() = one?.duration ?: 0

    override val buffered: Long
        get() = one?.buffered ?: 0

    override val live: Boolean
        get() = one != null && duration <= 0

    override val pictures: Int
        get() = one?.pictures ?: 0

    override fun load(item: MediaItem, at: Long) {
        stop()
        this.item = item
        val uri = item.localConfiguration?.uri ?: Uri.EMPTY
        val apple = !FilmLook.alwaysVlc() && readable(uri, item.localConfiguration?.mimeType)
        open(apple || !VlcFilm.can(), at)
    }

    private fun open(apple: Boolean, at: Long) {
        val item = item ?: return
        val uri = item.localConfiguration?.uri ?: Uri.EMPTY
        val spec = way.turn(DataSpec(uri, way.headers))
        val number = ++opened
        AVAudioSession.sharedInstance().apply {
            setCategory(AVAudioSessionCategoryPlayback, null)
            setActive(true, null)
        }
        val says = Heard(number, apple, at)
        val made: Shown =
            if (apple) AppleFilm(spec.uri.toString(), spec.httpRequestHeaders, at, says)
            else {
                val own = way.made?.takeIf { bridges(uri) }
                val address =
                    if (own == null) spec.uri.toString()
                    else Bridge.open(uri, spec.httpRequestHeaders, own).also { bridged = it }
                val options = ArrayList<String>()
                spec.httpRequestHeaders.entries
                    .firstOrNull { it.key.equals("User-Agent", true) }
                    ?.let { options += ":http-user-agent=" + it.value }
                spec.httpRequestHeaders.entries
                    .firstOrNull { it.key.equals("Referer", true) }
                    ?.let { options += ":http-referrer=" + it.value }
                options += ":network-caching=" + if (own == null) 2000 else 1500
                options += ":http-reconnect"
                if (at > 0) options += ":start-time=" + at / 1000.0
                VlcFilm(address, options, FilmLook.options(), says)
            }
        one = made
        made.view?.let { v ->
            v.setFrame(box.bounds)
            v.setAutoresizingMask(UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight)
            box.addSubview(v)
        }
        made.shape(shape)
        made.volume = volume * FilmLook.louder()
        if (speed != 1f) made.speed = speed
        if (delays != 0L to 0L) made.later(delays.first, delays.second)
        picked?.let { made.choose(it) }
        for (s in item.localConfiguration?.subtitleConfigurations.orEmpty()) made.words(s.uri.toString())
        if (wants) made.play()
    }

    /** Whether the iPhone's own player reads this kind, by its name or by what it is said to be. */
    private fun readable(uri: Uri, mime: String?): Boolean {
        if (uri.scheme !in setOf("http", "https", "file")) return false
        val end = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()
        return end in OWN || mime in setOf("application/x-mpegURL", "application/vnd.apple.mpegurl", "video/mp4")
    }

    /** A list of pieces is asked for piece by piece by VLC itself; anything else can come through the app. */
    private fun bridges(uri: Uri): Boolean = !uri.lastPathSegment.orEmpty().lowercase().endsWith(".m3u8")

    override fun lineUp(next: MediaItem?) {}

    override fun play() {
        wants = true
        one?.play()
    }

    override fun pause() {
        wants = false
        one?.pause()
    }

    override fun seek(at: Long) {
        // The start of something live is now.
        if (live && at == 0L) return told?.ready() ?: Unit
        one?.seek(at)
    }

    override fun stop() {
        opened++
        one?.close()
        one = null
        bridged?.let { Bridge.close(it) }
        bridged = null
    }

    override fun close() {
        stop()
        box.removeFromSuperview()
        main.removeCallbacksAndMessages(null)
    }

    override fun choose(what: TrackSelectionParameters) {
        picked = what
        one?.choose(what)
    }

    override fun shape(to: Int) {
        shape = to
        one?.shape(to)
    }

    override fun later(sound: Long, words: Long) {
        delays = sound to words
        one?.later(sound, words)
    }

    private inner class Heard(private val number: Int, private val apple: Boolean, private val at: Long) : Shown.Says {
        private fun now(then: () -> Unit) {
            if (number == opened) then()
        }

        override fun ready() = now { told?.ready() }

        override fun waiting() = now { told?.waiting() }

        override fun ended() = now { told?.ended() }

        override fun known() = now { told?.known() }

        override fun firstPicture() = now { told?.firstPicture() }

        override fun size(width: Int, height: Int) = now { told?.size(VideoSize(width, height)) }

        override fun failed(why: String) = now {
            // What the iPhone's own player turns down, VLC is given to try.
            if (apple && VlcFilm.can()) {
                val from = maxOf(position, at)
                one?.close()
                open(false, from)
                return@now
            }
            val problem = Bridge.problem.takeIf { bridged != null }
            stop()
            told?.failed(
                PlaybackException(problem?.message ?: why, problem, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
            )
        }

        override fun ways(all: List<Pair<Format, Boolean>>) = now {
            told?.tracks(
                Tracks(
                    all.map { (f, on) ->
                        Tracks.Group(
                            TrackGroup(f.sampleMimeType.orEmpty().substringBefore('/') + f.id, f),
                            booleanArrayOf(on),
                        )
                    }
                )
            )
        }
    }

    private companion object {
        val OWN = setOf("m3u8", "mp4", "m4v", "mov", "m4a", "mp3", "aac")
    }
}
