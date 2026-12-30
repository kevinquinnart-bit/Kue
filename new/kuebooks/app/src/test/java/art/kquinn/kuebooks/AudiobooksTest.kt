// v2026.12.30
package art.kquinn.kuebooks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobooksTest {
    private val own =
        listOf(
            Book("1", "Maeve Example - horses and how they stand p1", kind = "pdf", uri = ""),
            Book("2", "Persuasion", "Jane Austen", "epub", uri = ""),
        )

    private fun doubted(title: String, author: String = "") = Audiobooks.doubtful(title, author, own)

    @Test
    fun aFolderOfPapersIsNoAudiobook() {
        assertTrue("named after a folder of books", doubted("eBooks", "Somebody"))
        assertTrue("no name of its own", doubted("Audiobook", "Somebody"))
        assertTrue("the PDF on the shelf", doubted("horses and how they stand p1", "Maeve Example"))
        assertTrue("an ebook on the shelf", doubted("Persuasion", "Jane Austen"))
        assertFalse(doubted("Rinsed", "Geoff White"))
        assertFalse("another's", doubted("Persuasion", "Sinead Example"))
        assertFalse("part of a name", doubted("Horses", "Maeve Example"))
    }
}
