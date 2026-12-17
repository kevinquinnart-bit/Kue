package art.kquinn.kuesounds

import androidx.compose.ui.test.assertIsDisplayed
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Pictures of KueSounds' main screens at a phone's size (8 December 2026), made after each build so the screens can be
 * set against the spec's pictures without guessing. Filled with made-up songs, shows and a book, so the full screens
 * show (9 December 2026). Saved in app/build/outputs/roborazzi and kept as the download kuesounds-screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreensTest {
    private lateinit var c: Context

    /** The picture being made: those named "long…" fill the library with very long names (9 December 2026). */
    @get:org.junit.Rule val test = org.junit.rules.TestName()
    /** For pictures taken after a tap or two: the screen held by the test, so it can be tapped. */
    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    private val long get() = test.methodName.startsWith("long")

    /** A made-up cover: a soft two-colour fade, saved as a picture file. */
    private fun cover(name: String, top: Int, bottom: Int): File {
        val f = File(c.filesDir, "picture-$name.png")
        if (f.exists()) return f
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, top, bottom, Shader.TileMode.CLAMP) }
        Canvas(b).drawRect(0f, 0f, 300f, 300f, p)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    private fun song(n: Int, title: String, artist: String, album: String) = Track(
        id = "song$n", fileName = "$title.mp3", mime = "audio/mpeg", size = 5_000_000, folderId = null, modified = "2026-11-0${n}T10:00:00Z",
        title = title, artist = artist, album = album, albumArtist = artist, trackNo = n, discNo = 1, year = 2024, durationMs = 238_000,
        genre = "Pop", tagged = true, checked = true,
    )

    @Before
    fun setUp() {
        c = ApplicationProvider.getApplicationContext()
        // The drawing engine started here, on the test's own thread, before any part of the app starts work in the
        // background: started first from a background thread it can stop the whole run ("Class not found: DoubleBuffer").
        // Copying pixels into a buffer makes the engine look up Java's buffer kinds now, on this thread, once for all.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
            copyPixelsToBuffer(java.nio.ByteBuffer.allocate(4))
            recycle()
        }
        // Pictures of the screens as they settle: the phone's "remove animations" setting, which KueSounds follows.
        android.provider.Settings.Global.putFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        for (start in listOf<(Context) -> Unit>(
            { Google.init(it) }, { Dav.init(it) }, { Dbx.init(it) }, { Odr.init(it) }, { Sources.init(it) },
            { KueSettings.init(it) }, { Scanner.init(it) }, { Offline.init(it) }, { Sync.init(it) }, { Podcasts.init(it) },
            { Sound.init(it) }, { Views.init(it) }, { Lyrics.init(it) }, { PlayPrefs.init(it) }, { Smart.init(it) },
            { Books.init(it) }, { Stats.init(it) }, { Relax.init(it) }, { Alarm.init(it) }, { Meditate.init(it) },
        )) runCatching { start(c) }.onFailure { println("screens: a part didn't start: " + it) }
        runCatching { PlayPrefs.welcomed = true }
        runCatching { fill() }.onFailure { println("screens: the made-up library didn't go in: " + it) }
        // "big…" pictures: KueSounds' largest text on top of the phone's own larger text; the rest at the usual size.
        KueSettings.chooseTextStep(if (test.methodName.startsWith("big")) 4 else 2)
    }

    /** Made-up songs (some played lately), followed shows with episodes started, and a book half read. */
    private fun fill() {
        val songs = if (long) listOf(
            song(1, "The Night We Drove All the Way to the Sea and Back Again (Extended Remastered Version)", "Florence Whitaker-Montgomery and the Midnight Orchestra of Lights", "Everything We Never Said Out Loud: The Complete Recordings 1998–2024"),
            song(2, "Somewhere Between the Last Train Home and the First Light of Morning", "The Extraordinarily Long Band Name Collective", "A Very Long Album Title That Goes On and On"),
            song(3, "Paper Boats", "The Low Tides", "Harbour"),
            song(4, "Golden Hour (Live at the Royal Albert Hall, London, 14 February 2019)", "Mara Vale", "Sunward"),
            song(5, "Slow River", "Florence Whitaker-Montgomery and the Midnight Orchestra of Lights", "Everything We Never Said Out Loud: The Complete Recordings 1998–2024"),
        ) else listOf(
            song(1, "Midnight Horizons", "Northern Skies", "Midnight Horizons"),
            song(2, "City Lights", "Urban Echoes", "After Hours"),
            song(3, "Paper Boats", "The Low Tides", "Harbour"),
            song(4, "Golden Hour", "Mara Vale", "Sunward"),
            song(5, "Slow River", "Northern Skies", "Midnight Horizons"),
        )
        val colours = listOf(0xFF3B2A6B.toInt() to 0xFFE08A5B.toInt(), 0xFF0F2A4A.toInt() to 0xFFE0B040.toInt(), 0xFF1D4E5F.toInt() to 0xFF9AD0C2.toInt(), 0xFF5A2D1A.toInt() to 0xFFF2C14E.toInt())
        val art = HashMap<String, String>()
        songs.distinctBy { it.album }.forEachIndexed { i, t ->
            val (a, b) = colours[i % colours.size]
            art[Library.albumKey(Library.albumArtistOf(t), t.album)] = cover("album$i", a, b).path
        }
        Scanner.dataForPictures(LibraryData(tracks = songs, art = art, scannedAt = System.currentTimeMillis()))
        songs.take(3).forEach { Smart.played(it.id) }
        val shows = if (long) listOf(
            Podcasts.Show("feed1", "The Extraordinarily Long-Running Conversation About Absolutely Everything Under the Sun", "Philosophy · Society · Culture · History · Science · Ideas", "file://" + cover("show1", 0xFF1B1F2A.toInt(), 0xFFE0A030.toInt()).path, ""),
            Podcasts.Show("feed2", "Makers' Table: Stories From the People Who Build Things With Their Hands", "Business · Making things", "file://" + cover("show2", 0xFF0E5F73.toInt(), 0xFF7FD3E3.toInt()).path, ""),
            Podcasts.Show("feed3", "Off The Record", "News · Culture · Interviews", "file://" + cover("show3", 0xFF253246.toInt(), 0xFF8FA3B8.toInt()).path, ""),
            Podcasts.Show("feed4", "The Quiet Hour", "Poems for every weekday", "file://" + cover("show4", 0xFF2A1A0A.toInt(), 0xFFE0B040.toInt()).path, ""),
        ) else listOf(
            Podcasts.Show("feed1", "The Knowledge Gap", "Philosophy · Society", "file://" + cover("show1", 0xFF1B1F2A.toInt(), 0xFFE0A030.toInt()).path, ""),
            Podcasts.Show("feed2", "Makers' Table", "Business · Making things", "file://" + cover("show2", 0xFF0E5F73.toInt(), 0xFF7FD3E3.toInt()).path, ""),
            Podcasts.Show("feed3", "Off The Record", "News · Culture · Interviews", "file://" + cover("show3", 0xFF253246.toInt(), 0xFF8FA3B8.toInt()).path, ""),
            Podcasts.Show("feed4", "The Quiet Hour", "Poems for every weekday", "file://" + cover("show4", 0xFF2A1A0A.toInt(), 0xFFE0B040.toInt()).path, ""),
        )
        val now = System.currentTimeMillis()
        val eps = shows.mapIndexed { i, s ->
            s.feed to (0 until 4).map { k ->
                Podcasts.Episode("ep$i$k", s.feed, "Episode ${40 - k}: " + (if (long) listOf("The quiet we carry with us through every single ordinary day of our lives, and why it matters more than we think", "Starting again", "What the river knows", "Small hours")[k] else listOf("The quiet we carry", "Starting again", "What the river knows", "Small hours")[k]), "https://example.invalid/$i$k.mp3",
                    now - (k + i) * 86_400_000L, 1_870, "A short talk about the small things we hold onto.", "", 30_000_000)
            }
        }.toMap()
        Podcasts.forPictures(shows, eps)
        Podcasts.keepPosition("ep30", 1_090_000, false)
        Books.put(Books.Book(id = "b1", title = if (long) "The Remarkable and Entirely True Adventures of Somebody Who Walked Across Three Continents" else "The Turning Tide",
            author = if (long) "Alexandra Penhaligon-Whitmore and Bartholomew St John-Fairweather" else "L. Mercer", kind = "audio", src = "x",
            parts = listOf(Books.Part("Chapter 1", "x", 1_200_000), Books.Part("Chapter 2", "y", 1_300_000)), cover = cover("book1", 0xFF2B2D5C.toInt(), 0xFFE58C6A.toInt()).path, from = "Drive", added = now, looked = true, narrator = if (long) "Annabelle Reed-Hargreaves with a full cast" else "Ann Reed",
            series = if (long) "The Long Road Home Trilogy" else null, seriesNo = if (long) "2" else null))
        Books.keepListening("b1", 1, 400_000)
    }

    private fun picture(name: String, pages: List<Screen>, want: String? = null) {
        Ui.startStack = pages
        Front.Nav.want = want
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {})
        }
    }

    @Test fun home() = picture("1-home", listOf(Screen.Home))
    @Test fun podcasts() = picture("2-podcasts", listOf(Screen.Home), "tab:PODCASTS")
    @Test fun sleep() = picture("3-sleep", listOf(Screen.Home, Screen.Relax("sleep")))
    @Test fun mixer() = picture("4-mixer", listOf(Screen.Home, Screen.RelaxMix("sleep", "")))
    @Test fun nowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, Scanner.artForTrack(t)?.let { android.net.Uri.fromFile(it) })
        picture("5-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }
    @Test fun settings() = picture("6-settings", listOf(Screen.Home, Screen.Settings))
    @Test fun book() = picture("7-book", listOf(Screen.Home, Screen.BookPage("b1")))
    @Test fun albums() = picture("8-albums", listOf(Screen.Home), "tab:ALBUMS")
    @Test fun songs() = picture("9-songs", listOf(Screen.Home), "tab:SONGS")
    @Test fun radio() = picture("10-radio", listOf(Screen.Home), "tab:RADIO")
    @Test fun playlists() = picture("11-playlists", listOf(Screen.Home), "tab:PLAYLISTS")
    @Test fun books() = picture("12-books", listOf(Screen.Home, Screen.Books))
    @Test fun album() = picture("13-album", listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))))
    @Test fun show() = picture("14-show", listOf(Screen.Home, Screen.ShowPage("feed1")))
    @Test fun smartEdit() = picture("15-smart-list", listOf(Screen.Home, Screen.SmartEdit("")))
    @Test fun stats() = picture("16-stats", listOf(Screen.Home, Screen.Stats))
    @Test fun tags() = picture("17-tags", listOf(Screen.Home, Screen.Tags))

    // The same pages with very long names, to catch words cut off or running into each other (9 December 2026).
    @Test fun longHome() = picture("L1-home", listOf(Screen.Home))
    @Test fun longNowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, Scanner.artForTrack(t)?.let { android.net.Uri.fromFile(it) })
        picture("L2-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }
    @Test fun longSongs() = picture("L3-songs", listOf(Screen.Home), "tab:SONGS")
    @Test fun longAlbums() = picture("L4-albums", listOf(Screen.Home), "tab:ALBUMS")
    @Test fun longAlbum() = picture("L5-album", listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Florence Whitaker-Montgomery and the Midnight Orchestra of Lights", "Everything We Never Said Out Loud: The Complete Recordings 1998–2024"))))
    @Test fun longPodcasts() = picture("L6-podcasts", listOf(Screen.Home), "tab:PODCASTS")
    @Test fun longShow() = picture("L7-show", listOf(Screen.Home, Screen.ShowPage("feed1")))
    @Test fun longBooks() = picture("L8-books", listOf(Screen.Home, Screen.Books))
    @Test fun longBook() = picture("L9-book", listOf(Screen.Home, Screen.BookPage("b1")))

    // The largest text: KueSounds' own largest (Settings › Look) with the phone's text set larger too (9 December 2026).
    @Config(fontScale = 1.3f) @Test fun bigHome() = picture("B1-home", listOf(Screen.Home))
    @Config(fontScale = 1.3f) @Test fun bigNowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, Scanner.artForTrack(t)?.let { android.net.Uri.fromFile(it) })
        picture("B2-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }
    @Config(fontScale = 1.3f) @Test fun bigPodcasts() = picture("B3-podcasts", listOf(Screen.Home), "tab:PODCASTS")
    @Config(fontScale = 1.3f) @Test fun bigSongs() = picture("B4-songs", listOf(Screen.Home), "tab:SONGS")
    @Config(fontScale = 1.3f) @Test fun bigSleep() = picture("B5-sleep", listOf(Screen.Home, Screen.Relax("sleep")))
    @Config(fontScale = 1.3f) @Test fun bigMixer() = picture("B6-mixer", listOf(Screen.Home, Screen.RelaxMix("sleep", "")))
    @Config(fontScale = 1.3f) @Test fun bigBook() = picture("B7-book", listOf(Screen.Home, Screen.BookPage("b1")))
    @Config(fontScale = 1.3f) @Test fun bigSettings() = picture("B8-settings", listOf(Screen.Home, Screen.Settings))
    @Config(fontScale = 1.3f) @Test fun bigShow() = picture("B9-show", listOf(Screen.Home, Screen.ShowPage("feed1")))
    @Config(fontScale = 1.3f) @Test fun bigStats() = picture("B10-stats", listOf(Screen.Home, Screen.Stats))

    // More pages, some drawn tall so a whole Settings section shows (9 December 2026).
    @Test fun artist() = picture("21-artist", listOf(Screen.Home, Screen.ArtistPage("Northern Skies")))
    @Test fun episode() = picture("22-episode", listOf(Screen.Home, Screen.EpisodePage("ep30")))
    @Test fun findPodcast() = picture("23-find-podcast", listOf(Screen.Home, Screen.PodcastFind))
    @Test fun clips() {
        Clips.save(Clips.Clip("c1", "ep30", 600_000, 630_000, "Episode 40: The quiet we carry", "Off The Record", System.currentTimeMillis()))
        picture("24-clips", listOf(Screen.Home, Screen.Clips))
    }
    @Test fun smartEpisodes() {
        SmartLists.save(SmartLists.List("s1", "Not heard yet", listOf(SmartLists.Rule("notPlayed", "")), false, "newest", 100, "episodes"))
        picture("25-smart-episodes", listOf(Screen.Home, Screen.SmartList("s1")))
    }
    @Test fun wakeUp() = picture("26-wake-up", listOf(Screen.Home, Screen.WakeUp))
    @Test fun car() = picture("27-car", listOf(Screen.Home, Screen.Car))
    @Config(qualifiers = "w412dp-h2400dp-xxhdpi") @Test fun soundProfiles() {
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, parametric = true, peaks = listOf(Sound.Peak(80, 4f, 1.5f), Sound.Peak(1_000, -3f, 1f), Sound.Peak(8_000, 5f, 2f))) }
        Ui.settingsAt = "app|Sound profiles"
        picture("28-sound-profiles", listOf(Screen.Home, Screen.Settings))
    }
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun playbackSettings() {
        Ui.settingsAt = "app|Playback"
        picture("29-playback-settings", listOf(Screen.Home, Screen.Settings))
    }

    // The rest of the sounds, a mix with layers, and every Settings group opened (9 December 2026).
    @Test fun relax() = picture("31-relax", listOf(Screen.Home, Screen.Relax("relax")))
    @Test fun focus() = picture("32-focus", listOf(Screen.Home, Screen.Relax("focus")))
    @Test fun meditate() = picture("33-meditate", listOf(Screen.Home, Screen.Relax("meditate")))
    @Config(qualifiers = "w412dp-h1600dp-xxhdpi") @Test fun mixLayers() {
        Relax.saveMix("Stormy night", mapOf("rain" to 0.8f, "wind" to 0.4f, "brown" to 0.25f), mapOf("rain" to -0.4f, "wind" to 0.6f))
        picture("34-mix-layers", listOf(Screen.Home, Screen.RelaxMix("sleep", "Stormy night")))
    }
    private fun settingsGroup(name: String, at: String) { Ui.settingsAt = at; picture(name, listOf(Screen.Home, Screen.Settings)) }
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setAccount() = settingsGroup("35-settings-account", "account|Where things come from")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setLook() = settingsGroup("36-settings-look", "look|")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setLibrary() = settingsGroup("37-settings-library", "app|Library tools")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setSync() = settingsGroup("38-settings-sync", "app|Sync and downloads")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setBackup() = settingsGroup("39-settings-backup", "backup|Backup")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setPrivacy() = settingsGroup("40-settings-privacy", "privacy|What leaves this phone")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setHelp() = settingsGroup("41-settings-help", "help|Version and updates")
    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setNotices() = settingsGroup("42-settings-notices", "notices|")

    /** Something on screen with [t] as its words, its spoken name or its tap name. */
    private fun named(t: String) = androidx.compose.ui.test.hasText(t) or androidx.compose.ui.test.hasContentDescription(t) or
        androidx.compose.ui.test.SemanticsMatcher("tap name $t") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == t }

    /** A picture after tapping [taps] in turn (9 December 2026): the menus and lists that open over a page. */
    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun tapped(name: String, pages: List<Screen>, vararg taps: String, want: String? = null, settleMs: Long = 0, then: (() -> Unit)? = null) {
        Ui.startStack = pages
        Front.Nav.want = want
        compose.setContent { Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {}) }
        compose.waitForIdle()
        for (t in taps) {
            // Something tappable by that name first, then something spoken by it, then words that say it.
            val byTap = androidx.compose.ui.test.SemanticsMatcher("tap name $t") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == t }
            val found = listOf(byTap, androidx.compose.ui.test.hasContentDescription(t), androidx.compose.ui.test.hasText(t))
                .map { compose.onAllNodes(it, useUnmergedTree = true).fetchSemanticsNodes() to it }.firstOrNull { it.first.isNotEmpty() }
            if (found == null) println("screens: nothing called $t to tap") else compose.onAllNodes(found.second, useUnmergedTree = true)[0].performClickSafely()
            compose.waitForIdle()
        }
        // Something that happens after the page is up (the next episode coming on).
        if (then != null) { then(); compose.waitForIdle() }
        // A picture that appears a moment later (a cover loaded after the page has settled) given time to arrive.
        if (settleMs > 0) { Thread.sleep(settleMs); org.robolectric.shadows.ShadowLooper.idleMainLooper(); compose.waitForIdle() }
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickSafely() {
        runCatching { performClick() }.onFailure { println("screens: couldn't tap: " + it.message) }
    }

    private fun playSong() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, Scanner.artForTrack(t)?.let { android.net.Uri.fromFile(it) })
    }

    @Test fun tapPlayerMenu() { playSong(); tapped("51-player-menu", listOf(Screen.Home, Screen.NowPlaying), "More") }
    @Test fun tapUpNext() { playSong(); tapped("52-up-next", listOf(Screen.Home, Screen.NowPlaying), "Queue") }
    @Test fun tapSongInfo() { playSong(); tapped("53-song-info", listOf(Screen.Home, Screen.NowPlaying), "More", "Song info and edit") }
    @Test fun tapSearch() = tapped("54-search", listOf(Screen.Home), "Search everything")
    @Test fun tapSongMenu() = tapped("62-song-menu", listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))), "Everything you can do with it")
    @Test fun tapAlbumsMenu() = tapped("63-album-menu", listOf(Screen.Home), "Everything you can do with it", want = "tab:ALBUMS")
    @Test fun tapNowPlayingSound() { playSong(); tapped("64-player-sound", listOf(Screen.Home, Screen.NowPlaying), "More", "Sound") }
    // Volume in KueSounds turned down (9 December 2026): the slider at the top of Sound, lit, with its share.
    // Put back after, as the setting is kept between pictures.
    @Test fun tapQuieter() {
        playSong(); PlayPrefs.fineVolume = 30
        try { tapped("67-player-volume", listOf(Screen.Home, Screen.NowPlaying), "More", "Sound") } finally { PlayPrefs.fineVolume = 100 }
    }
    @Test fun tapRate() { playSong(); tapped("65-rate", listOf(Screen.Home, Screen.NowPlaying), "More", "Rate this song") }
    @Test fun tapSleepMenu() { playSong(); tapped("66-sleep-menu", listOf(Screen.Home, Screen.NowPlaying), "More", "Sleep: off") }
    @Test fun tapTagSong() { playSong(); tapped("55-tag-song", listOf(Screen.Home, Screen.NowPlaying), "More", "Tag this song") }
    private fun playEpisode() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures("pod:" + e.id, e.title, Podcasts.showOf(e)?.title.orEmpty(), "", e.durationSec * 1000L, null)
    }
    private fun playBook() = Playing.forPictures(Books.PREFIX + "b1|1", "Chapter 2", "The Turning Tide", "The Turning Tide", 1_300_000, null)
    @Test fun tapClip() { playEpisode(); tapped("56-make-clip", listOf(Screen.Home, Screen.NowPlaying), "Clip") }
    @Test fun podcastPlaying() { playEpisode(); tapped("57-podcast-playing", listOf(Screen.Home, Screen.NowPlaying)) }
    // Notifications off for KueSounds (9 December 2026): the player says it can't be in the pull-down, with Turn on.
    @Test fun playerNotInPullDown() {
        playEpisode(); PlayerNotice.problem = "off"
        try { tapped("70-not-in-pull-down", listOf(Screen.Home, Screen.NowPlaying)) } finally { PlayerNotice.problem = "" }
    }
    // Kevin's phone (9 December 2026): a shorter screen and a long name left no room for the cover, which vanished. Now
    // it goes behind the words at the top.
    @Config(qualifiers = "w360dp-h745dp-xhdpi") @Test fun podcastPlayingShortPhone() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures(
            "pod:" + e.id, "Secrets of I'm a Celebrity Get Me Out of Here", "The Phone In Show with Iain Lee", "The Phone In Show with Iain Lee",
            e.durationSec * 1000L, android.net.Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt())),
        )
        tapped("68-podcast-short-phone", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000)
    }
    // A very long name (Kevin's phone, 9 December 2026: it ran out of the box and over Cast, Sound and Queue): smaller
    // until it fits, inside the box.
    @Config(qualifiers = "w360dp-h745dp-xhdpi") @Test fun podcastVeryLongNameShortPhone() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures(
            "pod:" + e.id, "1448 UFOs FOR DUMMIES: SOMEBODY SEND A COPY TO THE PENTAGON", "Richard Syrett's Strange Planet", "Richard Syrett's Strange Planet",
            e.durationSec * 1000L, android.net.Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt())),
        )
        tapped("71-podcast-very-long-name", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000)
    }

    // The same, after the player has moved on to another episode while open (Kevin's phone, 9 December 2026: the cover
    // still missing on build 355).
    @Config(qualifiers = "w360dp-h745dp-xhdpi") @Test fun podcastShortPhoneMovesOn() {
        val e = Podcasts.find("ep30")!!
        val art = android.net.Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt()))
        Playing.forPictures("pod:" + e.id, "Secrets of I'm a Celebrity Get Me Out of Here", "The Phone In Show with Iain Lee", "The Phone In Show with Iain Lee", e.durationSec * 1000L, art)
        tapped("69-podcast-short-phone-moved-on", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000) {
            Playing.forPictures("pod:other", "Why the Jungle Camp Is Harder Than It Looks on Television", "The Phone In Show with Iain Lee", "The Phone In Show with Iain Lee", e.durationSec * 1000L, art)
        }
    }
    @Test fun bookPlaying() { playBook(); tapped("58-book-playing", listOf(Screen.Home, Screen.NowPlaying)) }
    @Test fun tapChapters() { playBook(); tapped("59-chapters", listOf(Screen.Home, Screen.NowPlaying), "Chapters") }
    @Test fun tapBookmark() { playBook(); tapped("60-bookmark", listOf(Screen.Home, Screen.NowPlaying), "Bookmark here") }
    @Test fun tapPodcastTags() { playEpisode(); tapped("61-episode-tags", listOf(Screen.Home, Screen.NowPlaying), "Tags") }

    // Kevin's marked player pictures of 16 December 2026, at his phone's size.
    private val phone get() = listOf(Screen.Home, Screen.NowPlaying)
    private fun marked(title: String, artist: String = "Elvis Presley", album: String = "Little Sister", single: Boolean = false): Track {
        val t = song(9, title, artist, album).copy(fileName = "$artist - $title.mp3", size = 9_200_000, year = 1961, composer = "Doc Pomus, Mort Shuman")
        val d = Scanner.data
        val pic = cover("marked", 0xFF7FB7C9.toInt(), 0xFFE9D8B0.toInt()).path
        Scanner.dataForPictures(
            if (single) d.copy(tracks = d.tracks + t, singleArt = mapOf(t.id to pic))
            else d.copy(tracks = d.tracks + t, art = d.art + (Library.albumKey(Library.albumArtistOf(t), t.album) to pic)),
        )
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, null)
        return t
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedPlayer() { marked("(Marie's the Name) His Latest Flame"); tapped("81-player-one-line", phone, settleMs = 400) }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSingleCover() { marked("Kayleigh (alternative mix)", "Marillion", "Kayleigh", single = true); tapped("82-player-single-cover", phone, settleMs = 400) }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedInfo() { marked("The Obvious Child", "Paul Simon", "The Rhythm of the Saints"); tapped("83-player-info", phone, "About this song", settleMs = 400) }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedDelete() { marked("Melodica", "Leama", "Melodica / Fabricate"); tapped("84-delete", phone, "More", "Delete file", settleMs = 400) }
    // The song goes and the next one comes on while the box is open: it must still name the first song.
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedDeleteThenNext() {
        val t = marked("Subterranean Homesick Blues", "Bob Dylan", "Bringing It All Back Home")
        tapped("85-delete-then-next", phone, "More", "Delete file", settleMs = 400) {
            Scanner.dataForPictures(Scanner.data.copy(tracks = Scanner.data.tracks.filter { it.id != t.id }))
            playSong()
        }
        compose.onNode(androidx.compose.ui.test.hasText("Bob Dylan - Subterranean Homesick Blues.mp3"), useUnmergedTree = true).assertExists()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSound() {
        marked("Carraroe Jig", "The Corrs", "Forgiven, Not Forgotten")
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        tapped("86-sound-list", phone, "Sound: Pop", settleMs = 400)
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedEq() {
        val t = marked("Carraroe Jig", "The Corrs", "Forgiven, Not Forgotten")
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        Sound.presetForSong(t.id, Sound.presets.indexOfFirst { it.name == "Acoustic" })
        tapped("87-eq-this-song", phone, "EQ", settleMs = 400)
    }
    // A short push sideways on the words under the cover is taken as a swipe: with nothing lined up, it says so.
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSwipe() {
        marked("Why Does It Always Rain on Me?", "Travis", "The Man Who")
        Ui.startStack = phone
        compose.setContent { Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {}) }
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasText("Why Does It Always Rain on Me?"), useUnmergedTree = true).performTouchInput {
            down(center); repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-8.dp.toPx(), 1.dp.toPx())) }; up()
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNode(androidx.compose.ui.test.hasText("That's the last one lined up"), useUnmergedTree = true).assertExists()
    }
    // A smart playlist made and no other: the page doesn't say there are none (Kevin's marked picture, 16 December 2026).
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        SmartLists.save(SmartLists.List("s2", "Smart playlist"))
        SmartLists.save(SmartLists.List("s3", "podcasts playlist", order = "random", kind = "episodes"))
        tapped("90-playlists", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
        compose.onAllNodes(androidx.compose.ui.test.hasText("No playlists yet", substring = true), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isEmpty()) }
        compose.onNode(androidx.compose.ui.test.hasText("2 playlists"), useUnmergedTree = true).assertExists()
        // The podcasts one isn't music: it is in Podcasts (Kevin's marked picture, 17 December 2026).
        org.junit.Assert.assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("podcasts playlist"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        // The ways to make one are in the heading's dots, not on the page.
        org.junit.Assert.assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("New playlist"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        compose.onNode(androidx.compose.ui.test.SemanticsMatcher("make") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Make or import a playlist" }, useUnmergedTree = true).performClickSafely()
        compose.waitForIdle(); Thread.sleep(400); org.robolectric.shadows.ShadowLooper.idleMainLooper(); compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasText("New playlist"), useUnmergedTree = true).assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/92-playlists-foot.png")
    }
    /** Any playlist another picture made, taken out: the app's parts are shared between them. */
    private fun noPlaylists() {
        for (l in SmartLists.all()) SmartLists.forget(l.id)
        for (l in Playlists.all()) Playlists.delete(l.id)
    }
    private fun albumOf(title: String, artist: String, album: String) { marked(title, artist, album); Playing.forPictures("", "", "", "", 0, null) }
    private fun albumPage(artist: String, album: String) = listOf(Screen.Home, Screen.AlbumPage(Library.albumKey(artist, album)))
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedOneSong() { albumOf("Kayleigh", "Marillion", "Kayleigh"); tapped("96-one-song", albumPage("Marillion", "Kayleigh"), settleMs = 400) }
    // Kevin's marked picture, 16 December 2026, 23:01: "Slow vertical auto scroll".
    @Test fun markedSlowScroll() {
        android.provider.Settings.Global.putFloat(c.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val scroll = androidx.compose.foundation.ScrollState(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Motion.SlowScroll(scroll, "one")
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.height(100.dp).verticalScroll(scroll)) { androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(180.dp)) }
        }
        compose.mainClock.advanceTimeBy(1_500)
        org.junit.Assert.assertEquals("waits first", 0, scroll.value)
        compose.mainClock.advanceTimeBy(3_000)
        org.junit.Assert.assertTrue("on its way, slowly: " + scroll.value + " of " + scroll.maxValue, scroll.value in 1 until scroll.maxValue)
        compose.mainClock.advanceTimeBy(3_500)
        org.junit.Assert.assertEquals("gets to the end", scroll.maxValue, scroll.value)
        compose.mainClock.advanceTimeBy(4_000)
        org.junit.Assert.assertEquals("and back to the top", 0, scroll.value)
    }
    // Kevin's marked picture, 16 December 2026, 22:58: "Artwork", Kayleigh with no cover on Recently played.
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedRecent() {
        val t = marked("Kayleigh", "Marillion", "", single = true)
        Smart.played(t.id)
        tapped("104-recently-played", listOf(Screen.Home), settleMs = 400)
    }
    /** Karaoke with made-up words: no real song's words are kept in the code. */
    private fun karaoke(): Track {
        val t = marked("Up the Long Hill", "The Low Tides and Mara Vale", "Harbour Songs: Music From the Original Stage Play")
        val lines = listOf("Here is the first line to sing", "The second one is a little bit longer", "", "Third line, short", "Then a fourth that goes on for a while", "Fifth", "And the sixth to finish")
        Lyrics.setShift(t.id, 0)
        Lyrics.keptFile(t.id)!!.writeText(com.google.gson.Gson().toJson(mapOf("syncedLyrics" to lines.mapIndexed { i, l -> "[00:" + String.format("%02d", i * 6) + ".00] " + l }.joinToString("\n"))))
        PlayPrefs.lyricsOnCover = true
        return t
    }
    // Kevin's message and picture, 16 December 2026, 23:05: more room for the words, and the timing off.
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedKaraoke() {
        try {
            karaoke(); tapped("105-karaoke", phone, settleMs = 600)
            compose.onAllNodes(androidx.compose.ui.test.hasText("Queue"), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isEmpty()) }
        } finally { PlayPrefs.lyricsOnCover = false }
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedFixTiming() {
        try {
            val t = karaoke()
            tapped("106-fix-timing", phone, "Line the words up with the song", settleMs = 600) {
                Thread.sleep(400); org.robolectric.shadows.ShadowLooper.idleMainLooper(); compose.waitForIdle()
                compose.onNode(androidx.compose.ui.test.hasText("Third line, short"), useUnmergedTree = true).performClickSafely()
            }
            // Nothing is playing here, so the place is 0: the line timed at 18 seconds was tapped at 0.
            org.junit.Assert.assertEquals(-18_400L, Lyrics.shift(t.id))
        } finally { PlayPrefs.lyricsOnCover = false }
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedTurnedOver() {
        albumOf("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        tapped("103-turned-over", albumPage("Loren Allred", "Never Enough (The Remixes)"), settleMs = 400)
        compose.onRoot(useUnmergedTree = true).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, 180.dp.toPx())) }
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/103-turned-over.png")
        compose.onNode(androidx.compose.ui.test.hasText("Tap to turn back"), useUnmergedTree = true).assertExists()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedOneSongMenu() {
        albumOf("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        tapped("97-one-song-menu", albumPage("Loren Allred", "Never Enough (The Remixes)"), "Everything you can do with it", settleMs = 400)
        compose.onAllNodes(androidx.compose.ui.test.hasText("Go to the album"), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isEmpty()) }
        compose.onNode(androidx.compose.ui.test.hasText("Song info and edit"), useUnmergedTree = true).assertExists()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedAlbumMenu() {
        tapped("98-album-menu", albumPage("Northern Skies", "Midnight Horizons"), "More", settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("The whole album", substring = true), useUnmergedTree = true).assertExists()
        compose.onNode(androidx.compose.ui.test.hasText("Shuffle"), useUnmergedTree = true).assertExists()
    }
    // Kevin's marked picture, 16 December 2026, 23:39: Play on the songs, Shuffle in the ⋮, the ⋮ at the top right.
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedAlbumPage() {
        tapped("107-album-page", albumPage("Northern Skies", "Midnight Horizons"), settleMs = 400)
        compose.onAllNodes(androidx.compose.ui.test.hasText("Play"), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isEmpty()) }
        val play = androidx.compose.ui.test.SemanticsMatcher("play sign") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label in setOf("Play", "Pause") }
        org.junit.Assert.assertTrue("a sign a song", compose.onAllNodes(play, useUnmergedTree = true).fetchSemanticsNodes().size >= 2)
    }
    // Kevin's marked picture, 17 December 2026: "Delete from device".
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedDeleteFromDevice() {
        val songs = Scanner.data.tracks.filter { it.album == "Midnight Horizons" }
        val put = Offline::class.java.declaredMethods.first { it.name.startsWith("setSaved") }.apply { isAccessible = true }
        val before = Offline.saved
        put.invoke(Offline, before + songs.map { it.id })
        try {
            tapped("110-delete-from-device", albumPage("Northern Skies", "Midnight Horizons"), "More", settleMs = 400)
            compose.onNode(androidx.compose.ui.test.hasText("Delete from device"), useUnmergedTree = true).assertExists()
        } finally { put.invoke(Offline, before) }
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedArtistPage() = tapped("108-artist-page", listOf(Screen.Home, Screen.ArtistPage("Northern Skies")), settleMs = 400)
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedPlaylistPage() {
        noPlaylists()
        val p = Playlists.create("Driving home", listOf("song2", "song3", "song4"))
        tapped("109-playlist-page", listOf(Screen.Home, Screen.PlaylistPage(p.id)), settleMs = 400)
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedRemix() {
        val t = marked("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        Scanner.dataForPictures(Scanner.data.copy(tracks = Scanner.data.tracks.map { if (it.id == t.id) it.copy(genre = "Soundtrack") else it }))
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        tapped("99-remix-sound", phone, settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("Dance"), useUnmergedTree = true).assertExists()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSmartEpisodes() {
        SmartLists.save(SmartLists.READY.first { it.name == "Top shows" }.copy(id = "top"))
        tapped("100-top-shows", listOf(Screen.Home, Screen.SmartList("top")), settleMs = 400)
        // The half-heard show is the only one listened to, so it alone is in the list.
        compose.onAllNodes(androidx.compose.ui.test.hasText("The Quiet Hour"), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isNotEmpty()) }
        compose.onAllNodes(androidx.compose.ui.test.hasText("Makers' Table"), useUnmergedTree = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isEmpty()) }
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSmartSongs() {
        SmartLists.save(SmartLists.READY.first { it.name == "Most played" }.copy(id = "most"))
        tapped("101-smart-songs", listOf(Screen.Home, Screen.SmartList("most")), settleMs = 400)
    }
    @Config(qualifiers = "w360dp-h1300dp-xhdpi") @Test fun markedPodcastPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        SmartLists.save(SmartLists.List("s3", "podcasts playlist", order = "random", kind = "episodes"))
        tapped("111-podcasts", listOf(Screen.Home), want = "tab:PODCASTS", settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("podcasts playlist"), useUnmergedTree = true).assertExists()
        org.junit.Assert.assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("most played - set pl"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedBookPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.READY.first { it.name == "Books to finish" }.copy(id = "b"))
        tapped("112-books", listOf(Screen.Home, Screen.Books), "Library", settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("Books to finish"), useUnmergedTree = true).assertExists()
    }
    // Kevin's marked picture, 17 December 2026: the cog circled, "put into more".
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSettingsInMore() {
        tapped("113-more", listOf(Screen.Home), "More", settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("Settings"), useUnmergedTree = true).assertIsDisplayed()
        org.junit.Assert.assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Settings"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedReadyMade() {
        noPlaylists()
        tapped("102-ready-made", listOf(Screen.Home, Screen.SmartEdit("new:episodes")), settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("Top shows"), useUnmergedTree = true).performClickSafely()
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasText("Your top 5 shows", substring = true), useUnmergedTree = true).assertExists()
        org.junit.Assert.assertEquals(1, SmartLists.all().size)
    }
    private fun toMakeAPlaylist() {
        val list = compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("YOUR PLAYLISTS")), useUnmergedTree = true)
        list[list.fetchSemanticsNodes().size - 1].performScrollToNode(androidx.compose.ui.test.hasText("most played - set pl"))
        compose.waitForIdle()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedPlaylistsEmpty() {
        noPlaylists()
        tapped("93-playlists-none", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedPlaylistsMixed() {
        noPlaylists()
        Views.set(Tab.PLAYLISTS, Views.Layout.COVERS)
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        Playlists.create("Driving", listOf("song2", "song3"))
        tapped("94-playlists-covers", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
        toMakeAPlaylist()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/95-playlists-covers-foot.png")
        Views.set(Tab.PLAYLISTS, Views.Layout.LIST)
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedSoundtrack() {
        val t = marked("When the Going Gets Tough", "Billy Ocean", "The Jewel of the Nile")
        Scanner.dataForPictures(Scanner.data.copy(tracks = Scanner.data.tracks.map { if (it.id == t.id) it.copy(genre = "Soundtrack") else it } + song(8, "Suddenly", "Billy Ocean", "Suddenly").copy(genre = "Soul")))
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        Sound.following = Sound.whyWords(Sound.profile(Sound.Kind.MUSIC), Scanner.data.tracks.first { it.id == t.id }, Scanner.data)
        tapped("91-eq-soundtrack", phone, "EQ", settleMs = 400)
        compose.onNode(androidx.compose.ui.test.hasText("as for other Billy Ocean songs", substring = true), useUnmergedTree = true).assertExists()
    }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedBook() { playBook(); tapped("88-book", phone, settleMs = 400) }
    @Config(qualifiers = "w360dp-h765dp-xhdpi") @Test fun markedEpisode() { playEpisode(); tapped("89-episode", phone, settleMs = 400) }
}
