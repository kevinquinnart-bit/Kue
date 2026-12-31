// v2026.12.31
package art.kquinn.kuebooks

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.BreakIterator
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sqrt

/** Someone, or somewhere, with a name in the book: where they came in, and where they were last. */
data class Named(
    val name: String,
    val others: List<String>,
    val times: Int,
    val part: Int,
    val spot: Spot,
    val first: String,
    val last: String,
    val lastPart: Int,
    val with: List<String>,
)

/**
 * The people and places in a book, found on the phone from the words up to where the reader is and no further: nothing
 * that is still to come is given away. Plain Kotlin.
 */
object Names {
    private val TITLES =
        ("Mr Mrs Miss Ms Dr Sir Lady Lord Captain Colonel Major General Sergeant Inspector Detective Aunt Uncle Professor Father " +
                "Mother Sister Brother King Queen Prince Princess Master Madame Monsieur Count Countess Duke Duchess Reverend Doctor Nurse Judge Granny Grandma Grandpa")
            .split(' ')
            .toSet()
    private val NEVER =
        ("I Oh Ah O Yes No Well God Christmas Easter Chapter Book Part Volume Monday Tuesday Wednesday Thursday Friday Saturday Sunday January " +
                "February March April May June July August September October November December English French German Irish Scottish Welsh " +
                "American Italian Spanish Latin Greek Roman Christian Christians Englishman Frenchman")
            .split(' ')
            .toSet()
    private val JOINS = setOf("of", "de", "du", "van", "von", "la", "le", "der")
    private val WORD = Regex("[\\p{L}][\\p{L}'\u2019-]*\\.?")
    private const val MOST = 60

    private class Token(val at: Int, val end: Int, val text: String, val starts: Boolean) {
        val bare = text.removeSuffix(".").let { it.removeSuffix("'s").removeSuffix("\u2019s").removeSuffix("'").removeSuffix("\u2019") }
        val big = bare.firstOrNull()?.isUpperCase() == true && !(bare.length > 2 && bare.all { it.isUpperCase() })
        /** Whether the name goes no further than this: "Darcy's", or the end of a sentence. */
        val ends = bare.length < text.removeSuffix(".").length || text.endsWith(".") && bare !in TITLES && bare.length > 1
    }

    private fun tokens(line: String): List<Token> {
        var before = 0
        return WORD.findAll(line).map { m ->
            val gap = line.substring(before, m.range.first)
            val starts = before == 0 || gap.any { it in ".!?:\u201C\"\u2018\u2014" } || (before > 0 && line[before - 1] == '.' && !titled(line, before))
            before = m.range.last + 1
            Token(m.range.first, m.range.last + 1, m.value, starts)
        }.toList()
    }

    private fun titled(line: String, dot: Int): Boolean {
        val w = line.substring(0, dot - 1).takeLastWhile { it.isLetter() }
        return w in TITLES || w.length == 1
    }

    private class Seen(val name: String, val part: Int, val line: Int, val at: Int)

