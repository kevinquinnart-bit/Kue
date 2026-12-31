// v2026.12.31
package art.kquinn.kuesounds

import java.util.Locale
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.hasScrollToIndexAction
import org.robolectric.Shadows.shadowOf
import android.os.SystemClock
import android.media.session.PlaybackState
import android.content.IntentFilter
import android.content.Intent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.gson.Gson
import java.io.File
import org.junit.Assert
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Pictures of KueSounds' main screens at a phone's size, made after each build so they can be looked at. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xxhdpi")
class ScreensTest : Pictures() {
    @Test fun home() = picture("1-home", listOf(Screen.Home))

    @Test fun podcasts() = picture("2-podcasts", listOf(Screen.Home), "tab:PODCASTS")

    @Test fun sleep() = picture("3-sleep", listOf(Screen.Home, Screen.Relax("sleep")))

    @Test fun mixer() = picture("4-mixer", listOf(Screen.Home, Screen.RelaxMix("sleep", "")))

    @Test
    fun nowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(
            t.id,
            t.title,
            t.artist,
            t.album,
            t.durationMs,
            Scanner.artForTrack(t)?.let { Uri.fromFile(it) },
        )
        picture("5-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }

    @Test fun settings() = picture("6-settings", listOf(Screen.Home, Screen.Settings))

    @Test fun book() = picture("7-book", listOf(Screen.Home, Screen.BookPage("b1")))

    @Test fun albums() = picture("8-albums", listOf(Screen.Home), "tab:ALBUMS")

    @Test fun songs() = picture("9-songs", listOf(Screen.Home), "tab:SONGS")

    @Test fun radio() = picture("10-radio", listOf(Screen.Home), "tab:RADIO")

    // Radio's parts, with stations and countries made up as the directory gives them, so it isn't asked.
    private fun radioPart(name: String, vararg taps: String) {
        Locale.setDefault(Locale.UK)
        fun station(n: Int, called: String, tags: String) = Radio.Station("$n", called, "https://x$n", "", tags, "GB", 128)
        val all =
            listOf(
                station(1, "Harbour FM", "ballads, celtic, irish folk, and a good deal more"),
                station(2, "The Late Station with a Very Long Name Indeed", "news"),
                station(3, "Hill Radio", ""),
                station(4, "Coast 97", "pop, rock"),
            )
        Sync.putAll(all.associate { "radio:" + it.id to Gson().toJson(it) })
        OnlineUi.answered["PLACES"] =
            listOf("US" to 7_120, "DE" to 5_410, "GB" to 1_990, "FR" to 1_850, "ES" to 990, "IE" to 210).map { (c, n) ->
                Radio.Group(c, c, n)
            }
        OnlineUi.answered["T:jazz"] = all
        tapped(name, listOf(Screen.Home), *taps, want = "tab:RADIO", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun radioFavourites() = radioPart("140-radio-favourites")

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun radioGenres() = radioPart("141-radio-genres", "Genres")

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun radioJazz() = radioPart("142-radio-jazz", "Genres", "Jazz")

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun radioPlaces() = radioPart("143-radio-places", "Places")

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun radioSearch() = radioPart("144-radio-search", "Search")

    @Test fun playlists() = picture("11-playlists", listOf(Screen.Home), "tab:PLAYLISTS")

    @Test fun books() = picture("12-books", listOf(Screen.Home, Screen.Books))

    @Test
    fun album() =
        picture(
            "13-album",
            listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))),
        )

    @Test fun show() = picture("14-show", listOf(Screen.Home, Screen.ShowPage("feed1")))

    @Test fun smartEdit() = picture("15-smart-list", listOf(Screen.Home, Screen.SmartEdit("")))

    @Test fun stats() = picture("16-stats", listOf(Screen.Home, Screen.Stats))

    @Test fun tags() = picture("17-tags", listOf(Screen.Home, Screen.Tags))

    // The same pages with very long names, to catch words cut off or running into each other.
    @Test fun longHome() = picture("L1-home", listOf(Screen.Home))

