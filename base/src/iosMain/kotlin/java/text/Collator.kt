// v2026.12.25
package java.text

import java.util.Locale
import platform.Foundation.NSCaseInsensitiveSearch
import platform.Foundation.NSDiacriticInsensitiveSearch
import platform.Foundation.NSLocale
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.compare
import platform.Foundation.create

/** Puts names in the order a person looks for them in: with [PRIMARY], capitals and accents make no difference. */
class Collator private constructor(private val of: Locale) : Comparator<String> {
    var strength = TERTIARY

    private fun how() =
        when (strength) {
            PRIMARY -> NSCaseInsensitiveSearch or NSDiacriticInsensitiveSearch
            SECONDARY -> NSCaseInsensitiveSearch
            else -> 0uL
        }

    override fun compare(a: String, b: String): Int {
        val one = NSString.create(string = a)
        return one.compare(b, how(), NSMakeRange(0u, one.length), NSLocale(of.toLanguageTag())).toInt()
    }

    companion object {
        const val PRIMARY = 0
        const val SECONDARY = 1
        const val TERTIARY = 2

        fun getInstance(of: Locale = Locale.getDefault()): Collator = Collator(of)
    }
}
