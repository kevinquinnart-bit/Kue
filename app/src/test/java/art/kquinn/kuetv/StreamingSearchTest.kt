// v2026.12.31
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Search reaching into the streaming apps: TVmaze's and Wikidata's answers read, and the apps on the TV matched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamingSearchTest {
    // Shaped as TVmaze answered: a service's own series, a channel's, and one whose name only looks alike.
    private val maze =
        """
        [{"score":1.2,"show":{"id":2993,"name":"Stranger Things","premiered":"2016-07-15","officialSite":"https://www.netflix.com/title/80057281",
            "webChannel":{"id":1,"name":"Netflix","country":null},"network":null,"image":{"medium":"https://static.tvmaze.com/st.jpg"}}},
         {"score":0.7,"show":{"id":1,"name":"Strange","premiered":"2002-03-09","officialSite":null,"webChannel":null,
            "network":{"name":"BBC One","country":{"code":"GB"}},"image":null}},
         {"score":0.6,"show":{"id":2,"name":"Stronger Thongs","premiered":"2020-01-01","officialSite":null,"webChannel":{"name":"Netflix"},"image":null}}]
        """
            .trimIndent()

    private fun row(id: String, title: String, show: Boolean, year: String?, kind: String, value: String) =
        """{"i":{"value":"http://www.wikidata.org/entity/$id"},"t":{"value":"$title"},"show":{"value":"$show"},""" +
            (if (year == null) "" else """"y":{"value":"$year"},""") +
            """"k":{"value":"$kind"},"v":{"value":"$value"}}"""

    private fun answer(vararg rows: String) = """{"results":{"bindings":[${rows.joinToString(",")}]}}"""

    @Test
    fun aServicesOwnSeriesIsSure() {
        val found = StreamingSearch.originals(maze, "stranger things")
        assertEquals(listOf("Stranger Things|Netflix|2016"), found.map { it.title + "|" + it.service + "|" + it.year })
        assertTrue(found[0].sure && found[0].show)
        assertEquals("https://www.netflix.com/title/80057281", found[0].link)
        assertEquals("https://static.tvmaze.com/st.jpg", found[0].poster)
        assertEquals("a channel's series is for its own player", 0, StreamingSearch.originals(maze, "strange").count { it.service != "Netflix" })
    }

    @Test
    fun aPageOnAServiceIsAMaybeOnceForEachService() {
        val text =
            answer(
                row("Q1", "Paddington 2", false, "2018", "P1874", "80195897"),
                row("Q1", "Paddington 2", false, "2017", "P1874", "80195897"),
                row("Q1", "Paddington 2", false, "2017", "P8055", "B07"),
                row("Q1", "Paddington 2", false, "2017", "P14462", "amzn1.dv.gti.1"),
                row("Q2", "Paddington, season 1", true, "2020", "P8055", "B08"),
                row("Q3", "Paddington", false, null, "P13902", "page-5"),
                row("Q4", "Murder, She Said", false, "1961", "P1874", "70046583"),
                row("Q5", "Paddington Station", true, "2001", "P8298", "x"),
            )
        val found = StreamingSearch.linked(text, "paddington")
        assertEquals(
            listOf(
                "Paddington 2|2017|Netflix|https://www.netflix.com/title/80195897",
                "Paddington 2|2017|Prime Video|https://app.primevideo.com/detail?gti=amzn1.dv.gti.1",
                "Paddington Station|2001|HBO Max|",
            ),
            found.map { it.title + "|" + it.year + "|" + it.service + "|" + it.link },
        )
        assertTrue(found.none { it.sure })
        assertEquals(0, StreamingSearch.linked("", "paddington").size)
    }

    @Test
    fun theSameSeriesFromBothIsTheSureOne() {
        val text = answer(row("Q1", "Stranger Things", true, "2016", "P1874", "80057281"))
        val both =
            StreamingSearch.together(
                StreamingSearch.originals(maze, "stranger things"),
                StreamingSearch.linked(text, "stranger things"),
            )
        assertEquals(1, both.size)
        assertTrue(both[0].sure)
    }

    /** Whatever is typed goes into the question as plain words. */
    @Test
    fun nothingTypedChangesTheQuestion() {
        val q = StreamingSearch.question("Gavin & Stacey\" } DROP #")!!
        assertTrue(q.contains("\"inlabel:gavin inlabel:stacey inlabel:drop haswbstatement:P1874|"))
        assertEquals(null, StreamingSearch.question(" & \" "))
        assertTrue(StreamingSearch.question("Amélie")!!.contains("inlabel:amélie "))
    }

    @Test
    fun aMaybeSaysSo() {
        fun offer(sure: Boolean, pkg: String?) =
            StreamingSearch.Offer("Paddington 2", "2017", "", false, "Netflix", "", pkg, sure)
        assertEquals("Netflix (installed)", StreamingSearch.label(offer(true, "n")))
        assertEquals("Maybe Netflix (installed)", StreamingSearch.label(offer(false, "n")))
        assertEquals("Look on Netflix (installed)", placeChoice("Maybe Netflix (installed)"))
        assertEquals("Watch on Netflix (installed)", placeChoice("Netflix (installed)"))
    }

    @Test
    fun theAppsOnTheTvMatchTheirServices() {
        assertTrue(StreamingSearch.sameService("Prime Video", "Amazon Prime Video"))
        assertTrue(StreamingSearch.sameService("Netflix", "Netflix basic with Ads"))
        assertTrue(StreamingSearch.sameService("Disney+", "Disney Plus"))
        assertTrue(StreamingSearch.sameService("BBC iPlayer", "BBC iPlayer"))
        assertTrue(StreamingSearch.sameService("NOW", "Now TV"))
        assertFalse(StreamingSearch.sameService("5", "Channel 5"))
        assertFalse(StreamingSearch.sameService("Known Apps", "Now TV"))
        assertFalse(StreamingSearch.sameService("KueSounds", "Netflix"))
    }

    /** The same show from different places is one row in Search. */
    @Test
    fun theSameTitleFromAnywhereIsOneRow() {
        val k = StreamingSearch.titleKey("The Young Pope")
        assertEquals(k, StreamingSearch.titleKey("The Young Pope (2016)"))
        assertEquals(k, StreamingSearch.titleKey("UK: The Young Pope"))
        assertEquals(k, StreamingSearch.titleKey("[UK] The Young Pope"))
        assertFalse(k == StreamingSearch.titleKey("The Young Poe"))
        assertFalse(k == StreamingSearch.titleKey("The New Pope"))
        assertEquals("Blade Runner 2049", StreamingSearch.bareTitle("Blade Runner 2049"))
        assertEquals("The Young Pope", StreamingSearch.bareTitle("UK: The Young Pope (2016)"))
        assertEquals("Netflix", StreamingSearch.serviceBase("Netflix Standard with Ads"))
        assertEquals("Amazon Prime Video", StreamingSearch.serviceBase("Amazon Prime Video with Ads"))
        assertEquals("Sky Go", StreamingSearch.serviceBase("Sky Go"))
    }
}
