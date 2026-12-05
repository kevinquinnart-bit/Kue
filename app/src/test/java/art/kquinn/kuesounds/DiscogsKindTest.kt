package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Kevin's report, 5 December 2026, with his Discogs key: a sampler, a remix record and a record of many artists were
 * offered as songs' homes, as only Discogs' word "Compilation" counted. Soundtracks stay albums (his rule).
 */
class DiscogsKindTest {
    private fun text(name: String) = javaClass.getResourceAsStream("/covers/$name")!!.readBytes().decodeToString()

    @Test fun aSoundtrackIsAnAlbumThoughDiscogsCallsItACompilation() {
        // Real answer saved 29 November 2026: "Album, Compilation", Various, Stage & Screen.
        val shallow = Covers.parseDiscogsRelease(text("discogs-release-585750.json"), "Shallow Grave")!!
        assertEquals("album", shallow.kind)
        val sid = Covers.parseDiscogsRelease(text("discogs-release-1470599.json"))!!
        assertEquals("album", sid.kind)
    }

    @Test fun realCollectionsStayCollections() {
        assertEquals("compilation", Covers.parseDiscogsRelease(text("discogs-release-1569315.json"), "Hot Asphalt")!!.kind)
        assertEquals("compilation", Covers.parseDiscogsRelease(text("discogs-release-543499.json"), "Shallow Grave")!!.kind)
    }

    @Test fun singlesAndAlbumsAreUnchanged() {
        assertEquals("single", Covers.parseDiscogsRelease(text("discogs-release-1536015.json"))!!.kind)
        assertEquals("single", Covers.discogsKind("Haunted", false, listOf("7\"", "Single"), listOf("Rock"), listOf("Folk Rock")))
        assertEquals("album", Covers.discogsKind("15 Years On", false, listOf("LP", "Album"), listOf("Folk, World, & Country"), listOf("Folk")))
    }

    @Test fun aSamplerIsACollection() {
        assertEquals("compilation", Covers.discogsKind("Common Ground Sampler", true, listOf("Sampler", "Promo"), listOf("Folk, World, & Country"), listOf("Celtic")))
        assertEquals("compilation", Covers.discogsKind("Common Ground Sampler", false, listOf("Sampler"), emptyList(), emptyList()))
    }

    @Test fun aRecordOfManyArtistsThatIsntASoundtrackIsACollection() {
        assertEquals("compilation", Covers.discogsKind("Pure Celtic Moods", true, listOf("Album"), listOf("Folk, World, & Country"), listOf("Celtic")))
    }

    @Test fun aRemixRecordIsACollection() {
        assertEquals("compilation", Covers.discogsKind("Crackers International Part II (Re-mix)", false, listOf("EP"), listOf("Electronic"), listOf("Synth-pop")))
        assertEquals("compilation", Covers.discogsKind("The Remixes", false, listOf("Album"), emptyList(), emptyList()))
        // The record itself, not a remix of it, is not refused.
        assertEquals("", Covers.discogsKind("Crackers International", false, listOf("EP"), listOf("Electronic"), listOf("Synth-pop")))
    }

    @Test fun theAlbumBeatsTheCollection() {
        val album = Covers.Lookup("Molly Malone", "The Dubliners", "15 Years On", "The Dubliners", "1977", 1, 0, "Folk", "", "", "Discogs", kind = "album")
        val sampler = album.copy(album = "Irish Sampler", year = "1975", kind = Covers.discogsKind("Irish Sampler", true, listOf("Sampler"), emptyList(), emptyList()))
        assertEquals(album, Covers.chooseDiscogs(listOf(sampler, album)))
    }
}
