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