    @Test
    fun longNowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(
            t.id,
            t.title,
            t.artist,
            t.album,
            t.durationMs,
            Scanner.artForTrack(t)?.let { Uri.fromFile(it) },
        )
        picture("L2-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }

    @Test fun longSongs() = picture("L3-songs", listOf(Screen.Home), "tab:SONGS")

    @Test fun longAlbums() = picture("L4-albums", listOf(Screen.Home), "tab:ALBUMS")

    @Test
    fun longAlbum() =
        picture(
            "L5-album",
            listOf(
                Screen.Home,
                Screen.AlbumPage(
                    Library.albumKey(
                        "Florence Whitaker-Montgomery and the Midnight Orchestra of Lights",
                        "Everything We Never Said Out Loud: The Complete Recordings 1998–2024",
                    )
                ),
            ),
        )

    @Test fun longPodcasts() = picture("L6-podcasts", listOf(Screen.Home), "tab:PODCASTS")

    @Test fun longShow() = picture("L7-show", listOf(Screen.Home, Screen.ShowPage("feed1")))

    @Test fun longBooks() = picture("L8-books", listOf(Screen.Home, Screen.Books))

    @Test fun longBook() = picture("L9-book", listOf(Screen.Home, Screen.BookPage("b1")))

    // The largest text: KueSounds' own largest (Settings › Look) with the phone's text set larger too.
    @Config(fontScale = 1.3f) @Test fun bigHome() = picture("B1-home", listOf(Screen.Home))

    @Config(fontScale = 1.3f)
    @Test
    fun bigNowPlaying() {
        val t = Scanner.data.tracks.first()
        Playing.forPictures(
            t.id,
            t.title,
            t.artist,
            t.album,
            t.durationMs,
            Scanner.artForTrack(t)?.let { Uri.fromFile(it) },
        )
        picture("B2-now-playing", listOf(Screen.Home, Screen.NowPlaying))
    }

    @Config(fontScale = 1.3f) @Test fun bigPodcasts() = picture("B3-podcasts", listOf(Screen.Home), "tab:PODCASTS")

    @Config(fontScale = 1.3f) @Test fun bigSongs() = picture("B4-songs", listOf(Screen.Home), "tab:SONGS")

    @Config(fontScale = 1.3f) @Test fun bigSleep() = picture("B5-sleep", listOf(Screen.Home, Screen.Relax("sleep")))

    @Config(fontScale = 1.3f)
    @Test
    fun bigMixer() = picture("B6-mixer", listOf(Screen.Home, Screen.RelaxMix("sleep", "")))

    @Config(fontScale = 1.3f) @Test fun bigBook() = picture("B7-book", listOf(Screen.Home, Screen.BookPage("b1")))

    @Config(fontScale = 1.3f) @Test fun bigSettings() = picture("B8-settings", listOf(Screen.Home, Screen.Settings))

    @Config(fontScale = 1.3f) @Test fun bigShow() = picture("B9-show", listOf(Screen.Home, Screen.ShowPage("feed1")))

    @Config(fontScale = 1.3f) @Test fun bigStats() = picture("B10-stats", listOf(Screen.Home, Screen.Stats))

    // More pages, some drawn tall so a whole Settings section shows.
    @Test fun artist() = picture("21-artist", listOf(Screen.Home, Screen.ArtistPage("Northern Skies")))

    @Test fun episode() = picture("22-episode", listOf(Screen.Home, Screen.EpisodePage("ep30")))

    @Test fun findPodcast() = picture("23-find-podcast", listOf(Screen.Home, Screen.PodcastFind))

    @Test
    fun clips() {
        Clips.save(
            Clips.Clip(
                "c1",
                "ep30",
                600_000,
                630_000,
                "Episode 40: The quiet we carry",
                "Off The Record",
                System.currentTimeMillis(),
            )
        )
        picture("24-clips", listOf(Screen.Home, Screen.Clips))
    }

    @Test
    fun smartEpisodes() {
        SmartLists.save(
            SmartLists.List(
                "s1",
                "Not heard yet",
                listOf(SmartLists.Rule("notPlayed", "")),
                false,
                "newest",
                100,
                "episodes",
            )
        )
        picture("25-smart-episodes", listOf(Screen.Home, Screen.SmartList("s1")))
    }

    @Test fun wakeUp() = picture("26-wake-up", listOf(Screen.Home, Screen.WakeUp))

    @Test fun car() = picture("27-car", listOf(Screen.Home, Screen.Car))

    @Config(qualifiers = "w412dp-h2400dp-xxhdpi")
    @Test
    fun soundProfiles() {
        Sound.change(Sound.Kind.MUSIC) {
            it.copy(
                eqOn = true,
                parametric = true,
                peaks = listOf(Sound.Peak(80, 4f, 1.5f), Sound.Peak(1_000, -3f, 1f), Sound.Peak(8_000, 5f, 2f)),
            )
        }
        Ui.settingsAt = "app|Sound profiles"
        tapped("28-sound-profiles", listOf(Screen.Home, Screen.Settings), settleMs = 300)
    }

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun playbackSettings() {
        Ui.settingsAt = "app|Playback"
        tapped("29-playback-settings", listOf(Screen.Home, Screen.Settings), settleMs = 300)
    }

    // The rest of the sounds, a mix with layers, and every Settings group opened. How do you feel?: each question, then
    // the mix.
    @Test
    fun mood1() {
        MoodUi.fresh()
        picture("70-mood-feel", listOf(Screen.Home, Screen.Mood))
    }

    @Test
    fun mood2() {
        MoodUi.fresh()
        tapped("71-mood-doing", listOf(Screen.Home, Screen.Mood), "Happy", settleMs = 600)
    }

    @Test
    fun mood3() {
        MoodUi.fresh()
        tapped("72-mood-kind", listOf(Screen.Home, Screen.Mood), "Happy", "Nothing special", settleMs = 600)
    }

    @Test
    fun mood4() {
        MoodUi.fresh()
        tapped("73-mood-mix", listOf(Screen.Home, Screen.Mood), "Happy", "Nothing special", "Anything", settleMs = 900)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun makePlaylist() = tapped("74-make-playlist", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 600)

    // The boxes, now sheets from the bottom.
    @Test
    fun addToPlaylist() =
        tapped(
            "75-add-to-playlist",
            listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))),
            "Everything you can do with it",
            "Add to playlist",
        )

    @Test fun namePlaylist() = tapped("76-name-playlist", listOf(Screen.Home), "New", want = "tab:PLAYLISTS")

    @Test
    fun equaliserPage() {
        playSong()
        tapped(
            "77-equaliser",
            listOf(Screen.Home, Screen.NowPlaying),
            "Sound:",
            "Equaliser and effects",
            settleMs = 600,
        )
    }

    @Test
    fun albumInfoPage() =
        tapped(
            "78-album-info",
            listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))),
            "More",
            "Album info",
            settleMs = 600,
        )

    // The song's story over the cover, asked of Wikipedia for real.
    @OptIn(ExperimentalRoborazziApi::class)
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun story() {
        val t = song(1, "Let It Snow", "Frank Sinatra", "Let It Snow")
        // Found first, so the picture has its words.
        Story.init(ApplicationProvider.getApplicationContext())
        Story.of(t.title, t.artist)
        compose.setContent {
            Box(Modifier.size(312.dp).background(Color(0xFF8A5070))) {
                Ui.SongInfo(t, true) {}
            }
        }
        compose.waitForIdle()
        Thread.sleep(1500)
        ShadowLooper.idleMainLooper()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/80-story.png")
    }

    // An album's details and story over its cover, and an artist beside their picture. The stories are made up and kept
    // first, as Wikipedia's would be, so nothing is asked of it.
    private fun stories() {
        Story.init(c)
        val url = "https://en.wikipedia.org/wiki/Northern_Skies"
        Story.kept("The album", "album|midnight horizons|northern skies") {
            Story.Told(
                "The album",
                "Midnight Horizons",
                "Midnight Horizons is the third album by the made-up band Northern Skies. " +
                    "It was recorded in a barn over one wet winter, with the rain left in. ".repeat(4),
                url,
            )
        }
        Story.kept("The artist", "artist|northern skies") {
            Story.Told(
                "The artist",
                "Northern Skies",
                "Northern Skies are a made-up band from a town by the sea, formed by two friends who met at school. " +
                    "They have made three albums, each of them in a different barn, and play every summer. ".repeat(4),
                url,
            )
        }
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun albumI() {
        stories()
        val page = Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))
        tapped("122-album-i", listOf(Screen.Home, page), "About the album", settleMs = 900)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun artistBeside() {
        stories()
        tapped("123-artist", listOf(Screen.Home, Screen.ArtistPage("Northern Skies")), settleMs = 900)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun artistWhole() {
        stories()
        val page = Screen.ArtistPage("Northern Skies")
        tapped("124-artist-whole", listOf(Screen.Home, page), "More about Northern Skies", settleMs = 900)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun songI() {
        Story.init(c)
        playSong()
        tapped("125-song-i", listOf(Screen.Home, Screen.NowPlaying), "About the song", settleMs = 900)
    }

    // Audible's audiobooks: not let in yet, its player worked from here, and its books among the others.
    private fun audible(at: Audible.Door, playing: Boolean = true) {
        shadowOf(c.packageManager).apply {
            val front = ComponentName(Audible.APP, "Front")
            addActivityIfNotPresent(front)
            addIntentFilterForActivity(
                front,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            )
        }
        val cover = { n: Int -> cover("audible$n", 0xFF1D3557.toInt() + n * 0x301000, 0xFFE9C46A.toInt()).path }
        val books =
            listOf(
                Audible.Book("Harbour Lights", "Ann Reed", "1", true, cover = cover(1), share = 0.4f, at = 5),
                Audible.Book("The Long Way Over", "Peter Marsh", "2", true, cover = cover(2)),
                Audible.Book("Small Hours", "L. Mercer", "3", true),
            )
        val can =
            PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS
        Audible.forPictures(
            if (at == Audible.Door.SHUT) emptyList() else books,
            if (at == Audible.Door.SHUT) null
            else
                Audible.Now(
                    "Harbour Lights",
                    "Ann Reed",
                    "Chapter 4",
                    1_860_000,
                    734_000,
                    SystemClock.elapsedRealtime(),
                    playing = playing,
                    can = can,
                    chapters = (1L..9L).map { Audible.Chapter(it, "Chapter $it") },
                    chapterId = 4,
                    part = 4,
                    parts = 9,
                    extras = listOf(Audible.Extra("clip", "Clip")),
                ),
            at,
        )
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audiblePlaying() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("126-audible", listOf(Screen.Home, Screen.Books, Screen.AudiblePage), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audiblePlayer() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("131-audible-player", listOf(Screen.Home, Screen.AudiblePlayer), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleSleepBox() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("132-audible-sleep", listOf(Screen.Home, Screen.AudiblePlayer), "Sleep timer", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleMore() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("133-audible-more", listOf(Screen.Home, Screen.AudiblePlayer), "More", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleMarks() {
        audible(Audible.Door.OPEN, playing = false)
        Audible.addMark(Audible.markHere()!!.copy(note = "The bit about the boat"))
        tapped("134-audible-marks", listOf(Screen.Home, Screen.AudiblePlayer), "Bookmarks · 1", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleChapters() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("135-audible-chapters", listOf(Screen.Home, Screen.AudiblePlayer), "Chapters", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleDetails() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("136-audible-details", listOf(Screen.Home, Screen.AudiblePlayer), "About the book", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleCar() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("137-audible-car", listOf(Screen.Home, Screen.AudiblePlayer), "Car mode", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun bigAudiblePlayer() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("138-big-audible-player", listOf(Screen.Home, Screen.AudiblePlayer), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleAsks() {
        audible(Audible.Door.SHUT)
        tapped("127-audible-asks", listOf(Screen.Home, Screen.Books, Screen.AudiblePage), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleInLibrary() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("128-audible-library", listOf(Screen.Home, Screen.Books), "Library", settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun audibleInContinue() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("129-audible-continue", listOf(Screen.Home, Screen.Books), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun bigAudible() {
        audible(Audible.Door.OPEN, playing = false)
        tapped("130-big-audible", listOf(Screen.Home, Screen.Books, Screen.AudiblePage), settleMs = 500)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun moreOnOnePage() {
        playSong()
        tapped("82-more-one-page", listOf(Screen.Home, Screen.NowPlaying), "More")
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun playerWithInfo() {
        playSong()
        tapped("84-player-with-i", listOf(Screen.Home, Screen.NowPlaying))
    }

    /** What Wikipedia gives for songs of many kinds, to see that each is the right one. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Config(qualifiers = "w412dp-h2400dp-xxhdpi")
    @Test
    fun storyFinds() {
        val asked =
            listOf(
                Triple("Let It Snow", "Frank Sinatra", "Let It Snow"),
                Triple("Am I Losing You", "Jim Reeves", "Am I Losing You"),
                Triple("2000 Miles", "Pretenders", "Learning to Crawl"),
                Triple("Stay", "Rihanna", "Unapologetic"),
                Triple("Never Enough", "Loren Allred", "The Greatest Showman"),
                Triple(
                    "Fairytale of New York (feat. Kirsty MacColl)",
                    "The Pogues",
                    "If I Should Fall from Grace with God",
                ),
                Triple("Islands in the Stream", "Kenny Rogers & Dolly Parton", "Eyes That See in the Dark"),
                Triple("My Heart Will Go On", "Celine Dion", "Titanic"),
                Triple("The Fields of Athenry", "Paddy Reilly", "The Fields of Athenry"),
                Triple("For the Love of a Princess", "James Horner", "Braveheart"),
                Triple("Hello", "Adele", "25"),
                Triple("Shakedown (Remastered)", "Bob Seger", "Beverly Hills Cop II"),
            )
        val out =
            asked.joinToString("\n\n") { (s, a, al) ->
                "$s / $a / $al" +
                    listOf(Story.of(s, a), Story.ofAlbum(al, a), Story.ofArtist(a)).joinToString("") { r ->
                        "\n  " +
                            (r.told?.let { it.about + ": " + it.page + " · " + it.text.take(90) }
                                ?: if (r.lost) "LOST" else "none")
                    }
            }
        println("STORIES\n$out")
        compose.setContent {
            BasicText(
                out,
                style =
                    TextStyle(
                        color = Color.Black,
                        fontSize = TextUnit(13f, TextUnitType.Sp),
                    ),
                modifier = Modifier,
            )
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/81-story-finds.png")
    }

    // A playlist's page, and accounts filled in (made-up keys) folded to a line with a tick.
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun playlistPage() =
        tapped("85-playlist", listOf(Screen.Home, Screen.PlaylistPage(Playlists.all().first().id)), settleMs = 900)

    @Config(qualifiers = "w360dp-h1900dp-xhdpi")
    @Test
    fun accountsFilled() {
        SpotifyLink.init(c)
        AiSort.init(c)
        SpotifyLink.clientId("0123456789abcdef0123456789abcdef")
        AiSort.key = "AIzaMadeUpForThePicture"
        settingsGroup("86-accounts-filled", "account|")
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun spotifyImport() {
        SpotifyLink.init(c)
        SpotifyLists.init(c)
        tapped("87-spotify-import", listOf(Screen.Home), "Spotify", want = "tab:PLAYLISTS", settleMs = 600)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun homeOnHisPhone() = tapped("88-home", listOf(Screen.Home), settleMs = 900)

    /** One card a button, in the buttons' order and round to the first again, and each lights its own. */
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun homeButtonsFollowTheCards() {
        Sync.putAll(
            mapOf(
                "radio:1" to
                    Gson().toJson(Radio.Station("1", "Harbour FM", "https://x", "", "Folk, talk", "Ireland", 128))
            )
        )
        tapped("139-home-card-1", listOf(Screen.Home), settleMs = 900)
        val cards = compose.onAllNodes(hasScrollToIndexAction())[0]
        for (i in 2..6) {
            cards.performTouchInput { swipeLeft(right * 0.8f, right * 0.2f, durationMillis = 200) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1_000)
            captureScreenRoboImage("build/outputs/roborazzi/139-home-card-$i.png")
        }
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun soundMenu() {
        playSong()
        tapped("89-sound-menu", listOf(Screen.Home, Screen.NowPlaying), "Sound:", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun musicMore() = tapped("109-music-more", listOf(Screen.Home), want = "tab:MORE", settleMs = 400)

    /** Playlists on Home opens the playlists. */
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun homeToPlaylists() {
        tapped("110-home-to-playlists", listOf(Screen.Home), "Playlists", settleMs = 600)
        Assert.assertTrue(
            compose.onAllNodes(hasText("YOUR PLAYLISTS"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        )
    }

    /** A cover is asked about before it is set, and No leaves it alone; then the tick at the end. */
    private fun pickedCover(name: String, vararg after: String, then: () -> Unit = {}) {
        playSong()
        val pic =
            File(c.cacheDir, "a-cover.png").apply {
                outputStream().use {
                    Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
                        .apply { eraseColor(0xFF8A5070.toInt()) }
                        .compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        tapped(
            name,
            listOf(Screen.Home, Screen.NowPlaying),
            "More",
            "Song info & edit",
            "Choose the cover",
            settleMs = 600,
        ) {
            FixByHandUi.sharedPicture = Uri.fromFile(pic)
            compose.waitUntil(10_000) {
                ShadowLooper.idleMainLooper()
                compose.onAllNodes(hasText("Do you want this cover set?")).fetchSemanticsNodes().isNotEmpty()
            }
            for (t in after) {
                compose.onAllNodes(hasText(t), useUnmergedTree = true)[0].performClickSafely()
                compose.waitForIdle()
            }
            then()
        }
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi") @Test fun coverAsked() = pickedCover("111-cover-asked")

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun coverNo() {
        pickedCover("112-cover-no", "No, pick another")
        Assert.assertTrue(compose.onAllNodes(hasText("Do you want this cover set?")).fetchSemanticsNodes().isEmpty())
        Assert.assertEquals("nothing was set", "", Ui.coverState)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun coverSet() {
        // The writing itself needs the Drive, so its end is given here.
        try {
            pickedCover("113-cover-set", "Yes, set it") {
                Ui.coverNote = "Saved into 1 file."
                Ui.coverState = "set"
            }
        } finally {
            Ui.coverState = ""
            Ui.coverNote = ""
        }
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun albumsHead() = tapped("114-albums-head", listOf(Screen.Home), want = "tab:ALBUMS", settleMs = 400)

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun podcastsHead() = tapped("115-podcasts-head", listOf(Screen.Home), "Podcasts", settleMs = 600)

    @Test fun relax() = picture("31-relax", listOf(Screen.Home, Screen.Relax("relax")))

    @Test fun focus() = picture("32-focus", listOf(Screen.Home, Screen.Relax("focus")))

    @Test fun meditate() = picture("33-meditate", listOf(Screen.Home, Screen.Relax("meditate")))

    @Config(qualifiers = "w412dp-h1600dp-xxhdpi")
    @Test
    fun mixLayers() {
        Relax.saveMix(
            "Stormy night",
            mapOf("rain" to 0.8f, "wind" to 0.4f, "brown" to 0.25f),
            mapOf("rain" to -0.4f, "wind" to 0.6f),
        )
        picture("34-mix-layers", listOf(Screen.Home, Screen.RelaxMix("sleep", "Stormy night")))
    }

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setAccount() = settingsGroup("35-settings-account", "account|Where things come from")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi") @Test fun setLook() = settingsGroup("36-settings-look", "look|")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setLibrary() = settingsGroup("37-settings-library", "app|Library tools")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setSync() = settingsGroup("38-settings-sync", "app|Sync and downloads")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setBackup() = settingsGroup("39-settings-backup", "backup|Backup")

    /** With all the music kept, favourites and playlists are on too, and can't be tapped off. */
    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun setKeepAll() {
        val rules = c.getSharedPreferences("offline", Context.MODE_PRIVATE)
        Playlists.create("Sunday", listOf("song1", "song2"))
        rules.edit().putBoolean("all", true).commit()
        Offline.loadRules()
        try {
            settingsGroup("120-settings-keep-all", "backup|Keep on this device")
            for (name in listOf("Favourites", "Sunday")) compose
                .onNode(hasText(name) and isToggleable())
                .assertIsOn()
                .assertIsNotEnabled()
        } finally {
            rules.edit().remove("all").commit()
            Offline.loadRules()
        }
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun setHelpOnHisPhone() = settingsGroup("121-settings-help", "help|Version and updates")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setPrivacy() = settingsGroup("40-settings-privacy", "privacy|What leaves this phone")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setHelp() = settingsGroup("41-settings-help", "help|Version and updates")

    @Config(qualifiers = "w412dp-h2000dp-xxhdpi")
    @Test
    fun setNotices() = settingsGroup("42-settings-notices", "notices|")

    // The Edit page and Song info, all of each; an album's too.
    @Config(qualifiers = "w360dp-h2000dp-xhdpi")
    @Test
    fun editSong() {
        playSong()
        Fixer.forPictures = inFile()
        try {
            tapped(
                "116-edit-song",
                listOf(Screen.Home, Screen.NowPlaying),
                "More",
                "Song info & edit",
                "Every detail in the file",
                settleMs = 900,
            )
            for (t in
                listOf(
                    "Name it by its sound",
                    "Search the web",
                    "Covers found for it",
                    "Picture file",
                    "Picture link",
                    "Delete the file",
                    "Sound quality",
                    "Song name",
                )) compose.onAllNodes(hasText(t), useUnmergedTree = true)[0].assertExists()
        } finally {
            Fixer.forPictures = null
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Config(qualifiers = "w360dp-h2000dp-xhdpi")
    @Test
    fun editAlbum() {
        Fixer.forPictures = inFile()
        try {
            val songs = Scanner.data.tracks.filter { it.album == "Midnight Horizons" }
            compose.setContent { FixByHandUi.Page(songs, "Midnight Horizons", "No cover found anywhere") {} }
            compose.waitForIdle()
            Thread.sleep(900)
            ShadowLooper.idleMainLooper()
            compose.waitForIdle()
            captureScreenRoboImage("build/outputs/roborazzi/117-edit-album.png")
        } finally {
            Fixer.forPictures = null
        }
    }

    @Config(qualifiers = "w360dp-h2000dp-xhdpi")
    @Test
    fun songInfoAll() {
        playSong()
        tapped("118-song-info-all", listOf(Screen.Home, Screen.NowPlaying), "More", "Song info & edit", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h806dp-xhdpi")
    @Test
    fun relaxRows() = tapped("119-relax-rows", listOf(Screen.Home, Screen.Relax("meditate")), settleMs = 400)

    /** Opens [page] over Home, pulls down on the words [on] with a finger, and checks the page has gone. */
    private fun pulledClosed(page: Screen, on: String, gone: Boolean = true, far: Float = 700f) {
        Ui.startStack = listOf(Screen.Home, page)
        compose.setContent { Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {}) }
        compose.waitForIdle()
        val label = "Recently played"
        Assert.assertTrue(
            "starts on the page",
            compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isEmpty(),
        )
        compose.onAllNodes(hasText(on), useUnmergedTree = true)[0].performTouchInput {
            down(center)
            repeat(20) {
                moveBy(Offset(0f, far / 20))
                advanceEventTime(16)
            }
            advanceEventTime(200)
            up()
        }
        compose.waitForIdle()
        val home = compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        Assert.assertEquals("closed by a pull on $on", gone, home)
        println("pulls: $on ok")
    }

    @Test
    fun pullShowByName() = pulledClosed(Screen.ShowPage("feed1"), Podcasts.shows.first { it.feed == "feed1" }.title)

    @Test fun pullEpisodeByName() = pulledClosed(Screen.EpisodePage("ep30"), Podcasts.find("ep30")!!.title)

    @Test
    fun pullRecentByName() = pulledClosed(Screen.PlaylistPage(Playlists.all().first().id), Playlists.all().first().name)

    @Test
    fun aSmallPullSpringsBack() =
        pulledClosed(Screen.EpisodePage("ep30"), Podcasts.find("ep30")!!.title, gone = false, far = 150f)

    @Test
    fun tapPlayerMenu() {
        playSong()
        tapped("51-player-menu", listOf(Screen.Home, Screen.NowPlaying), "More")
    }

    @Test
    fun tapUpNext() {
        playSong()
        tapped("52-up-next", listOf(Screen.Home, Screen.NowPlaying), "Queue")
    }

    @Test
    fun tapSongInfo() {
        playSong()
        tapped("53-song-info", listOf(Screen.Home, Screen.NowPlaying), "More", "Song info & edit")
    }

    @Test fun tapSearch() = tapped("54-search", listOf(Screen.Home), "Search everything")

    @Test
    fun tapSongMenu() =
        tapped(
            "62-song-menu",
            listOf(Screen.Home, Screen.AlbumPage(Library.albumKey("Northern Skies", "Midnight Horizons"))),
            "Everything you can do with it",
        )

    @Test
    fun tapAlbumsMenu() =
        tapped("63-album-menu", listOf(Screen.Home), "Everything you can do with it", want = "tab:ALBUMS")

    @Test
    fun tapNowPlayingSound() {
        playSong()
        tapped("64-player-sound", listOf(Screen.Home, Screen.NowPlaying), "Sound:")
    }

    // Volume in KueSounds turned down: the slider at the top of Sound, lit, with its share. Put back after, as the
    // setting is kept between pictures.
    @Test
    fun tapQuieter() {
        playSong()
        PlayPrefs.fineVolume = 30
        try {
            tapped("67-player-volume", listOf(Screen.Home, Screen.NowPlaying), "More", "Sound")
        } finally {
            PlayPrefs.fineVolume = 100
        }
    }

    @Test
    fun tapRate() {
        playSong()
        tapped("65-rate", listOf(Screen.Home, Screen.NowPlaying), "More", "Rated 1 of 5")
    }

    @Test
    fun tapSleepMenu() {
        playSong()
        tapped("66-sleep-menu", listOf(Screen.Home, Screen.NowPlaying), "Sleep")
    }

    @Test
    fun tapTagSong() {
        playSong()
        tapped("55-tag-song", listOf(Screen.Home, Screen.NowPlaying), "More", "Tag this song")
    }

    private fun playEpisode() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures(
            "pod:" + e.id,
            e.title,
            Podcasts.showOf(e)?.title.orEmpty(),
            "",
            e.durationSec * 1000L,
            null,
        )
    }

    private fun playBook() =
        Playing.forPictures(Books.PREFIX + "b1|1", "Chapter 2", "The Turning Tide", "The Turning Tide", 1_300_000, null)

    @Test
    fun tapClip() {
        playEpisode()
        tapped("56-make-clip", listOf(Screen.Home, Screen.NowPlaying), "Clip")
    }

    @Test
    fun podcastPlaying() {
        playEpisode()
        tapped("57-podcast-playing", listOf(Screen.Home, Screen.NowPlaying))
    }

    // Notifications off for KueSounds: the player says it can't be in the pull-down, with Turn on.
    @Test
    fun playerNotInPullDown() {
        playEpisode()
        PlayerNotice.problem = "off"
        try {
            tapped("70-not-in-pull-down", listOf(Screen.Home, Screen.NowPlaying))
        } finally {
            PlayerNotice.problem = ""
        }
    }

    // A shorter screen and a long name, which leave no room for the cover: it goes behind the words at the top.
    @Config(qualifiers = "w360dp-h745dp-xhdpi")
    @Test
    fun podcastPlayingShortPhone() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures(
            "pod:" + e.id,
            "Secrets of I'm a Celebrity Get Me Out of Here",
            "The Phone In Show with Iain Lee",
            "The Phone In Show with Iain Lee",
            e.durationSec * 1000L,
            Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt())),
        )
        tapped("68-podcast-short-phone", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000)
    }

    // A very long name: smaller until it fits, inside the box.
    @Config(qualifiers = "w360dp-h745dp-xhdpi")
    @Test
    fun podcastVeryLongNameShortPhone() {
        val e = Podcasts.find("ep30")!!
        Playing.forPictures(
            "pod:" + e.id,
            "1448 UFOs FOR DUMMIES: SOMEBODY SEND A COPY TO THE PENTAGON",
            "Richard Syrett's Strange Planet",
            "Richard Syrett's Strange Planet",
            e.durationSec * 1000L,
            Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt())),
        )
        tapped("71-podcast-very-long-name", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000)
    }

    // The same, after the player has moved on to another episode while open.
    @Config(qualifiers = "w360dp-h745dp-xhdpi")
    @Test
    fun podcastShortPhoneMovesOn() {
        val e = Podcasts.find("ep30")!!
        val art = Uri.fromFile(cover("show", 0xFF7A2E8C.toInt(), 0xFFE8A33D.toInt()))
        Playing.forPictures(
            "pod:" + e.id,
            "Secrets of I'm a Celebrity Get Me Out of Here",
            "The Phone In Show with Iain Lee",
            "The Phone In Show with Iain Lee",
            e.durationSec * 1000L,
            art,
        )
        tapped("69-podcast-short-phone-moved-on", listOf(Screen.Home, Screen.NowPlaying), settleMs = 2_000) {
            Playing.forPictures(
                "pod:other",
                "Why the Jungle Camp Is Harder Than It Looks on Television",
                "The Phone In Show with Iain Lee",
                "The Phone In Show with Iain Lee",
                e.durationSec * 1000L,
                art,
            )
        }
    }

    @Test
    fun bookPlaying() {
        playBook()
        tapped("58-book-playing", listOf(Screen.Home, Screen.NowPlaying))
    }

    @Test
    fun tapChapters() {
        playBook()
        tapped("59-chapters", listOf(Screen.Home, Screen.NowPlaying), "Chapters")
    }

    @Test
    fun tapBookmark() {
        playBook()
        tapped("60-bookmark", listOf(Screen.Home, Screen.NowPlaying), "Bookmark here")
    }

    @Test
    fun tapPodcastTags() {
        playEpisode()
        tapped("61-episode-tags", listOf(Screen.Home, Screen.NowPlaying), "Tags")
    }

    // Marked player pictures, at their phone's size.
    private val phone
        get() = listOf(Screen.Home, Screen.NowPlaying)

    private fun marked(
        title: String,
        artist: String = "Elvis Presley",
        album: String = "Little Sister",
        single: Boolean = false,
    ): Track {
        val t =
            song(9, title, artist, album)
                .copy(
                    fileName = "$artist - $title.mp3",
                    size = 9_200_000,
                    year = 1961,
                    composer = "Doc Pomus, Mort Shuman",
                )
        val d = Scanner.data
        val pic = cover("marked", 0xFF7FB7C9.toInt(), 0xFFE9D8B0.toInt()).path
        Scanner.dataForPictures(
            if (single) d.copy(tracks = d.tracks + t, singleArt = mapOf(t.id to pic))
            else
                d.copy(
                    tracks = d.tracks + t,
                    art = d.art + (Library.albumKey(Library.albumArtistOf(t), t.album) to pic),
                )
        )
        Playing.forPictures(t.id, t.title, t.artist, t.album, t.durationMs, null)
        return t
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedPlayer() {
        marked("(Marie's the Name) His Latest Flame")
        tapped("81-player-one-line", phone, settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSingleCover() {
        marked("Kayleigh (alternative mix)", "Marillion", "Kayleigh", single = true)
        tapped("82-player-single-cover", phone, settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedInfo() {
        marked("The Obvious Child", "Paul Simon", "The Rhythm of the Saints")
        tapped("83-player-info", phone, "About this song", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedDelete() {
        marked("Melodica", "Leama", "Melodica / Fabricate")
        tapped("84-delete", phone, "More", "Delete song", settleMs = 400)
    }

    // The song goes and the next one comes on while the box is open: it must still name the first song.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedDeleteThenNext() {
        val t = marked("Subterranean Homesick Blues", "Bob Dylan", "Bringing It All Back Home")
        tapped("85-delete-then-next", phone, "More", "Delete song", settleMs = 400) {
            Scanner.dataForPictures(Scanner.data.copy(tracks = Scanner.data.tracks.filter { it.id != t.id }))
            playSong()
        }
        compose
            .onNode(
                hasText("Bob Dylan - Subterranean Homesick Blues.mp3"),
                useUnmergedTree = true,
            )
            .assertExists()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSound() {
        marked("Carraroe Jig", "The Corrs", "Forgiven, Not Forgotten")
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        tapped("86-sound-list", phone, "Sound: Pop", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedEq() {
        val t = marked("Carraroe Jig", "The Corrs", "Forgiven, Not Forgotten")
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        Sound.presetForSong(t.id, Sound.presets.indexOfFirst { it.name == "Acoustic" })
        tapped("87-eq-this-song", phone, "EQ", settleMs = 400)
    }

    // A short push sideways on the words under the cover is taken as a swipe: with nothing lined up, it says so.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSwipe() {
        marked("Why Does It Always Rain on Me?", "Travis", "The Man Who")
        Ui.startStack = phone
        compose.setContent { Ui.App(signedIn = true, signingIn = false, signInProblem = "", onSignIn = {}) }
        compose.waitForIdle()
        compose.onNode(hasText("Why Does It Always Rain on Me?"), useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(-8.dp.toPx(), 1.dp.toPx())) }
            up()
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNode(hasText("That's the last one lined up"), useUnmergedTree = true).assertExists()
    }

    // A smart playlist made and no other: the page doesn't say there are none.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        SmartLists.save(SmartLists.List("s2", "Smart playlist"))
        SmartLists.save(SmartLists.List("s3", "podcasts playlist", order = "random", kind = "episodes"))
        tapped("90-playlists", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
        compose
            .onAllNodes(hasText("No playlists yet", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .let { Assert.assertTrue(it.isEmpty()) }
        compose.onNode(hasText("Playlists · 2"), useUnmergedTree = true).assertExists()
        // The podcasts one isn't music: it is in Podcasts.
        Assert.assertTrue(
            compose.onAllNodes(hasText("podcasts playlist"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
        // The ways to make one are round signs in view.
        for (w in listOf("New", "Smart", "YouTube", "Spotify", "Import")) compose
            .onNode(hasText(w), useUnmergedTree = true)
            .assertExists()
        compose
            .onNode(
                SemanticsMatcher("make") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == "New"
                },
                useUnmergedTree = true,
            )
            .performClickSafely()
        compose.waitForIdle()
        Thread.sleep(400)
        ShadowLooper.idleMainLooper()
        compose.waitForIdle()
        compose.onNode(hasText("Its name"), useUnmergedTree = true).assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/92-playlists-foot.png")
    }

    /** Any playlist another picture made, taken out: the app's parts are shared between them. */
    private fun noPlaylists() {
        for (l in SmartLists.all()) SmartLists.forget(l.id)
        for (l in Playlists.all()) Playlists.delete(l.id)
    }

    private fun albumOf(title: String, artist: String, album: String) {
        marked(title, artist, album)
        Playing.forPictures("", "", "", "", 0, null)
    }

    private fun albumPage(artist: String, album: String) =
        listOf(Screen.Home, Screen.AlbumPage(Library.albumKey(artist, album)))

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedOneSong() {
        albumOf("Kayleigh", "Marillion", "Kayleigh")
        tapped("96-one-song", albumPage("Marillion", "Kayleigh"), settleMs = 400)
    }

    // Marked picture, 23:01: "Slow vertical auto scroll".
    @Test
    fun markedSlowScroll() {
        android.provider.Settings.Global.putFloat(
            c.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        val scroll = ScrollState(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Motion.SlowScroll(scroll, "one")
            Column(Modifier.height(100.dp).verticalScroll(scroll)) {
                Spacer(Modifier.height(180.dp))
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        Assert.assertEquals("waits first", 0, scroll.value)
        compose.mainClock.advanceTimeBy(3_000)
        Assert.assertTrue(
            "on its way, slowly: " + scroll.value + " of " + scroll.maxValue,
            scroll.value in 1 until scroll.maxValue,
        )
        compose.mainClock.advanceTimeBy(3_500)
        Assert.assertEquals("gets to the end", scroll.maxValue, scroll.value)
        compose.mainClock.advanceTimeBy(4_000)
        Assert.assertEquals("and back to the top", 0, scroll.value)
    }

    // Marked picture, 22:58: "Artwork", Kayleigh with no cover on Recently played.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedRecent() {
        val t = marked("Kayleigh", "Marillion", "", single = true)
        Smart.played(t.id)
        tapped("104-recently-played", listOf(Screen.Home), settleMs = 400)
    }

    /** Karaoke with made-up words: no real song's words are kept in the code. */
    private fun karaoke(): Track {
        val t =
            marked(
                "Up the Long Hill",
                "The Low Tides and Mara Vale",
                "Harbour Songs: Music From the Original Stage Play",
            )
        val lines =
            listOf(
                "Here is the first line to sing",
                "The second one is a little bit longer",
                "",
                "Third line, short",
                "Then a fourth that goes on for a while",
                "Fifth",
                "And the sixth to finish",
            )
        Lyrics.setShift(t.id, 0)
        Lyrics.keptFile(t.id)!!.writeText(
            Gson()
                .toJson(
                    mapOf(
                        "syncedLyrics" to
                            lines
                                .mapIndexed { i, l -> "[00:" + String.format("%02d", i * 6) + ".00] " + l }
                                .joinToString("\n")
                    )
                )
        )
        PlayPrefs.lyricsOnCover = true
        return t
    }

    // The person's message and picture, 23:05: more room for the words, and the timing off.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedKaraoke() {
        try {
            karaoke()
            tapped("105-karaoke", phone, settleMs = 600)
            // The row of signs stays with karaoke on.
            compose.onAllNodes(hasText("Queue"), useUnmergedTree = true).fetchSemanticsNodes().let {
                Assert.assertTrue(it.isNotEmpty())
            }
        } finally {
            PlayPrefs.lyricsOnCover = false
        }
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedFixTiming() {
        try {
            val t = karaoke()
            tapped("106-fix-timing", phone, settleMs = 600) {
                // The words arrive a moment after the page: Fix timing is only there once they have.
                val fix =
                    SemanticsMatcher("fix timing") {
                        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Line the words up with the song"
                    }
                compose.waitUntil(10_000) {
                    ShadowLooper.idleMainLooper()
                    compose.onAllNodes(fix, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onAllNodes(fix, useUnmergedTree = true)[0].performClickSafely()
                compose.waitForIdle()
                compose.onNode(hasText("Third line, short"), useUnmergedTree = true).performClickSafely()
            }
            // Nothing is playing here, so the place is 0: the line timed at 18 seconds was tapped at 0.
            Assert.assertEquals(-18_400L, Lyrics.shift(t.id))
        } finally {
            PlayPrefs.lyricsOnCover = false
        }
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedTurnedOver() {
        albumOf("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        tapped("103-turned-over", albumPage("Loren Allred", "Never Enough (The Remixes)"), settleMs = 400)
        compose.onRoot(useUnmergedTree = true).performTouchInput {
            click(Offset(width / 2f, 180.dp.toPx()))
        }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/103-turned-over.png")
        compose.onNode(hasText("Tap to turn back"), useUnmergedTree = true).assertExists()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedOneSongMenu() {
        albumOf("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        tapped(
            "97-one-song-menu",
            albumPage("Loren Allred", "Never Enough (The Remixes)"),
            "Everything you can do with it",
            settleMs = 400,
        )
        compose.onAllNodes(hasText("Go to the album"), useUnmergedTree = true).fetchSemanticsNodes().let {
            Assert.assertTrue(it.isEmpty())
        }
        compose.onNode(hasText("Song info & edit"), useUnmergedTree = true).assertExists()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedAlbumMenu() {
        tapped("98-album-menu", albumPage("Northern Skies", "Midnight Horizons"), "More", settleMs = 400)
        compose.onNode(hasText("The whole album", substring = true), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Shuffle"), useUnmergedTree = true).assertExists()
    }

    // Marked picture, 23:39: Play on the songs, Shuffle in the ⋮, the ⋮ at the top right.
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedAlbumPage() {
        tapped("107-album-page", albumPage("Northern Skies", "Midnight Horizons"), settleMs = 400)
        compose.onAllNodes(hasText("Play"), useUnmergedTree = true).fetchSemanticsNodes().let {
            Assert.assertTrue(it.isEmpty())
        }
        val play =
            SemanticsMatcher("play sign") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label in setOf("Play", "Pause")
            }
        Assert.assertTrue(
            "a sign a song",
            compose.onAllNodes(play, useUnmergedTree = true).fetchSemanticsNodes().size >= 2,
        )
    }

    // Marked picture: "Delete from device".
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedDeleteFromDevice() {
        val songs = Scanner.data.tracks.filter { it.album == "Midnight Horizons" }
        val put =
            Offline::class.java.declaredMethods.first { it.name.startsWith("setSaved") }.apply { isAccessible = true }
        val before = Offline.saved
        put.invoke(Offline, before + songs.map { it.id })
        try {
            tapped("110-delete-from-device", albumPage("Northern Skies", "Midnight Horizons"), "More", settleMs = 400)
            compose.onNode(hasText("Delete from device"), useUnmergedTree = true).assertExists()
        } finally {
            put.invoke(Offline, before)
        }
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedArtistPage() =
        tapped("108-artist-page", listOf(Screen.Home, Screen.ArtistPage("Northern Skies")), settleMs = 400)

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedPlaylistPage() {
        noPlaylists()
        val p = Playlists.create("Driving home", listOf("song2", "song3", "song4"))
        tapped("109-playlist-page", listOf(Screen.Home, Screen.PlaylistPage(p.id)), settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedRemix() {
        val t = marked("Never Enough (Bright Light Bright Light Remix)", "Loren Allred", "Never Enough (The Remixes)")
        Scanner.dataForPictures(
            Scanner.data.copy(
                tracks = Scanner.data.tracks.map { if (it.id == t.id) it.copy(genre = "Soundtrack") else it }
            )
        )
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        tapped("99-remix-sound", phone, settleMs = 400)
        compose.onNode(hasText("Dance"), useUnmergedTree = true).assertExists()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSmartEpisodes() {
        SmartLists.save(SmartLists.READY.first { it.name == "Top shows" }.copy(id = "top"))
        tapped("100-top-shows", listOf(Screen.Home, Screen.SmartList("top")), settleMs = 400)
        // The half-heard show is the only one listened to, so it alone is in the list.
        compose.onAllNodes(hasText("The Quiet Hour"), useUnmergedTree = true).fetchSemanticsNodes().let {
            Assert.assertTrue(it.isNotEmpty())
        }
        compose.onAllNodes(hasText("Makers' Table"), useUnmergedTree = true).fetchSemanticsNodes().let {
            Assert.assertTrue(it.isEmpty())
        }
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSmartSongs() {
        SmartLists.save(SmartLists.READY.first { it.name == "Most played" }.copy(id = "most"))
        tapped("101-smart-songs", listOf(Screen.Home, Screen.SmartList("most")), settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h1300dp-xhdpi")
    @Test
    fun markedPodcastPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        SmartLists.save(SmartLists.List("s3", "podcasts playlist", order = "random", kind = "episodes"))
        tapped("111-podcasts", listOf(Screen.Home), "Playlists", want = "tab:PODCASTS", settleMs = 400)
        compose.onNode(hasText("podcasts playlist"), useUnmergedTree = true).assertExists()
        Assert.assertTrue(
            compose.onAllNodes(hasText("most played - set pl"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedBookPlaylists() {
        noPlaylists()
        SmartLists.save(SmartLists.READY.first { it.name == "Books to finish" }.copy(id = "b"))
        tapped("112-books", listOf(Screen.Home, Screen.Books), "Library", settleMs = 400)
        compose.onNode(hasText("Books to finish"), useUnmergedTree = true).assertExists()
    }

    // Marked picture: the cog circled, "put into more".
    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSettingsInMore() {
        tapped("113-more", listOf(Screen.Home), "More", settleMs = 400)
        compose.onNode(hasText("Settings"), useUnmergedTree = true).assertIsDisplayed()
        Assert.assertTrue(
            compose
                .onAllNodes(hasContentDescription("Settings"), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedReadyMade() {
        noPlaylists()
        tapped("102-ready-made", listOf(Screen.Home, Screen.SmartEdit("new:episodes")), settleMs = 400)
        compose.onNode(hasText("Top shows"), useUnmergedTree = true).performClickSafely()
        compose.waitForIdle()
        compose.onNode(hasText("Your top 5 shows", substring = true), useUnmergedTree = true).assertExists()
        Assert.assertEquals(1, SmartLists.all().size)
    }

    private fun toMakeAPlaylist() {
        val list =
            compose.onAllNodes(
                hasScrollToNodeAction() and hasAnyDescendant(hasText("YOUR PLAYLISTS")),
                useUnmergedTree = true,
            )
        list[list.fetchSemanticsNodes().size - 1].performScrollToNode(hasText("most played - set pl"))
        compose.waitForIdle()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedPlaylistsEmpty() {
        noPlaylists()
        tapped("93-playlists-none", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedPlaylistsMixed() {
        noPlaylists()
        Views.set(Tab.PLAYLISTS, Views.Layout.COVERS)
        SmartLists.save(SmartLists.List("s1", "most played - set pl", order = "mostPlayed"))
        Playlists.create("Driving", listOf("song2", "song3"))
        tapped("94-playlists-covers", listOf(Screen.Home), want = "tab:PLAYLISTS", settleMs = 400)
        toMakeAPlaylist()
        captureScreenRoboImage("build/outputs/roborazzi/95-playlists-covers-foot.png")
        Views.set(Tab.PLAYLISTS, Views.Layout.LIST)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedSoundtrack() {
        val t = marked("When the Going Gets Tough", "Billy Ocean", "The Jewel of the Nile")
        Scanner.dataForPictures(
            Scanner.data.copy(
                tracks =
                    Scanner.data.tracks.map { if (it.id == t.id) it.copy(genre = "Soundtrack") else it } +
                        song(8, "Suddenly", "Billy Ocean", "Suddenly").copy(genre = "Soul")
            )
        )
        Sound.change(Sound.Kind.MUSIC) { it.copy(eqOn = true, followKind = true, preset = 0) }
        Sound.following =
            Sound.whyWords(Sound.profile(Sound.Kind.MUSIC), Scanner.data.tracks.first { it.id == t.id }, Scanner.data)
        // The equaliser is inside Sound.
        tapped("91-eq-soundtrack", phone, "Sound:", "Equaliser and effects", settleMs = 600)
        compose
            .onNode(
                hasText("as for other Billy Ocean songs", substring = true),
                useUnmergedTree = true,
            )
            .assertExists()
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedBook() {
        playBook()
        tapped("88-book", phone, settleMs = 400)
    }

    @Config(qualifiers = "w360dp-h765dp-xhdpi")
    @Test
    fun markedEpisode() {
        playEpisode()
        tapped("89-episode", phone, settleMs = 400)
    }

    /** The three home-screen widgets, laid out four squares wide. */
    @Test
    fun widgets() {
        val density = c.resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()
        val shown =
            listOf(R.layout.kue_widget to 84, R.layout.kue_widget_relax to 84, R.layout.kue_widget_queue to 110).map {
                (layout, height) ->
                val v = RemoteViews(c.packageName, layout)
                if (layout == R.layout.kue_widget) {
                    v.setTextViewText(R.id.w_title, "Midnight Horizons")
                    v.setTextViewText(R.id.w_below, "Northern Skies")
                }
                if (layout == R.layout.kue_widget_queue) {
                    v.setTextViewText(R.id.q_1, "City Lights")
                    v.setTextViewText(R.id.q_2, "Paper Boats")
                    v.setTextViewText(R.id.q_3, "The Turning Tide")
                }
                v.apply(c, FrameLayout(c)).apply {
                    val exact = View.MeasureSpec.EXACTLY
                    measure(
                        View.MeasureSpec.makeMeasureSpec(px(340), exact),
                        View.MeasureSpec.makeMeasureSpec(px(height), exact),
                    )
                    layout(0, 0, measuredWidth, measuredHeight)
                }
            }
        val all = Bitmap.createBitmap(px(372), px(342), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(all)
        canvas.drawColor(0xFF3A5A40.toInt())
        var y = px(16)
        for (view in shown) {
            canvas.save()
            canvas.translate(px(16).toFloat(), y.toFloat())
            view.draw(canvas)
            canvas.restore()
            y += view.measuredHeight + px(16)
        }
        val out = File("build/outputs/roborazzi/120-widgets.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
