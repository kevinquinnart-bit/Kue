// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeListsTest {
    @Test
    fun aTopicChannelIsTheArtist() {
        val w = PlaylistLinks.wantedFrom("A Million Dreams", "Ziv Zaifman - Topic")!!
        assertEquals("A Million Dreams", w.title)
        assertEquals("Ziv Zaifman", w.artist)
    }

    @Test
    fun aVideoTitleIsSplit() {
        val w = PlaylistLinks.wantedFrom("Amy Winehouse - Rehab (Official Video)", "AmyWinehouseVEVO")!!
        assertEquals("Rehab", w.title)
        assertEquals("Amy Winehouse", w.artist)
    }

    @Test
    fun deletedAndPrivateVideosAreLeftOut() {
        assertNull(PlaylistLinks.wantedFrom("Deleted video", ""))
        assertNull(PlaylistLinks.wantedFrom("Private video", ""))
    }

    @Test
    fun anApiNotSwitchedOnSaysWhatToDo() {
        val body =
            """{"error":{"code":403,"message":"YouTube Data API v3 has not been used in project 1 before or it is disabled.","errors":[{"reason":"accessNotConfigured"}]}}"""
        assertTrue(YouTubeLists.why(403, body).startsWith("YouTube's library isn't switched on"))
    }
}
