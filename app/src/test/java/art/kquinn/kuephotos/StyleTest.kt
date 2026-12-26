// v2026.12.26
package art.kquinn.kuephotos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps the look regular: sizes, corners and timings are the Kue steps, icons are drawn, and comments say what the code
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

    /** The same for the manifest, the drawings and the home-screen widgets. */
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
        none("Words are 12, 13, 15, 17, 20, 24, 32, 40, 56, 72 or 88") { _, text ->
            SIZES.asSequence().flatMap { it.findAll(text) }.filter { it.groupValues[1].toInt() !in STEPS }
        }

    @Test
    fun cornersAreOnTheSteps() =
        none("Corners are 8, 12, 16 or 24, up to 6 on a thin bar, or fully round (50)") { _, text ->
            CORNER.findAll(text).filter { it.groupValues[1].toInt() > 6 && it.groupValues[1].toInt() !in CORNERS }
        }

    @Test
    fun timingsHaveNames() =
        none("A timing is one of KueMotion's; a move of its own lives in Motion.kt") { file, text ->
            if (file in MOVES) emptySequence() else TIMING.findAll(text)
        }

    @Test
    fun iconsAreDrawn() =
        none("No typed pictures on screen: draw the icon") { file, text ->
            if (file == "KueSettings.kt") emptySequence()
            else PICTURE.findAll(text).filter { "// " !in before(text, it) }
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
    fun headingsArePlain() =
        none("A heading among the code is one plain line, with no rule drawn") { _, text -> RULED.findAll(text) }

    @Test
    fun widgetsAreOnTheSteps() =
        noneInXml("A widget's words and corners are on the steps too") { text ->
            XML_SIZE.findAll(text).filter { it.groupValues[1].toInt() !in STEPS }.map { it.value } +
                XML_CORNER.findAll(text).filter { it.groupValues[1].toInt() !in CORNERS }.map { it.value }
        }

    @Test
    fun notesInXmlSayWhatIsThere() =
        noneInXml("No versions or dates in the notes: say what is there") { text ->
            NOTE.findAll(text).map { it.value }.filter { VERSION.containsMatchIn(it) || STORY.containsMatchIn(it) }
        }

    /** The logo at the top of Home is in the app's own colour, as its icon on the phone is. */
    @Test
    fun theLogoIsTheAppsOwn() {
        val (logo, icon) = listOf("kue_mark", "kue_icon_back").map { File("src/main/res/drawable/$it.xml") }
        if (logo.exists()) assertEquals(frame(icon), frame(logo))
    }

    private fun frame(drawing: File) =
        FRAME.findAll(drawing.readText()).map { it.value }.toList().also { assertTrue("$drawing", it.isNotEmpty()) }

    private companion object {
        val STEPS = setOf(12, 13, 15, 17, 20, 24, 32, 40, 56, 72, 88)
        val CORNERS = setOf(8, 12, 16, 24)
        val MOVES = setOf("KueMotion.kt", "Motion.kt", "Figures.kt")
        val SIZES =
            listOf(
                Regex("""fontSize = (\d+)\.sp"""),
                Regex("""\b(?:Words|Say)\(\s*(?:"[^"\n]*"|[\w.]+),\s*(\d+)\s*[,)]"""),
            )
        val CORNER = Regex("""RoundedCornerShape\(\s*(\d+)\.dp\s*,?\s*\)""")
        val TIMING = Regex("""\btween(?:<\w+>)?\(\s*\d+""")
        val PICTURE = Regex("""[\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{25A0}-\x{25FF}]""")
        val STORY = Regex("""\b\d{1,2} (?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]* 20\d\d\b""")
        val RULED = Regex("""(?m)^\s*// ?[-=─*]{4,}""")
        val NOTE = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
        val VERSION = Regex("""\bv\d{1,2}(?:\.\d+)*\b""")
        val XML_SIZE = Regex("""textSize="(\d+)sp""")
        val XML_CORNER = Regex("""radius="(\d+)dp""")
        val FRAME = Regex("""android:color="#\w+""")
    }
}
