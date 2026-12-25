// v2026.12.25
package javax.mail.search

import java.util.Calendar
import java.util.Date

abstract class SearchTerm {
    internal abstract fun words(): String
}

class AndTerm(private val a: SearchTerm, private val b: SearchTerm) : SearchTerm() {
    override fun words(): String = a.words() + " " + b.words()
}

object ComparisonTerm {
    const val LT = 2
    const val GE = 6
}

/** By the day the server got it. */
class ReceivedDateTerm(private val how: Int, private val at: Date) : SearchTerm() {
    override fun words(): String {
        val c = Calendar.getInstance().apply { time = at }
        val month =
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[
                c.get(Calendar.MONTH)]
        val day = c.get(Calendar.DAY_OF_MONTH).toString() + "-" + month + "-" + c.get(Calendar.YEAR)
        return (if (how == ComparisonTerm.GE) "SINCE " else "BEFORE ") + day
    }
}
