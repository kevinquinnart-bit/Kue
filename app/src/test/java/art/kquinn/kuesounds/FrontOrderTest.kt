// v2026.12.31.3
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test

/** The cards at the top of the front page: one for each button under them, in the buttons' order. */
class FrontOrderTest {
    private val buttons = listOf("Music", "Podcasts", "Books", "Radio", "Playlists")

    private fun shown(vararg made: String) =
        Front.onePerButton(made.toList(), buttons, { it.substringBefore(' ') }) { "$it plain" }

    @Test
    fun oneCardForEachButtonInOrder() {
        assertEquals(
            listOf("Music 1", "Podcasts 1", "Books 1", "Radio 1", "Playlists 1"),
            shown("Podcasts 1", "Books 1", "Books 2", "Podcasts 2", "Playlists 1", "Music 1", "Music 2", "Radio 1"),
        )
    }

    @Test
    fun aPartWithNothingStillHasItsCard() {
        assertEquals(
            listOf("Music plain", "Podcasts 1", "Books plain", "Radio plain", "Playlists plain"),
            shown("Podcasts 1", "Relax 1"),
        )
    }

    @Test
    fun radioStartsWithWhereYouAre() {
        assertEquals(listOf("GB", "IE"), OnlineUi.near("GB"))
        assertEquals(listOf("IE", "GB"), OnlineUi.near("IE"))
        assertEquals(listOf("FR"), OnlineUi.near("FR"))
    }
}
