// v2026.12.31
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/** The cards at the top of the front page come in the order of the buttons under them. */
class FrontOrderTest {
    private val buttons = listOf("Music", "Podcasts", "Books", "Radio", "Playlists", "Sleep", "Relax")

    @Test
    fun cardsAreInTheButtonsOrder() {
        val made = listOf("Podcasts 1", "Books 1", "Books 2", "Podcasts 2", "Music 1", "Playlists 1", "Sleep 1")
        assertEquals(
            listOf("Music 1", "Podcasts 1", "Podcasts 2", "Books 1", "Books 2", "Playlists 1", "Sleep 1"),
            Front.inTurn(made, buttons) { it.substringBefore(' ') },
        )
    }

    @Test
    fun oneFromNoButtonGoesLast() {
        assertEquals(listOf("Radio", "Other"), Front.inTurn(listOf("Other", "Radio"), buttons) { it })
    }
}
