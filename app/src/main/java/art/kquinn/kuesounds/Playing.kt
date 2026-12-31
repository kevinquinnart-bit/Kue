// v2026.12.31
package art.kquinn.kuesounds

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import kotlin.math.abs

/**
 * The screens' side of the player: what is playing, and the buttons. The music itself plays in [PlaybackService], which
 * carries on when the screens close.
 */
object Playing {
    private var controller: MediaController? = null

    var currentId by mutableStateOf("")
        private set

    /** What "plays" in the screen pictures made in each build (ScreensTest); never used by the app itself. */
    internal fun forPictures(id: String, title: String, artist: String, album: String, ms: Long, art: Uri?) {
        currentId = id
        this.title = title
        this.artist = artist
        this.album = album
        durationMs = ms
        artwork = art
        isPlaying = true
    }

    var title by mutableStateOf("")
        private set

    var artist by mutableStateOf("")
        private set

    var album by mutableStateOf("")
        private set

    var artwork by mutableStateOf<Uri?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    var buffering by mutableStateOf(false)
        private set

    var durationMs by mutableStateOf(0L)
        private set

    var shuffle by mutableStateOf(false)
        private set

    /**
     * KueSounds shuffles music itself, putting the songs in their shuffled order, and never turns on the player's own
     * shuffle. The player's own shuffle puts each added song at a random place in what plays (androidx media
     * ShuffleOrder.cloneAndInsert, line 117), so "Play next" played at random and Up next, shown in the order songs
     * were put in, never matched what played.
     */
    private var originalIds: List<String> = emptyList()

    /**
     * Songs put in by hand (Play next, Add to Up next): they play before the rest, in the order put in, and stay put
     * when shuffle changes.
     */
    private val addedIds = mutableSetOf<String>()

    /** How many songs put in by hand are still to play, for the number on the Up next button. */
    var addedWaiting by mutableStateOf(0)
        private set

    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set

    var problem by mutableStateOf("")
        private set

    var speed by mutableStateOf(1f)
        private set

    /** The sleep timer: when it stops the playing (0 for off), or at the end of this episode. */
    var sleepAt by mutableStateOf(0L)
        private set

    var sleepAtEnd by mutableStateOf(false)
        private set

