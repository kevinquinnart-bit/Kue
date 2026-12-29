// v2026.12.29
package art.kquinn.kuebooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KindleTest {
    private fun told(text: String, subject: String = "") = Kindle.told(text, subject)

    @Test
    fun sharedByName() {
        val link = "https://a.co/d/1a2B3cD"
        assertEquals(
            Kindle.Told("The Hobbit", "J. R. R. Tolkien", link),
            told(
                "I think you might like this book \u2013 \"The Hobbit\" by J. R. R. Tolkien. " +
                    "Start reading it for free: $link"
            ),
        )
        assertEquals(
            Kindle.Told("Stand by Me", "Stephen King", link),
            told("\u201cStand by Me\u201d by Stephen King.\n\nStart reading this book for free: $link."),
        )
        assertEquals(
            Kindle.Told("The Lorax", "Dr. Seuss", link),
            told("\"The Lorax\" by Dr. Seuss. Start reading: $link"),
        )
        // A line from inside the book isn't its name.
        assertEquals(
            Kindle.Told("Emma", "Jane Austen", link),
            told("\"Silly things do cease to be silly\" - from \"Emma\" by Jane Austen $link"),
        )
        assertEquals("with no link", Kindle.Told("Emma", "Jane Austen", ""), told("\"Emma\" by Jane Austen"))
    }

    @Test
    fun sharedByItsPage() {
        val page = "https://www.amazon.co.uk/dp/B000FC1GHO?ref=x"
        assertEquals(Kindle.Told("Dune", "", page), told("Dune: $page"))
        assertEquals(
            Kindle.Told("Dune", "", page),
            told(page, "Dune eBook : Herbert, Frank: Amazon.co.uk: Kindle Store"),
        )
        assertEquals(Kindle.Told("", "", page), told(page))
    }

    @Test
    fun notABook() {
        assertNull(told("See you at eight"))
        assertNull(told("Look at this https://example.com/dp/B000FC1GHO"))
        assertNull(told(""))
    }

    @Test
    fun numbers() {
        assertEquals("B000FC1GHO", Kindle.number("https://www.amazon.co.uk/Dune-ebook/dp/B000FC1GHO/ref=sr_1"))
        assertEquals("B000FC1GHO", Kindle.number("https://read.amazon.com/kp/kshare?asin=B000FC1GHO&id=x"))
        assertEquals("B000FC1GHO", Kindle.number("https://www.amazon.com/gp/product/B000FC1GHO"))
        assertEquals("a paper book's", "", Kindle.number("https://www.amazon.co.uk/dp/0261103342"))
        assertEquals("", Kindle.number("https://a.co/d/1a2B3cD"))
    }

    @Test
    fun onlyAmazonIsAsked() {
        for (a in
            listOf(
                "https://a.co/d/1",
                "https://amzn.eu/d/1",
                "https://www.amazon.co.uk/dp/1",
                "https://read.amazon.com.au",
                "http://amazon.de?x",
            )) assertTrue(a, Kindle.atAmazon(a))
        for (a in
            listOf(
                "https://mama.co/d/1",
                "https://amazon.com.example.org/dp/1",
                "https://example.org/amazon.com/",
                "https://amazon.com@example.org/",
                "https://notamazon.com/",
                "ftp://a.co/",
            )) assertFalse(a, Kindle.atAmazon(a))
    }

    @Test
    fun theSameBook() {
        fun b(title: String, author: String = "") = Book("", title, author, Kindle.KIND, uri = "")
        assertTrue(Rules.sameName(b("Dune"), b("dune", "Frank Herbert")))
        assertTrue(Rules.sameName(b("Emma", "Jane Austen"), b("Emma ", "jane austen")))
        assertFalse(Rules.sameName(b("Dune: Part One"), b("Dune: Part Two")))
        assertFalse(Rules.sameName(b("Emma", "Jane Austen"), b("Emma", "Alexander McCall Smith")))
        assertEquals(Rules.kindleId("Emma", "Jane Austen"), Rules.kindleId(" emma", "Jane  Austen"))
        assertNotEquals(Rules.kindleId("Emma", ""), Rules.kindleId("Emma", "Jane Austen"))
    }

    @Test
    fun theAddressKindleTakes() =
        assertEquals(
            "kindle://book/?action=open&book_id=AMZNID0/B000FC1GHO/0/&asin=B000FC1GHO",
            Kindle.address("B000FC1GHO"),
        )
}
