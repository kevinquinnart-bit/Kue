// v2026.12.31
package art.kquinn.kuesounds

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataRenderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import java.io.File
import java.util.Collections
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The player itself. It runs on its own, so music carries on with the screen off or another app open, shows on the lock
 * screen and in the pull-down, answers headphone and car buttons, and pauses when headphones are pulled out. Each song
 * plays straight from the Drive with the current sign-in.
 */
class PlaybackService : MediaLibraryService() {
    companion object {
        /** The phone's own player, for "sleep at the end of this" (CarLibrary's SLEEP_END); null when closed. */
        @Volatile var local: ExoPlayer? = null
    }

    private var session: MediaLibraryService.MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var retried = ""

    override fun onCreate() {
        super.onCreate()
        Google.init(this)
        Dav.init(this)
        Dbx.init(this)
        Odr.init(this)
        Sources.init(this)
        Scanner.init(this)
        Offline.init(this)
        Podcasts.init(this)
        PlayPrefs.init(this)
        Smart.init(this)
        Beat.init(this)
        Phones.init(this)
        Listens.init(this)
        Books.init(this)
        Stats.init(this)
        // The car can start KueSounds' player with the app closed: the playlists and favourites are read in here too.
        runCatching { Sync.init(this) }
        val upstream = OkHttpDataSource.Factory(Drive.http)
        // Every request for a song carries the current Drive pass, fetched fresh when the old one has run out.
        // Only requests to Google's Drive: a podcast comes from its own website, which must never see the pass.
        val withPass =
            ResolvingDataSource.Factory(upstream) { spec ->
                // A file in a Dropbox account: its short-lived link, fetched here (off the main thread) when it plays.
                if (spec.uri.host == Odr.PLAY_HOST)
                    return@Factory spec.withUri(Uri.parse(Odr.linkFor("odr:" + spec.uri.lastPathSegment.orEmpty())))
                if (spec.uri.host == Dbx.PLAY_HOST)
                    return@Factory spec.withUri(Uri.parse(Dbx.linkFor("dbx:" + spec.uri.lastPathSegment.orEmpty())))
                // A file in a WebDAV account: that account's name and password.
                Dav.signInFor(spec.uri.toString())?.let {
                    return@Factory spec.withAdditionalHeaders(mapOf("Authorization" to it))
                }
                if (spec.uri.host?.endsWith("googleapis.com") != true) return@Factory spec
                // The file's own account's pass: a book in another Google account is read with that account's.
                val fileId = spec.uri.pathSegments.lastOrNull().orEmpty()
                val token = Google.tokenForBlocking(fileId).orEmpty()
                spec.withAdditionalHeaders(mapOf("Authorization" to "Bearer $token"))
            }
        // The sound goes through Sing along on its way out, so the singer can be turned down.
        val sink =
            DefaultAudioSink.Builder(this)
                .setAudioProcessors(arrayOf<AudioProcessor>(SingAlong, tone, FineVolume))
                .build()
        val renderers = RenderersFactory { handler, _, audioListener, _, metadataOutput ->
            arrayOf(
                MediaCodecAudioRenderer(
                    this,
                    MediaCodecSelector.DEFAULT,
                    handler,
                    audioListener,
                    sink,
                ),
                // Radio stations' "now playing" titles.
                MetadataRenderer(metadataOutput, handler.looper),
            )
        }
        // Songs saved on the phone are read from there; the rest come from the Drive with the pass.
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, keptAsPlayed(withPass)))
        val player =
            ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(sources)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
        // Gapless: the next song is fetched and readied while this one plays, so it starts the moment this one ends
        // even when it comes from the Drive.
        runCatching { player.preloadConfiguration = ExoPlayer.PreloadConfiguration(30_000_000L) }
        local = player
        player.addListener(
            object : Player.Listener {
                // Sleep at the end of a chapter, episode or song: the player stopped right at the end, so the next play
                // carries on into the next one instead of stopping again. A podcast or book played again after a pause
                // of half a minute or more goes back a little first, so the thread is picked up (Settings › Library and
                // playback, 10 seconds unless changed).
                private var pausedAt = 0L

                // The home-screen widget follows what is playing.
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    runCatching {
                        KueWidget.show(
                            this@PlaybackService,
                            player.mediaMetadata.title?.toString().orEmpty(),
                            player.mediaMetadata.artist?.toString().orEmpty(),
                            isPlaying,
                        )
                    }
                }

                // The Up next widget: the next three in the line-up, in the order they will play.
                fun queueWidget() = runCatching {
                    val names = ArrayList<String>()
                    var i = player.currentMediaItemIndex
                    val tl = player.currentTimeline
                    while (names.size < 3 && !tl.isEmpty) {
                        i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                        if (i == C.INDEX_UNSET) break
                        val m = player.getMediaItemAt(i).mediaMetadata
                        names +=
                            listOfNotNull(m.title?.toString(), m.artist?.toString()?.takeIf { it.isNotBlank() })
                                .joinToString(" · ")
                    }
                    KueWidgets.showQueue(this@PlaybackService, names)
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    queueWidget()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    queueWidget()
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    queueWidget()
                }

                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    runCatching {
                        KueWidget.show(
                            this@PlaybackService,
                            mediaMetadata.title?.toString().orEmpty(),
                            mediaMetadata.artist?.toString().orEmpty(),
                            player.isPlaying,
                        )
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                        player.pauseAtEndOfMediaItems = false
                        Scanner.note("sleep: stopped at the end of " + (player.mediaMetadata.title ?: "it"))
                    }
                    if (!playWhenReady) {
                        pausedAt = System.currentTimeMillis()
                        return
                    }
                    val away = if (pausedAt > 0) System.currentTimeMillis() - pausedAt else 0L
                    pausedAt = 0L
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    val back = PlayPrefs.rewindSec * 1000L
                    if (back > 0 && away >= 30_000 && (id.startsWith("pod:") || id.startsWith(Books.PREFIX))) {
                        player.seekTo((player.currentPosition - back).coerceAtLeast(0L))
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val cause = error.cause
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    // The pass ran out: drop it and try the same song once more with a fresh one.
                    if (
                        cause is HttpDataSource.InvalidResponseCodeException &&
                            cause.responseCode == 401 &&
                            retried != id
                    ) {
                        retried = id
                        val at = player.currentPosition
                        scope.launch {
                            withContext(Dispatchers.IO) { Google.forget() }
                            player.seekTo(at)
                            player.prepare()
                            player.play()
                        }
                        return
                    }
                    // A song that won't play is skipped for the next one.
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
                }
            }
        )
        listenToPodcasts(player)
        listenToBooks(player)
        listenForSound(player)
        listenForCovers(player)
        listenForPlaces(player)
        listenForHeadphones(player)
        listenForCrossfade(player, sources)
        // Settings › KueSounds › Playing: pausing for other apps, even loudness.
        val prefsApply = {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setSpatializationBehavior(
                        if (PlayPrefs.spatial) C.SPATIALIZATION_BEHAVIOR_AUTO else C.SPATIALIZATION_BEHAVIOR_NEVER
                    )
                    .build(),
                PlayPrefs.audioFocus,
            )
            tone.even = levelling(player.currentMediaItem?.mediaId.orEmpty())
        }
        prefsApply()
        PlayPrefs.onChange = { prefsApply() }
        player.addListener(
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    prefsApply()
                    // Counted for Most played and the other mixes.
                    mediaItem?.mediaId?.let {
                        Smart.played(it)
                        if (Sound.kindOf(it) == Sound.Kind.MUSIC) {
                            // Heard before it is quickened or slowed, so at any speed the beat is the song's own.
                            Beat.listenTo(it)
                            Listens.started(it)
                        } else Beat.listenTo("")
                    }
                }
            }
        )
        // A tap on the player's notice opens KueSounds on Now Playing, the player full size.
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java)
                    .setAction(CarLibrary.OPEN_PLAYER)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        // A library the car's screen can browse (Android Auto), as well as the player. Casting to a TV or speaker: one
        // player that plays here, and moves the music to the TV when one is picked and back when it is let go, from
        // where it had got to. Without Google's cast kit on the phone it is the phone's player alone.
        val both: Player = runCatching {
            val remote = RemoteCastPlayer.Builder(this).setMediaItemConverter(CastItems).build()
            CastPlayer.Builder(this).setLocalPlayer(player).setRemotePlayer(remote).build()
        }
            .getOrElse {
                Scanner.note("casting not ready: " + it.javaClass.simpleName + " " + it.message)
                player
            }
        session =
            MediaLibraryService.MediaLibrarySession.Builder(this, both, CarLibrary(this))
                .setSessionActivity(open)
                .build()
        // Android refusing to keep the player running in the background, which takes its notice away: in the report.
        runCatching {
            setListener(
                object : MediaSessionService.Listener {
                    override fun onForegroundServiceStartNotAllowedException() {
                        Scanner.note(
                            "player notice: the phone wouldn't let KueSounds keep the player running in the background"
                        )
                    }
                }
            )
        }
        // A Close button on the notice: stops the music and takes the notice away.
        runCatching {
            @Suppress("DEPRECATION")
            session?.setCustomLayout(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                        .setCustomIconResId(R.drawable.kue_close)
                        .setDisplayName("Close")
                        .setSessionCommand(SessionCommand(CarLibrary.CLOSE, Bundle.EMPTY))
                        .build()
                )
            )
        }
            .onFailure { Scanner.note("close button on the notice: " + it.message) }
        // Why the music stopped, in the report.
        both.addListener(
            object : Player.Listener {
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (playWhenReady) return
                    val why =
                        when (reason) {
                            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST ->
                                "pause pressed (in KueSounds, the pull-down, headphones or the car)"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "another app took the sound"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ->
                                "headphones or Bluetooth taken off"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "the TV or speaker it was cast to"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "the end of the song"
                            Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "held off too long by the phone"
                            else -> "reason $reason"
                        }
                    Scanner.note("music paused: $why")
                }

                override fun onPlaybackSuppressionReasonChanged(reason: Int) {
                    if (reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)
                        Scanner.note("music held off by the phone: reason $reason")
                }

                override fun onPlayerError(error: PlaybackException) {
                    Scanner.note("music stopped: " + error.errorCodeName + " " + (error.message ?: ""))
                }
            }
        )
    }

    /** Evening out loud and quiet: songs with Even loudness on; episodes, books and radio with voice boost on. */
    private fun levelling(id: String): Boolean =
        if (Sound.kindOf(id) == Sound.Kind.MUSIC) PlayPrefs.evenLoudness
        else Sound.profile(Sound.Kind.PODCASTS).voiceBoost > 0

    private var effects: Sound.Effects? = null
    /** The equaliser on the player's sound. */
    private val tone = Tone()
    /** The same on the old song's end, while crossfading. */
    private var tailTone: Tone? = null
    /** Puts the sound settings on again (after a song's kind of music is found). */
    private var soundAgain: (() -> Unit)? = null
    /** Songs whose kind of music has been asked for while KueSounds is open, so each is asked once. */
    private val asked = Collections.synchronizedSet(HashSet<String>())

    /**
     * The equaliser and the rest (Settings › KueSounds › Sound): put on the player's sound, with the music profile for
     * songs and the podcast one for episodes and radio, changed over as the player moves between them.
     */
    private fun listenForSound(player: ExoPlayer) {
        Sound.init(this)
        val apply = {
            val id = player.currentMediaItem?.mediaId.orEmpty()
            val kind = Sound.kindOf(id)
            var p = Sound.profile(kind)
            // Following the kind of music: the song's own kind picks its setting as it comes on.
            Sound.following = ""
            Sound.followingPreset = -1
            // Listening stops when another song comes on.
            if (Hearing.wanted.isNotEmpty() && Hearing.wanted != id) Hearing.wanted = ""
            // A sound chosen in the player for this very song comes first.
            val mine = if (kind == Sound.Kind.MUSIC) Sound.forSong(p, id) else null
            if (mine != null) {
                p = mine
                if (mine.eqOn) Sound.followingPreset = mine.preset
                Sound.following =
                    (if (mine.eqOn) Sound.presets[mine.preset].name else "Equaliser off") + ", chosen for this song"
            } else if (kind == Sound.Kind.MUSIC && p.followKind) {
                val t = Scanner.data.tracks.firstOrNull { it.id == id }
                val genre = t?.let { Library.genreOf(it, Scanner.data) }.orEmpty()
                val all = p
                val chosen = if (t != null) Sound.forTrack(p, t) else p
                Sound.following =
                    if (t == null || chosen === p && genre.isBlank()) "Finding this song's genre"
                    else Sound.whyWords(p, t, Scanner.data)
                if (chosen !== p) Sound.followingPreset = chosen.preset
                p = chosen
                // A genre that doesn't say how the song sounds ("Christmas", "Soundtrack"): its style looked up once
                // and kept, and the sound changed as soon as it is known. Its genre stays as it is.
                if (t != null && genre.isNotBlank() && Sound.needsStyle(t, Scanner.data) && asked.add("style:" + t.id))
                    scope.launch {
                        val style =
                            withContext(Dispatchers.IO) { runCatching { Covers.style(t.artist, t.title) }.getOrNull() }
                        Scanner.note(
                            "style for the sound of " +
                                t.artist +
                                " / " +
                                t.title +
                                " (" +
                                genre +
                                "): " +
                                (style ?: "not found")
                        )
                        if (style != null) Sound.keepStyle(t.id, style)
                        // Still nothing that gives a setting: listen to the song itself.
                        if (Sound.needsHearing(t, Scanner.data) && player.currentMediaItem?.mediaId == t.id) {
                            Hearing.wanted = t.id
                            Sound.following = Sound.whyWords(all, t, Scanner.data)
                        }
                    }
                // Looked up before and still nothing: listened to straight away, and again next time if cut short.
                else if (
                    t != null &&
                        genre.isNotBlank() &&
                        !Sound.needsStyle(t, Scanner.data) &&
                        Sound.needsHearing(t, Scanner.data)
                ) {
                    Hearing.wanted = t.id
                    Sound.following = Sound.whyWords(all, t, Scanner.data)
                }
                // Kind not known yet: asked now, kept with the song, and the sound changed as soon as it is known.
                if (t != null && genre.isBlank() && asked.add(t.id))
                    scope.launch {
                        val found =
                            withContext(Dispatchers.IO) { runCatching { Covers.genre(t.artist, t.title) }.getOrNull() }
                        Scanner.note("kind of music for " + t.artist + " / " + t.title + ": " + (found ?: "not found"))
                        if (found != null) {
                            Scanner.changeTracks(setOf(t.id)) { it.copy(genre = found) }
                            // And into the song's file, on Wi-Fi, so it shows in the file's own details.
                            Scanner.markKind(t.id, fromWeb = true)
                            if (Google.canEdit && Net.unmetered(this@PlaybackService))
                                Kinds.queue(this@PlaybackService, listOf(t))
                            if (player.currentMediaItem?.mediaId == t.id) soundAgain?.invoke()
                        } else if (player.currentMediaItem?.mediaId == t.id)
                            Sound.following = Sound.whyWords(all, t, Scanner.data)
                    }
            }
            // Adaptive for books, episodes and radio: clear voices for the spoken word, a station's kind of music on
            // the radio; nothing known, the setting chosen.
            if (kind == Sound.Kind.PODCASTS && p.followKind) {
                val said = if (id.startsWith("radio:")) Playing.radioTags else "spoken"
                val chosen = Sound.forKind(p, said)
                if (chosen !== p) {
                    Sound.following = Sound.presets[chosen.preset].name
                    Sound.followingPreset = chosen.preset
                }
                p = chosen
            }
            tone.profile = Phones.now?.let { p.copy(worn = it.levels, wornRoom = it.preamp) } ?: p
            effects?.apply(p)
            tone.even = levelling(id)
            player.skipSilenceEnabled = kind == Sound.Kind.PODCASTS && p.skipSilence
        }
        val make = { session: Int ->
            effects?.release()
            effects =
                if (session == C.AUDIO_SESSION_ID_UNSET) null
                else Sound.Effects(session).also { Sound.missing = it.missing }
            apply()
        }
        soundAgain = apply
        // A song listened to for its setting (Hearing): kept, and its sound changed straight away if still playing.
        Hearing.onHeard = { heardId, preset ->
            scope.launch {
                Sound.keepHeard(heardId, preset)
                Scanner.note("sound setting by listening: " + heardId + " -> " + preset)
                if (player.currentMediaItem?.mediaId == heardId) apply()
            }
        }
        make(player.audioSessionId)
        player.addListener(
            object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) = make(audioSessionId)

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = apply()
            }
        )
        Sound.onChange = { apply() }
        Phones.onChange = { apply() }
    }

    /**
     * A song lined up before its cover was found gets it as it comes on, so the pull-down player and the lock screen
     * show it too. Only the picture changes: the song carries on.
     */
    private fun listenForCovers(player: ExoPlayer) {
        player.addListener(
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val item = mediaItem ?: return
                    if (item.mediaMetadata.artworkUri != null) return
                    val art =
                        Scanner.data.tracks.firstOrNull { it.id == item.mediaId }?.let { Scanner.coverOf(it) } ?: return
                    val at = player.currentMediaItemIndex
                    if (at < 0 || player.currentMediaItem?.mediaId != item.mediaId) return
                    player.replaceMediaItem(
                        at,
                        item
                            .buildUpon()
                            .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(Uri.fromFile(art)).build())
                            .build(),
                    )
                }
            }
        )
    }

    private var cache: SimpleCache? = null

    /**
     * Songs played lately kept on the phone (Settings › KueSounds › Playing, 500 MB unless changed), so playing one
     * again needs no downloading. Live radio isn't kept: it never ends. The size takes effect when KueSounds next
     * starts.
     */
    private fun keptAsPlayed(upstream: DataSource.Factory): DataSource.Factory {
        val made =
            runCatching {
                SimpleCache(
                    File(cacheDir, "played"),
                    LeastRecentlyUsedCacheEvictor(PlayPrefs.cacheMb.coerceAtLeast(50) * 1_000_000L),
                    StandaloneDatabaseProvider(this),
                )
            }
                .getOrNull() ?: return upstream
        cache = made
        return CacheDataSource.Factory()
            .setCache(made)
            .setUpstreamDataSourceFactory(upstream)
            // The Drive's address for a song carries no pass, so it is the same every time: kept by it.
            .setFlags(
                CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR or
                    CacheDataSource.FLAG_IGNORE_CACHE_FOR_UNSET_LENGTH_REQUESTS
            )
    }

    /**
     * Long songs carry on where they were left (Settings › Library and playback): a song of 10 minutes or more has its
     * place kept every 10 seconds and on pause, starts there next time, and loses it once played to the end.
     */
    private fun listenForPlaces(player: ExoPlayer) {
        fun long(): Boolean {
            val id = player.currentMediaItem?.mediaId.orEmpty()
            return PlayPrefs.keepPlace &&
                id.isNotEmpty() &&
                !id.startsWith("pod:") &&
                !id.startsWith("radio:") &&
                player.duration >= PlayPrefs.keepPlaceMinutes * 60_000L
        }
        val keep =
            object : Runnable {
                override fun run() {
                    if (player.isPlaying && long())
                        PlayPrefs.keepPlaceOf(player.currentMediaItem!!.mediaId, player.currentPosition)
                    tick.postDelayed(this, 10_000)
                }
            }
        tick.postDelayed(keep, 10_000)
        var current = ""
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isPlaying && long() && player.playbackState != Player.STATE_ENDED)
                        PlayPrefs.keepPlaceOf(player.currentMediaItem!!.mediaId, player.currentPosition)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    // The song before played to its end: its place goes.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && current.isNotEmpty())
                        PlayPrefs.keepPlaceOf(current, 0)
                    current = mediaItem?.mediaId.orEmpty()
                    if (!PlayPrefs.keepPlace || current.startsWith("pod:") || current.startsWith("radio:")) return
                    val at = PlayPrefs.place(current)
                    if (at > 5_000) player.seekTo(at)
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && current.isNotEmpty()) PlayPrefs.keepPlaceOf(current, 0)
                }
            }
        )
    }

    /**
     * Crossfade. A second, quiet player of its own readies the end of the playing song a quarter of a minute early.
     * When the fade begins, the main player moves on to the next song from silence while the second plays out the end
     * of the old one: one comes up as the other goes down, over the seconds chosen. Songs only: not podcasts, books or
     * radio, not with the sleep timer counting down or a song on repeat, and not between two songs of the same album
     * unless chosen.
     */
    private fun listenForCrossfade(player: ExoPlayer, sources: MediaSource.Factory) {
        var tail: ExoPlayer? = null
        var tailOf = ""
        var fadeFrom = 0L
        var fadeMs = 0L
        var ours = false
        fun music(id: String) = id.isNotEmpty() && Sound.kindOf(id) == Sound.Kind.MUSIC && !id.startsWith("relax:")
        fun drop() {
            tail?.let { runCatching { it.release() } }
            tail = null
            tailOf = ""
            if (fadeFrom > 0) {
                fadeFrom = 0
                player.volume = 1f
            }
        }
        fun sameAlbum(a: String, b: String): Boolean {
            val ta = Scanner.data.tracks.firstOrNull { it.id == a } ?: return false
            val tb = Scanner.data.tracks.firstOrNull { it.id == b } ?: return false
            return ta.album.isNotBlank() && ta.album.equals(tb.album, ignoreCase = true)
        }
        val step =
            object : Runnable {
                override fun run() {
                    val sec = PlayPrefs.crossfadeSec
                    tick.postDelayed(this, if (fadeFrom > 0 || tail != null) 50L else 500L)
                    // Fading now: the new song up, the old one down, at the same overall loudness.
                    if (fadeFrom > 0) {
                        val t = ((System.currentTimeMillis() - fadeFrom).toFloat() / fadeMs).coerceIn(0f, 1f)
                        player.volume = sin(t * Math.PI / 2).toFloat()
                        // The old song's end plays outside the main sound line, so the volume inside KueSounds is put
                        // on it here.
                        tail?.volume = cos(t * Math.PI / 2).toFloat() * FineVolume.current()
                        if (t >= 1f || !player.playWhenReady) drop()
                        return
                    }
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    val dur = player.duration
                    val ms = sec * 1000L
                    val nextId =
                        if (player.hasNextMediaItem()) player.getMediaItemAt(player.nextMediaItemIndex).mediaId else ""
                    val fits =
                        sec > 0 &&
                            player.isPlaying &&
                            music(id) &&
                            music(nextId) &&
                            dur != C.TIME_UNSET &&
                            dur > ms * 3 &&
                            player.repeatMode != Player.REPEAT_MODE_ONE &&
                            !player.pauseAtEndOfMediaItems &&
                            Playing.sleepAt == 0L &&
                            player.volume > 0.99f &&
                            (PlayPrefs.crossfadeAlbum || !sameAlbum(id, nextId))
                    if (!fits) {
                        if (tail != null) drop()
                        return
                    }
                    val pos = player.currentPosition
                    // A quarter of a minute before: the end of this song readied, quiet, on the same sound settings.
                    if (tailOf != id && pos >= dur - ms - 15_000) {
                        drop()
                        val made = runCatching {
                            // The old song's end keeps the equaliser it was playing with, on a sound line of its own.
                            val own = Tone().also { it.carryOn(tone) }
                            tailTone = own
                            val line =
                                DefaultAudioSink.Builder(this@PlaybackService)
                                    .setAudioProcessors(arrayOf<AudioProcessor>(own))
                                    .build()
                            val voice = RenderersFactory { handler, _, audioListener, _, _ ->
                                arrayOf(
                                    MediaCodecAudioRenderer(
                                        this@PlaybackService,
                                        MediaCodecSelector.DEFAULT,
                                        handler,
                                        audioListener,
                                        line,
                                    )
                                )
                            }
                            ExoPlayer.Builder(this@PlaybackService, voice)
                                .setMediaSourceFactory(sources)
                                .build()
                                .also { t ->
                                    // Same sound session: deep bass and surround are on the old song's end too.
                                    runCatching { t.setAudioSessionId(player.audioSessionId) }
                                    t.setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(C.USAGE_MEDIA)
                                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                                            .build(),
                                        false,
                                    )
                                    t.volume = 0f
                                    t.playWhenReady = false
                                    t.setMediaItem(player.currentMediaItem!!, (dur - ms).coerceAtLeast(0))
                                    t.prepare()
                                }
                        }
                            .onFailure { Scanner.note("crossfade not readied: " + it.message) }
                            .getOrNull()
                        tail = made
                        tailOf = id
                    }
                    val t = tail ?: return
                    if (pos < dur - ms) return
                    // Not readied in time (a slow file): this song ends as usual instead.
                    if (t.playbackState != Player.STATE_READY) {
                        drop()
                        tailOf = id
                        return
                    }
                    tailTone?.carryOn(tone)
                    t.seekTo(player.currentPosition)
                    t.volume = FineVolume.current()
                    t.setPlaybackParameters(player.playbackParameters)
                    t.play()
                    // The song before has played out: its kept place goes, as at a song's own end.
                    PlayPrefs.keepPlaceOf(id, 0)
                    ours = true
                    player.volume = 0f
                    player.seekToNextMediaItem()
                    ours = false
                    fadeMs = (dur - pos).coerceIn(1_000L, ms)
                    fadeFrom = System.currentTimeMillis()
                    Scanner.note("crossfade into the next song over " + fadeMs / 1000 + " s")
                }
            }
        tick.post(step)
        player.addListener(
            object : Player.Listener {
                // Skipped, or a new list played, while fading or readied: the old song's end stops at once.
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (!ours && (fadeFrom > 0 || tail != null)) drop()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady) drop()
                }
            }
        )
        dropCrossfade = { drop() }
    }

    /** Lets go of crossfade's second player when KueSounds' player closes. */
    private var dropCrossfade: (() -> Unit)? = null

    private var devices: AudioDeviceCallback? = null

    /**
     * Plays when headphones are plugged in, or Bluetooth headphones, a speaker or a car connect (Settings › KueSounds ›
     * Playing; each off until turned on). Works while KueSounds' player is running: after anything has been played.
     */
    private fun listenForHeadphones(player: ExoPlayer) {
        val audio = getSystemService(AudioManager::class.java) ?: return
        val wired =
            setOf(
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_HEADSET,
            )
        val bluetooth =
            setOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
            )
        var first = true
        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                    // The first call lists what is already connected: not a new arrival.
                    if (first) {
                        first = false
                        return
                    }
                    val outs = added.filter { it.isSink }
                    val go =
                        (PlayPrefs.headsetPlay && outs.any { it.type in wired }) ||
                            (PlayPrefs.bluetoothPlay && outs.any { it.type in bluetooth })
                    if (go && player.mediaItemCount > 0 && !player.isPlaying) {
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                        player.play()
                    }
                }
            }
        devices = callback
        audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private val tick = Handler(Looper.getMainLooper())
    private var ticks = 0

    /**
     * Podcasts: where each episode has got to is kept every 10 seconds (and in the Drive on pause and every two
     * minutes), an episode played to the end is marked played, and moving on to an episode starts it where it was left.
     */
    private fun listenToPodcasts(player: ExoPlayer) {
        var current = ""
        val keep =
            object : Runnable {
                override fun run() {
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    if (id.startsWith("pod:") && player.isPlaying) {
                        ticks++
                        Podcasts.keepPosition(id.removePrefix("pod:"), player.currentPosition, ticks % 12 == 0)
                    }
                    tick.postDelayed(this, 10_000)
                }
            }
        tick.postDelayed(keep, 10_000)
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    if (!isPlaying && id.startsWith("pod:") && player.playbackState != Player.STATE_ENDED) {
                        Podcasts.keepPosition(id.removePrefix("pod:"), player.currentPosition, true)
                    }
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    // The episode before played to its end.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && current.startsWith("pod:"))
                        Podcasts.setPlayed(current.removePrefix("pod:"), true)
                    current = mediaItem?.mediaId.orEmpty()
                    // Moved on to another episode: it starts where it was left (the first one is started there
                    // already).
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && current.startsWith("pod:")) {
                        val id = current.removePrefix("pod:")
                        val at = Podcasts.position(id)
                        if (at > 5_000 && !Podcasts.isPlayed(id)) player.seekTo(at)
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && current.startsWith("pod:"))
                        Podcasts.setPlayed(current.removePrefix("pod:"), true)
                }
            }
        )
    }

    /** Keeps each audiobook's place every 10 seconds and on pause, and marks it finished at its end. */
    private fun listenToBooks(player: ExoPlayer) {
        fun idOf(m: String) = m.removePrefix(Books.PREFIX).substringBeforeLast('|')
        fun partOf(m: String) = m.substringAfterLast('|').toIntOrNull() ?: 0
        val keep =
            object : Runnable {
                override fun run() {
                    val m = player.currentMediaItem?.mediaId.orEmpty()
                    if (m.startsWith(Books.PREFIX) && player.isPlaying)
                        Books.keepListening(idOf(m), partOf(m), player.currentPosition)
                    tick.postDelayed(this, 10_000)
                }
            }
        tick.postDelayed(keep, 10_000)
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    val m = player.currentMediaItem?.mediaId.orEmpty()
                    if (!isPlaying && m.startsWith(Books.PREFIX) && player.playbackState != Player.STATE_ENDED)
                        Books.keepListening(idOf(m), partOf(m), player.currentPosition, now = true)
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val m = mediaItem?.mediaId.orEmpty()
                    if (m.startsWith(Books.PREFIX) && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                        Books.keepListening(idOf(m), partOf(m), 0L)
                }

                override fun onPlaybackStateChanged(state: Int) {
                    val m = player.currentMediaItem?.mediaId.orEmpty()
                    if (state == Player.STATE_ENDED && m.startsWith(Books.PREFIX) && !player.hasNextMediaItem())
                        Books.finished(idOf(m))
                }
            }
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibraryService.MediaLibrarySession? =
        session

    /**
     * The player in the pull-down. Each time Media3 puts the notice up or changes it, the report is told if it went
     * wrong, and whether a moment later it is really there, so the next report shows where it is lost.
     */
    private val noticeClock = Handler(Looper.getMainLooper())
    private var noticeWas: Boolean? = null

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
        } catch (e: Exception) {
            Scanner.note("player notice couldn't be put up: " + e.javaClass.simpleName + " " + (e.message ?: ""))
        }
        noticeClock.removeCallbacksAndMessages(null)
        noticeClock.postDelayed({ noticeCheck(startInForegroundRequired) }, 1_500)
    }

    /** Whether KueSounds' player notice is in the pull-down now. */
    private fun noticeUp(): Boolean = runCatching {
        getSystemService(NotificationManager::class.java).activeNotifications.any {
            it.id == DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
        }
    }
        .getOrDefault(false)

    private fun noticeCheck(foreground: Boolean) {
        val up = noticeUp()
        if (up == noticeWas) return
        noticeWas = up
        val playing = session?.player?.playWhenReady == true
        Scanner.note(
            "player notice in the pull-down: " +
                (if (up) "there" else "not there") +
                " (" +
                (if (playing) "something playing" else "nothing playing") +
                ", kept running: " +
                (if (foreground) "yes" else "no") +
                ", notifications " +
                PlayerNotice.words(this) +
                ")"
        )
    }

    /** Swiping KueSounds away from the recent apps stops everything and closes the player, playing or not. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val playing = session?.player?.playWhenReady == true
        Scanner.note("KueSounds swiped away: " + (if (playing) "playing stopped, " else "") + "player closed")
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        Scanner.note("player closed" + (if (session?.player?.playWhenReady == true) " while playing" else ""))
        tick.removeCallbacksAndMessages(null)
        dropCrossfade?.invoke()
        dropCrossfade = null
        local = null
        Sound.onChange = null
        PlayPrefs.onChange = null
        devices?.let { d ->
            runCatching { getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(d) }
        }
        runCatching { cache?.release() }
        cache = null
        effects?.release()
        effects = null
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
