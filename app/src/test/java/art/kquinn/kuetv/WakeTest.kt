// v2026.12.27
package art.kquinn.kuetv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Nothing the screens watch is left to wake while the first one is being drawn (see [Wake]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WakeTest {
    private val sources =
        listOf("src/main/java/art/kquinn/kuetv", "app/src/main/java/art/kquinn/kuetv")
            .map { File(it) }
            .first {
                it.isDirectory
            }

    /** The parts whose own values are watched, found in the source. */
    private fun watched(): List<String> {
        val part =
            Regex(
                """^(?:internal |private )?object (\w+)[^\n]*\{\n(.*?)^\}""",
                setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL),
            )
        val value = Regex("""mutable(?:Int|Long|Float|Double)?StateOf\b|mutableStateListOf\b|mutableStateMapOf\b""")
        val own = Regex("""^    (?:@\w+(?:\([^)]*\))? )*(?:private |internal )?(?:val|var) .*""")
        return sources
            .listFiles { f -> f.name.endsWith(".kt") }
            .orEmpty()
            .flatMap { f ->
                part
                    .findAll(f.readText())
                    .filter { m ->
                        val body = m.groupValues[2]
                        value.findAll(body).any { v ->
                            val line =
                                body.substring(0, v.range.first).lines().lastOrNull {
                                    Regex("""^    \S.*""").matches(it)
                                }
                            line != null && own.matches(line) && "remember" !in line
                        }
                    }
                    .map { it.groupValues[1] }
            }
            .sorted()
    }

    @Test
    fun everyPartIsWoken() {
        Wake.all()
        assertTrue(Wake.awake.size > 40)
        assertEquals(watched(), Wake.awake.map { it.javaClass.simpleName }.sorted())
    }
}
