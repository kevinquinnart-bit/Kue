// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** "S1 E1" stays on one line. */
class EpisodeMarkTest {
    @Test
    fun theSpaceInsideTheMarkDoesntBreak() {
        assertEquals("The Young Pope · S1\u00A0E1", keepEpisodeTogether("The Young Pope · S1 E1"))
        assertEquals("Play S12\u00A0E103", keepEpisodeTogether("Play S12 E103"))
        assertEquals("BUS E1 stays", keepEpisodeTogether("BUS E1 stays"))
        assertEquals("Slow Horses", keepEpisodeTogether("Slow Horses"))
    }
}