    /** [parts]: each chapter's lines, in order, only as far as has been read. */
    fun find(parts: List<List<String>>): List<Named> {
        val low = HashMap<String, Int>()
        val mid = HashMap<String, Int>()
        val all = parts.map { p -> p.map { tokens(it) } }
        for (t in all.asSequence().flatten().flatten()) if (!t.big) low.merge(t.bare, 1, Int::plus) else if (!t.starts) mid.merge(t.bare, 1, Int::plus)
        // Written with a capital in the middle of a sentence, and hardly ever without one.
        fun name(t: Token) = t.big && t.bare !in NEVER && t.bare.length > 1 && t.bare[1] !in "'\u2019" && (mid[t.bare] ?: 0).let { m -> m >= 2 && (low[t.bare.lowercase()] ?: 0) * 3 < m }
        val seen = ArrayList<Seen>()
        for ((p, lines) in all.withIndex()) for ((l, ts) in lines.withIndex()) {
            var i = 0
            while (i < ts.size) {
                val title = ts[i].bare in TITLES && ts[i].big && i + 1 < ts.size && name(ts[i + 1])
                if (!title && !name(ts[i])) {
                    i++
                    continue
                }
                val run = arrayListOf(ts[i])
                var j = i + 1
                while (j < ts.size && !run.last().ends && run.size < 5) {
                    val near = ts[j].at - run.last().end == 1
                    if (near && !ts[j].starts && name(ts[j])) run += ts[j++]
                    else if (near && ts[j].bare in JOINS && j + 1 < ts.size && ts[j + 1].at - ts[j].end == 1 && name(ts[j + 1])) {
                        run += ts[j]
                        run += ts[j + 1]
                        j += 2
                    } else break
                }
                // "Mr." with no name after it is nobody.
                if (run.any { it.bare !in TITLES }) seen += Seen(run.joinToString(" ") { if (it.bare in TITLES) it.text.removeSuffix("'s").removeSuffix("\u2019s") else it.bare }, p, l, run.first().at)
                i = j
            }
        }
        val counts = seen.groupingBy { it.name }.eachCount()
        val long = counts.filterKeys { ' ' in it }
        /** A short name goes with the full one it is nearly always short for. */
        fun whole(n: String): String {
            if (' ' in n) {
                val bare = n.split(' ').dropWhile { it.removeSuffix(".") in TITLES }
                return if (bare.size > 1 && bare.size < n.split(' ').size) bare.joinToString(" ").takeIf { it in counts } ?: n else n
            }
            val fuller = long.filterKeys { n in it.split(' ') }
            val most = fuller.maxByOrNull { it.value } ?: return n
            return if (most.value >= 2 && most.value * 10 >= fuller.values.sum() * 7) whole(most.key) else n
        }
        val groups = seen.groupBy { whole(it.name) }.filter { it.value.size >= 3 }
        val lineOf = HashMap<Pair<Int, Int>, MutableSet<String>>()
        for ((n, s) in groups) for (x in s) lineOf.getOrPut(x.part to x.line) { HashSet() } += n
        return groups.entries
            .sortedByDescending { it.value.size }
            .take(MOST)
            .map { (n, s) ->
                val with = s.map { it.part to it.line }.distinct().flatMap { lineOf[it].orEmpty() }.filter { it != n }.groupingBy { it }.eachCount().filter { it.value > 1 }.entries.sortedByDescending { it.value }.take(3).map { it.key }
                // Not a heading, when they are in one.
                val a = s.firstOrNull { parts[it.part][it.line].trimEnd().lastOrNull()?.isLetterOrDigit() == false } ?: s.first()
                val z = s.last()
                Named(n, s.map { it.name }.distinct().filter { it != n }.take(4), s.size, a.part, Spot(a.line, a.at), Sentences.around(parts[a.part][a.line], a.at), Sentences.around(parts[z.part][z.line], z.at), z.part, with)
            }
    }

    /** Whether [words] look like a name to ask about. */
    fun likely(words: String): Boolean = words.trim().split(' ').let { w -> w.size in 1..4 && w.all { it.firstOrNull()?.isUpperCase() == true || it in JOINS } && w.last().length > 1 }

    /** The one [words] is a name for, or null. */
    fun of(words: String, all: List<Named>): Named? {
        val w = words.trim().trim { !it.isLetter() }.removeSuffix("'s").removeSuffix("\u2019s")
        if (w.isEmpty()) return null
        return all.firstOrNull { it.name.equals(w, true) || it.others.any { o -> o.equals(w, true) } } ?: all.firstOrNull { n -> w.split(' ').all { it in (n.name + " " + n.others.joinToString(" ")).split(' ') } }
    }
}

object Sentences {
    /** The sentence that letter [at] of [line] is in. */
    fun around(line: String, at: Int): String {
        val p = Speech.pieces(listOf(line))
        return (p.lastOrNull { it.from <= at } ?: p.firstOrNull())?.let { line.substring(it.from, it.to) } ?: line.take(300)
    }
}

/**
 * The story so far, in the book's own words: the sentences that say most of what the pages just read were about, in their
 * own order. Nothing is made up and nothing is sent anywhere. Plain Kotlin.
 */
object SoFar {
    private val SMALL =
        ("a an the and or but if so as at by for from in into of off on onto out over to up with without was were is are be been being am had has have " +
                "having do does did done not no nor it its he him his she her hers they them their theirs we us our you your i me my mine this that these those " +
                "there here then than when where which who whom whose what why how all any both each few more most other some such only own same too very can " +
                "could will would shall should may might must about after again before between down during just now one said upon like much many well even ever " +
                "never still yet though through while because until himself herself themselves itself myself s t d ll ve re m don didn")
            .split(' ')
            .toSet()

