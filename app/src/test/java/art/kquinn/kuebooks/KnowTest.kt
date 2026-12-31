// v2026.12.31
package art.kquinn.kuebooks

import java.time.LocalDate
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Names met, the story so far, one word at a time, words learnt, finishing by a day, and libraries. */
class KnowTest {
    private val one =
        listOf(
            "The rain came down on the harbour. In the kitchen Marian Hale lit the lamp and waited for Tom.",
            "\u201CYou are late,\u201D said Marian. Tom shook the water from his coat. Mr. Pike had kept him at the yard.",
            "Every night Mr. Pike kept the men late, and every night Marian waited. The lamp smoked. It was an old lamp.",
            "When Tom sat down Marian Hale gave him the letter from Whitby. The letter was from her brother.",
        )
    private val two =
        listOf(
            "In the morning Tom took the letter to Mr. Pike. Then Mr. Pike read the letter twice and burnt it in the stove.",
            "All that day Tom said nothing to Marian about the letter, or about the stove. The men saw Pike's face and were quiet.",
            "Down in Whitby the brother waited for an answer. The boats from Whitby came and went. Nobody in Whitby knew.",
            "Then Marian asked, and Tom told her. She put on her coat and walked out to the yard to find Mr. Pike.",
        )

    @Test
    fun namesAreMetAsTheBookIsRead() {
        val n = Names.find(listOf(one, two))
        assertEquals(setOf("Marian Hale", "Tom", "Mr. Pike", "Whitby"), n.map { it.name }.toSet())
        val m = n.first { it.name == "Marian Hale" }
        assertEquals(listOf("Marian"), m.others)
        assertEquals(0, m.part)
        assertEquals("In the kitchen Marian Hale lit the lamp and waited for Tom.", m.first)
        assertEquals(1, m.lastPart)
        assertEquals("Then Marian asked, and Tom told her.", m.last)
        assertTrue("Tom" in m.with)
        assertEquals("the first letter of the name", "Marian", one[0].substring(m.spot.at).take(6))
    }

    @Test
    fun nothingToComeIsGivenAway() {
        val n = Names.find(listOf(one))
        assertNull("Whitby is said once so far", n.firstOrNull { it.name == "Whitby" })
        assertTrue(n.all { it.lastPart == 0 })
        assertEquals(one.take(2), KnowPages.upTo(one, (one[0].length + 5f) / one.sumOf { it.length }))
        assertEquals(one, KnowPages.upTo(one, 1f))
        assertTrue(KnowPages.upTo(one, 0f).isEmpty())
    }

    @Test
    fun whoeverIsPickedOutIsFound() {
        val n = Names.find(listOf(one, two))
        assertEquals("Marian Hale", Names.of("Marian", n)?.name)
        assertEquals("Marian Hale", Names.of("Marian Hale,", n)?.name)
        assertEquals("Mr. Pike", Names.of("Pike\u2019s", n)?.name)
        assertNull(Names.of("Lamp", n))
        assertTrue(Names.likely("Marian Hale"))
        assertFalse(Names.likely("the lamp"))
        assertFalse(Names.likely("I"))
    }

    @Test
    fun theStorySoFarIsTheBooksOwnWordsInOrder() {
        val all = one + two
        val s = SoFar.of(all, 4)
        assertEquals(4, s.size)
        val whole = all.joinToString(" ")
        val at = s.map { whole.indexOf(it) }
        assertTrue(at.all { it >= 0 })
        assertEquals(at.sorted(), at)
        assertTrue(s.any { "letter" in it })
        assertTrue(SoFar.of(emptyList(), 4).isEmpty())
    }

    @Test
    fun aWordRestsLongerAtAStop() {
        val w = Flash.words(listOf("It rained, and hard.", "Then\u2014nothing happened"), Spot(0, 3))
        assertEquals(listOf("rained,", "and", "hard.", "Then\u2014", "nothing", "happened"), w.map { it.text })
        assertEquals(listOf(3, 11, 15), w.take(3).map { it.at })
        assertEquals(5, w[4].at)
        assertTrue(w[0].part > w[1].part && w[2].part > w[0].part)
        assertEquals(240L, Flash.ms(w[1], 250))
        assertEquals(1, Flash.rest("and"))
        assertEquals(2, Flash.rest("\u201CThen"))
        assertEquals(0, Flash.rest("a"))
        assertEquals(0, Flash.rest(""))
        assertEquals(Spot(1, 0), Flash.words(listOf("a", "b"), Spot(1, 0)).first().let { Spot(it.line, it.at) })
    }

    @Test
    fun aWordKnownIsLeftLongerEachTime() {
        var l = Learnt("sere", "", "", "dry", 0)
        val gaps = (1..8).map { l = WordBook.after(l, true, 100); (l.due - 100).toInt() }
        assertEquals(listOf(3, 7, 16, 35, 90, 90, 90, 90), gaps)
        assertEquals(1L, WordBook.after(l, false, 100).due - 100)
        assertEquals(0, WordBook.after(l, false, 100).step)
        assertEquals(1, WordBook.due(listOf(l.copy(due = 5), l.copy(due = 6)), 5).size)
    }

