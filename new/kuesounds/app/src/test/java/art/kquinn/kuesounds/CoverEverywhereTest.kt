// v2026.12.24
package art.kquinn.kuesounds

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A song kept as a single has its cover kept apart from the album covers. A page that asks for a song's album cover
 * without its single's fails here; Scanner.coverOf asks for both. Reads the app's own code, wherever its lines break.
 */
class CoverEverywhereTest {
    private val files = File("src/main/java/art/kquinn/kuesounds").listFiles().orEmpty().filter { it.extension == "kt" }

    /** Where [m] is in [f], as a file and a line. */
    private fun place(f: File, text: String, m: MatchResult) =
        f.name + ":" + (text.take(m.range.first).count { it == '\n' } + 1)

    @Test
    fun everyPageLooksForTheSinglesCoverToo() {
        val missed =
            files
                .filter { it.name !in setOf("Scanner.kt", "Books.kt") }
                .flatMap { f ->
                    val text = f.readText()
                    Regex("""artForTrack\(""")
                        .findAll(text)
                        .filter { m ->
                            "singleArtFor(" !in text.substring((m.range.first - NEAR).coerceAtLeast(0)).take(NEAR * 2)
                        }
                        .map { place(f, text, it) }
                        .toList()
                }
        assertEquals(emptyList<String>(), missed)
    }

    /** One name for it on every page. */
    @Test
    fun aSavedCopyIsDeletedFromDeviceEverywhere() {
        val old =
            Regex(
                "\"[^\"\n]*([Tt]ake(n)? (it )?off (this |the )?(phone|device)|Save (all )?to (the )?phone|Keep on device)[^\"\n]*\""
            )
        val missed = files.flatMap { f ->
            val text = f.readText()
            old.findAll(text)
                .filter { m ->
                    text.take(m.range.first).substringAfterLast('\n').trimStart().let {
                        !it.startsWith("//") && !it.startsWith("*")
                    }
                }
                .map { place(f, text, it) }
                .toList()
        }
        assertEquals(emptyList<String>(), missed)
    }

    private companion object {
        /** How far either side of it, in letters, the single's cover is asked for. */
        const val NEAR = 160
    }
}