    private val clock = Handler(Looper.getMainLooper())
    private val sleepCheck =
        object : Runnable {
            override fun run() {
                val c = controller
                if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                    c?.pause()
                    c?.volume = 1f
                    sleepAt = 0
                    return
                }
                // The last half minute fades away rather than stopping dead. How long the fade takes is set in Settings
                // › Playback (30 seconds to 10 minutes).
                if (sleepAt > 0 && c != null) {
                    val left = sleepAt - System.currentTimeMillis()
                    val fade = PlayPrefs.sleepFadeSec.coerceAtLeast(5) * 1000f
                    c.volume = if (left < fade) (left / fade).coerceIn(0.05f, 1f) else 1f
                }
                // The end of a chapter, episode or song is the player's own job (see endWatch): a look once a second
                // would stop early, and a sped-up book would jump past it into the next chapter.
                if (sleepAt > 0) clock.postDelayed(this, 1_000)
            }
        }

    /** A podcast episode is playing (rather than a song). */
    val isPodcast: Boolean
        get() = currentId.startsWith("pod:")

    /** A radio station is playing. */
    val isRadio: Boolean
        get() = currentId.startsWith("radio:")

    /** The playing station's kinds of music, for the Adaptive sound. */
    var radioTags = ""

    /** Plays a radio station, live. */
    fun playRadio(s: Radio.Station) {
        val c = controller ?: return
        radioTags = s.tags
        if (!Net.online(appContext)) {
            problem = "No internet, so the radio can't play."
            return
        }
        if (SpotifyLink.connected && !SpotifyLink.paused) SpotifyLink.toggle()
        c.shuffleModeEnabled = false
        relaxRepeat = -1
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.playbackParameters = PlaybackParameters.DEFAULT
        c.setMediaItem(
            MediaItem.Builder()
                .setMediaId("radio:" + s.id)
                .setUri(s.url)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(s.name)
                        .setArtist(s.tags.ifBlank { "Radio" })
                        .setStation(s.name)
                        .setArtworkUri(s.logo.takeIf { it.startsWith("http") }?.let { Uri.parse(it) })
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build()
                )
                .build()
        )
        c.prepare()
        c.play()
        Radio.counted(s)
        Radio.played(s)
    }

    /** Stops whatever KueSounds is playing (YouTube's player is about to start). */
    fun pause() {
        controller?.pause()
    }

    /** Whether anything is loaded to play. */
    val active: Boolean
        get() = currentId.isNotEmpty()

    private lateinit var appContext: Context

    @Volatile private var connecting = false

    fun connect(context: Context) {
        appContext = context.applicationContext
        if (controller != null || connecting) return
        connecting = true
        // Bound with the app's own context, not the screen's: the screen is made twice when KueSounds opens and the
        // first one goes, taking its service link with it; letting go of a link Android has already dropped would close
        // KueSounds.
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future =
            MediaController.Builder(appContext, token)
                // The player's link dropped (Android closed the player): connect again next time it's needed.
                .setListener(
                    object : MediaController.Listener {
                        override fun onDisconnected(c: MediaController) {
                            if (controller === c) controller = null
                        }
                    }
                )
                .buildAsync()
        future.addListener(
            {
                connecting = false
                // A link that fails is written in the report, so a player that won't start can be seen there.
                val c =
                    runCatching { future.get() }
                        .onFailure {
                            Scanner.note("player link failed: " + it.javaClass.simpleName + " " + (it.message ?: ""))
                        }
                        .getOrNull() ?: return@addListener
                controller = c
                c.addListener(
                    object : Player.Listener {
                        override fun onEvents(player: Player, events: Player.Events) = refresh(player)

                        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAtEnd)
                                sleepAtEnd = false
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            problem = "That song won't play."
                        }
                    }
                )
                refresh(c)
            },
            MoreExecutors.directExecutor(),
        )
    }

    private fun refresh(p: Player) {
        val item = p.currentMediaItem
        val before = currentId
        currentId = item?.mediaId.orEmpty()
        // Another episode has come on (Next, or picked from what is lined up): it is at the front of the queue now.
        if (currentId != before && isPodcast && onQueue) {
            val id = currentId.removePrefix("pod:")
            if (Podcasts.line().firstOrNull() != id && !Podcasts.isPlayed(id)) Podcasts.playFirst(id)
        }
        val m = p.mediaMetadata
        title = m.title?.toString().orEmpty()
        artist = m.artist?.toString().orEmpty()
        album = m.albumTitle?.toString().orEmpty()
        artwork = m.artworkUri
        isPlaying = p.isPlaying
        buffering = p.playbackState == Player.STATE_BUFFERING
        durationMs = p.duration.takeIf { it > 0 } ?: 0L
        // The player's own shuffle, if anything turned it on (a car, the notification), becomes KueSounds' own.
        if (p.shuffleModeEnabled) {
            p.shuffleModeEnabled = false
            if (!shuffle) (p as? MediaController)?.let { reorder(it, true) }
        }
        addedIds.remove(currentId)
        addedWaiting =
            if (p.currentMediaItemIndex < 0) 0
            else (p.currentMediaItemIndex + 1 until p.mediaItemCount).count { p.getMediaItemAt(it).mediaId in addedIds }
        repeat = p.repeatMode
        speed = p.playbackParameters.speed
        if (p.isPlaying) problem = ""
    }

    /**
     * The picture for what is playing: a song's cover as the library has it this moment, so one found or chosen after
     * the list was lined up shows straight away; otherwise the picture the episode, book or station came with.
     */
    val cover: Any?
        get() {
            val id = currentId
            return Scanner.data.tracks.firstOrNull { it.id == id }?.let { Scanner.coverOf(it) } ?: artwork
        }

    /** Where the song has got to, read when the screen asks. */
    fun positionMs(): Long = controller?.currentPosition ?: 0L

    fun item(t: Track): MediaItem {
        val art = Scanner.coverOf(t)
        // A song saved on the phone plays from there; the rest from the Drive.
        val local = Offline.fileFor(t)
        return MediaItem.Builder()
            .setMediaId(t.id)
            .setUri(local?.let { Uri.fromFile(it).toString() } ?: Drive.mediaUrl(t.id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title)
                    .setArtist(t.artist)
                    .setAlbumTitle(t.album)
                    .setAlbumArtist(t.albumArtist.ifBlank { null })
                    .setTrackNumber(t.trackNo.takeIf { it > 0 })
                    .setArtworkUri(art?.let { Uri.fromFile(it) })
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
    }

    /** Plays [list] from the song at [start], in order, or shuffled. */
    fun play(list: List<Track>, start: Int, shuffled: Boolean = false) {
        val c = controller ?: return
        if (list.isEmpty()) return
        // With no internet, only the songs saved on the phone can play: the rest are left out.
        if (!Net.online(appContext)) {
            val chosen = list.getOrNull(start)
            val onPhone = list.filter { it.id in Offline.saved }
            if (onPhone.isEmpty()) {
                problem = "No internet, and these songs aren't kept on this device."
                return
            }
            return play(onPhone, chosen?.let { onPhone.indexOf(it) }?.takeIf { it >= 0 } ?: 0, shuffled)
        }
        // Mobile data turned off for music (Settings › KueSounds › Playing): only songs saved on the phone, until
        // Wi-Fi.
        if (!PlayPrefs.mobileData && !Net.unmetered(appContext) && list.any { it.id !in Offline.saved }) {
            val chosen = list.getOrNull(start)
            val onPhone = list.filter { it.id in Offline.saved }
            if (onPhone.isEmpty()) {
                problem = "Mobile data is off for music in Settings, and these songs aren't kept on this device."
                return
            }
            return play(onPhone, chosen?.let { onPhone.indexOf(it) }?.takeIf { it >= 0 } ?: 0, shuffled)
        }
        // Sounds loop round; music goes back to how it was repeating before them.
        if (relaxRepeat >= 0) {
            c.repeatMode = relaxRepeat
            relaxRepeat = -1
        }
        // Shuffle stays as it was last left, when chosen in Settings. Shuffled here, in the list itself (see
        // originalIds).
        val on = shuffled || (PlayPrefs.rememberShuffle && PlayPrefs.lastShuffle)
        c.shuffleModeEnabled = false
        shuffle = on
        addedIds.clear()
        addedWaiting = 0
        originalIds = list.map { it.id }
        // Music always plays at its own speed: a podcast's faster speed stays with podcasts.
        c.playbackParameters = PlaybackParameters.DEFAULT
        val first = if (shuffled) list.indices.random() else start.coerceIn(0, list.size - 1)
        val order = if (on) listOf(list[first]) + list.filterIndexed { i, _ -> i != first }.shuffled() else list
        c.setMediaItems(order.map { item(it) }, if (on) 0 else first, 0L)
        c.prepare()
        c.play()
    }

    /**
     * Play next and Add to queue, one way for songs, episodes and books alike. [next]: straight after the one playing.
     * Otherwise after the others you added and before the rest of what is playing, the album, playlist or show.
     *
     * Songs, episodes and books are never mixed in one queue. Adding a different kind plays it now, and the queue it
     * takes over from is kept by name ("Music queue", "Podcast queue" or "Book queue") under the queue's saved queues,
     * to go back to. With nothing playing, or the radio or sounds (which never end), [playInstead] plays them now too.
     *
     * Gives what to tell the person when they were played now rather than lined up, or null when lined up.
     */
    private fun lineUp(items: List<MediaItem>, next: Boolean, playInstead: () -> Unit): String? {
        val c = controller ?: return null
        if (items.isEmpty()) return null
        val id = c.currentMediaItem?.mediaId.orEmpty()
        if (c.mediaItemCount == 0 || id.isEmpty() || id.startsWith("radio:") || id.startsWith("relax:")) {
            playInstead()
            return "Playing now."
        }
        val was = kindOf(id)
        if (was != kindOf(items.first().mediaId)) {
            // The podcast queue is always kept, so it needs no copy.
            if (was == "podcast" && onQueue) {
                playInstead()
                return "Playing now. Your podcasts are still in their Queue."
            }
            val name =
                when (was) {
                    "podcast" -> "Podcast queue"
                    "book" -> "Book queue"
                    else -> "Music queue"
                }
            val keep = queueForKeeping()
            if (keep.isNotEmpty()) Sync.keepQueue(name, keep)
            playInstead()
            return "Playing now. Songs, episodes and books don't share a queue, so the last one is kept as \"$name\" in Queue's saved queues."
        }
        var at = c.currentMediaItemIndex + 1
        if (!next) while (at < c.mediaItemCount && c.getMediaItemAt(at).mediaId in addedIds) at++
        addedIds += items.map { it.mediaId }
        c.addMediaItems(at.coerceAtMost(c.mediaItemCount), items)
        return null
    }

    /** Which kind of queue a line-up id belongs to: songs, podcast episodes or a book's chapters. */
    private fun kindOf(id: String): String =
        when {
            id.startsWith("pod:") -> "podcast"
            id.startsWith(Books.PREFIX) -> "book"
            else -> "song"
        }

    /** Puts songs straight after the one playing (Play next). See [lineUp] for what it gives. */
    fun playNext(list: List<Track>): String? = lineUp(list.map { item(it) }, true) { play(list, 0) }

    /** Puts songs in the queue, after the others you added (Add to queue). */
    fun addToQueue(list: List<Track>): String? = lineUp(list.map { item(it) }, false) { play(list, 0) }

    /**
     * The podcast queue is what is playing, so what comes on next is what is next in it. Not so for a playlist or a
     * clip.
     */
    private var onQueue = true

    /**
     * Puts episodes in the podcast queue, or with [next] at its front. What is playing carries on; a podcast playlist
     * that is playing has them after it too.
     */
    fun queueEpisodes(list: List<Podcasts.Episode>, next: Boolean = false) {
        Podcasts.addToQueue(list.map { it.id }, next)
        if (isPodcast && !onQueue) lineUp(list.map { episodeItem(it) }, next) {}
    }

    /** Plays [e] from where it was left, and the podcast queue after it. */
    fun playEpisode(e: Podcasts.Episode) {
        if (controller == null) return
        Podcasts.playFirst(e.id)
        playPodcasts()
    }

    /** Plays the podcast queue from its front. False when it is empty. */
    fun playPodcasts(): Boolean {
        val queued = Podcasts.queued()
        if (queued.isEmpty()) return false
        playEpisodes(queued, 0)
        onQueue = true
        return true
    }

    /** Lines up what is next in the podcast queue after the episode playing, when the queue has changed. */
    fun followQueue() {
        if (controller == null) return
        clock.post {
            val c = controller ?: return@post
            val now = c.currentMediaItem?.mediaId.orEmpty()
            if (!onQueue || !now.startsWith("pod:")) return@post
            val next = Podcasts.queued().filter { "pod:" + it.id != now }
            val from = c.currentMediaItemIndex + 1
            val lined = (from until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            if (lined == next.map { "pod:" + it.id }) return@post
            if (lined.isNotEmpty()) c.removeMediaItems(from, c.mediaItemCount)
            if (next.isNotEmpty()) c.addMediaItems(next.map { episodeItem(it) })
        }
    }

    /**
     * Shuffle turned on or off while playing: the songs still to come (after those put in by hand) are mixed up, or put
     * back in the list's own order from the song playing now. Nothing already played moves; the song playing carries
     * on.
     */
    private fun reorder(c: MediaController, on: Boolean) {
        shuffle = on
        PlayPrefs.lastShuffle = on
        val cur = c.currentMediaItemIndex
        val n = c.mediaItemCount
        if (cur < 0 || n - cur - 1 < 2) return
        val rest = (cur + 1 until n).map { c.getMediaItemAt(it) }
        val added = rest.takeWhile { it.mediaId in addedIds }.size
        val others = rest.drop(added)
        if (others.size < 2) return
        val reordered =
            if (on) others.shuffled()
            else {
                val pos = originalIds.withIndex().reversed().associate { it.value to it.index }
                val here = pos[c.currentMediaItem?.mediaId] ?: -1
                others.sortedBy { m ->
                    pos[m.mediaId]?.let { if (it > here) it - here else it + originalIds.size } ?: Int.MAX_VALUE
                }
            }
        if (reordered.map { it.mediaId } == others.map { it.mediaId }) return
        c.removeMediaItems(cur + 1 + added, n)
        c.addMediaItems(reordered)
    }

    /** A podcast episode to play: from the phone when saved there, otherwise from the show's own website. */
    fun episodeItem(e: Podcasts.Episode): MediaItem {
        val show = Podcasts.showOf(e)
        val local = Podcasts.fileFor(e)
        val art = e.art.ifEmpty { show?.art.orEmpty() }
        return MediaItem.Builder()
            .setMediaId("pod:" + e.id)
            .setUri(local?.let { Uri.fromFile(it).toString() } ?: e.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(e.title)
                    .setArtist(show?.title.orEmpty())
                    .setAlbumTitle(show?.title.orEmpty())
                    .setArtworkUri(art.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) })
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
    }

    /** Plays [list] (a playlist) from [start], each episode from where it was left, at the podcast speed. */
    fun playEpisodes(list: List<Podcasts.Episode>, start: Int) {
        val c = controller ?: return
        onQueue = false
        if (relaxRepeat >= 0) {
            c.repeatMode = relaxRepeat
            relaxRepeat = -1
        }
        if (list.isEmpty()) return
        val chosen = list[start.coerceIn(0, list.size - 1)]
        if (!Net.online(appContext) && Podcasts.fileFor(chosen) == null) {
            problem = "No internet, and this episode isn't kept on this device."
            return
        }
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        val at = if (Podcasts.isPlayed(chosen.id)) 0L else Podcasts.position(chosen.id)
        if (Podcasts.isPlayed(chosen.id)) Podcasts.setPlayed(chosen.id, false)
        c.setMediaItems(list.map { episodeItem(it) }, start.coerceIn(0, list.size - 1), at)
        c.playbackParameters = PlaybackParameters(Podcasts.speed())
        c.prepare()
        c.play()
    }

    /**
     * Plays a podcast clip: the episode from [startMs], paused at [endMs]. Where the episode had got to is put back
     * afterwards, so hearing a clip doesn't lose your place.
     */
    fun playClip(e: Podcasts.Episode, startMs: Long, endMs: Long) {
        val c = controller ?: return
        if (!Net.online(appContext) && Podcasts.fileFor(e) == null) {
            problem = "No internet, and this episode isn't kept on this device."
            return
        }
        val place = Podcasts.position(e.id)
        onQueue = false
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItems(listOf(episodeItem(e)), 0, startMs)
        c.playbackParameters = PlaybackParameters.DEFAULT
        c.prepare()
        c.play()
        clipEnd = endMs
        clipOf = "pod:" + e.id
        clipPlace = place
        clock.removeCallbacks(clipCheck)
        clock.postDelayed(clipCheck, 300)
    }

    private var clipEnd = 0L
    private var clipOf = ""
    private var clipPlace = 0L
    private val clipCheck =
        object : Runnable {
            override fun run() {
                val c = controller ?: return
                if (c.currentMediaItem?.mediaId != clipOf) {
                    clipOf = ""
                    return
                }
                if (c.currentPosition >= clipEnd) {
                    c.pause()
                    Podcasts.keepPosition(clipOf.removePrefix("pod:"), clipPlace, true)
                    clipOf = ""
                    return
                }
                clock.postDelayed(this, 200)
            }
        }

    /** Forward (or back, below 0) by [ms]. */
    fun skip(ms: Long) {
        val c = controller ?: return
        val to = (c.currentPosition + ms).coerceAtLeast(0L)
        c.seekTo(if (c.duration > 0) to.coerceAtMost(c.duration - 1_000) else to)
    }

    /** A song quicker or slower ([InStep], [Practise]), at its own pitch or [semitones] from it. Songs only. */
    fun tune(speed: Float, semitones: Float) {
        val c = controller ?: return
        if (isBook || isPodcast || isRelax || currentId.startsWith("radio:")) return
        c.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 2f), Practise.pitch(semitones))
    }

    /** The next podcast speed along: 0.8, 1, 1.2, 1.5, 1.75, 2, 2.5, 3, then round again. A book keeps its own. */
    fun nextSpeed() {
        val c = controller ?: return
        val speeds = Podcasts.SPEEDS.split(',').map { it.toFloat() }
        val at = speeds.indexOfFirst { abs(it - c.playbackParameters.speed) < 0.01f }
        val next = speeds[(at + 1) % speeds.size]
        c.setPlaybackSpeed(next)
        // A song's speed is for now only: the next list of songs starts at normal speed again, and podcasts keep
        // theirs.
        if (isBook) Books.setSpeed(bookId, next) else if (isPodcast) Podcasts.speed(next)
    }

    // Sleep, relaxing and focus sounds

    /** The repeat music had before a sound started looping; -1 when no sound has. */
    private var relaxRepeat = -1

    /** A sleep, relaxing or focus sound is playing. */
    val isRelax: Boolean
        get() = currentId.startsWith("relax:")

    /** Plays a sound's loop round and round, until stopped or the sleep timer ends it. */
    fun playRelax(file: File, key: String, name: String, below: String) {
        val c = controller ?: return
        if (!isRelax && relaxRepeat < 0) relaxRepeat = c.repeatMode
        c.shuffleModeEnabled = false
        c.playbackParameters = PlaybackParameters.DEFAULT
        c.volume = 1f
        c.setMediaItem(
            MediaItem.Builder()
                .setMediaId("relax:" + key)
                .setUri(Uri.fromFile(file))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(name)
                        .setArtist(below)
                        // A painted picture of the sound.
                        .setArtworkUri(
                            if (::appContext.isInitialized) RelaxArt.fileFor(appContext, key)?.let { Uri.fromFile(it) }
                            else null
                        )
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .build()
                )
                .build()
        )
        c.repeatMode = Player.REPEAT_MODE_ONE
        c.prepare()
        c.play()
    }

    /** Sets the sleep timer to [minutes] from now (0: off). */
    fun sleepIn(minutes: Int) {
        sleepStep = 0
        if (sleepAtEnd) {
            sleepAtEnd = false
            endWatch(false)
        }
        sleepAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        controller?.volume = 1f
        clock.removeCallbacks(sleepCheck)
        if (sleepAt > 0) clock.post(sleepCheck)
    }

    /** Brings the sound up from quiet over [seconds] (the wake-up music). */
    fun fadeIn(seconds: Int) {
        val c = controller ?: return
        val steps = (seconds * 4).coerceAtLeast(1)
        c.volume = 0.05f
        for (k in 1..steps) clock.postDelayed(
            { controller?.volume = (0.05f + 0.95f * k / steps).coerceAtMost(1f) },
            k * 250L,
        )
    }

    /** Runs [then] once KueSounds' player is connected (it connects a moment after the app starts). */
    fun whenReady(context: Context, then: () -> Unit) {
        connect(context)
        val start = System.currentTimeMillis()
        val check =
            object : Runnable {
                override fun run() {
                    if (controller != null) then()
                    else if (System.currentTimeMillis() - start < 15_000) clock.postDelayed(this, 200)
                }
            }
        clock.post(check)
    }

    // Audiobooks

    /** An audiobook is playing. */
    val isBook: Boolean
        get() = currentId.startsWith(Books.PREFIX)

    /** The book playing now ("" when none). Its items are "book:<book id>|<chapter>". */
    val bookId: String
        get() = if (isBook) currentId.removePrefix(Books.PREFIX).substringBeforeLast('|') else ""

    /** The chapter of the book playing now. */
    val bookPart: Int
        get() = if (isBook) currentId.substringAfterLast('|').toIntOrNull() ?: 0 else 0

    /** One chapter of a book, ready for the player: a file, or a stretch of one file with its chapters inside. */
    fun bookItem(b: Books.Book, i: Int): MediaItem {
        val p = b.parts[i]
        // The phone's copy when the book is downloaded, so it plays with no internet.
        val uri =
            Books.localPart(b, i)?.let { Uri.fromFile(it).toString() }
                ?: if (p.src.startsWith("drive:")) Drive.mediaUrl(p.src.removePrefix("drive:")) else p.src
        val cover = Books.coverOf(b)
        val art =
            when (cover) {
                is File -> Uri.fromFile(cover)
                is String -> Uri.parse(cover)
                else -> null
            }
        val builder =
            MediaItem.Builder()
                .setMediaId(Books.PREFIX + b.id + "|" + i)
                .setUri(uri)
                .setMediaMetadata(
                    // Under the name: the book's name when a chapter is playing; for a book in one piece, who reads it.
                    MediaMetadata.Builder()
                        .setTitle(if (b.parts.size > 1) p.title.ifEmpty { b.title } else b.title)
                        .setArtist(
                            if (b.parts.size > 1) b.title
                            else b.narrator?.takeIf { it.isNotBlank() }?.let { "Read by $it" } ?: "Audiobook"
                        )
                        .setAlbumTitle(b.author.ifEmpty { b.title })
                        .setArtworkUri(art)
                        .setIsPlayable(true)
                        .setIsBrowsable(false)
                        .setTrackNumber(i + 1)
                        .setTotalTrackCount(b.parts.size)
                        .build()
                )
        if (p.startMs >= 0 && b.parts.size > 1 && b.parts.all { it.src == p.src }) {
            builder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(p.startMs)
                    .apply { if (i < b.parts.size - 1) setEndPositionMs(p.startMs + p.ms) }
                    .build()
            )
        }
        return builder.build()
    }

    /** Plays a book from chapter [part] at [ms] in (where it was left when not said), at the book's own speed. */
    fun playBook(b: Books.Book, part: Int = -1, ms: Long = -1) {
        val c = controller ?: return
        if (b.parts.isEmpty()) return
        val left = Books.place(b.id)
        val startPart = (if (part >= 0) part else if (left.done) 0 else left.part).coerceIn(0, b.parts.size - 1)
        val startMs = if (ms >= 0) ms else if (part >= 0 || left.done) 0L else left.ms
        c.shuffleModeEnabled = false
        relaxRepeat = -1
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.playbackParameters = PlaybackParameters(left.speed)
        c.setMediaItems(b.parts.indices.map { bookItem(b, it) }, startPart, startMs)
        c.prepare()
        c.play()
        Books.keepListening(b.id, startPart, startMs)
    }

    /** Plays [b] from where it was left as soon as the player is there. One that is open already is carried on with. */
    fun listen(context: Context, b: Books.Book) =
        whenReady(context) {
            if (bookId != b.id) playBook(b) else if (!isPlaying) toggle()
        }

    /**
     * Lines a book up after what is playing: its chapters from the one it was left in to the end. Nothing playing: it
     * plays now.
     */
    fun addBook(b: Books.Book): String? {
        if (b.parts.isEmpty()) return null
        // In the queue like songs and episodes (Add to queue), from the chapter it was left at.
        val left = Books.place(b.id)
        val from = (if (left.done) 0 else left.part).coerceIn(0, b.parts.size - 1)
        return lineUp((from until b.parts.size).map { bookItem(b, it) }, false) { playBook(b) }
    }

    /** Jumps to chapter [part] of the book playing. */
    fun bookChapter(part: Int) {
        val c = controller ?: return
        if (part in 0 until c.mediaItemCount) {
            c.seekTo(part, 0L)
            c.play()
        }
    }

    /**
     * Tells the player to stop at the very end of what is playing, or not. Done by the player itself, so it stops
     * exactly at the end of the chapter, episode or song at any speed, and the next play carries on from the next one.
     */
    private fun endWatch(on: Boolean) {
        val c = controller ?: return
        val done =
            c.sendCustomCommand(
                SessionCommand(CarLibrary.SLEEP_END, Bundle.EMPTY),
                Bundle().apply { putBoolean("on", on) },
            )
        done.addListener(
            {
                val ok = runCatching {
                    done.get().resultCode == SessionResult.RESULT_SUCCESS
                }
                    .getOrDefault(false)
                if (!ok) {
                    Scanner.note("sleep at the end: the player didn't take it")
                    if (on) sleepAtEnd = false
                }
            },
            MoreExecutors.directExecutor(),
        )
    }

    /** The sleep timer, along: off, 15, 30, 45, 60 minutes (and your own length), the end of this episode, then off. */
    fun nextSleep() = stepSleep(false)

    /** The step the sleep timer was last set to, so each tap moves to the next one. */
    private var sleepStep = 0

    /**
     * Moves the sleep timer on one step: off, then each length in turn (90 minutes too for music, and your own length
     * from Settings › Playback where set), then the end of what is playing, then off again.
     */
    private fun stepSleep(music: Boolean) {
        val now = System.currentTimeMillis()
        val steps =
            (listOf(15, 30, 45, 60) +
                    (if (music) listOf(90) else emptyList()) +
                    listOfNotNull(PlayPrefs.ownSleepMin.takeIf { it > 0 }))
                .distinct()
                .sorted()
        when {
            sleepAtEnd -> {
                sleepAtEnd = false
                sleepAt = 0
                sleepStep = 0
            }
            sleepAt == 0L -> {
                sleepStep = steps.first()
                sleepAt = now + sleepStep * 60_000L
            }
            else -> {
                val next = steps.firstOrNull { it > sleepStep }
                if (next != null) {
                    sleepStep = next
                    sleepAt = now + next * 60_000L
                } else {
                    sleepAt = 0
                    sleepStep = 0
                    sleepAtEnd = true
                }
            }
        }
        controller?.volume = 1f
        clock.removeCallbacks(sleepCheck)
        if (sleepAt > 0) clock.post(sleepCheck)
        endWatch(sleepAtEnd)
    }

    /** What is lined up to play: each item's place, name and artist, and which one is playing (Up next). */
    data class Lined(
        val index: Int,
        val title: String,
        val artist: String,
        val now: Boolean,
        val id: String = "",
        val added: Boolean = false,
        val art: String = "",
    )

    /** The song playing and what plays after it, in the order it plays (what has played is left out). */
    fun queue(): List<Lined> {
        val c = controller ?: return emptyList()
        val cur = c.currentMediaItemIndex.coerceAtLeast(0)
        return (cur until c.mediaItemCount).map { i ->
            val m = c.getMediaItemAt(i).mediaMetadata
            val id = c.getMediaItemAt(i).mediaId
            Lined(
                i,
                m.title?.toString().orEmpty(),
                m.artist?.toString().orEmpty(),
                i == c.currentMediaItemIndex,
                id,
                i > c.currentMediaItemIndex && id in addedIds,
                m.artworkUri?.toString().orEmpty(),
            )
        }
    }

    /** Plays the item at [index] in the line-up from its start. */
    fun jumpTo(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0L)
            c.play()
        }
    }

    /** Takes an item out of the line-up (not the one playing). */
    fun removeAt(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount || index == c.currentMediaItemIndex) return
        val id = c.getMediaItemAt(index).mediaId
        c.removeMediaItem(index)
        if (isPodcast && onQueue) Podcasts.takeOffQueue(listOf(id.removePrefix("pod:")))
    }

    /**
     * The sleep timer for music, along: off, 15, 30, 45, 60, 90 minutes (and your own), the end of this song, then off.
     */
    fun nextMusicSleep() = stepSleep(true)

    /**
     * Puts the queue kept as [name] in to play: songs, episodes and book chapters, in its order. Ones no longer here (a
     * song gone from the Drive, an episode gone from its feed) are left out. False when none are left.
     */
    fun playQueue(name: String): Boolean {
        val c = controller ?: return false
        val byId = Scanner.data.tracks.associateBy { it.id }
        val items =
            Sync.queueIds(name).mapNotNull { id ->
                when {
                    id.startsWith("pod:") -> Podcasts.find(id.removePrefix("pod:"))?.let { episodeItem(it) }
                    id.startsWith(Books.PREFIX) -> {
                        val b = Books.get(id.removePrefix(Books.PREFIX).substringBeforeLast('|'))
                        val part = id.substringAfterLast('|').toIntOrNull() ?: 0
                        if (b != null && part in b.parts.indices) bookItem(b, part) else null
                    }
                    else -> byId[id]?.let { item(it) }
                }
            }
        if (items.isEmpty()) return false
        onQueue = false
        if (relaxRepeat >= 0) {
            c.repeatMode = relaxRepeat
            relaxRepeat = -1
        }
        c.shuffleModeEnabled = false
        shuffle = false
        addedIds.clear()
        c.setMediaItems(items, 0, 0L)
        c.prepare()
        c.play()
        return true
    }

    /**
     * Plays a playlist from the one at [start], a place in its [ids]. Playlists hold songs only, so any episode put in
     * one before then is left out, as are songs no longer here.
     */
    fun playIds(ids: List<String>, start: Int, shuffled: Boolean = false) {
        val byId = Scanner.data.tracks.associateBy { it.id }
        val tracks = ids.mapNotNull { byId[it] }
        val chosen = ids.getOrNull(start)?.let { byId[it] }
        play(tracks, chosen?.let { tracks.indexOf(it) }?.takeIf { it >= 0 } ?: 0, shuffled)
    }

    /** Everything lined up, from the one playing on, for keeping as a named queue (radio and sounds left out). */
    fun queueForKeeping(): List<String> {
        val c = controller ?: return emptyList()
        val from = c.currentMediaItemIndex.coerceAtLeast(0)
        return (from until c.mediaItemCount)
            .map { c.getMediaItemAt(it).mediaId }
            .filter { id -> !id.startsWith("radio:") && !id.startsWith("relax") }
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() {
        controller?.seekToNext()
    }

    /** Back to the start of the song, or to the song before when it has only just begun. */
    fun previous() {
        controller?.seekToPrevious()
    }

    /** Whether there is a song after (or before) this one to swipe to. */
    val hasNext: Boolean
        get() = controller?.hasNextMediaItem() == true

    val hasPrevious: Boolean
        get() = controller?.hasPreviousMediaItem() == true

    /** The song before, always: a swipe back means that song, not this one from its start. */
    fun previousSong() {
        controller?.seekToPreviousMediaItem()
    }

    /** Takes deleted songs out of what is lined up; when one of them is playing, the next song comes on. */
    fun dropSongs(ids: Set<String>) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId in ids) c.removeMediaItem(i)
        originalIds = originalIds.filter { it !in ids }
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun flipShuffle() {
        controller?.let { reorder(it, !shuffle) }
    }

    /** Moves an item in the line-up from [from] to [to] (Up next, dragged). */
    fun move(from: Int, to: Int) {
        val c = controller ?: return
        if (from !in 0 until c.mediaItemCount || to !in 0 until c.mediaItemCount || from == to) return
        c.moveMediaItem(from, to)
        if (isPodcast && onQueue)
            Podcasts.ownOrder(
                (c.currentMediaItemIndex.coerceAtLeast(0) until c.mediaItemCount).map {
                    c.getMediaItemAt(it).mediaId.removePrefix("pod:")
                }
            )
    }

    /** Stops and clears everything: the mini player goes. */
    fun stopAll() {
        controller?.let {
            it.stop()
            it.clearMediaItems()
        }
    }

    /** Clears the line-up, keeping only the song playing now. */
    fun clearQueue() {
        val c = controller ?: return
        val now = c.currentMediaItemIndex
        if (now < 0) return
        val rest = (now + 1 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId.removePrefix("pod:") }
        if (rest.isNotEmpty()) c.removeMediaItems(now + 1, c.mediaItemCount)
        if (now > 0) c.removeMediaItems(0, now)
        if (isPodcast && onQueue) Podcasts.takeOffQueue(rest)
    }

    /** The songs lined up, in order, by their ids (for Save as a playlist). */
    fun queueIds(): List<String> {
        val c = controller ?: return emptyList()
        return (0 until c.mediaItemCount)
            .map { c.getMediaItemAt(it).mediaId }
            .filter { id -> !id.startsWith("pod:") && !id.startsWith("radio:") }
    }

    /** Plays [list] from the start, round and round (the Jukebox's repeat button). */
    fun playOnRepeat(list: List<Track>) {
        play(list, 0)
        controller?.repeatMode = Player.REPEAT_MODE_ALL
    }

    /** Repeat off (the Jukebox's repeat button, tapped while on). */
    fun repeatOff() {
        controller?.repeatMode = Player.REPEAT_MODE_OFF
    }

    /** Off, then the whole list again and again, then this one song again and again. */
    fun nextRepeat() {
        val c = controller ?: return
        c.repeatMode =
            when (c.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
    }
}
