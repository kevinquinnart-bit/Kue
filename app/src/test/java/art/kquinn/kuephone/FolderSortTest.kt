// v2026.12.25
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

    /** What is in a folder: as it was put, or kept sorted whatever comes in, until one is moved by hand. */
    @Test
    fun aFolderKeepsTheOrderChosenForIt() {
        val label = mapOf("a" to "Zoo", "b" to "alarm", "c" to "Bank", "n" to "Maps")
        val put = Layout(home = listOf(FolderItem("f", "News", listOf("a", "b", "c"))))
        fun Layout.now() = foldersInOrder({ label.getValue(it) }, { uses[it] ?: 0 })
        fun Layout.way(n: Int) = setFolder("f") { it.copy(order = n) }.now()
        fun Layout.apps() = folder("f")!!.apps
        assertEquals(listOf("a", "b", "c"), put.now().apps())
        val named = put.way(FolderOrder.A_TO_Z)
        assertEquals(listOf("b", "c", "a"), named.apps())
        assertEquals(listOf("b", "c", "n", "a"), named.addToFolder("n", "f").now().apps())
        assertEquals(listOf("c", "b", "a"), put.way(FolderOrder.MOST_USED).apps())
        assertEquals(named, Layout.fromJson(named.toJson()))
        val moved = named.folderMove("f", "a", 0).now()
        assertEquals(listOf("a", "b", "c"), moved.apps())
        assertEquals(FolderOrder.OWN, moved.folder("f")!!.order)
    }

    /** One in the rows of apps, opened up: its apps are in the rows, in its place. */
    @Test
    fun takenApartInTheRowsItsAppsStayThere() {
        val l =
            Layout(
                home = listOf(FolderItem("f", "News", listOf("a", "b")), AppItem("c")),
                cardItems = listOf("f", "app:c"),
                cardSplit = 1,
            )
        val made = l.takeApart("f")
        assertEquals(listOf("app:a", "app:b", "app:c"), made.cardItems)
        assertEquals(2, made.cardSplit)
    }
}
