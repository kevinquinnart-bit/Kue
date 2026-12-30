// v2026.12.30
package art.kquinn.kuebooks

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Words cut up for a voice, found, noted and shared. */
class ReadingTest {
    private fun said(vararg lines: String) =
        Speech.pieces(lines.toList()).map { lines[it.line].substring(it.from, it.to) }

    @Test
    fun aSentenceAtATime() {
        assertEquals(listOf("It rained.", "Nobody came!", "Why?"), said("It rained. Nobody came! Why?"))
        assertEquals(listOf("One.", "Two."), said("One.", "", "* * *", "Two."))
        assertEquals(
            listOf("Mr. Darcy bowed to Mrs. Bennet.", "J. K. Rowling did not."),
            said("Mr. Darcy bowed to Mrs. Bennet. J. K. Rowling did not."),
        )
        assertEquals(listOf("no stop at the end"), said("no stop at the end  "))
    }

    @Test
    fun aLongSentenceInBreaths() {
        val long = List(300) { "word$it," }.joinToString(" ")
        val parts = said(long)
        assertTrue(parts.size > 2 && parts.all { it.length <= 700 })
        assertEquals(long, parts.joinToString(" "))
    }

    @Test
    fun theWordAtALetter() {
        assertEquals(4..7, Speech.wordAt("The boat lay", 6))
        assertEquals(0..2, Speech.wordAt("The boat lay", 0))
        assertEquals(9..11, Speech.wordAt("The boat lay", 99))
    }

    @Test
    fun voicesHaveNames() {
        fun v(id: String, tag: String, online: Boolean = false) =
            Speech.Found(id, Locale.forLanguageTag(tag), online, 400)
        val all =
            listOf(
                v("en-us-x-tpc-local", "en-US"),
                v("en-gb-x-gbb-network", "en-GB", true),
                v("en-gb-x-gba-local", "en-GB"),
                v("en-gb-x-gba-network", "en-GB", true),
                v("en-GB-language", "en-GB"),
                v("en-gb-x-gbb-local", "en-GB"),
                v("fr-fr-x-vlf-local", "fr-FR"),
            )
        val named = Speech.named(all, Locale.UK)
        assertEquals(
            listOf("British 1", "British 1", "British 2", "British 2", "American", "French, France"),
            named.map { it.name },
        )
        assertEquals(listOf(false, true, false, true, false, false), named.map { it.online })
    }

    private val chapter =
        """<?xml version="1.0"?><html><head><title>Not this</title><style>p{color:red}</style></head><body>
        <h1>Chapter&nbsp;One</h1>
        <div>Loose words <p>The <i>boat</i> lay&#8212;on   its
        side.<br/>Then &amp; there.</p> after <!-- <p>unseen</p> --></div>
        <script>var a = "<p>no</p>";</script>
        <ul><li>One</li><li>Two <a href="#n1"><sup>1</sup></a></li></ul>
        <aside id="n1"><p>A note about <b>two</b>.</p><p>Its second half.</p></aside>
        <p><a id="n2"></a>Another note.</p></body></html>"""

    @Test
    fun theWordsOfAChapter() {
        assertEquals(
            listOf(
                "Chapter One",
                "Loose words",
                "The boat lay\u2014on its side. Then & there.",
                "after",
                "One",
                "Two 1",
                "A note about two.",
                "Its second half.",
                "Another note.",
            ),
            BookText.lines(chapter),
        )
    }

    @Test
    fun wordsAreFoundInTheirPlace() {
        val hits = BookText.find(listOf("The boat. A BOAT", "no", "boats"), "boat", 3)
        assertEquals(listOf(0, 1, 2), hits.map { it.nth })
        assertEquals(listOf("boat", "BOAT", "boat"), hits.map { it.words })
        assertEquals("s", hits[2].after)
        assertTrue(BookText.find(listOf("a"), " ", 0).isEmpty())
    }

    @Test
    fun aNoteInTheBook() {
        assertEquals("A note about two.\nIts second half.", BookText.note(chapter, "n1"))
        assertEquals("marked by a link inside it", "Another note.", BookText.note(chapter, "n2"))
        assertNull(BookText.note(chapter, "n3"))
    }

    @Test
    fun wordsBrokenAtTheEndOfARowAreWhole() {
        val w = PageWords("The exam-\r\nple is well-known.\r\nEnd-\r\nTo-end", emptyList())
        assertEquals("The example is well-known. End- To-end", w.said)
        assertEquals("ple".first(), w.text[w.back(8)])
        assertEquals(w.said.indexOf("well"), w.forth(w.text.indexOf("well")))
        assertEquals(w.text.length, w.back(w.said.length))
        assertEquals("The example is", PageWords("The exam\u00AD\r\nple is", emptyList()).said)
        assertEquals("The example is", PageWords("The exam\u00ADple is", emptyList()).said)
    }

    @Test
    fun highlightsAsWords() {
        val book = Book("1", "Emma", "Jane Austen", "epub", uri = "")
        val lights =
            listOf(
                Light(part = 2, from = Spot(4, 0), text = "later", name = "Two"),
                Light(part = 0, from = Spot(9, 2), text = "second", name = "One", note = "Why?"),
                Light(part = 0, from = Spot(1, 5), text = "first ", name = "One"),
            )
        assertEquals(
            "Emma by Jane Austen\n\nOne\n\n\u201Cfirst\u201D\n\n\u201Csecond\u201D\nNote: Why?\n\nTwo\n\n\u201Clater\u201D\n" +
                "\nBookmarks\nTwo, 40%\n",
            Lights.asText(book, lights, listOf(Mark(2, 0.4f, "Two, 40%", 1))),
        )
    }

    @Test
    fun timeInWords() {
        assertEquals(listOf("Under a minute", "8 min", "1 h", "2 h 10 min"), listOf(0, 8, 60, 130).map(Pace::time))
    }

    @Test
    fun speedsInWords() {
        assertEquals(listOf("1×", "1.25×", "0.5×"), listOf(1f, 1.25f, 0.5f).map(ReaderParts::speedWords))
    }
}
