package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Kevin, 5 December 2026: "Can't the Discogs key now pull all the other data for the song too", after Heart Strings came
 * with no year and no track number. Real Discogs answers saved earlier.
 */
class DiscogsDetailsTest {
    private fun text(name: String) = javaClass.getResourceAsStream("/covers/$name")!!.readBytes().decodeToString()

    @Test fun aSetOfDiscsGivesDiscSongAndCount() {
        // The Pogues box set: "Hot Asphalt" is at 1-7, and disc 1 has 21 songs.
        val box = Covers.parseDiscogsRelease(text("discogs-release-1569315.json"), "Hot Asphalt")!!
        assertEquals(1, box.discNo)
        assertEquals(7, box.trackNo)
        assertEquals(21, box.trackTotal)
        assertEquals("Ewan MacColl", box.composer)
        assertEquals("2008", box.year)
    }

    @Test fun aRecordWithSidesCountsDownTheList() {
        // Sid & Nancy: "Junk" is B4, the 10th of 13, written by Jem Finer.
        val sid = Covers.parseDiscogsRelease(text("discogs-release-1470599.json"), "Junk")!!
        assertEquals(10, sid.trackNo)
        assertEquals(0, sid.discNo)
        assertEquals(13, sid.trackTotal)
        assertEquals("Jem Finer", sid.composer)
    }

    @Test fun noYearTakesTheReleaseDate() {
        val json = """{"title":"Heart Strings","year":0,"released":"2001-05-00","master_id":12345,
            "artists":[{"name":"Colm O'Donnell"}],"images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}],
            "formats":[{"descriptions":["Album"]}],
            "tracklist":[{"position":"1","title":"Boys From The County Mayo"},{"position":"2","title":"Another"}]}"""
        val l = Covers.parseDiscogsRelease(json, "Boys From The County Mayo")!!
        assertEquals("2001", l.year)
        assertEquals(1, l.trackNo)
        assertEquals(2, l.trackTotal)
        assertEquals(12345L, Covers.discogsMasterId(json))
        assertEquals("1998", Covers.discogsYear("""{"id":12345,"year":1998}"""))
        assertEquals(null, Covers.discogsYear("""{"id":12345,"year":0}"""))
    }

    @Test fun noYearAndNoDateLeavesItEmpty() {
        val json = """{"title":"Heart Strings","artists":[{"name":"Colm O'Donnell"}],"images":[{"uri":"https://i.discogs.com/a.jpg"}],
            "tracklist":[{"position":"","title":"Boys From The County Mayo"}]}"""
        val l = Covers.parseDiscogsRelease(json, "Boys From The County Mayo")!!
        assertEquals("", l.year)
        assertEquals(1, l.trackNo)
    }
}
