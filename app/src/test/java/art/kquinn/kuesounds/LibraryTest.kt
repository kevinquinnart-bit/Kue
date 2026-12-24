// v2026.12.24
package art.kquinn.kuesounds

import java.io.File
import org.junit.Assert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks on pretend Drive listings: no real Drive or real music is used here. */
class LibraryTest {
    private val artistFolder = Folder("fa", "Pretend Artist", null)
    private val albumFolder = Folder("fb", "Pretend Album", "fa")

    @Test
    fun firstGuessComesFromFileNameAndFolders() {
        val g = Library.guess("03 - Third Song.mp3", albumFolder, artistFolder)
        assertEquals("Third Song", g.title)
        assertEquals("Pretend Album", g.album)
        assertEquals("Pretend Artist", g.artist)
        assertEquals(3, g.trackNo)
    }

    @Test
    fun discAndTrackNumbersAreRead() {
        val g = Library.guess("2-07 Seventh.flac", albumFolder, artistFolder)
        assertEquals(2, g.discNo)
        assertEquals(7, g.trackNo)
        assertEquals("Seventh", g.title)
    }

    @Test
    fun aNameThatIsOnlyANumberKeepsIt() {
        assertEquals("1999", Library.guess("1999.mp3", albumFolder, artistFolder).title)
    }

    @Test
    fun looseArtistDashSongGivesTheArtist() {
        val g = Library.guess("Someone - A Song.mp3", null, null)
        assertEquals("Someone", g.artist)
        assertEquals("A Song", g.title)
        assertEquals(Library.UNKNOWN_ALBUM, g.album)
    }

    @Test
    fun musicIsToldFromOtherFiles() {
        assertTrue(Library.isMusic("a.mp3", "audio/mpeg"))
        assertTrue(Library.isMusic("a.flac", "application/octet-stream"))
        assertTrue(Library.isMusic("a.m4a", "video/mp4"))
        assertFalse(Library.isMusic("a.mp4", "video/mp4"))
        assertFalse(Library.isMusic("notes.txt", "application/octet-stream"))
    }

    @Test
    fun numbersAndYearsAreRead() {
        assertEquals(3, Library.number("3/12"))
        assertEquals(0, Library.number(null))
        assertEquals(2004, Library.year("2004-05-01"))
        assertEquals(0, Library.year("unknown"))
    }

    @Test
    fun anEmptyM4aDateIsNoYear() {
        // What the phone reads as the date of an M4A with none in it.
        assertEquals(0, Library.fileYear(null, "19040101T000000.000Z"))
        assertEquals(0, Library.fileYear("1904", null))
        assertEquals(1991, Library.fileYear(null, "19910812T000000.000Z"))
        assertEquals(1991, Library.fileYear("1991", "19040101T000000.000Z"))
        assertEquals(1991, Library.fileYear("1904", "1991-08-12"))
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        album: String,
        no: Int,
        folder: String? = "fb",
        albumArtist: String = "",
    ) =
        Track(
            id,
            "$title.mp3",
            "audio/mpeg",
            100,
            folder,
            "t",
            title,
            artist,
            album,
            albumArtist,
            no,
            0,
            0,
            0,
            "",
            true,
        )

    @Test
    fun songsGroupIntoAlbumsInTrackOrder() {
        val tracks =
            listOf(
                track("2", "Second", "Pretend Artist", "Pretend Album", 2),
                track("1", "First", "Pretend Artist", "Pretend Album", 1),
                track("3", "Other", "Another Artist", "Another Album", 1, folder = "fc"),
            )
        val albums = Library.albums(tracks)
        assertEquals(2, albums.size)
        val al = albums.first { it.title == "Pretend Album" }
        assertEquals(listOf("First", "Second"), al.tracks.map { it.title })
        assertEquals("Pretend Artist", al.artist)
    }

    @Test
    fun aCompilationInOneFolderStaysOneAlbum() {
        val tracks =
            listOf(
                track("1", "One", "Singer A", "Hits", 1, folder = "fx"),
                track("2", "Two", "Singer B", "Hits", 2, folder = "fx"),
            )
        val albums = Library.albums(tracks)
        assertEquals(1, albums.size)
        assertEquals("Various artists", albums.single().artist)
    }