    @Test
    fun howMuchToReadEachDay() {
        val today = LocalDate.of(2026, 12, 31)
        val by = LocalDate.of(2027, 1, 9)
        assertEquals("25 min a day to finish by 9 January", FinishBy.say(by.toEpochDay(), today.toEpochDay(), 245f, 0))
        assertEquals("7 pages a day to finish by 9 January", FinishBy.say(by.toEpochDay(), today.toEpochDay(), 0f, 64))
        assertEquals("Was to be finished by 9 January", FinishBy.say(by.toEpochDay(), today.toEpochDay() + 20, 245f, 0))
        assertEquals(LocalDate.of(2027, 1, 14), FinishBy.read("14 January", today))
        assertEquals(LocalDate.of(2027, 1, 14), FinishBy.read("14/1", today))
        assertEquals(LocalDate.of(2026, 12, 31), FinishBy.read("31st dec", today))
        assertNull(FinishBy.read("14/1/2020", today))
        assertNull(FinishBy.read("30 February", today))
        assertNull(FinishBy.read("soon", today))
    }

    private val calibre =
        """<?xml version='1.0' encoding='utf-8'?>
        <feed xmlns="http://www.w3.org/2005/Atom" xmlns:dc="http://purl.org/dc/terms/" xmlns:opds="http://opds-spec.org/2010/catalog">
          <title>Kevin&apos;s books</title><author><name>calibre</name></author>
          <link rel="search" title="Search" type="application/atom+xml" href="/opds/search/{searchTerms}"/>
          <link type="application/atom+xml;type=feed;profile=opds-catalog" rel="next" href="/opds?offset=30"/>
          <entry><title>By Newest</title><id>a</id><content type="text">Books sorted by date</content><link type="application/atom+xml;type=feed;profile=opds-catalog" href="/opds/navcatalog/4f"/></entry>
          <entry><title>Emma</title><author><name>Jane Austen</name></author><id>b</id>
            <content type="xhtml"><div>RATING: &#9733;<br/>A match goes wrong</div></content>
            <link type="application/pdf" href="/get/pdf/12" length="9" rel="http://opds-spec.org/acquisition"/>
            <link type="application/epub+zip" href="/get/epub/12" length="9" rel="http://opds-spec.org/acquisition"/>
            <link type="image/jpeg" href="/get/cover/12" rel="http://opds-spec.org/image"/>
            <link type="image/jpeg" href="/get/thumb/12" rel="http://opds-spec.org/image/thumbnail"/></entry>
          <entry><title>One to buy</title><id>c</id><link type="application/epub+zip" href="/buy/1" rel="http://opds-spec.org/acquisition/buy"/></entry>
        </feed>"""

    @Test
    fun aLibrarysListIsRead() {
        val f = Opds.parse(calibre.byteInputStream(), "http://192.168.1.20:8080/opds".toHttpUrl())
        assertEquals("Kevin's books", f.title)
        assertEquals("http://192.168.1.20:8080/opds?offset=30", f.next)
        assertEquals("http://192.168.1.20:8080/opds/search/KUEASKS", f.search)
        assertEquals(listOf("By Newest", "Emma"), f.entries.map { it.title })
        assertEquals("http://192.168.1.20:8080/opds/navcatalog/4f", f.entries[0].list)
        val e = f.entries[1]
        assertEquals("Jane Austen", e.author)
        assertEquals("epub" to "http://192.168.1.20:8080/get/epub/12", e.kind to e.book)
        assertEquals("http://192.168.1.20:8080/get/thumb/12", e.cover)
        assertEquals("", e.list)
    }

    @Test
    fun aLibraryThatSaysElsewhereHowItIsSearched() {
        val x = """<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/"><Url type="text/html" template="/s?q={searchTerms}"/><Url type="application/atom+xml" template="/opds/s?q={searchTerms}&amp;page={startPage?}"/></OpenSearchDescription>"""
        assertEquals("https://b.org/opds/s?q=KUEASKS&page=", Opds.template(x.byteInputStream(), "https://b.org/opds/search.xml".toHttpUrl()))
    }

    @Test
    fun plainHttpStaysInTheHouse() {
        assertEquals("http://192.168.1.20:8080/opds", Opds.address("192.168.1.20:8080/opds").toString())
        assertEquals("http://calibre.local/opds", Opds.address("calibre.local/opds").toString())
        assertEquals("https://books.example.org/opds", Opds.address("books.example.org/opds").toString())
        assertNull(Opds.address("http://books.example.org/opds"))
        assertNotNull(Opds.address("opds://10.0.0.4/opds"))
        assertNull(Opds.address("my books"))
        assertEquals("cbz", Opds.kindOf("application/vnd.comicbook+zip", ""))
        assertEquals("mobi", Opds.kindOf("application/octet-stream", "/get/x.azw3?a=1"))
        assertNull(Opds.kindOf("text/html", "/book"))
    }
}
