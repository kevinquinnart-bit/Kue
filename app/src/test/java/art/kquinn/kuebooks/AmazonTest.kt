// v2026.12.30
package art.kquinn.kuebooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmazonTest {
    private fun told(text: String, subject: String = "") = Amazon.told(text, subject)

    @Test
    fun sharedByName() {
        val link = "https://a.co/d/1a2B3cD"
        assertEquals(
            Amazon.Told("The Hobbit", "J. R. R. Tolkien", link),
            told(
                "I think you might like this book \u2013 \"The Hobbit\" by J. R. R. Tolkien. " +
                    "Start reading it for free: $link"
            ),
        )
        assertEquals(
            Amazon.Told("Stand by Me", "Stephen King", link),
            told("\u201cStand by Me\u201d by Stephen King.\n\nStart reading this book for free: $link."),
        )
        assertEquals(
            Amazon.Told("The Lorax", "Dr. Seuss", link),
            told("\"The Lorax\" by Dr. Seuss. Start reading: $link"),
        )
        // A line from inside the book isn't its name.
        assertEquals(
            Amazon.Told("Emma", "Jane Austen", link),
            told("\"Silly things do cease to be silly\" - from \"Emma\" by Jane Austen $link"),
        )
        assertEquals("with no link", Amazon.Told("Emma", "Jane Austen", ""), told("\"Emma\" by Jane Austen"))
    }

    @Test
    fun sharedByItsPage() {
        val page = "https://www.amazon.co.uk/dp/B000FC1GHO?ref=x"
        assertEquals(Amazon.Told("Dune", "", page), told("Dune: $page"))
        assertEquals(
            Amazon.Told("Dune", "", page),
            told(page, "Dune eBook : Herbert, Frank: Amazon.co.uk: Kindle Store"),
        )
        assertEquals(Amazon.Told("", "", page), told(page))
    }

    @Test
    fun notABook() {
        assertNull(told("See you at eight"))
        assertNull(told("Look at this https://example.com/dp/B000FC1GHO"))
        assertNull(told(""))
    }

    @Test
    fun numbers() {
        assertEquals("B000FC1GHO", Amazon.number("https://www.amazon.co.uk/Dune-ebook/dp/B000FC1GHO/ref=sr_1"))
        assertEquals("B000FC1GHO", Amazon.number("https://read.amazon.com/kp/kshare?asin=B000FC1GHO&id=x"))
        assertEquals("B000FC1GHO", Amazon.number("https://www.amazon.com/gp/product/B000FC1GHO"))
        assertEquals("a paper book's", "", Amazon.number("https://www.amazon.co.uk/dp/0261103342"))
        assertEquals("", Amazon.number("https://a.co/d/1a2B3cD"))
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
            )) assertTrue(a, Amazon.atAmazon(a))
        for (a in
            listOf(
                "https://mama.co/d/1",
                "https://amazon.com.example.org/dp/1",
                "https://example.org/amazon.com/",
                "https://amazon.com@example.org/",
                "https://notamazon.com/",
                "ftp://a.co/",
            )) assertFalse(a, Amazon.atAmazon(a))
    }

    private val audible = Amazon.Shop.AUDIBLE

    @Test
    fun sharedFromAudible() {
        val page = "https://www.audible.co.uk/pd/The-Thursday-Murder-Club-Audiobook/B086DL5TVZ?source_code=x"
        assertEquals(
            Amazon.Told("The Thursday Murder Club", "", page, audible),
            told("Check out this great listen on Audible. $page"),
        )
        assertEquals(
            Amazon.Told("Rinsed", "Geoff White", "https://a.co/d/1a2B3cD", audible),
            told("I'm listening to \u201cRinsed\u201d by Geoff White. https://a.co/d/1a2B3cD"),
        )
        assertEquals(Amazon.Shop.KINDLE, told("\"Emma\" by Jane Austen. Start reading: https://a.co/d/1")!!.shop)
    }

    @Test
    fun whatOpensAnAudiobook() {
        val page = "https://www.audible.co.uk/pd/B086DL5TVZ"
        for (link in
            listOf(
                page,
                "https://www.audible.co.uk/pd/The-Thursday-Murder-Club-Audiobook/B086DL5TVZ?source_code=x",
                "https://www.amazon.co.uk/dp/B086DL5TVZ",
                "https://www.amazon.co.uk/Thursday-Murder-Club/dp/B086DL5TVZ/ref=x",
            )) assertEquals(link, page, Amazon.straight(link, audible))
        val abroad = "https://www.audible.com/pd/0593162668"
        assertEquals(abroad, Amazon.straight("https://audible.com/pd/X/0593162668", audible))
        assertEquals("", Amazon.straight("https://a.co/d/1a2B3cD", audible))
        assertEquals(page, Amazon.address(page))
        assertTrue(Amazon.atAmazon(page))
        assertFalse(Amazon.atAmazon("https://audible.example.org/pd/B086DL5TVZ"))
    }

    @Test
    fun theSameBook() {
        fun b(title: String, author: String = "") = Book("", title, author, Amazon.Shop.KINDLE.kind, uri = "")
        assertTrue(Rules.sameName(b("Dune"), b("dune", "Frank Herbert")))
        assertTrue(Rules.sameName(b("Emma", "Jane Austen"), b("Emma ", "jane austen")))
        assertFalse(Rules.sameName(b("Dune: Part One"), b("Dune: Part Two")))
        assertFalse(Rules.sameName(b("Emma", "Jane Austen"), b("Emma", "Alexander McCall Smith")))
        val kindle = Amazon.Shop.KINDLE
        assertEquals(Rules.shopId(kindle, "Emma", "Jane Austen"), Rules.shopId(kindle, " emma", "Jane  Austen"))
        assertNotEquals(Rules.shopId(kindle, "Emma", ""), Rules.shopId(kindle, "Emma", "Jane Austen"))
        assertNotEquals(Rules.shopId(kindle, "Emma", ""), Rules.shopId(audible, "Emma", ""))
    }

    @Test
    fun theAddressItsAppTakes() =
        assertEquals(
            "kindle://book/?action=open&book_id=AMZNID0/B000FC1GHO/0/&asin=B000FC1GHO",
            Amazon.address("B000FC1GHO"),
        )
}