    // By the Ronettes listed in Albums with no cover though its Edit page showed one. An album of several artists in
    // one folder is keyed "Various artists", so a cover kept under a song's own artist and album (as a picture read
    // from the file, and a cover saved by hand, were) is not under the album's key. KueSounds now finds the album by
    // the song in it, and looks under each song's own key as well.
    @Test
    fun aSongsOwnKeyIsNotItsCompilationAlbumsKey() {
        val tracks =
            listOf(
                track(
                    "1",
                    "Sleigh Ride",
                    "Ronettes",
                    "A Christmas Gift for You",
                    5,
                    folder = "fx",
                    albumArtist = "Ronettes",
                ),
                track(
                    "2",
                    "White Christmas",
                    "Darlene Love",
                    "A Christmas Gift for You",
                    1,
                    folder = "fx",
                    albumArtist = "Darlene Love",
                ),
            )
        val al = Library.albums(tracks).single()
        val own = Library.albumKey(Library.albumArtistOf(tracks[0]), tracks[0].album)
        assertEquals("Various artists", al.artist)
        assertFalse(own == al.key)
        // The way the album is now found for a song: by the song being in it.
        assertEquals(al.key, Library.albums(tracks).first { a -> a.tracks.any { it.id == "1" } }.key)
    }

    @Test
    fun lowQualitySongsAreBelow192WorstFirst() {
        fun sized(id: String, kbps: Int) =
            track(id, "Song $id", "Artist", "Album", 1).copy(size = kbps * 1000L / 8 * 200, durationMs = 200_000)
        val songs =
            listOf(
                sized("a", 320),
                sized("b", 128),
                sized("c", 96),
                sized("d", 192),
                sized("e", 191),
                track("f", "No length", "Artist", "Album", 1),
            )
        assertEquals(128, Library.kbps(songs[1]))
        assertEquals(0, Library.kbps(songs[5]))
        assertEquals(listOf("c", "b", "e"), Library.lowQuality(songs).map { it.id })
    }

    @Test
    fun aBetterHomeIsOfferedForReview() {
        val t = track("s1", "The Battle of Stirling", "James Horner", "The Battle of Stirling", 1).copy(settled = true)
        val d =
            LibraryData(
                tracks = listOf(t),
                betterHomes =
                    mapOf(
                        "s1" to
                            BetterHome(
                                "Braveheart (Soundtrack from the Motion Picture)",
                                "James Horner",
                                "https://x/cover.jpg",
                                "Deezer",
                            )
                    ),
            )
        val items = ReviewUi.betterHomeItems(d)
        assertEquals(1, items.size)
        assertEquals("Braveheart (Soundtrack from the Motion Picture)", items[0].ready?.album)
        assertEquals("https://x/cover.jpg", items[0].ready?.big)
        assertEquals("The Battle of Stirling", items[0].songs.single().title)
        // A song no longer in the library isn't offered.
        assertEquals(0, ReviewUi.betterHomeItems(d.copy(tracks = emptyList())).size)
    }

    @Test
    fun theAlbumArtistKeepsGuestSongsOnTheAlbum() {
        val tracks =
            listOf(
                track("1", "One", "Main", "Record", 1, albumArtist = "Main"),
                track("2", "Two", "Main feat. Guest", "Record", 2, albumArtist = "Main"),
            )
        val al = Library.albums(tracks).single()
        assertEquals("Main", al.artist)
        assertEquals(2, al.tracks.size)
    }

    @Test
    fun artistsIgnoreTheAndCase() {
        val tracks =
            listOf(
                track("1", "One", "The Band", "Rec 1", 1, folder = "f1"),
                track("2", "Two", "band", "Rec 2", 1, folder = "f2"),
            )
        val artists = Library.artists(Library.albums(tracks))
        assertEquals(1, artists.size)
        assertEquals(2, artists.single().albums.size)
    }

    @Test
    fun searchNeedsEveryWord() {
        val tracks =
            listOf(
                track("1", "Blue Moon", "Pretend Artist", "Pretend Album", 1),
                track("2", "Blue Sky", "Another", "Other", 1, folder = "fc"),
            )
        val albums = Library.albums(tracks)
        val r = Library.search("blue pretend", tracks, albums, Library.artists(albums))
        assertEquals(listOf("Blue Moon"), r.songs.map { it.title })
    }

    @Test
    fun aFreshListingKeepsSongsAlreadyReadAndDropsGoneOnes() {
        val old =
            LibraryData(
                tracks =
                    listOf(track("1", "Read Title", "Read Artist", "Read Album", 5).copy(size = 100, modified = "t"))
            )
        val files =
            listOf(
                Drive.FileInfo("1", "01 x.mp3", "audio/mpeg", 100, "fb", "t"),
                Drive.FileInfo("9", "02 New One.mp3", "audio/mpeg", 50, "fb", "t"),
                Drive.FileInfo("8", "photo.jpg", "image/jpeg", 50, "fb", "t"),
            )
        val merged = Library.merge(old, files, listOf(artistFolder, albumFolder), emptyMap(), 1L)
        assertEquals(2, merged.tracks.size)
        assertEquals("Read Title", merged.tracks.first { it.id == "1" }.title)
        val fresh = merged.tracks.first { it.id == "9" }
        assertEquals("New One", fresh.title)
        assertFalse(fresh.tagged)
    }

