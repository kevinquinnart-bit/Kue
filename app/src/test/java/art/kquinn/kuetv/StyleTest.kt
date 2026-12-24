// v2026.12.24
package art.kquinn.kuetv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the look regular: sizes, corners and timings are KueTV's steps, signs are drawn, and comments say what the code
 * does. Reads the app's own code, wherever its lines break.
 */
class StyleTest {
    private val files = File("src/main/java").walk().filter { it.extension == "kt" }.toList()

    /** Fails with where each odd one is: [find] gives the places in a file's text that break the [rule]. */
    private fun none(rule: String, find: (file: String, text: String) -> Sequence<MatchResult>) {
        val odd = files.flatMap { f ->
            val text = f.readText()
            find(f.name, text)
                .map { m -> f.name + ":" + (text.take(m.range.first).count { it == '\n' } + 1) + " " + m.value }
                .toList()
        }
        assertTrue(rule + ". " + odd.take(12).joinToString("; "), odd.isEmpty())
    }

    /** The same for the manifest and the drawings. */
    private fun noneInXml(rule: String, find: (text: String) -> Sequence<String>) {
        val xml = File("src/main").walk().filter { it.extension == "xml" }.toList()
        val odd = xml.flatMap { f -> find(f.readText()).map { f.name + " " + it }.toList() }
        assertTrue(rule + ". " + odd.take(12).joinToString("; "), odd.isEmpty())
    }

    /** What stands before [m] on its own line. */
    private fun before(text: String, m: MatchResult): String =
        text.take(m.range.first).substringAfterLast('\n').trimStart()

    @Test
    fun wordsAreOnTheSteps() =
        none("Words are 12, 14, 16, 18, 21, 26, 34 or 48 on a TV; 12, 13, 15, 17, 20 or 24 on a phone") { _, text ->
            val phones = PHONE_SIZE.findAll(text).toList()
            val places = phones.map { it.groups[1]!!.range.first }.toSet()
            val sizes = SIZE.findAll(text).filter { it.range.first !in places && "KueLogo(" !in before(text, it) }
            phones.asSequence().filter { it.groupValues[1].toInt() !in PHONE } +
                sizes.filter { it.groupValues[1].toInt() !in TV }
        }

    @Test
    fun cornersAreOnTheSteps() =
        none("Corners are 8, 12, 16 or 24, up to 6 on a thin bar, or fully round (50)") { _, text ->
            CORNER.findAll(text).filter { it.groupValues[1].toInt() > 6 && it.groupValues[1].toInt() !in CORNERS }
        }

    @Test
    fun timingsHaveNames() =
        none("A timing is one of KueMotion's") { file, text ->
            if (file == "KueMotion.kt") emptySequence() else TIMING.findAll(text)
        }

    /** The story of a change, with its dates, has no place in the code. */
    @Test
    fun commentsSayWhatTheCodeDoes() =
        none("No dates in comments: say what the code does") { _, text ->
            STORY.findAll(text).filter { m ->
                val line = before(text, m)
                line.startsWith("*") || line.startsWith("/*") || "// " in line
            }
        }

    @Test
    fun aSignStandsBeforeTheWords() {
        val (sign, words) = Signs.lead("★ Add to favourites")
        assertEquals("Add to favourites", words)
        assertTrue(sign!!.filled)
        assertEquals(null to "Watch now", Signs.lead("Watch now"))
        // One among the words stays among them, and the device's own messages have none.
        assertEquals("Moving. ▲ ▼ to move it", Signs.words("Moving. ▲ ▼ to move it").text)
        assertEquals("Recording now: BBC One", Signs.plain("● Recording now: BBC One"))
    }

    @Test
    fun headingsArePlain() =
        none("A heading among the code is one plain line, with no rule drawn") { _, text -> RULED.findAll(text) }

    @Test
    fun notesInXmlSayWhatIsThere() =
        noneInXml("No versions or dates in the notes: say what is there") { text ->
            NOTE.findAll(text).map { it.value }.filter { VERSION.containsMatchIn(it) || STORY.containsMatchIn(it) }
        }

    private companion object {
        val TV = setOf(12, 14, 16, 18, 21, 26, 34, 48)
        val PHONE = setOf(12, 13, 15, 17, 20, 24)
        val CORNERS = setOf(8, 12, 16, 24)
        val PHONE_SIZE = Regex("""if \(phone\)\s+(\d+)\.sp\s+else\b""")
        val SIZE = Regex("""(?<![\d.])(\d+)\.sp\b""")
        val CORNER = Regex("""RoundedCornerShape\(\s*(\d+)\.dp\s*,?\s*\)""")
        val TIMING = Regex("""\btween(?:<\w+>)?\(\s*\d+""")
        val STORY = Regex("""\b\d{1,2} (?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]* 20\d\d\b""")
        val RULED = Regex("""(?m)^\s*// ?[-=─*]{4,}""")
        val NOTE = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
        val VERSION = Regex("""\bv\d{1,2}(?:\.\d+)*\b""")
    }
}
