// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import org.junit.Assert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Checks on choosing the right album, using real MusicBrainz answers saved (in test/resources/musicbrainz). No question
 * is sent to MusicBrainz while these run.
 */
class CatalogueTest {
    private fun saved(name: String): String = javaClass.getResource("/musicbrainz/$name")!!.readText()

    @Test
    fun tidyAlbumNamesFromFolders() {
        assertEquals(
            "Ropin' the Wind" to 2,
            Library.cleanAlbum("1 - Garth Brooks - Ropin' the Wind [Disc 2] (1991)", "Garth Brooks"),
        )
        assertEquals("100 80s Hits" to 1, Library.cleanAlbum("100 80s Hits [Disc 1]", "Various Artists"))
        assertEquals("MeeTTechno Cr" to 0, Library.cleanAlbum("-+MeeTTechno Cr", "Faithless"))
        assertEquals("Disco 2000" to 0, Library.cleanAlbum("Disco 2000", "Pulp"))
        assertEquals("Greatest Hits" to 3, Library.cleanAlbum("Greatest Hits CD3", "Queen"))
    }

    @Test
    fun oasisGetsTheTwelveSongAlbumNotThePromoSingle() {
        val r = Catalogue.choose(Catalogue.parseReleases(saved("oasis_morning_glory.json")), "Oasis", 12)
        assertNotNull(r)
        assertEquals("(What's the Story) Morning Glory?", r!!.title)
        assertEquals("Album", r.type)
        assertEquals(1995, r.year)
        assertEquals("Oasis", r.artist)
    }

    @Test
    fun garthBrooksGetsTheTenSongOriginal() {
        val r = Catalogue.choose(Catalogue.parseReleases(saved("garth_ropin.json")), "Garth Brooks", 10)!!
        assertEquals(10, r.trackCount)
        assertEquals(1991, r.year)
    }

    @Test
    fun aCompilationMatchesOnlyAVariousArtistsRelease() {
        val found = Catalogue.parseReleases(saved("hits_80s.json"))
        val r = Catalogue.choose(found, "Various Artists", 25)!!
        assertEquals("100 80s Hits", r.title)
        assertEquals(2007, r.year)
        assertNull(Catalogue.choose(found, "Oasis", 25))
    }

    @Test
    fun theWrongArtistIsNeverTaken() {
        assertNull(Catalogue.choose(Catalogue.parseReleases(saved("garth_ropin.json")), "Faithless", 10))
    }

    @Test
    fun aLooseSongSkipsLiveAndBootlegRecords() {
        val found = Catalogue.parseSongReleases(saved("oasis_wonderwall_song.json"))
        val r = Catalogue.chooseForSong(found, "Oasis")
        if (r != null) {
            assertEquals("Album", r.type)
            assertEquals(emptyList<String>(), r.otherTypes)
        }
    }

    @Test
    fun searchWordsAreQuotedSafely() {
        assertEquals("\"Ropin' \\\"the\\\" Wind\"", Catalogue.quote("Ropin' \"the\" Wind"))
    }

    /** Only the first 15 songs found, as the app asks for. */
    private fun first15(name: String): String {
        val root = JsonParser.parseString(saved(name)).asJsonObject
        val recs = root.getAsJsonArray("recordings")
        val keep = JsonArray()
        for (i in 0 until minOf(15, recs.size())) keep.add(recs[i])
        root.add("recordings", keep)
        return root.toString()
    }

    @Test
    fun wonderwallGoesHomeToMorningGloryAndItsSingle() {
        val home =
            Catalogue.chooseSongHome(
                Catalogue.parseRecordings(first15("oasis_wonderwall_home.json")),
                "Wonderwall",
                "Oasis",
            )
        assertEquals("(What's the Story) Morning Glory?", home.album?.title)
        assertEquals(1995, home.album?.year)
        assertEquals("Wonderwall", home.single?.title)
    }

    @Test
    fun billieJeanGoesHomeToThrillerAndItsSingle() {
        val home =
            Catalogue.chooseSongHome(
                Catalogue.parseRecordings(first15("mj_billie_jean_home.json")),
                "Billie Jean",
                "Michael Jackson",
            )
        assertEquals("Thriller", home.album?.title)
        assertEquals("Billie Jean", home.single?.title)
    }