    @Test
    fun aFreshListingKeepsCataloguedCovers() {
        val old =
            LibraryData(
                art = mapOf("k" to "/c.jpg"),
                catalogueCovers = setOf("k"),
                releases = mapOf("k" to "r|g"),
                version = 2,
            )
        val merged = Library.merge(old, emptyList(), emptyList(), emptyMap(), 1L)
        assertEquals(setOf("k"), merged.catalogueCovers)
        assertEquals("r|g", merged.releases["k"])
        assertEquals(2, merged.version)
    }

    @Test
    fun aChangedFileIsReadAgain() {
        val old = LibraryData(tracks = listOf(track("1", "Old", "A", "B", 1).copy(modified = "t1")))
        val merged =
            Library.merge(
                old,
                listOf(Drive.FileInfo("1", "01 New.mp3", "audio/mpeg", 100, "fb", "t2")),
                listOf(artistFolder, albumFolder),
                emptyMap(),
                1L,
            )
        assertFalse(merged.tracks.single().tagged)
    }

    @Test
    fun foldersShowOnlyWhereThereIsMusic() {
        val folders = listOf(artistFolder, albumFolder, Folder("empty", "Photos", null))
        val tracks = listOf(track("1", "One", "A", "B", 1, folder = "fb"))
        assertEquals(listOf("fa"), Library.foldersIn(null, folders, tracks).map { it.id })
        assertEquals(listOf("fb"), Library.foldersIn("fa", folders, tracks).map { it.id })
        assertEquals(1, Library.songsIn("fb", folders, tracks).size)
    }

    @Test
    fun theLibraryIsKeptAndReadBack() {
        val file = File.createTempFile("library", ".json")
        val data =
            LibraryData(
                tracks = listOf(track("1", "One", "A", "B", 1)),
                folders = listOf(albumFolder),
                art = mapOf("k" to "/x.jpg"),
                scannedAt = 5,
            )
        Library.save(file, data)
        val back = Library.load(file)
        assertEquals(data.tracks, back.tracks)
        assertEquals(data.art, back.art)
        assertEquals(5L, back.scannedAt)
        file.delete()
    }

    @Test
    fun aMissingOrBrokenLibraryFileGivesAnEmptyLibrary() {
        val file = File.createTempFile("library", ".json")
        file.writeText("{not json")
        assertEquals(0, Library.load(file).tracks.size)
        file.delete()
        assertEquals(0, Library.load(file).tracks.size)
    }

    @Test
    fun clockReadsLikeAPlayer() {
        assertEquals("3:42", Library.clock(222_000))
        assertEquals("1:02:05", Library.clock(3_725_000))
        assertEquals("0:00", Library.clock(0))
    }

    @Test
    fun songsOnACompilationInFoldersOfTheirOwnAreFound() {
        val tracks =
            listOf(
                track("1", "Johnny and Mary", "Robert Palmer", "101 80's Hits", 1, folder = "f1"),
                track("2", "Back to Life", "Soul II Soul Feat. Caron Wheeler", "101 80's Hits", 2, folder = "f2"),
                track("3", "Ghost Town", "The Specials", "101 80's Hits", 3, folder = "f3"),
                track("4", "Vienna", "Ultravox", "101 80's Hits", 4, folder = "f4"),
                // Queen's own Greatest Hits, beside two others' with the same name: kept as Queen's album.
                track("q1", "Bohemian Rhapsody", "Queen", "Greatest Hits", 1, folder = "q"),
                track("q2", "Another One Bites the Dust", "Queen", "Greatest Hits", 2, folder = "q"),
                track("q3", "Killer Queen", "Queen", "Greatest Hits", 3, folder = "q"),
                track("a1", "Dancing Queen", "ABBA", "Greatest Hits", 1, folder = "a"),
                track("e1", "Hotel California", "Eagles", "Greatest Hits", 1, folder = "e"),
                // One artist with guests on some songs: not a compilation.
                track("p1", "California Love", "2Pac feat. Dr. Dre", "All Eyez on Me", 1, folder = "p"),
                track(
                    "p2",
                    "2 of Amerikaz Most Wanted",
                    "2Pac feat. Snoop Doggy Dogg",
                    "All Eyez on Me",
                    2,
                    folder = "p",
                ),
                track("p3", "Ambitionz az a Ridah", "2Pac", "All Eyez on Me", 3, folder = "p"),
            )
        assertEquals(setOf("1", "2", "3", "4", "a1", "e1"), Library.compilationSongs(tracks))
    }

