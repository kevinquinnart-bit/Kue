// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyListsTest {
    private fun o(s: String) = JsonParser.parseString(s).asJsonObject

    @Test
    fun aPlaylistInEitherShape() {
        assertEquals(12, SpotifyLists.found(o("""{"id":"a","name":"Goodbye","items":{"total":12}}"""))!!.count)
        assertEquals(7, SpotifyLists.found(o("""{"id":"a","name":"Goodbye","tracks":{"total":7}}"""))!!.count)
        assertEquals(-1, SpotifyLists.found(o("""{"id":"a","name":"Goodbye"}"""))!!.count)
    }

    @Test
    fun aSongInEitherShape() {
        for (k in listOf("item", "track")) {
            val w =
                SpotifyLists.wanted(
                    o("""{"$k":{"type":"track","name":"Gallipoli","artists":[{"name":"The Fureys"}]}}""")
                )!!
            assertEquals("Gallipoli" to "The Fureys", w.title to w.artist)
        }
    }

    @Test
    fun episodesAndGoneSongsLeftOut() {
        assertNull(SpotifyLists.wanted(o("""{"item":{"type":"episode","name":"A chat"}}""")))
        assertNull(SpotifyLists.wanted(o("""{"item":null,"track":null}""")))
    }

    @Test
    fun refusalsInPlainWords() =
        assertTrue(SpotifyLists.why(403, """{"error":{"status":403,"message":"Forbidden"}}""").contains("Premium"))
}