    private fun words(s: String) = s.lowercase(Locale.UK).split(Regex("[^\\p{L}]+")).filter { it.length > 1 && it !in SMALL }

    /** Up to [most] sentences of [lines], the ones most of the rest turn on. */
    fun of(lines: List<String>, most: Int): List<String> {
        class S(val i: Int, val text: String, val words: List<String>)
        val all = Speech.pieces(lines).mapIndexed { i, p -> lines[p.line].substring(p.from, p.to).let { S(i, it, words(it)) } }
        val often = all.flatMap { it.words.distinct() }.groupingBy { it }.eachCount()
        val good = all.filter { it.words.size in 5..24 && it.text.length < 260 && it.text.first { c -> c.isLetterOrDigit() }.let { c -> !c.isLowerCase() } && it.text.last() in ".!?\u201D\"" }
        fun worth(s: S): Double {
            val sum = s.words.distinct().sumOf { sqrt((often[it] ?: 0).toDouble()) } / (s.words.size + 4.0).pow(0.7)
            // What is told moves the story along more than what is said.
            val speech = s.text.any { it in "\u201C\"\u2018`" } || s.text[0] in "'-\u2014"
            return sum * (if (speech) 0.55 else 1.0)
        }
        val out = ArrayList<S>()
        for (s in good.sortedByDescending { worth(it) }) {
            if (out.size >= most) break
            val same = out.any { o -> s.words.toSet().let { a -> a.count { it in o.words } * 2 > a.size } }
            // Not two next to each other: the pages between have their say.
            if (!same && out.none { kotlin.math.abs(it.i - s.i) < 2 }) out += s
        }
        return out.sortedBy { it.i }.map { it.text }
    }
}

/** A book read one word at a time: how long each is shown, and which of its letters the eye rests on. */
object Flash {
    class Word(val text: String, val line: Int, val at: Int, val part: Float)

    fun words(lines: List<String>, from: Spot): List<Word> {
        val out = ArrayList<Word>()
        for (l in from.line until lines.size) {
            val s = lines[l]
            val found = Regex("\\S+").findAll(s).filter { l > from.line || it.range.last >= from.at }.toList()
            for ((i, m) in found.withIndex()) {
                // Joined by a dash, they are two.
                val bits = m.value.split(Regex("(?<=\u2014)"))
                var at = m.range.first
                for (b in bits) if (b.isNotEmpty()) {
                    out += Word(b, l, at, weight(b, i == found.size - 1 && b === bits.last { it.isNotEmpty() }))
                    at += b.length
                }
            }
        }
        return out
    }

    private fun weight(w: String, last: Boolean): Float {
        val end = w.trimEnd('"', '\u201D', '\u2019', '\'', ')').lastOrNull()
        val stop = if (last) 2.4f else if (end in listOf('.', '!', '?', '\u2026')) 2f else if (end in listOf(',', ';', ':', '\u2014')) 1.5f else 1f
        return stop * (if (w.length > 12) 1.6f else if (w.length > 8) 1.3f else 1f)
    }

    /** The letter a little before the middle, where the eye takes a word in best. */
    fun rest(w: String): Int {
        val lead = w.indexOfFirst { it.isLetterOrDigit() }.coerceAtLeast(0)
        val n = w.count { it.isLetterOrDigit() }
        return (lead + when { n <= 1 -> 0; n <= 5 -> 1; n <= 9 -> 2; n <= 13 -> 3; else -> 4 }).coerceIn(0, (w.length - 1).coerceAtLeast(0))
    }

    fun ms(w: Word, minute: Int): Long = (60_000f / minute * w.part).toLong()
}

/** A word looked up: the sentence it was in, what it means, and when to be asked it next. */
data class Learnt(val word: String, val sentence: String, val book: String, val meaning: String, val at: Long, val step: Int = 0, val due: Long = 0)

/** Every word looked up, to go over again just before it would be forgotten. */
object WordBook {
    private val DAYS = listOf(1, 3, 7, 16, 35, 90)
    private val gson = Gson()

    var all by mutableStateOf<List<Learnt>>(emptyList())
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("words", Context.MODE_PRIVATE)

