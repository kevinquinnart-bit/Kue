// v2026.12.24
package art.kquinn.kuephone

import java.text.Normalizer

/** Finding people by the keypad's letters. Pure Kotlin, so it is tested on a computer. */
object Keys {
    val LETTERS =
        mapOf(
            '2' to "ABC",
            '3' to "DEF",
            '4' to "GHI",
            '5' to "JKL",
            '6' to "MNO",
            '7' to "PQRS",
            '8' to "TUV",
            '9' to "WXYZ",
        )
    private val key = HashMap<Char, Char>().also { m -> for ((d, l) in LETTERS) for (c in l) m[c.lowercaseChar()] = d }

    /** [name] as the keys that spell it, a word at a time. */
    fun spelt(name: String): List<String> =
        Normalizer.normalize(name, Normalizer.Form.NFD)
            .lowercase()
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
            .map { w -> w.map { key[it] ?: it }.joinToString("") }

    /**
     * How well [typed] finds [name] with [number]: 0 best, null not at all. A word's start, a first name running on
     * into the next, or anywhere in the number.
     */
    fun match(typed: String, name: String, number: String?): Int? {
        val t = typed.filter { it.isDigit() }
        if (t.isEmpty()) return null
        val words = spelt(name)
        for (i in words.indices) if (
            words.drop(i).joinToString("").startsWith(t) && (t.length <= words[i].length || i == 0)
        )
            return i
        // First letters: 56 for the person Moore.
        if (t.length > 1 && words.map { it.first() }.joinToString("").startsWith(t)) return 3
        val n = number.orEmpty().filter { it.isDigit() }
        val local = if (t.startsWith("0")) t.drop(1) else t
        return if (t.length >= 3 && n.isNotEmpty() && (n.contains(t) || local.length >= 3 && n.contains(local))) 5
        else null
    }
}
