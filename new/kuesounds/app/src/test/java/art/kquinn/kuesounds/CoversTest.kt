// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers from Deezer, read from Deezer's real answers saved for the person's own songs that had no cover: Derek Ryan's
 * "A Mother's Son" (no picture in MusicBrainz) and Nathan Carter's "Home To Donegal".
 */
class CoversTest {
    private fun text(name: String) = javaClass.getResourceAsStream("/covers/$name")!!.readBytes().decodeToString()

    @Test
    fun findsAMothersSon() {
        val hits = Covers.parseDeezerAlbums(text("deezer_album_mothers_son.json"))
        val hit = hits.first { Covers.same(it.album, "A Mothers Son") && Covers.sameArtist(it.artist, "Derek Ryan") }
        assertEquals("A Mother's Son", hit.album)
        assertTrue(hit.cover.startsWith("https://"))
    }

    @Test
    fun findsHomeToDonegalsAlbum() {
        val songs = Covers.parseDeezerSongs(text("deezer_song_donegal.json"))
        val hit =
            songs
                .filter {
                    Covers.same(it.first, "Home to Donegal") && Covers.sameArtist(it.second.artist, "Nathan Carter")
                }
                .map { it.second }
                .first()
        assertEquals("Live At The Marquee Cork", hit.album)
    }

    @Test
    fun neverTakesAnotherArtist() {
        // Skerryvore's "Home to Donegal (Live at Floors Castle)" is in the same answer: not Nathan Carter's.
        val songs = Covers.parseDeezerSongs(text("deezer_song_donegal.json"))
        assertFalse(
            songs.any { it.second.artist == "Skerryvore" && Covers.sameArtist(it.second.artist, "Nathan Carter") }
        )
        // Deezer names only Shane MacGowan for "Haunted"; the file says The Pogues & Sinead O'Connor: not taken by
        // name.
        val haunted = Covers.parseDeezerSongs(text("deezer_song_haunted.json"))
        assertFalse(haunted.any { Covers.sameArtist(it.second.artist, "The Pogues & Sinead O'Connor") })
    }

    @Test
    fun artistsMatchOneByOne() {
        assertTrue(
            Covers.sameArtist("Shane MacGowan & Sinead O'Connor", "The Pogues & Sinéad O'Connor") ||
                Covers.sameArtist("Shane MacGowan & Sinead O'Connor", "The Pogues & Sinead O'Connor")
        )
        assertTrue(Covers.same("A Mothers Son", "A Mother's Son"))
        assertFalse(Covers.same("Steam", "Stay Another Day"))
    }

    // Fix it by hand: whole finds, names, album, year and cover, from live answers saved that day.
    @Test
    fun appleSongsForFixByHand() {
        val got = Covers.parseItunesLookups(text("itunes_song_fureys.json"))
        assertEquals(3, got.size)
        val first = got.first()
        assertEquals("A Drop of Irish Rain (feat. Ronnie Drew and Finbar Furey)", first.title)
        assertEquals("Francie Conway", first.artist)
        assertEquals("The Green Album", first.album)
        assertEquals("2010", first.year)
        assertEquals(2, first.trackNo)
        assertTrue(first.big.endsWith("1000x1000bb.jpg"))
    }

    @Test
    fun deezerSongsForFixByHand() {
        val got = Covers.parseDeezerLookups(text("deezer_track_haunted.json"))
        assertEquals("Haunted", got.first().title)
        assertEquals("Shane MacGowan", got.first().artist)
        assertEquals("Haunted", got.first().album)
        assertTrue(got.first().big.isNotEmpty())
    }

