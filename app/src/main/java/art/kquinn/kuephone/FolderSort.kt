// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.runtime.Composable
import java.util.Locale

/**
 * The order the list of folders is shown in when an app is put in one. Only the list is sorted; the folders stay where
 * they are on the home screen. The order picked is kept.
 */
object FolderSort {
    val WAYS = listOf("A to Z", "Most used", "Most apps", "As on home")

    /**
     * [folders] in the order [way] (its place in [WAYS]); [uses] is how often an app has been opened. Ties go A to Z.
     */
    fun sorted(folders: List<FolderItem>, way: Int, uses: (String) -> Int): List<FolderItem> {
        val byName = folders.sortedBy { it.name.trim().lowercase(Locale.ROOT) }
        return when (way) {
            1 -> byName.map { f -> f to f.apps.sumOf(uses) }.sortedByDescending { it.second }.map { it.first }
            2 -> byName.sortedByDescending { it.apps.size }
            3 -> folders
            else -> byName
        }
    }

    /** [folders] in the order picked. */
    fun now(folders: List<FolderItem>): List<FolderItem> = sorted(folders, Phone.folderSort) { Phone.usesOf(it) }

    /** The orders to pick from, one lit, along the top of the list. */
    @Composable fun Chips() = Styles.Chips(WAYS, Phone.folderSort.coerceIn(WAYS.indices)) { Phone.chooseFolderSort(it) }
}

/** How what is in a folder stands: as it was put, or sorted, and then kept so as apps come and go and are used. */
object FolderOrder {
    const val OWN = 0
    const val A_TO_Z = 1
    const val MOST_USED = 2

    val NAMES = listOf("My own order", "A to Z", "Most used first")

    /** [keys] in order [way], by [label] and by how often each has been opened ([uses]); never opened ones go A to Z. */
    fun sorted(keys: List<String>, way: Int, label: (String) -> String, uses: (String) -> Int): List<String> {
        val byName = compareBy(String.CASE_INSENSITIVE_ORDER, label)
        return when (way) {
            A_TO_Z -> keys.sortedWith(byName)
            MOST_USED -> keys.sortedWith(compareByDescending(uses).then(byName))
            else -> keys
        }
    }
}

/** Every folder that is kept sorted, in its order now. */
fun Layout.foldersInOrder(label: (String) -> String, uses: (String) -> Int): Layout {
    fun of(list: List<Item>) =
        list.map {
            if (it !is FolderItem || it.order == FolderOrder.OWN) it
            else it.copy(apps = FolderOrder.sorted(it.apps, it.order, label, uses))
        }
    return copy(home = of(home), dock = of(dock))
}
