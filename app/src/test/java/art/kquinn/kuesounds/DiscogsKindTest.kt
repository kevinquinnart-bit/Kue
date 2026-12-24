// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A sampler, a remix record and a record of many artists were offered as songs' homes, as only Discogs' word
 * "Compilation" counted. Soundtracks stay albums (their rule).
 */
class DiscogsKindTest {
    private fun text(name: String) = javaClass.getResourceAsStream("/covers/$name")!!.readBytes().decodeToString()

    @Test
    fun aSoundtrackIsAnAlbumThoughDiscogsCallsItACompilation() {
        // Real answer saved: "Album, Compilation", Various, Stage & Screen.
        val shallow = Covers.parseDiscogsRelease(text("discogs-release-585750.json"), "Shallow Grave")!!
        assertEquals("album", shallow.kind)
        val sid = Covers.parseDiscogsRelease(text("discogs-release-1470599.json"))!!
        assertEquals("album", sid.kind)
    }

    @Test
    fun realCollectionsStayCollections() {
        assertEquals(
            "compilation",
            Covers.parseDiscogsRelease(text("discogs-release-1569315.json"), "Hot Asphalt")!!.kind,
        )
        assertEquals(
            "compilation",
            Covers.parseDiscogsRelease(text("discogs-release-543499.json"), "Shallow Grave")!!.kind,
        )
    }

    @Test
    fun singlesAndAlbumsAreUnchanged() {
        assertEquals("single", Covers.parseDiscogsRelease(text("discogs-release-1536015.json"))!!.kind)
        assertEquals(
            "single",
            Covers.discogsKind("Haunted", false, listOf("7\"", "Single"), listOf("Rock"), listOf("Folk Rock")),
        )
        assertEquals(
            "album",
            Covers.discogsKind(
                "15 Years On",
                false,
                listOf("LP", "Album"),
                listOf("Folk, World, & Country"),
                listOf("Folk"),
            ),
        )
    }

    @Test
    fun aSamplerIsACollection() {
        assertEquals(
            "compilation",
            Covers.discogsKind(
                "Common Ground Sampler",
                true,
                listOf("Sampler", "Promo"),
                listOf("Folk, World, & Country"),
                listOf("Celtic"),
            ),
        )
        assertEquals(
            "compilation",
            Covers.discogsKind("Common Ground Sampler", false, listOf("Sampler"), emptyList(), emptyList()),
        )
    }

    @Test
    fun aRecordOfManyArtistsThatIsntASoundtrackIsACollection() {
        assertEquals(
            "compilation",
            Covers.discogsKind(
                "Pure Celtic Moods",
                true,
                listOf("Album"),
                listOf("Folk, World, & Country"),
                listOf("Celtic"),
            ),
        )
    }

    @Test
    fun aRemixRecordIsACollection() {
        assertEquals(
            "compilation",
            Covers.discogsKind(
                "Crackers International Part II (Re-mix)",
                false,
                listOf("EP"),
                listOf("Electronic"),
                listOf("Synth-pop"),
            ),
        )
        assertEquals("compilation", Covers.discogsKind("The Remixes", false, listOf("Album"), emptyList(), emptyList()))
        // The record itself, not a remix of it, is not refused: an EP counts as a single.
        assertEquals(
            "single",
            Covers.discogsKind(
                "Crackers International",
                false,
                listOf("EP"),
                listOf("Electronic"),
                listOf("Synth-pop"),
            ),
        )
    }

    @Test
    fun theAlbumBeatsTheCollection() {
        val album =
            Covers.Lookup(
                "Molly Malone",
                "The Dubliners",
                "15 Years On",
                "The Dubliners",
                "1977",
                1,
                0,
                "Folk",
                "",
                "",
                "Discogs",
                kind = "album",
            )
        val sampler =
            album.copy(
                album = "Irish Sampler",
                year = "1975",
                kind = Covers.discogsKind("Irish Sampler", true, listOf("Sampler"), emptyList(), emptyList()),
            )
        assertEquals(album, Covers.chooseDiscogs(listOf(sampler, album)))
    }

