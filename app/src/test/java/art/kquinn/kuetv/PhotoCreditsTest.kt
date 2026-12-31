// v2026.12.31
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every photo from Wikimedia Commons is shown with its photographer and licence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoCreditsTest {
    // As Commons answered on 31 December 2026.
    private val answer =
        """{"batchcomplete": true, "query": {"pages": [{"ns": 6, "title": "File:Sally Hawkins 2018.jpg", "missing": true, "imagerepository": ""}, {"pageid": 115910975, "ns": 6, "title": "File:Keanu Reeves 2019 (cropped).jpg", "imagerepository": "local", "imageinfo": [{"extmetadata": {"Artist": {"value": "<a rel=\"nofollow\" class=\"external text\" href=\"https://www.flickr.com/people/38014693@N04\">Governo do Estado de São Paulo</a>", "source": "commons-desc-page"}, "LicenseShortName": {"value": "CC BY 2.0", "source": "commons-desc-page", "hidden": ""}, "AttributionRequired": {"value": "true", "source": "commons-desc-page", "hidden": ""}, "LicenseUrl": {"value": "https://creativecommons.org/licenses/by/2.0", "source": "commons-desc-page"}}}]}, {"pageid": 171640169, "ns": 6, "title": "File:Gillian Anderson by Gage Skidmore 2.jpg", "imagerepository": "local", "imageinfo": [{"extmetadata": {"Artist": {"value": "<a rel=\"nofollow\" class=\"external text\" href=\"https://flickr.com/gageskidmore\">Gage Skidmore</a>", "source": "commons-desc-page"}, "LicenseShortName": {"value": "CC BY-SA 3.0", "source": "commons-desc-page", "hidden": ""}, "AttributionRequired": {"value": "true", "source": "commons-desc-page", "hidden": ""}, "Attribution": {"value": "Gage Skidmore", "source": "commons-desc-page", "hidden": ""}, "LicenseUrl": {"value": "https://creativecommons.org/licenses/by-sa/3.0", "source": "commons-desc-page"}}}]}]}}"""

    @Test
    fun namesThePhotographerAndTheLicence() {
        val files =
            listOf("Keanu Reeves 2019 (cropped).jpg", "Gillian Anderson by Gage Skidmore 2.jpg", "Sally Hawkins 2018.jpg")
        val got = PhotoCredits.parse(answer, files)
        assertEquals("Photo: Governo do Estado de São Paulo, CC BY 2.0", got.getValue(files[0]).line)
        assertEquals("Photo: Gage Skidmore, CC BY-SA 3.0", got.getValue(files[1]).line)
        assertNull("one Commons doesn't have", got[files[2]])
        assertEquals(
            "https://commons.wikimedia.org/wiki/File:Keanu_Reeves_2019_%28cropped%29.jpg",
            got.getValue(files[0]).page,
        )
    }

    @Test
    fun aRenamedPhotoIsFound() {
        val text =
            """{"query":{"redirects":[{"from":"File:Old.jpg","to":"File:New name.jpg"}],"pages":[{"title":"File:New name.jpg",
                "imageinfo":[{"extmetadata":{"Artist":{"value":"Unknown author<span style=\"display: none;\">Unknown author</span>"},
                "LicenseShortName":{"value":"Public domain"}}}]}]}}"""
        val c = PhotoCredits.parse(text, listOf("Old.jpg")).getValue("Old.jpg")
        assertEquals("New name.jpg", c.file)
        assertEquals("Photo: public domain", c.line)
    }

    @Test
    fun aPhotoWithNoAnswerSaysWhereToLook() {
        assertEquals("Photo: Wikimedia Commons, Someone.jpg", PhotoCredits.Credit("Someone.jpg").line)
    }

    @Test
    fun theFileIsReadBackFromItsAddress() {
        for (name in listOf("Tom Hanks TIFF 2019.jpg", "Zoë Kravitz (cropped) 100% + 1.JPG", "Sign.svg"))
            assertEquals(name, PhotoCredits.fileOf(Credits.photoUrl(name)))
        assertEquals("Example.jpg", PhotoCredits.fileOf("https://upload.wikimedia.org/wikipedia/commons/a/a9/Example.jpg"))
        assertNull(PhotoCredits.fileOf("https://static.tvmaze.com/uploads/images/medium_portrait/1/2.jpg"))
        assertNull(PhotoCredits.fileOf(""))
    }

    @Test
    fun plainWordsOnly() {
        assertEquals("Gage Skidmore", PhotoCredits.words("<a href=\"https://x\">Gage&nbsp;Skidmore</a>\n"))
        assertEquals("A & B", PhotoCredits.words("Photo by <b>A</b> &amp; B"))
    }

    @Test
    fun whatIsKeptComesBackOldestFirst() {
        val kept =
            linkedMapOf(
                "B.jpg" to PhotoCredits.Kept(PhotoCredits.Credit("B.jpg", "Ann", "CC0"), 2L),
                "A.jpg" to PhotoCredits.Kept(PhotoCredits.Credit("A.jpg", "Bob", "CC BY 4.0"), 1L),
            )
        val back = PhotoCredits.read(PhotoCredits.write(kept))
        assertEquals(listOf("A.jpg", "B.jpg"), back.keys.toList())
        assertEquals("Photo: Bob, CC BY 4.0", back.getValue("A.jpg").credit.line)
        assertFalse(back.getValue("B.jpg").at == 1L)
    }
}