    fun init(c: Context) {
        all = runCatching { gson.fromJson<List<Learnt>>(prefs(c).getString("all", "[]"), object : TypeToken<List<Learnt>>() {}.type) }.getOrNull().orEmpty()
    }

    private fun save(c: Context) = prefs(c).edit().putString("all", gson.toJson(all)).apply()

    fun keep(c: Context, l: Learnt) {
        // Looked up again, it wasn't known: back to the start.
        all = listOf(l.copy(due = l.at / DAY + 1)) + all.filter { !it.word.equals(l.word, true) }
        save(c)
    }

    fun drop(c: Context, l: Learnt) {
        all = all - l
        save(c)
    }

    fun answer(c: Context, l: Learnt, knew: Boolean, today: Long) {
        val next = after(l, knew, today)
        all = all.map { if (it == l) next else it }
        save(c)
    }

    fun after(l: Learnt, knew: Boolean, today: Long): Learnt = if (knew) (l.step + 1).coerceAtMost(DAYS.size).let { l.copy(step = it, due = today + DAYS[it.coerceAtMost(DAYS.size - 1)]) } else l.copy(step = 0, due = today + 1)

    fun due(list: List<Learnt>, today: Long): List<Learnt> = list.filter { it.due <= today }.sortedBy { it.due }

    fun asText(list: List<Learnt>): String = list.joinToString("\n\n") { it.word + ": " + it.meaning + (if (it.sentence.isBlank()) "" else "\n\u201C" + it.sentence + "\u201D") + (if (it.book.isBlank()) "" else "\n" + it.book) }

    private const val DAY = 86_400_000L
}

/** Finishing a book by a day: how much to read each day until then. */
object FinishBy {
    private val nice = DateTimeFormatter.ofPattern("d MMMM", Locale.UK)

    private fun prefs(c: Context) = c.getSharedPreferences("pace", Context.MODE_PRIVATE)

    var changes by mutableStateOf(0)
        private set

    fun day(c: Context, id: String): Long = prefs(c).getLong("by:$id", 0)

    fun set(c: Context, id: String, day: Long) {
        prefs(c).edit().apply { if (day == 0L) remove("by:$id") else putLong("by:$id", day) }.apply()
        changes++
    }

    /** How many letters the whole book has, once it has been counted. */
    fun letters(c: Context, id: String, n: Int) = prefs(c).edit().putInt("all:$id", n).apply()

    fun words(c: Context, b: Book, p: Place, today: Long): String {
        val by = day(c, b.id)
        if (by == 0L || p.done) return ""
        val letters = prefs(c).getInt("all:" + b.id, 0)
        return say(by, today, if (letters > 0) letters * (1 - p.far) / Pace.of(c) else 0f, if (Rules.isPictures(b.kind)) p.parts - p.part - 1 else 0)
    }

    /** [minutes] left to read, or [pages] for a book that is only pictures of pages. */
    fun say(by: Long, today: Long, minutes: Float, pages: Int): String {
        val days = (by - today + 1).toInt()
        val on = LocalDate.ofEpochDay(by).format(nice)
        if (days < 1) return "Was to be finished by $on"
        if (minutes >= 1) return ceil(minutes / days).toInt().let { Pace.time(it.coerceAtLeast(1)) } + " a day to finish by " + on
        if (pages > 0) return ceil(pages.toFloat() / days).toInt().let { if (it == 1) "1 page" else "$it pages" } + " a day to finish by " + on
        return "To finish by $on"
    }

    /** The day typed, as 14/1, 14/1/27 or 14 January, always one still to come. */
    fun read(text: String, today: LocalDate): LocalDate? {
        val t = text.trim().lowercase()
        val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val a = Regex("(\\d{1,2})[/. -](\\d{1,2})(?:[/. -](\\d{2,4}))?").matchEntire(t)
        val b = Regex("(\\d{1,2})(?:st|nd|rd|th)? ([a-z]{3})[a-z]*(?: (\\d{4}))?").matchEntire(t)
        val (d, m, y) = (a ?: b)?.destructured ?: return null
        val month = if (a != null) m.toInt() else months.indexOf(m) + 1
        val year = y.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
        return runCatching { LocalDate.of(year ?: today.year, month, d.toInt()).let { if (year == null && it.isBefore(today)) it.plusYears(1) else it } }.getOrNull()?.takeIf { !it.isBefore(today) }
    }
}
