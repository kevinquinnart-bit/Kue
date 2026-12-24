// v2026.12.24
package art.kquinn.kuevault

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every KueVault notice opens KueVault when it is tapped. Reads the app's own code, so a new notice without a tap stops
 * the build.
 */
class NoticeTapTest {
    @Test
    fun everyNoticeOpensTheApp() {
        val code = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        var found = 0
        val dead = mutableListOf<String>()
        code
            .walkTopDown()
            .filter { it.extension == "kt" }
            .forEach { f ->
                val text = f.readText()
                Regex("""Notification(Compat)?\.Builder\(""").findAll(text).forEach { m ->
                    found++
                    val made = text.substring(m.range.first).substringBefore(".build()")
                    if ("kueLook(" !in made && "setContentIntent(" !in made)
                        dead += f.name + ":" + (text.substring(0, m.range.first).count { it == '\n' } + 1)
                }
            }
        assertTrue("no notices found, so nothing was checked", found > 0)
        assertTrue("notices that do nothing when tapped: $dead", dead.isEmpty())
    }
}
