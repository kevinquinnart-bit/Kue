// v2026.12.24
package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadTest {
    @Test
    fun theNumberAloneWhenItCountsThePage() {
        assertEquals("6", Ui.headTail("Playlists", "6 playlists"))
        assertEquals("1", Ui.headTail("Tags", "1 tag"))
        assertEquals("2,844", Ui.headTail("Songs", "2,844 songs"))
    }

    @Test fun theLineItselfWhenItCountsSomethingElse() = assertEquals("12 songs", Ui.headTail("Blues", "12 songs"))

    @Test fun aLongLineStaysUnder() = assertNull(Ui.headTail("Podcasts", "6 shows · 1,385 new episodes"))

    /** With no button at its right, a page's name has the whole width. */
    @Test
    fun aLongNameHasRoomWhereNoButtonStands() {
        assertNull(Ui.headTail("Low-quality songs", "11"))
        assertEquals("11", Ui.headTail("Low-quality songs", "11", 295))
        assertEquals("204", Ui.headTail("Albums with no cover", "204", 295))
    }

    @Test fun nothingForNothing() = assertNull(Ui.headTail("More", ""))
}
