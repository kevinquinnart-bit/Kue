// v2026.12.27
package art.kquinn.kuediary

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth

/**
 * An entry said in ordinary words, "dentist on Tuesday at half two, remind me an hour before", taken apart into what is
 * on and when. Whatever isn't about when it is stays in [title], in the words it was said in. Nothing of Android in it,
 * tested on a computer.
 */
data class Spoken(
    val title: String,
    val day: LocalDate? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val allDay: Boolean = false,
    val freq: Freq = Freq.NONE,
    /** Minutes before, or null when nothing was said about it. */
    val reminder: Int? = null,
) {
    companion object {
        private val NUMBERS =
            listOf(
                    "one",
                    "two",
                    "three",
                    "four",
                    "five",
                    "six",
                    "seven",
                    "eight",
                    "nine",
                    "ten",
                    "eleven",
                    "twelve",
                    "thirteen",
                    "fourteen",
                    "fifteen",
                    "sixteen",
                    "seventeen",
                    "eighteen",
                    "nineteen",
                    "twenty",
                )
                .withIndex()
                .associate { it.value to it.index + 1 } +
                mapOf(
                    "a" to 1,
                    "an" to 1,
                    "twenty five" to 25,
                    "twenty-five" to 25,
                    "thirty" to 30,
                    "forty" to 40,
                    "forty five" to 45,
                    "forty-five" to 45,
                )
        private val ORDINALS =
            listOf(
                    "first",
                    "second",
                    "third",
                    "fourth",
                    "fifth",
                    "sixth",
                    "seventh",
                    "eighth",
                    "ninth",
                    "tenth",
                    "eleventh",
                    "twelfth",
                    "thirteenth",
                    "fourteenth",
                    "fifteenth",
                    "sixteenth",
                    "seventeenth",
                    "eighteenth",
                    "nineteenth",
                    "twentieth",
                )
                .withIndex()
                .associate { it.value to it.index + 1 } +
                (1..9).associate { n ->
                    "twenty[ -]" +
                        listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth")[
                            n - 1] to 20 + n
                } +
                mapOf("thirtieth" to 30, "thirty[ -]first" to 31)

        private const val WEEKDAY = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
        private const val MONTH =
            "january|february|march|april|may|june|july|august|september|october|november|december"
        private val HOURS =
            "\\d{1,2}|" + NUMBERS.entries.filter { it.value <= 12 && it.key.length > 2 }.joinToString("|") { it.key }
        private val COUNT = "\\d{1,3}|" + NUMBERS.keys.sortedByDescending { it.length }.joinToString("|")
        private val NTH = "\\d{1,2}(?:st|nd|rd|th)|" + ORDINALS.keys.sortedByDescending { it.length }.joinToString("|")
        private const val HALF = "\\s*([ap])\\.?\\s?m\\b\\.?"
        private const val CLOCK = "(\\d{1,2})[:.](\\d{2})"

        private fun number(s: String): Int = s.toIntOrNull() ?: NUMBERS[s.lowercase()] ?: 0

        private fun nth(s: String): Int =
            s.takeWhile { it.isDigit() }.toIntOrNull()
                ?: ORDINALS.entries.firstOrNull { Regex(it.key, RegexOption.IGNORE_CASE).matches(s) }?.value
                ?: 0

        private fun weekday(s: String) = DayOfWeek.valueOf(s.uppercase())

        fun read(said: String, now: LocalDateTime): Spoken = Reader(said, now).read()

        /** Goes through what was said, taking out each part it understands. */
        private class Reader(said: String, private val now: LocalDateTime) {
            private var rest =
                " " + said.trim().trimEnd('.', '!', '?').replace('\u2019', '\'').replace(Regex("\\s+"), " ") + " "
            private val today = now.toLocalDate()
            private var day: LocalDate? = null
            private var start: LocalTime? = null
            private var end: LocalTime? = null
            private var allDay = false
            private var freq = Freq.NONE
            private var reminder: Int? = null
            /** "am", "pm" or nothing, from "in the morning", "tonight" and the like. */
            private var part = ""

            /** Takes the first [pattern] out of what is left, and hands its groups over; whether it was there. */
            private fun take(pattern: String, use: (List<String>) -> Unit): Boolean {
                val m = Regex("(?<=[ ,])(?:$pattern)(?=[ ,.;])", RegexOption.IGNORE_CASE).find(rest) ?: return false
                rest = rest.replaceRange(m.range, CUT)
                use(m.groupValues)
                return true
            }

            fun read(): Spoken {
                reminders()
                repeats()
                days()
                times()
                return Spoken(title(), day ?: soonest(), start, end, allDay && start == null, freq, reminder)
            }

            private fun reminders() {
                take("(?:and )?remind me (?:the|a) day before") { reminder = 1440 }
                take("(?:and )?remind me half an hour before") { reminder = 30 }
                take("(?:and )?remind me ($COUNT) (minutes?|hours?|days?) (?:before|early)") { g ->
                    val each = if (g[2].startsWith("m", true)) 1 else if (g[2].startsWith("h", true)) 60 else 1440
                    reminder = number(g[1]) * each
                }
                // "Remind me to ring the dentist": the thing itself, with a reminder at its time.
                if (take("remind me (?:to|about)") {} && reminder == null) reminder = 0
            }

            private fun repeats() {
                take("every ($WEEKDAY)") { g ->
                    freq = Freq.WEEKLY
                    day = next(weekday(g[1]), today)
                }
                take("every day|daily") { freq = Freq.DAILY }
                take("every week|weekly") { freq = Freq.WEEKLY }
                take("every month|monthly") { freq = Freq.MONTHLY }
                take("every year|yearly|annually") { freq = Freq.YEARLY }
            }

            private fun days() {
                take("(?:the )?day after tomorrow") { day = today.plusDays(2) }
                take("tonight") {
                    day = today
                    part = "tonight"
                }
                take("this (morning|afternoon|evening)") { g ->
                    day = today
                    part = g[1].lowercase()
                }
                take("(?:on )?tomorrow(?: (morning|afternoon|evening|night))?") { g ->
                    day = today.plusDays(1)
                    if (g[1].isNotEmpty()) part = g[1].lowercase()
                }
                take("today") { day = today }
                // "The third of January", "3 January", "January the third".
                val ok =
                    take("(?:on )?(?:the )?($NTH|\\d{1,2}) (?:of )?($MONTH)(?: (\\d{4}))?") { g ->
                        date(nth(g[1]), g[2], g[3])
                    } ||
                        take("(?:on )?($MONTH) (?:the )?($NTH|\\d{1,2})(?: (\\d{4}))?") { g ->
                            date(nth(g[2]), g[1], g[3])
                        }
                if (ok) take("(?:on )?(?:$WEEKDAY)") {}
                // "A week on Tuesday" and "Tuesday week" are the one after the coming one.
                take("(?:a )?week on ($WEEKDAY)") { g -> day = next(weekday(g[1]), today).plusWeeks(1) }
                take("(?:on )?($WEEKDAY) week") { g -> day = next(weekday(g[1]), today).plusWeeks(1) }
                take("(?:on )?next ($WEEKDAY)(?: (morning|afternoon|evening|night))?") { g ->
                    // In the week that starts next Monday.
                    day = next(DayOfWeek.MONDAY, today).plusDays(weekday(g[1]).value - 1L)
                    if (g[2].isNotEmpty()) part = g[2].lowercase()
                }
                take("(?:on |this |this coming )?($WEEKDAY)(?: (morning|afternoon|evening|night))?") { g ->
                    if (day == null) day = next(weekday(g[1]), today)
                    if (g[2].isNotEmpty()) part = g[2].lowercase()
                }
                take("in a fortnight") { day = today.plusWeeks(2) }
                take("in ($COUNT) (days?|weeks?|months?)(?:' time)?") { g ->
                    val n = number(g[1]).toLong()
                    day =
                        when (g[2].first().lowercaseChar()) {
                            'd' -> today.plusDays(n)
                            'w' -> today.plusWeeks(n)
                            else -> today.plusMonths(n)
                        }
                }
                if (day == null)
                    take("on the ($NTH)") { g ->
                        val n = nth(g[1])
                        var m = YearMonth.from(today)
                        if (n < today.dayOfMonth) m = m.plusMonths(1)
                        while (n > m.lengthOfMonth()) m = m.plusMonths(1)
                        day = m.atDay(n)
                    }
                take("in the (morning|afternoon|evening)|at (night)") { g -> part = (g[1] + g[2]).lowercase() }
                take("(?:for )?(?:all day|the whole day)") { allDay = true }
            }

            private fun date(n: Int, month: String, year: String) {
                val m = Month.valueOf(month.uppercase())
                fun on(y: Int) = runCatching { LocalDate.of(y, m, n) }.getOrNull()
                day = year.toIntOrNull()?.let { on(it) } ?: on(today.year)?.takeIf { it >= today } ?: on(today.year + 1)
            }

            private fun next(d: DayOfWeek, from: LocalDate): LocalDate =
                from.plusDays(((d.value - from.dayOfWeek.value + 6) % 7) + 1L)

            private fun times() {
                val one = "$CLOCK(?:$HALF)?|($HOURS)(?:$HALF| o'?clock)?"
                // From one time to another.
                take("(?:from |at )($one) (?:to|till|until|til) ($one)|($one) (?:till|until|til) ($one)") { g ->
                    val from = if (g[1].isNotEmpty()) 1 else 13
                    val a = clock(g, from + 1)
                    val b = clock(g, from + 7)
                    val late = b.half ?: a.half
                    start = settle(a, null).let { s -> if (a.half == null && b.half == "a") a.time("a") else s }
                    end =
                        b.time(late).let { e ->
                            if (e <= start && b.half == null && e.hour < 12) e.plusHours(12) else e
                        }
                    if (a.half == null && b.half == "p" && a.time("p") < b.time("p")) start = a.time("p")
                }
                if (start == null) {
                    take("(?:at )?(?:midday|noon)") { start = LocalTime.NOON }
                    take("(?:at )?midnight") { start = LocalTime.MIDNIGHT }
                    take("(?:at )?half(?: past)? ($HOURS)(?:$HALF)?") { g ->
                        start = settle(At(number(g[1]), 30, g[2].lowercase().ifEmpty { null }), null)
                    }
                    take("(?:at )?(quarter|$COUNT)(?: minutes)? (past|to) ($HOURS)(?:$HALF)?") { g ->
                        val m = if (g[1].equals("quarter", true)) 15 else number(g[1])
                        val h = settle(At(number(g[3]), 0, g[4].lowercase().ifEmpty { null }), null)
                        start = if (g[2].equals("to", true)) h.minusMinutes(m.toLong()) else h.plusMinutes(m.toLong())
                    }
                }
                if (start == null) take("(?:at )?$CLOCK(?:$HALF)?") { g -> start = settle(clock(g, 1), null) }
                if (start == null)
                    take("(?:at )?($HOURS)$HALF") { g -> start = settle(At(number(g[1]), 0, g[2].lowercase()), null) }
                if (start == null)
                    take("(?:at )?($HOURS) o'?clock|at ($HOURS)") { g ->
                        start = settle(At(number(g[1] + g[2]), 0, null), null)
                    }
                // How long it goes on for.
                if (end == null) {
                    take("for half an hour") { end = start?.plusMinutes(30) }
                    take("for (?:an|one|a) hour and a half") { end = start?.plusMinutes(90) }
                    take("for ($COUNT) (minutes?|hours?)") { g ->
                        val each = if (g[2].startsWith("h", true)) 60L else 1L
                        end = start?.plusMinutes(number(g[1]) * each)
                    }
                    take("(?:until|till|til) ($one)") { g -> end = settle(clock(g, 2), start) }
                }
                if (start == null && part == "tonight") start = LocalTime.of(19, 0)
            }

            /** A time as it was said: [half] is "a" or "p", or null when that wasn't said. */
            private inner class At(val hour: Int, val minute: Int, val half: String?) {
                fun time(half: String?): LocalTime =
                    LocalTime.of(
                        when {
                            half == "p" && hour < 12 -> hour + 12
                            half == "a" && hour == 12 -> 0
                            else -> hour
                        } % 24,
                        minute % 60,
                    )
            }

            private fun clock(g: List<String>, at: Int): At =
                if (g[at].isNotEmpty()) At(number(g[at]), number(g[at + 1]), g[at + 2].lowercase().ifEmpty { null })
                else At(number(g[at + 3]), 0, g[at + 4].lowercase().ifEmpty { null })

            /** Morning or afternoon, when it wasn't said: one to six are the afternoon, and evenings are evenings. */
            private fun settle(t: At, after: LocalTime?): LocalTime {
                if (t.half != null) return t.time(t.half)
                if (t.hour == 0 || t.hour > 12) return t.time(null)
                val h = t.hour % 12
                val late =
                    when (part) {
                        "morning" -> false
                        "afternoon",
                        "evening",
                        "night",
                        "tonight" -> true
                        else -> if (after != null) t.time(null) <= after else t.hour == 12 || h < 7
                    }
                return t.time(if (late) "p" else "a")
            }

            /** A time with no day is the next time it comes round. */
            private fun soonest(): LocalDate? = start?.let { if (it > now.toLocalTime()) today else today.plusDays(1) }

            private fun title(): String {
                var t = rest.replace(Regex("[ ,]*$CUT[ ,$CUT]*"), CUT)
                // What only joined the parts together goes with them.
                t = t.replace(Regex(" (?:and|on|at|from|for|in|by|then|the)$CUT", RegexOption.IGNORE_CASE), CUT)
                t = t.replace(CUT, " ").replace(Regex("\\s+"), " ").trim(' ', ',', '.')
                t =
                    t.replace(
                        Regex(
                            "^(?:please |can you |could you )?(?:(?:add|put|put in|put down|write in|make a note of) |(?:i've|i have|we've|we have|there's|there is|i've got|we've got|i have got) (?=\\w))(?:got )?(?:(?:an?|the) )?",
                            RegexOption.IGNORE_CASE,
                        ),
                        "",
                    )
                t = t.replace(Regex(" (?:in|into|to) (?:the|my) (?:diary|calendar)$", RegexOption.IGNORE_CASE), "")
                return t.trim(' ', ',', '.').replaceFirstChar { it.uppercase() }
            }
        }

        /** Stands where something was taken out. */
        private const val CUT = "\u0001"
    }
}
