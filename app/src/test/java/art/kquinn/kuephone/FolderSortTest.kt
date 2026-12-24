// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Test

/** The folder list in each order. */
class FolderSortTest {
    private val folders =
        listOf(
            FolderItem("1", "News", listOf("a", "b")),
            FolderItem("2", "games", listOf("c")),
            FolderItem("3", "Tools", listOf("d", "e", "f")),
            FolderItem("4", "AI", listOf("g")),
        )
    private val uses = mapOf("a" to 3, "b" to 4, "c" to 20, "d" to 1)

    private fun names(way: Int) = FolderSort.sorted(folders, way) { uses[it] ?: 0 }.map { it.name }

    @Test fun aToZWhateverTheCapitals() = assertEquals(listOf("AI", "games", "News", "Tools"), names(0))

    @Test fun mostUsedAddsUpTheFoldersApps() = assertEquals(listOf("games", "News", "Tools", "AI"), names(1))

    @Test fun mostAppsThenAToZ() = assertEquals(listOf("Tools", "News", "AI", "games"), names(2))

    @Test fun asOnHomeIsLeftAlone() = assertEquals(listOf("News", "games", "Tools", "AI"), names(3))
}