    @Test
    fun featuredArtistsAreLeftOff() {
        assertEquals("jay-z", Library.mainArtist("Jay-Z feat. Alicia Keys"))
        assertEquals("soul ii soul", Library.mainArtist("Soul II Soul Feat. Caron Wheeler"))
        assertEquals("waylon jennings", Library.mainArtist("Waylon Jennings & Willie Nelson"))
    }

    @Test
    fun theBracketedPartOfASongNameComesOut() {
        Assert.assertEquals(
            "Take My Breath Away",
            Library.withoutBrackets("Take My Breath Away (Love Theme From Top Gun)"),
        )
        Assert.assertEquals("Relax", Library.withoutBrackets("Relax [2001 Remaster] (Single Version)"))
        Assert.assertEquals("(Untitled)", Library.withoutBrackets("(Untitled)"))
    }

    /**
     * A song off a compilation with no album or single in the catalogue becomes a single of its own, and is fixed
     * again.
     */
    @Test
    fun aSongWithNoHomeBecomesItsOwnSingle() {
        val t =
            track(
                    "1",
                    "Take My Breath Away (Love Theme From Top Gun)",
                    "Berlin",
                    "80's Alive - Red",
                    7,
                    albumArtist = "Various Artists",
                )
                .copy(fixed = true, fixedFully = true)
        val s = Library.asOwnSingle(t)
        assertEquals("Take My Breath Away", s.album)
        assertEquals("Berlin", s.albumArtist)
        assertEquals("Take My Breath Away (Love Theme From Top Gun)", s.title)
        assertEquals(1, s.trackNo)
        assertTrue(s.checked)
        assertFalse(s.fixed)
        assertEquals(
            Library.albumKey("Berlin", "Take My Breath Away"),
            Library.albumKey(Library.albumArtistOf(s), s.album),
        )
    }

    @Test
    fun theSameAlbumWrittenWithAndWithoutPunctuationIsOneAlbum() {
        val tracks =
            listOf(
                track("1", "One", "Derek Ryan", "A Mother's Son", 1, folder = "f1"),
                track("2", "Two", "Derek Ryan", "A Mothers Son", 2, folder = "f2"),
                track("3", "Three", "Derek Ryan", "A Mother’s Son", 3, folder = "f2"),
            )
        val albums = Library.albums(tracks)
        assertEquals(1, albums.size)
        assertEquals(listOf("One", "Two", "Three"), albums.single().tracks.map { it.title })
        // A key kept before the change comes out the same as one made now.
        assertEquals(
            Library.albumKey("Derek Ryan", "A Mother's Son"),
            Library.newKey(Library.sortName("Derek Ryan") + "\u0001" + Library.sortName("A Mother's Son")),
        )
        assertEquals(
            Library.albumKey("Simon & Garfunkel", "Bookends"),
            Library.albumKey("Simon and Garfunkel", "Bookends"),
        )
    }

    @Test
    fun aSideIsADiscNumber() {
        Assert.assertEquals("2", Library.discNumber("side 2"))
        Assert.assertEquals("2", Library.discNumber("Side B"))
        Assert.assertEquals("1", Library.discNumber("A"))
        Assert.assertEquals("3", Library.discNumber("Disc 3"))
    }

    // Search the web takes the album that's set: Billy Ocean's song on The Jewel of the Nile.
    @Test
    fun webSearchIncludesTheAlbumSet() {
        assertEquals(
            "Billy Ocean When the Going Gets Tough, the Tough Get Going The Jewel Of The Nile album and year",
            Library.webSearchWords(
                "Billy Ocean",
                "When the Going Gets Tough, the Tough Get Going",
                "The Jewel Of The Nile: Music From The Motion Picture Soundtrack",
            ),
        )
        assertEquals(
            "Billy Ocean Caribbean Queen album and year",
            Library.webSearchWords("Billy Ocean", "Caribbean Queen", Library.UNKNOWN_ALBUM),
        )
        assertEquals(
            "Caribbean Queen album and year",
            Library.webSearchWords(Library.UNKNOWN_ARTIST, "Caribbean Queen", "Caribbean Queen - Single"),
        )
    }

    // With the file's own album (the song's name, a single of its own), the question asks which album, naming none.
    @Test
    fun webSearchForASingleOfItsOwnNamesNoAlbum() {
        assertEquals(
            "The Dubliners Molly Malone album and year",
            Library.webSearchWords("The Dubliners", "Molly Malone", "Molly Malone"),
        )
    }

    // With no album typed in by hand, the question names none.
    @Test
    fun webSearchWithNoAlbumTypedNamesNone() {
        assertEquals(
            "Finbar & Eddie Furey Graham's Flat album and year",
            Library.webSearchWords("Finbar & Eddie Furey", "Graham's Flat", ""),
        )
    }
}