    /** MusicBrainz names no artist on the artist's own releases in a song search: they are still the artist's. */
    @Test
    fun weCloseOurEyesGoesHomeToGoWestNotA101HitsCompilation() {
        val home =
            Catalogue.chooseSongHome(
                Catalogue.parseRecordings(first15("gowest_we_close_our_eyes_home.json")),
                "We Close Our Eyes",
                "Go West",
            )
        assertEquals("Go West", home.album?.title)
        assertEquals("Go West", home.album?.artist)
        assertEquals(1985, home.album?.year)
        assertEquals("We Close Our Eyes", home.single?.title)
    }

    @Test
    fun greatestHitsAndCollectionsAreKnownByName() {
        for (t in
            listOf(
                "16 Biggest Hits",
                "101 80's Hits",
                "Greatest Hits II",
                "The Best of Shalamar",
                "The Very Best Of",
                "Gold",
                "The Singles 1992-2003",
                "Number Ones",
                "80's Alive - Mastermix",
            )) assertEquals(t, true, Catalogue.looksLikeHits(t))
        for (t in
            listOf(
                "A Night at the Opera",
                "Greatest Love of All",
                "Rumours",
                "Hitsville",
                "A Rush of Blood to the Head",
                "Golden Hour",
            )) assertEquals(t, false, Catalogue.looksLikeHits(t))
    }

    /** Collections from the design that the catalogue didn't know, and albums that must stay albums. */
    @Test
    fun moreCollectionsAreKnownByName() {
        for (t in
            listOf(
                "20 Golden Irish Ballads, Vol.2",
                "25 Rebel Songs Of Ireland",
                "25th Ann. Coll.",
                "Absolute Christmas",
                "As 20 Mais",
                "Back Home Again - 20 Memories Of Home & Family",
                "The Best, Vol 2",
                "The Box Set 1964-2004: Blue",
                "Rock Instrumental Classics Vol.2 : The Sixties",
                "Super Top 50",
                "Welcome to My World [16 CD Set]",
                "A Tribute To The Ladies",
            )) assertEquals(t, true, Catalogue.looksLikeHits(t))
        for (t in
            listOf(
                "The Best Damn Thing",
                "Big Bam Boom",
                "X & Y",
                "So",
                "Be Yourself Tonight",
                "Count Three & Pray",
                "Revolver",
                "Labour of Love II",
                "Talk On Corners (Special Edition)",
            )) assertEquals(t, false, Catalogue.looksLikeHits(t))
    }

    @Test
    fun aSongIsSearchedForWithoutItsBrackets() {
        assertEquals(
            "recording:\"Take My Breath Away\" AND artist:\"Berlin\" AND status:official AND (primarytype:album OR primarytype:single)",
            Catalogue.songQuery("Take My Breath Away (Love Theme From Top Gun)", "Berlin"),
        )
        assertEquals("recording:\"(Untitled)\"", Catalogue.songQuery("(Untitled)", "X").substringBefore(" AND"))
    }

    @Test
    fun anotherArtistsSongFindsNoHome() {
        val home =
            Catalogue.chooseSongHome(
                Catalogue.parseRecordings(first15("oasis_wonderwall_home.json")),
                "Wonderwall",
                "Ryan Adams",
            )
        assertEquals(null, home.album)
        assertEquals(null, home.single)
    }

    @Test
    fun variousArtistsCountAsVarious() {
        assertEquals(true, Catalogue.isVarious("Various Artists"))
        assertEquals(true, Catalogue.isVarious("Various artists"))
        assertEquals(false, Catalogue.isVarious("Oasis"))
    }

    // Real answers to the second, loose search: the exact one found nothing for either.
    @Test
    fun aNameWrittenALittleDifferentlyStillFindsItsRelease() {
        val takeThat =
            Catalogue.chooseLoose(
                Catalogue.parseReleases(saved("takethat_million_loose.json")),
                "A Million Lovesongs",
                "Take That",
                4,
            )
        assertEquals("A Million Love Songs", takeThat?.title)
        val derek =
            Catalogue.chooseLoose(
                Catalogue.parseReleases(saved("derekryan_mothers_son_loose.json")),
                "A Mothers Son",
                "Derek Ryan",
                12,
            )
        assertEquals("A Mother's Son", derek?.title)
    }

