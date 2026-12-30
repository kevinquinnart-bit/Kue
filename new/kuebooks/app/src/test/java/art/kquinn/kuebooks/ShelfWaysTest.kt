// v2026.12.30
package art.kquinn.kuebooks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order of the shelf, collections, the time read and the lists of free books. */
class ShelfWaysTest {
    private fun book(id: String, title: String, author: String, added: Long) =
        Book(id, title, author, "epub", uri = "", added = added)

    private val books =
        listOf(
            book("1", "The Warden", "Anthony Trollope", 3),
            book("2", "Emma", "Austen, Jane", 1),
            book("3", "A Tale of Two Cities", "Charles Dickens", 2),
            book("4", "Beowulf", "", 9),
        )

    @Test
    fun inOrder() {
        fun by(s: ShelfWays.Sort) = ShelfWays.sorted(books, mapOf("1" to Place(at = 5)), s).map { it.id }
        assertEquals(listOf("4", "2", "3", "1"), by(ShelfWays.Sort.TITLE))
        assertEquals("one with no author last", listOf("2", "3", "1", "4"), by(ShelfWays.Sort.AUTHOR))
        assertEquals(listOf("4", "1", "3", "2"), by(ShelfWays.Sort.ADDED))
        assertEquals("1", by(ShelfWays.Sort.RECENT).first())
    }

    @Test
    fun collections() {
        var all = ShelfWays.changed(emptyMap(), " Holiday ", "1", true)
        all = ShelfWays.changed(all, "holiday", "2", true)
        all = ShelfWays.changed(all, "Art", "2", true)
        assertEquals(mapOf("Art" to listOf("2"), "Holiday" to listOf("1", "2")), all)
        assertEquals(listOf("Art", "Holiday"), all.keys.toList())
        assertEquals(listOf("2"), ShelfWays.changed(all, "Holiday", "1", false)["Holiday"])
        assertEquals(all, ShelfWays.changed(all, "  ", "1", true))
    }

    @Test
    fun timeRead() {
        assertEquals("Nothing read today", ReadingTime.words(0, 0, 1))
        assertEquals("12 min today \u00B7 4 days in a row", ReadingTime.words(12, 0, 4))
        assertEquals("12 of 20 min today", ReadingTime.words(12, 20, 0))
        assertEquals("Today's 20 min done \u00B7 2 days in a row", ReadingTime.words(25, 20, 2))
    }

    @Test
    fun freeBooks() {
        val list =
            """<?xml version="1.0" encoding="utf-8"?><feed xmlns="http://www.w3.org/2005/Atom"><id>x</id><title>Books</title>
            <link rel="next" type="a" href="/ebooks/search.opds/?sort_order=downloads&amp;start_index=26"/>
            <entry><id>https://www.gutenberg.org/ebooks/subjects/search.opds/?query=a</id><title>Subjects</title>
            <content type="text">2 match.</content></entry>
            <entry><id>https://www.gutenberg.org/ebooks/84.opds</id><title>Frankenstein; or, The Modern Prometheus</title>
            <content type="text">Mary Shelley</content></entry></feed>"""
        val page = FreeBooks.parse(list.byteInputStream())
        assertEquals(
            listOf(FreeBooks.Found(84, "Frankenstein; or, The Modern Prometheus", "Mary Shelley")),
            page.books,
        )
        assertEquals("https://www.gutenberg.org/ebooks/search.opds/?sort_order=downloads&start_index=26", page.next)
        assertTrue(FreeBooks.address("jane eyre & co").endsWith("?query=jane%20eyre%20%26%20co"))
    }
}
