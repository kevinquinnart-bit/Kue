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

    // Kevin, 5 December 2026: Graham's Flat is on the Fureys' 1968 debut as "Jig: Graham's Flat"; that didn't match, so
    // Irish Pipe Music (1974) was offered. The kind of tune before a name is left out when matching.
    @Test fun aTuneMatchesWithItsKindBeforeIt() {
        assertEquals(true, Covers.same("Jig: Graham's Flat", "Graham's Flat"))
        assertEquals(true, Covers.same("Set Dance: Piper In The Meadow Straying", "Piper In The Meadow Straying (Set Dance)"))
        assertEquals(true, Covers.same("Reel: Pigeon On The Gate", "Pigeon on the Gate"))
        assertEquals(true, Covers.same("Jig: Tattered Jack Welch", "Tattered Jack Welch (Jig)"))
        assertEquals(false, Covers.same("Jig: Graham's Flat", "Leezy Lindsay"))
        // A name that only starts with such a word is left as it is.
        assertEquals(false, Covers.same("Airport", "Port"))
        val debut = """{"title":"Finbar & Eddie Furey","year":1968,"artists":[{"name":"Finbar & Eddie Furey"}],
            "images":[{"type":"primary","uri":"https://i.discogs.com/a.jpg"}],"formats":[{"descriptions":["LP","Album"]}],
            "tracklist":[{"position":"A1","title":"The Spanish Cloak"},{"position":"B1","title":"Jig: Graham's Flat"},{"position":"B2","title":"Leezy Lindsay"}]}"""
        val l = Covers.parseDiscogsRelease(debut, "Graham's Flat")!!
        assertEquals("Jig: Graham's Flat", l.title)
        assertEquals("1968", l.year)
        assertEquals("album", l.kind)
    }
}