    @Test
    fun aSongOnlyOnABestOfBorrowsThatRecordsCover() {
        // Real answer: "A Moment With You" first came out on Ladies & Gentlemen, a best of.
        val home =
            Catalogue.chooseSongHome(
                Catalogue.parseRecordings(saved("georgemichael_moment_song.json")),
                "A Moment With You",
                "George Michael",
            )
        assertNull(home.album)
        assertNull(home.single)
        assertEquals("Ladies & Gentlemen: The Best of George Michael", home.firstOut?.title)
        assertEquals(1998, home.firstOut?.year)
    }

    @Test
    fun editionWordsAreLeftOutOfTheAlbumName() {
        assertEquals("Kite", Library.cleanAlbum("Kite (Deluxe Edition)", "Kirsty MacColl").first)
        assertEquals("Driven By You", Library.cleanAlbum("Driven By You (2011 Remaster)", "Queen").first)
        assertEquals("Breathe", Library.cleanAlbum("Breathe [Bonus Track]", "Faith Hill").first)
        assertEquals("Give It Up", Library.cleanAlbum("Give It Up [Single]", "The Goodmen").first)
        assertEquals("Peace And Love", Library.cleanAlbum("Peace And Love Remastered", "The Pogues").first)
        assertEquals(
            "If I Should Fall From Grace With God",
            Library.cleanAlbum("If I Should Fall From Grace With God (Expanded)", "The Pogues").first,
        )
        assertEquals("Hunting High And Low", Library.cleanAlbum("Hunting High And Low", "a-Ha").first)
    }

    @Test
    fun theLooseSearchNeverTakesADifferentRecord() {
        // George Michael has no "A Moment With You" in the catalogue: none of his other records is taken for it.
        assertNull(
            Catalogue.chooseLoose(
                Catalogue.parseReleases(saved("georgemichael_moment_loose.json")),
                "A Moment With You",
                "George Michael",
                10,
            )
        )
        assertNull(
            Catalogue.chooseLoose(
                Catalogue.parseReleases(saved("takethat_million_loose.json")),
                "A Million Lovesongs",
                "George Michael",
                4,
            )
        )
    }
}

/** Checks on reading an album's own list of songs, and finding which one a file is. */
class ReleaseSongsTest {
    private val json =
        """
        {"media":[{"position":1,"tracks":[
          {"position":1,"title":"Wonderwall","artist-credit":[{"name":"Oasis","joinphrase":""}]},
          {"position":2,"title":"Don’t Look Back in Anger","artist-credit":[{"name":"Oasis","joinphrase":""}]}
        ]},{"position":2,"tracks":[
          {"position":1,"title":"Fairytale of New York","artist-credit":[{"name":"The Pogues","joinphrase":" feat. "},{"name":"Kirsty MacColl","joinphrase":""}]}
        ]}]}
        """
            .trimIndent()

    @Test
    fun readsEverySongWithItsDiscPlaceNameAndArtist() {
        val songs = Catalogue.parseReleaseSongs(json)
        Assert.assertEquals(3, songs.size)
        Assert.assertEquals(
            Catalogue.Song(2, 1, "Fairytale of New York", "The Pogues feat. Kirsty MacColl"),
            songs[2],
        )
        Assert.assertEquals("Don't Look Back in Anger", songs[1].title)
    }

    @Test
    fun findsTheSongByNameWithBracketsAsideAndNeverGuesses() {
        val songs = Catalogue.parseReleaseSongs(json)
        Assert.assertEquals("Wonderwall", Catalogue.songFor(songs, "wonderwall (Remastered)")?.title)
        Assert.assertEquals(null, Catalogue.songFor(songs, "Some Might Say"))
    }
}

