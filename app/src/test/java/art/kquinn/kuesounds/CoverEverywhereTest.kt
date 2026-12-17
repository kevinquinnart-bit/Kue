package art.kquinn.kuesounds

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * A song kept as a single has its cover kept apart from the album covers, and one page after another forgot to look
 * there (the player, then Recently played: Kevin, 16 December 2026). Any place that asks for a song's album cover
 * without its single's fails here; Scanner.coverOf asks for both.
 */
class CoverEverywhereTest {
    @Test
    fun everyPageLooksForTheSinglesCoverToo() {
        val folder = listOf("src/main/java/art/kquinn/kuesounds", "app/src/main/java/art/kquinn/kuesounds").map { File(it) }.first { it.isDirectory }
        val missed = folder.listFiles().orEmpty().filter { it.extension == "kt" && it.name !in setOf("Scanner.kt", "Books.kt") }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if ("artForTrack(" in l && "singleArtFor(" !in l && "// album only" !in l) f.name + ":" + (i + 1) else null } }
        assertEquals(emptyList<String>(), missed)
    }

    /** One name for it on every page (Kevin, 17 December 2026, "Take off this phone" crossed through: "Delete from device"). */
    @Test
    fun aSavedCopyIsDeletedFromDeviceEverywhere() {
        val folder = listOf("src/main/java/art/kquinn/kuesounds", "app/src/main/java/art/kquinn/kuesounds").map { File(it) }.first { it.isDirectory }
        val old = Regex("\"[^\"]*([Tt]ake(n)? (it )?off (this |the )?(phone|device)|Save (all )?to (the )?phone|Keep on device)[^\"]*\"")
        val missed = folder.listFiles().orEmpty().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (old.containsMatchIn(l) && !l.trim().startsWith("//") && !l.trim().startsWith("*")) f.name + ":" + (i + 1) else null } }
        assertEquals(emptyList<String>(), missed)
    }
}