    // A link to Wikipedia's page for the cover.
    @Test
    fun pictureFromAWikipediaPage() {
        val got = Covers.pictureAddress(text("wikipedia_file_haunted.html"))
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/en/f/fc/Haunted_%28The_Pogues_single_-_cover_art%29.jpg?utm_source=en.wikipedia.org&utm_campaign=index&utm_content=thumbnail_unscaled",
            got,
        )
    }

    // Wikipedia's answer in the shape its search gives (written here from its documented form, not saved live).
    @Test
    fun wikipediaPagesWithPictures() {
        val json =
            """{"batchcomplete":true,"query":{"pages":[
            {"pageid":2,"ns":0,"title":"Haunted (Poe song)","index":2,"description":"song","original":{"source":"https://upload.wikimedia.org/wikipedia/en/a/ab/Poe.png","width":300,"height":300}},
            {"pageid":1,"ns":0,"title":"Haunted (The Pogues song)","index":1,"description":"1986 single by the Pogues","original":{"source":"https://upload.wikimedia.org/wikipedia/en/f/fc/Haunted_%28The_Pogues_single_-_cover_art%29.jpg","width":316,"height":316}},
            {"pageid":3,"ns":0,"title":"Haunted","index":3,"description":"Topics referred to by the same term"}]}}"""
        val got = Covers.parseWikipedia(json)
        assertEquals(2, got.size)
        assertEquals("Haunted (The Pogues song)", got[0].title)
        assertTrue(got[0].coverOnly)
        assertEquals("Wikipedia", got[0].from)
    }

    // Discogs, saved live with no key: the album KueSounds had found no cover for anywhere.
    @Test
    fun discogsSearch() {
        val got = Covers.parseDiscogsSearch(text("discogs_search_fureys.json"))
        assertEquals(15206773L, got.first().id)
        assertEquals("The Fureys", got.first().artist)
        assertEquals("A Drop Of Irish", got.first().album)
        assertEquals("1999", got.first().year)
        assertEquals("Celtic", got.first().genre)
    }

    @Test
    fun discogsReleaseWithItsCover() {
        val got = Covers.parseDiscogsRelease(text("discogs_release_fureys.json"), "The Prickly Bush")!!
        assertEquals("A Drop Of Irish", got.album)
        assertEquals("The Fureys", got.artist)
        assertEquals("1999", got.year)
        assertEquals("Celtic", got.genre)
        assertEquals("The Prickly Bush", got.title)
        assertEquals(3, got.trackNo)
        assertTrue(got.big.startsWith("https://i.discogs.com/"))
    }

    // Apple and Deezer give 0 for the name with its bracket and Hearts On Fire without it; these are their real answers
    // for "Patsy Watchorn Galway to Graceland", saved that day.
    @Test
    fun searchesWithoutTheBracketAndStillMatchesTheWholeName() {
        val file = "Patsy Watchorn (Dublin City Ramblers)"
        assertEquals("Patsy Watchorn", Covers.searchName(file))
        assertEquals("Patsy Watchorn", AiSort.searchArtist(file))
        val apple =
            Covers.parseItunesSongs(text("apple-patsy-watchorn.json"))
                .filter { Covers.same(it.first, "Galway to Graceland") && Covers.sameArtist(it.second.artist, file) }
                .map { it.second }
        assertEquals("Hearts On Fire", apple.first().album)
        val deezer =
            Covers.parseDeezerSongs(text("deezer-patsy-watchorn.json"))
                .filter { Covers.same(it.first, "Galway to Graceland") && Covers.sameArtist(it.second.artist, file) }
                .map { it.second }
        assertEquals("Hearts On Fire", deezer.first().album)
        assertTrue(deezer.first().cover.startsWith("https://"))
    }

    // Apple and Deezer have nothing; Discogs has it on the 2008 box set. Discogs' real answers for artist "The Pogues",
    // track "Hot Asphalt", saved that day.
    @Test
    fun findsHotAsphaltOnTheBoxSetOnDiscogs() {
        val picked =
            Covers.pickDiscogsReleases(Covers.parseDiscogsSearch(text("discogs-search-hot-asphalt.json")), "The Pogues")
        // The bootleg (Bottom's Up, Unofficial Release) and the test pressing are left out; the 2008 box set comes
        // before its 2013 reissue.
        assertEquals(1569315L, picked.first().id)
        assertTrue(picked.none { it.album.startsWith("Bottom") })
        val box = Covers.parseDiscogsRelease(text("discogs-release-1569315.json"), "Hot Asphalt")!!
        assertEquals("Hot Asphalt", box.title)
        assertEquals("compilation", box.kind)
        assertEquals("2008", box.year)
        assertTrue(box.big.startsWith("https://"))
        // Its only release, so it is taken; an album with the song would win over it.
        assertEquals(box, Covers.chooseDiscogs(listOf(box)))
        val album = box.copy(album = "An album", kind = "album")
        assertEquals(album, Covers.chooseDiscogs(listOf(box, album)))
    }

    // The bootleg Bottom's Up (Promo, Unofficial Release) has Hot Asphalt too; it must never count as the song's
    // record, or the box set is refused as "not the only release". Discogs' real answer, saved.
    @Test
    fun aBootlegIsNeverARecord() {
        assertEquals(null, Covers.parseDiscogsRelease(text("discogs-release-8671096-bootleg.json"), "Hot Asphalt"))
        val box = Covers.parseDiscogsRelease(text("discogs-release-1569315.json"), "Hot Asphalt")!!
        assertTrue(AiSort.onlyRelease(listOf(box), box, null, "Hot Asphalt"))
    }

    // Apple gives only "A Final Hit - The Best of Leftfield" (2005); it first came out on the film's soundtrack (1995),
    // credited on Discogs to "Various". Discogs' real answers.
    @Test
    fun findsShallowGraveOnTheSoundtrack() {
        val finds =
            Covers.parseDiscogsSearch(text("discogs-search-leftfield-shallow-grave.json")) +
                Covers.parseDiscogsSearch(text("discogs-q-leftfield-shallow-grave.json"))
        val picked = Covers.pickDiscogsReleases(finds, "Leftfield")
        assertTrue(
            picked.any { it.id == 585750L || it.album.startsWith("Shallow Grave (Music From The Motion Picture)") }
        )
        assertTrue(picked.none { it.formats.any { f -> f == "Unofficial Release" } })
        val soundtrack = Covers.parseDiscogsRelease(text("discogs-release-585750.json"), "Shallow Grave")!!
        assertEquals("Leftfield", soundtrack.artist)
        assertEquals("Various Artists", soundtrack.albumArtist)
        assertEquals("1995", soundtrack.year)
        val hits = Covers.parseDiscogsRelease(text("discogs-release-543499.json"), "Shallow Grave")!!
        assertEquals("2005", hits.year)
        // Both collections: the first to come out wins.
        assertEquals(soundtrack, Covers.chooseDiscogs(listOf(hits, soundtrack)))
    }

    // Discogs' real answers, saved that day.
    @Test
    fun aGreatestHitsFindMovesToTheFirstSingle() {
        val finds =
            Covers.parseDiscogsSearch(text("discogs-search-wizzard-christmas.json")) +
                Covers.parseDiscogsSearch(text("discogs-q-wizzard-christmas.json"))
        val picked = Covers.pickDiscogsReleases(finds, "Wizzard")
        assertEquals("1973", picked.first().year)
        val single =
            Covers.parseDiscogsRelease(text("discogs-release-13895127.json"), "I Wish It Could Be Christmas Everyday")!!
        assertEquals("1973", single.year)
        assertTrue(single.kind != "compilation")
        val shazam =
            Covers.Lookup(
                "I Wish It Could Be Christmas Everyday (2006 Remastered Version)",
                "Wizzard",
                "The Wizzard! Greatest Hits and More - The EMI Years",
                "Wizzard",
                "2006",
                0,
                0,
                "Pop",
                "",
                "",
                "Shazam",
            )
        assertTrue(Covers.moveTo(single, shazam))
        assertEquals("I Wish It Could Be Christmas Everyday", Library.withoutRemaster(shazam.title))
    }

    // Discogs (real answers): "Junk" on the Sid & Nancy: Love Kills soundtrack LP, 1986, and "Junk Theme" on the B side
    // of the Haunted single, 1986. The album wins over the single.
    @Test
    fun junkGoesOnTheSidAndNancySoundtrack() {
        assertEquals("Junk Theme", Library.withoutFrom("Junk Theme (From the Soundtrack Album of Sid and Nancy)"))
        val single = Covers.parseDiscogsRelease(text("discogs-release-1536015.json"), "Junk Theme")!!
        assertEquals("single", single.kind)
        val soundtrack = Covers.parseDiscogsRelease(text("discogs-release-1470599.json"), "Junk")!!
        assertEquals("album", soundtrack.kind)
        assertEquals("The Pogues", soundtrack.artist)
        assertEquals("Various Artists", soundtrack.albumArtist)
        assertEquals("Junk", soundtrack.title)
        assertEquals(soundtrack, Covers.chooseDiscogs(listOf(single, soundtrack)))
        val finds =
            Covers.parseDiscogsSearch(text("discogs-search-pogues-junk.json")) +
                Covers.parseDiscogsSearch(text("discogs-q-pogues-junk.json"))
        assertTrue(Covers.pickDiscogsReleases(finds, "The Pogues").any { it.album.startsWith("Sid & Nancy") })
    }

    // Discogs' real answers: "Scorn Not Their Simplicity" first came out on the album Revolution (1970); "The Last
    // Thing On My Mind" only on 40 Years.
    @Test
    fun aCollectionIsCheckedForTheFirstRecord() {
        val scorn =
            Covers.pickDiscogsReleases(
                Covers.parseDiscogsSearch(text("discogs-search-dubliners-scorn.json")),
                "The Dubliners",
            )
        assertTrue(scorn.any { it.album == "Revolution" && it.year == "1970" })
        val last =
            Covers.pickDiscogsReleases(
                Covers.parseDiscogsSearch(text("discogs-search-dubliners-lastthing.json")),
                "The Dubliners",
            )
        assertTrue(last.all { it.album.startsWith("40 Years") || it.album == "40 Jahre" })
    }

    // A Wikipedia "File:" link: the full picture's address from Wikipedia's answer, in the shape its API documents
    // (written by hand, not saved from a live answer).
    @Test
    fun readsAWikipediaFilesPicture() {
        val json =
            """{"batchcomplete":true,"query":{"pages":[{"ns":6,"title":"File:The Jewel of the Nile (1985) film poster.jpg","imagerepository":"local",""" +
                """"imageinfo":[{"url":"https://upload.wikimedia.org/wikipedia/en/2/2f/The_Jewel_of_the_Nile_%281985%29_film_poster.jpg","descriptionurl":"https://en.wikipedia.org/wiki/File:The_Jewel_of_the_Nile_(1985)_film_poster.jpg"}]}]}}"""
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/en/2/2f/The_Jewel_of_the_Nile_%281985%29_film_poster.jpg",
            Covers.parseWikiFile(json),
        )
        assertEquals(
            null,
            Covers.parseWikiFile("""{"query":{"pages":[{"ns":6,"title":"File:Nothing.jpg","missing":true}]}}"""),
        )
    }

    /** Apple's release year comes with each album found; a bad or missing date gives none. */
    @Test
    fun appleAlbumYear() {
        val json =
            """{"results":[{"collectionName":"Steal Away","artistName":"The Fureys & Davey Arthur","artworkUrl100":"https://a/100x100bb.jpg","releaseDate":"1983-01-01T08:00:00Z"},""" +
                """{"collectionName":"Other","artistName":"X","artworkUrl100":"https://b/100x100bb.jpg"}]}"""
        val hits = Covers.parseItunes(json)
        assertEquals("1983", hits[0].year)
        assertEquals("https://a/1000x1000bb.jpg", hits[0].cover)
        assertEquals("", hits[1].year)
    }

    /**
     * A record's year from the artist's own Wikipedia list, hand-made from the lines on The Fureys' and Davey Arthur's
     * pages: "Steal Away, Banshee, 1983" and "Steal Away (1983)". Another artist's page, a song in quotes and a longer
     * name ("The Steal Away Tour") don't count.
     */
    @Test
    fun recordYearFromTheArtistsWikipediaList() {
        fun page(i: Int, title: String, text: String) =
            """{"index":$i,"title":"$title","revisions":[{"slots":{"main":{"content":${Gson().toJson(text)}}}}]}"""
        fun json(vararg p: String) = """{"query":{"pages":[${p.joinToString(",")}]}}"""
        val fureys =
            page(
                2,
                "The Fureys",
                "Intro\n* ''When You Were Sweet Sixteen'', Banshee, 1982\n* ''Steal Away'', [[Banshee Records|Banshee]], 1983\n* ''Golden Days'', K-Tel, 1984",
            )
        val other = page(1, "Foster and Allen", "* ''Steal Away'', Ritz, 1999")
        assertEquals(1983, Covers.wikiListYear(json(other, fureys), "The Fureys & Davey Arthur", listOf("Steal Away")))
        val davey = page(1, "Davey Arthur", "* \"Steal Away\" (1990)\n* Steal Away Tour, 1984\n* Steal Away (1983)")
        assertEquals(1983, Covers.wikiListYear(json(davey), "The Fureys & Davey Arthur", listOf("Steal Away")))
        assertEquals(null, Covers.wikiListYear(json(other), "The Fureys & Davey Arthur", listOf("Steal Away")))
    }

    // Grace offered Essential Irish Rebel Songs. The shops' own word decides.
    @Test
    fun aCompilationIsKnownByWhatTheShopSays() {
        assertTrue(Covers.compilationAlbum("compile", "Barleycorn"))
        assertTrue(Covers.compilationAlbum("album", "Various Artists"))
        assertTrue(Covers.compilationAlbum("", "Various"))
        assertFalse(Covers.compilationAlbum("album", "The Killers"))
        assertFalse(Covers.compilationAlbum("single", "Bob Seger"))
        // A soundtrack is the song's first album, many artists or not.
        assertFalse(
            Covers.compilationAlbum("", "Various Artists", "Beverly Hills Cop II (The Motion Picture Soundtrack Album)")
        )
        assertFalse(
            Covers.compilationAlbum("compile", "Various Artists", "Braveheart (Soundtrack from the Motion Picture)")
        )
        assertTrue(Covers.compilationAlbum("compile", "Various Artists", "Essential Irish Rebel Songs"))
        val deezer =
            """{"data":[{"title":"Grace","artist":{"name":"Barleycorn"},"album":{"id":12345,"title":"Essential Irish Rebel Songs","cover_xl":"https://x/c.jpg"}}]}"""
        assertEquals("12345", Covers.parseDeezerSongs(deezer).single().second.albumId)
        val apple =
            """{"results":[{"trackName":"Grace","artistName":"Barleycorn","collectionName":"Irish Folk Favourites","collectionArtistName":"Various Artists","artworkUrl100":"https://x/100x100bb.jpg"},
            {"trackName":"Shadowplay","artistName":"The Killers","collectionName":"Sawdust","artworkUrl100":"https://x/100x100bb.jpg"}]}"""
        val songs = Covers.parseItunesSongs(apple)
        assertTrue(songs[0].second.compilation)
        assertFalse(songs[1].second.compilation)
    }
}