    // A 12-inch at 45 is a single, and the older wins.
    @Test
    fun aTwelveInchIsASingleAndTheOlderSingleWins() {
        assertEquals(
            "single",
            Covers.discogsKind("White City", false, listOf("12\"", "45 RPM"), listOf("Rock"), listOf("Folk Rock")),
        )
        assertEquals(
            "single",
            Covers.discogsKind("White City", false, listOf("12\"", "Maxi-Single"), emptyList(), emptyList()),
        )
        assertEquals(
            "album",
            Covers.discogsKind("Peace And Love", false, listOf("LP", "Album"), emptyList(), emptyList()),
        )
        assertEquals(
            "album",
            Covers.discogsKind("Peace And Love", false, listOf("12\"", "LP"), emptyList(), emptyList()),
        )
        val fairytale =
            Covers.Lookup(
                "Maggie May",
                "The Pogues",
                "Fairytale Of New York",
                "The Pogues",
                "1991",
                4,
                0,
                "Rock",
                "",
                "",
                "Discogs",
                kind = "single",
            )
        val whiteCity = fairytale.copy(album = "White City", year = "1989", trackNo = 2, kind = "")
        assertEquals("White City", Covers.chooseDiscogs(listOf(fairytale, whiteCity))?.album)
        // An album still comes before any single.
        val album = fairytale.copy(album = "Some Album", year = "1995", kind = "album")
        assertEquals("Some Album", Covers.chooseDiscogs(listOf(fairytale, whiteCity, album))?.album)
    }

    // A track marked live doesn't match a song not marked live; a song marked live still matches it.
    @Test
    fun aLiveTrackIsAnotherRecording() {
        val whiteCity =
            """{"title":"White City","year":1989,"artists":[{"name":"The Pogues"}],
            "images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}],"formats":[{"descriptions":["12\"","45 RPM"]}],
            "tracklist":[{"position":"A","title":"White City"},{"position":"B1","title":"Maggie May (Recorded Live)"},{"position":"B2","title":"Star Of The County Down"}]}"""
        assertEquals("", Covers.parseDiscogsRelease(whiteCity, "Maggie May")!!.title)
        assertEquals("Maggie May (Recorded Live)", Covers.parseDiscogsRelease(whiteCity, "Maggie May (Live)")!!.title)
        val box =
            """{"title":"Just Look Them Straight In The Eye And Say... Poguemahone!!","year":2008,"artists":[{"name":"The Pogues"}],
            "images":[{"type":"primary","uri":"https://i.discogs.com/b.jpg"}],"formats":[{"descriptions":["Box Set","Compilation"]}],
            "tracklist":[{"position":"1-10","title":"Maggie May"}]}"""
        val b = Covers.parseDiscogsRelease(box, "Maggie May")!!
        assertEquals("Maggie May", b.title)
        assertEquals("compilation", b.kind)
        assertEquals(true, Covers.isLive("Maggie May (Live)"))
        assertEquals(true, Covers.isLive("Maggie May - Live At Barrowlands"))
        assertEquals(false, Covers.isLive("Live Forever"))
        assertEquals(false, Covers.isLive("Maggie May"))
    }

    @Test
    fun theMainArtistIsAskedWithoutWhoIsFeatured() {
        assertEquals(
            "The Band of Dubs",
            Covers.withoutFeatured("The Band of Dubs featuring Paul Brady, Mary Black, Johnny Logan, Finbarr Furey"),
        )
        assertEquals("Jay-Z", Covers.withoutFeatured("Jay-Z feat. Alicia Keys"))
        assertEquals("Finbar & Eddie Furey", Covers.withoutFeatured("Finbar & Eddie Furey"))
    }

    @Test
    fun aBandNamedForAFamilyIsItsMembers() {
        assertEquals("Furey", Covers.familyName("The Fureys"))
        assertEquals(null, Covers.familyName("Finbar & Eddie Furey"))
        assertEquals(true, Covers.sameArtist("Finbar & Eddie Furey", "The Fureys"))
        assertEquals(true, Covers.sameArtist("The Fureys", "Eddie Furey & Finbar Furey"))
        assertEquals(false, Covers.sameArtist("The Dubliners", "The Fureys"))
        assertEquals(false, Covers.sameArtist("Fureyfolk", "The Fureys"))
    }
}