class SoundtrackHomeTest {
    private fun rel(
        title: String,
        artist: String,
        date: String,
        type: String,
        other: List<String>,
        songArtist: String = "Billy Ocean",
    ) =
        Triple(
            100,
            "When the Going Gets Tough, the Tough Get Going",
            Catalogue.Release(
                "id-$title",
                "g-$title",
                100,
                title,
                artist,
                date,
                10,
                type,
                other,
                "Official",
                songArtist,
            ),
        )

    @Test
    fun theSoundtrackItFirstCameOutOnIsItsFirstAlbum() {
        val found =
            listOf(
                rel("Here You Are: The Music of My Life", "Billy Ocean", "2017-07-21", "Album", emptyList()),
                rel("Love Zone", "Billy Ocean", "1986-05-01", "Album", emptyList()),
                rel("The Jewel of the Nile", "Various Artists", "1985-12-01", "Album", listOf("Soundtrack")),
                rel(
                    "When the Going Gets Tough, the Tough Get Going",
                    "Billy Ocean",
                    "1985-11-15",
                    "Single",
                    emptyList(),
                ),
                rel("Greatest Hits", "Billy Ocean", "1989-01-01", "Album", listOf("Compilation")),
            )
        val home = Catalogue.chooseSongHome(found, "When the Going Gets Tough, the Tough Get Going", "Billy Ocean")
        assertEquals("The Jewel of the Nile", home.album?.title)
        assertEquals(1985, home.album?.year)
    }

    @Test
    fun aSoundtrackSungBySomeoneElseDoesNotCount() {
        val found =
            listOf(
                rel("Love Zone", "Billy Ocean", "1986-05-01", "Album", emptyList()),
                rel(
                    "Some Film",
                    "Various Artists",
                    "1984-01-01",
                    "Album",
                    listOf("Soundtrack"),
                    songArtist = "Someone Else",
                ),
            )
        assertEquals(
            "Love Zone",
            Catalogue.chooseSongHome(found, "When the Going Gets Tough, the Tough Get Going", "Billy Ocean")
                .album
                ?.title,
        )
    }
}

/** A single 3 or more years older than the first album wins. */
class SongHomeChoiceTest {
    private fun m(t: String, y: Int) = Catalogue.Match(t, "Elvis Presley", y, "r", "g")

    @Test
    fun anOldSingleBeatsALaterAlbum() {
        Assert.assertEquals(
            "Don't Be Cruel / Hound Dog",
            Catalogue.SongHome(m("Diner", 1982), m("Don't Be Cruel / Hound Dog", 1956)).home?.title,
        )
    }

    @Test
    fun theAlbumWinsOverASingleOfTheSameTime() {
        Assert.assertEquals(
            "The Jewel of the Nile",
            Catalogue.SongHome(m("The Jewel of the Nile", 1985), m("When the Going Gets Tough", 1985)).home?.title,
        )
        Assert.assertEquals("Only Single", Catalogue.SongHome(null, m("Only Single", 1990)).home?.title)
    }
}

/** A single with the song on its second side counts. */
class SingleSideTest {
    @Test
    fun eitherSideCounts() {
        val name = Library.sortName("I'm Left, You're Right, She's Gone")
        Assert.assertTrue(Catalogue.onASide("Baby Let's Play House / I'm Left, You're Right, She's Gone", name))
        Assert.assertTrue(Catalogue.onASide("I'm Left, You're Right, She's Gone / How Do You Think I Feel", name))
        Assert.assertFalse(Catalogue.onASide("Mystery Train / I Forgot to Remember to Forget", name))
    }
}

/** The lead artist is asked for, without anyone featured. */
class LeadArtistTest {
    @Test
    fun featuredNamesAreCut() {
        Assert.assertEquals(
            "Frank Sinatra",
            Catalogue.leadArtist("Frank Sinatra feat. Woody Herman and The Young Thundering Herd"),
        )
        Assert.assertEquals("Jay-Z", Catalogue.leadArtist("Jay-Z ft. Alicia Keys"))
        Assert.assertEquals("Simon & Garfunkel", Catalogue.leadArtist("Simon & Garfunkel"))
        Assert.assertTrue(
            Catalogue.songQuery("The Lady Is a Tramp", "Frank Sinatra feat. Woody Herman")
                .contains("artist:\"Frank Sinatra\"")
        )
    }
}
