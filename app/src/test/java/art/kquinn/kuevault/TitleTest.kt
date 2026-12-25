// v2026.12.25
package art.kquinn.kuevault

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page's header takes its way back inside its brackets. A block after them is what stands at the header's end, drawn
 * with the page, so a way back put there is taken at once and the page closes itself. Reads the app's own code.
 */
class TitleTest {
    @Test
    fun everyHeaderIsHandedItsWayBack() {
        val code = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        var found = 0
        val shut = mutableListOf<String>()
        code
            .walkTopDown()
            .filter { it.extension == "kt" }
            .forEach { f ->
                f.readLines().forEachIndexed { i, line ->
                    if (Regex("""(?<!fun )\bTitle\(""").containsMatchIn(line)) found++
                    val block = Regex("""\bTitle\((.*)\) \{""").find(line)
                    if (block != null && "onBack" !in block.groupValues[1]) shut += f.name + ":" + (i + 1)
                }
            }
        assertTrue("no headers found, so nothing was checked", found > 0)
        assertTrue("headers whose way back is drawn, not pressed: $shut", shut.isEmpty())
    }
}
