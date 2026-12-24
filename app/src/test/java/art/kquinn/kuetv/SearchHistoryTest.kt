// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** Search's history: newest first, a search that runs on replaces the one it grew from, nothing twice. */
class SearchHistoryTest {
    @Test
    fun keptNewestFirstWithoutRepeats() {
        var list = emptyList<String>()
        list = SearchHistory.added(list, "young p")
        list = SearchHistory.added(list, "young pope")
        list = SearchHistory.added(list, "dune")
        list = SearchHistory.added(list, "Young Pope")
        assertEquals(listOf("Young Pope", "dune"), list)
        assertEquals(list, SearchHistory.added(list, " a "))
        assertEquals(20, (1..30).fold(emptyList<String>()) { l, i -> SearchHistory.added(l, "film $i") }.size)
    }
}
