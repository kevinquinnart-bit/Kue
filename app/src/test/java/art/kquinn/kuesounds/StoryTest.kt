// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTest {
    private fun page(title: String, text: String, at: Int = 1) = Story.Page(title, text, at, "")

    @Test
    fun aLongerNameOfTheSameSongCounts() {
        val p =
            page(
                "Let It Snow! Let It Snow! Let It Snow!",
                "A song written in July 1945. Vaughn Monroe recorded it; Frank Sinatra did in 1950.",
            )
        assertEquals(1, Story.songPages(listOf(p), "Let It Snow", "Frank Sinatra").size)
    }

    @Test
    fun anotherArtistsSongIsLeftOut() {
        val other = page("Stay (Shakespears Sister song)", "Stay is a song by Shakespears Sister.", 1)
        val right = page("Stay (Rihanna song)", "Stay is a song by Rihanna featuring Mikky Ekko.", 2)
        assertEquals(listOf(right), Story.songPages(listOf(other, right), "Stay", "Rihanna"))
    }

    @Test
    fun aListOfMeaningsIsNotAStory() =
        assertTrue(
            Story.songPages(listOf(page("Hello", "Hello may refer to: a song by Adele")), "Hello", "Adele").isEmpty()
        )

    @Test
    fun anAlbumNeedsItsArtist() {
        val p = page("Christmas (Michael Buble album)", "Christmas is an album by Michael Buble.")
        assertNull(Story.albumPage(listOf(p), "Christmas", "Jim Reeves"))
        assertEquals(p, Story.albumPage(listOf(p), "Christmas", "Michael Bubl\u00e9"))
    }

    @Test
    fun openingThenHistory() {
        val whole =
            "It is a song by A.\n\n== Reception ==\nLiked.\n\n== Background ==\n" +
                "He wrote it on a hot day in July to cool down. ".repeat(4) +
                "\n\n== Charts ==\n1"
        val told = Story.tell(whole)
        assertTrue(told.startsWith("It is a song by A."))
        assertTrue(told.contains("hot day in July"))
        assertFalse(told.contains("Liked") || told.contains("=="))
    }

    @Test
    fun cutAtASentence() =
        assertEquals(
            "One is here. Two is here.",
            Story.sentences("One is here. Two is here. Three is a much longer one.", 34),
        )
}
