// v2026.12.24
package art.kquinn.kuesounds

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every search pattern in the app, written so Android accepts it. Android reads patterns more strictly than a computer:
 * a pattern with "}}" not escaped passes here and fails on a phone. So: no "}" or "]" on its own, no "{" that isn't a
 * count like {1,3}, no "[" inside [ ].
 */
class AndroidRegexTest {
    private fun kotlinUnescape(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'r' -> out.append('\r')
                    '"',
                    '\\',
                    '$',
                    '\'' -> out.append(n)
                    else -> out.append('\\').append(n)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun problems(p: String): List<String> {
        val bad = ArrayList<String>()
        var i = 0
        var inClass = false
        while (i < p.length) {
            val c = p[i]
            if (c == '\\') {
                if (i + 2 < p.length && (p[i + 1] == 'p' || p[i + 1] == 'P') && p[i + 2] == '{') {
                    i = p.indexOf('}', i) + 1
                    continue
                }
                i += 2
                continue
            }
            if (inClass) {
                if (c == '[') bad += "[ inside [ ] at $i" else if (c == ']') inClass = false
            } else
                when (c) {
                    '[' -> {
                        inClass = true
                        var j = i + 1
                        if (j < p.length && p[j] == '^') j++
                        if (j < p.length && p[j] == ']') bad += "] first inside [ ] at $i"
                        i = j
                        continue
                    }
                    ']' -> bad += "] on its own at $i"
                    '{' -> {
                        val count = Regex("""\{\d+(,\d*)?\}""").find(p, i)?.takeIf { it.range.first == i }
                        if (count != null) {
                            i = count.range.last + 1
                            continue
                        }
                        bad += "{ that isn't a count at $i"
                    }
                    '}' -> bad += "} on its own at $i"
                }
            i++
        }
        return bad
    }

    @Test
    fun everyPatternIsOneAndroidAccepts() {
        val found = ArrayList<String>()
        var checked = 0
        val literal =
            Regex("Regex\\(\\s*\"\"\"(.*?)\"\"\"|Regex\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", RegexOption.DOT_MATCHES_ALL)
        File("src/main/java")
            .walkTopDown()
            .filter { it.extension == "kt" }
            .forEach { f ->
                val src = f.readText()
                literal.findAll(src).forEach { m ->
                    val p = m.groups[1]?.value ?: kotlinUnescape(m.groupValues[2])
                    checked++
                    val bad = problems(p)
                    if (bad.isNotEmpty())
                        found +=
                            f.name +
                                " line " +
                                (src.substring(0, m.range.first).count { it == '\n' } + 1) +
                                ": " +
                                p.take(80) +
                                " " +
                                bad
                }
            }
        assertTrue("too few patterns found ($checked): the search for them is broken", checked > 100)
        assertTrue("Patterns Android may refuse:\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test
    fun theCheckCatchesTheOnesThatFailedOnThePhone() {
        assertTrue(problems("\\{\\{[^{}]*}}").isNotEmpty())
        assertTrue(problems("\\[\\[(?:[^|\\]]*\\|)?([^\\]]+)]]").isNotEmpty())
        assertTrue(problems("\\{\\{[^{}]*\\}\\}").isEmpty())
        assertTrue(problems("\\d{1,3}\\p{M}").isEmpty())
    }
}
