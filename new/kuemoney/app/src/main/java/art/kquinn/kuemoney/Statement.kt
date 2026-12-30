// v2026.12.30
package art.kquinn.kuemoney

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A word on a page and the box it stands in, measured from the page's top left. */
data class Word(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * What a bank's statement came to: its movements, oldest first. [proved]: how many of them the balances or totals
 * printed on it agree with, to the penny. [adds]: all of them are, and no printed balance is left unexplained.
 */
data class Statement(val txns: List<Txn>, val proved: Int = 0, val adds: Boolean = false)

/**
 * Reads a bank's statement (PDF) from its words and where they stand. It isn't tied to any bank's layout: the headings
 * say which column is money out, money in and the balance, and the sums printed on the statement prove the reading.
 */
object Statements {
    private enum class Kind {
        OUT,
        IN,
        AMOUNT,
        BALANCE,
    }

    private class Column(val kind: Kind, val left: Float, val right: Float)

    /**
     * A table as its headings lay it out. [dates]: where its dates stand; [words]: where its descriptions start; [out]:
     * what its title says of the money in it (true for "Withdrawals", false for "Deposits").
     */
    private class Table(val columns: List<Column>, val dates: Float?, val words: Float?, var out: Boolean?) {
        val end =
            if (words != null && words > columns.maxOf { it.left }) Float.MAX_VALUE else columns.maxOf { it.right }
    }

    private class Row(val page: Int, words: List<Word>) {
        val words = words.sortedBy { it.left }
        val top = words.minOf { it.top }
        val bottom = words.maxOf { it.bottom }
        val text = this.words.joinToString(" ") { it.text }
        val low = text.lowercase(Locale.UK)
        val high = this.words.map { it.bottom - it.top }.sorted()[words.size / 2]
    }

    /** One movement as it is being read. [out]: which way the money went, null until it is known. */
    private class Entry(val day: LocalDate, var text: String, val pence: Long, var out: Boolean?, val minus: Boolean) {
        /** Its column or its sign said which way the money went. */
        val plain = out != null
        /** The balance printed after it. */
        var balance: Long? = null
        /** Not a movement but a balance printed alone, which the sums start again from. */
        var start = false
        /** A row that has a new balance but no movement that could be read. */
        var lost = false
        /** Printed well below the row before it: it may not be in the table at all. */
        var apart = false

        val signed: Long
            get() = if (start) 0 else if (out == false) pence else -pence
    }

    // Figures and dates

    /** A figure: its [pence] (never below nought), whether a minus, a plus or a CR stands by it, and its word. */
    private class Figure(val pence: Long, val minus: Boolean, val plus: Boolean, val credit: Boolean, val word: Word) {
        val signed = if (minus) -pence else pence
    }

    private const val MONEY = "(?:[£€$₹]|GBP|EUR|USD|AUD|NZD|CAD|ZAR|INR|SGD|CHF|R|C\\$|A\\$)?"
    private val figure =
        Regex(
            "([-+−–(]*)$MONEY([-+−–]?)(\\d{1,3}(?:[,. ’']\\d{3})+[.,]\\d{2}|\\d+[.,]\\d{2}|[.,]\\d{2})$MONEY(\\)?)" +
                "(CR|DR|OD|C|D|-|−|\\+)?\\*?",
            RegexOption.IGNORE_CASE,
        )

    private fun figure(w: Word): Figure? {
        val m = figure.matchEntire(w.text) ?: return null
        val (before, inner, digits, close, after) = m.destructured
        val whole = digits.dropLast(3).filter { it.isDigit() }
        if (whole.length > 10) return null
        val pence = (whole + digits.takeLast(2)).toLongOrNull() ?: return null
        val tail = after.uppercase(Locale.UK)
        val signs = before + inner
        val minus = signs.any { it in "-−–" } || close.isNotEmpty() || tail in setOf("DR", "OD", "D", "-", "−")
        return Figure(pence, minus, '+' in signs + tail, tail == "CR" || tail == "C", w)
    }

    private val months =
        listOf(
            "january",
            "february",
            "march",
            "april",
            "may",
            "june",
            "july",
            "august",
            "september",
            "october",
            "november",
            "december",
        )

    /** "Sep", "SEPT" or "September" as 9; null when it isn't a month. */
    private fun month(word: String): Int? {
        val t = word.lowercase(Locale.UK).trim('.', ',')
        if (t.length < 3) return null
        val i = months.indexOfFirst { it.startsWith(t) }
        return if (i < 0) null else i + 1
    }

    /** A date as printed: its year is 0 when there is none. [words]: how many words it took. */
    private class Printed(val day: Int, val month: Int, val year: Int, val words: Int)

    private fun printed(d: Int, m: Int, y: Int, words: Int): Printed? =
        if (d in 1..31 && m in 1..12) Printed(d, m, y, words) else null

    private fun year(text: String): Int? {
        val t = text.trim(',', '.', ')')
        val n = t.toIntOrNull() ?: return null
        return if (t.length == 4 && n in 1990..2100) n else if (t.length == 2) 2000 + n else null
    }

    private val slashed = Regex("(\\d{1,2})[-/.](\\d{1,2})(?:[-/.](\\d{4}|\\d{2}))?")
    private val yearFirst = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
    private val joined = Regex("(\\d{1,2})(?:st|nd|rd|th)?[-/. ]?([A-Za-z]{3,9})[-/. ]?(\\d{4}|\\d{2})?")
    private val dayAlone = Regex("(\\d{1,2})(?:st|nd|rd|th)?\\.?")

    /** The date that starts at word [at], in whatever way banks write it. */
    private fun date(words: List<String>, at: Int, monthFirst: Boolean): Printed? {
        val a = words.getOrNull(at)?.trim(',') ?: return null
        val b = words.getOrNull(at + 1)?.trim(',') ?: ""
        val c = words.getOrNull(at + 2) ?: ""
        yearFirst.matchEntire(a)?.let { m ->
            val (y, mo, d) = m.destructured
            return printed(d.toInt(), mo.toInt(), y.toInt(), 1)
        }
        slashed.matchEntire(a)?.let { m ->
            val (x, y, z) = m.destructured
            val turned = (monthFirst && x.toInt() <= 12) || y.toInt() > 12
            return printed((if (turned) y else x).toInt(), (if (turned) x else y).toInt(), year(z) ?: 0, 1)
        }
        joined.matchEntire(a)?.let { m ->
            val (d, mo, y) = m.destructured
            val found = month(mo) ?: return@let
            val after = if (y.isEmpty()) year(b) else null
            return printed(d.toInt(), found, year(y) ?: after ?: 0, if (after != null) 2 else 1)
        }
        val day = dayAlone.matchEntire(a)?.groupValues?.get(1)?.toInt()
        if (day != null) return month(b)?.let { printed(day, it, year(c) ?: 0, if (year(c) != null) 3 else 2) }
        val named = month(a) ?: return null
        val number = dayAlone.matchEntire(b)?.groupValues?.get(1)?.toInt() ?: return null
        val full = year(c)?.takeIf { it >= 1990 && c.length >= 4 }
        return printed(number, named, full ?: 0, if (full != null) 3 else 2)
    }

    private fun on(p: Printed, year: Int): LocalDate? = runCatching { LocalDate.of(year, p.month, p.day) }.getOrNull()

    /** The day a printed date is. One without its year gets the one that puts it at, or just before, [last]. */
    private fun day(p: Printed, last: LocalDate): LocalDate? {
        if (p.year > 0) return on(p, p.year)
        val d = on(p, last.year) ?: return on(p, last.year - 1)
        return if (d.isAfter(last.plusDays(7))) on(p, last.year - 1) else d
    }

    /**
     * Whether dates like 03/09 have the month first, by the ones at the start of a row that can only be read one way.
     */
    private fun monthFirst(rows: List<Row>): Boolean? {
        val dates = rows.mapNotNull { r -> slashed.matchEntire(r.words.first().text)?.groupValues }
        val dayFirst = dates.count { it[1].toInt() in 13..31 && it[2].toInt() in 1..12 }
        val turned = dates.count { it[2].toInt() in 13..31 && it[1].toInt() in 1..12 }
        return if (dayFirst == turned) null else turned > dayFirst
    }

    /** The latest day printed with its year anywhere on the statement, which dates without one are counted from. */
    private fun lastDay(rows: List<Row>, today: LocalDate, monthFirst: Boolean): LocalDate =
        rows
            .flatMap { r ->
                val words = r.words.map { it.text }
                words.indices.mapNotNull { i ->
                    val whole = date(words, i, monthFirst)?.takeIf { it.year > 0 }?.let { on(it, it.year) }
                    whole
                        ?: month(words[i])?.let { m ->
                            // "April 2026" is as late as its last day.
                            words
                                .getOrNull(i + 1)
                                ?.takeIf { it.trim(',').length == 4 }
                                ?.let { year(it) }
                                ?.let { y ->
                                    LocalDate.of(y, m, 1).plusMonths(1).minusDays(1)
                                }
                        }
                }
            }
            .filter { it.minusDays(31).isBefore(today) }
            .maxOrNull()
            ?.coerceAtMost(today) ?: today

    // The page as rows

    private fun rows(page: Int, words: List<Word>): List<Row> {
        val open = ArrayList<MutableList<Word>>()
        // Words with next to no width are there for screen readers and aren't seen on the page; words much higher than
        // they are wide stand on end in the margin.
        val seen = words.filter {
            val wide = it.right - it.left
            it.text.isNotBlank() &&
                wide > 0.6f * it.text.length &&
                (it.text.length < 3 || wide > 0.4f * (it.bottom - it.top))
        }
        for (w in seen.flatMap { undotted(it) }.sortedBy { it.top + it.bottom }) {
            val home =
                open.takeLast(3).lastOrNull { row ->
                    val near = row.minBy { abs(it.left + it.right - w.left - w.right) }
                    val shared = min(near.bottom, w.bottom) - max(near.top, w.top)
                    shared > 0.5f * max(0.1f, min(near.bottom - near.top, w.bottom - w.top))
                }
            if (home != null) home += w else open += mutableListOf(w)
        }
        return open.map { Row(page, joinFigures(it)) }.sortedBy { it.top }
    }

    private val dotted = Regex("(.*?)\\.{4,}([-£€$\\d][^.]*\\.\\d{2}\\w{0,2})?")

    /** "Interest........2.57" as its words and its figure. */
    private fun undotted(w: Word): List<Word> {
        val m = dotted.matchEntire(w.text) ?: return listOf(w)
        val (words, sum) = m.destructured
        val each = (w.right - w.left) / w.text.length
        return listOfNotNull(
            words.ifEmpty { null }?.let { w.copy(text = it, right = w.left + each * it.length) },
            sum.ifEmpty { null }?.let { w.copy(text = it, left = w.right - each * it.length) },
        )
    }

    private val marks =
        setOf("£", "€", "$", "R", "-", "+", "−", "–", "-£", "+£", "-€", "+€", "-$", "+$", "£-", "GBP", "EUR")
    private val tails = setOf("CR", "DR", "OD")
    private val thousands = Regex("[-+−(]*$MONEY\\d{1,3}(?:[ ,.]\\d{3})*")
    private val rest = Regex("\\d{3}[.,]\\d{2}\\)?")

    /** A pound sign, a minus, thousands or a CR printed apart from the rest of its figure, put back with it. */
    private fun joinFigures(words: List<Word>): List<Word> {
        val out = ArrayList<Word>()
        for (w in words.sortedBy { it.left }) {
            val last = out.lastOrNull()
            val gap = if (last != null) w.left - last.right else 99f
            val high = max(6f, w.bottom - w.top)
            val belongs =
                last != null &&
                    when {
                        last.text in marks -> gap < high && w.text.first().let { it.isDigit() || it in "£€$-+" }
                        rest.matches(w.text) -> gap < 0.6f * high && thousands.matches(last.text)
                        w.text.uppercase(Locale.UK) in tails -> gap < high && figure(last) != null
                        else -> false
                    }
            if (belongs) out[out.size - 1] = last!!.copy(text = last.text + w.text, right = w.right) else out += w
        }
        return out
    }

    // The headings

    // What banks call their columns, in English and in the other languages of western Europe.
    private val outWords =
        ("out paidout moneyout withdrawn withdrawal withdrawals debit debits debited soll débit débits cargo cargos " +
                "adeudo dare addebiti uscite af débito débitos lastschrift belastung")
            .split(' ')
            .toSet()
    private val inWords =
        ("in paidin moneyin deposit deposits credit credits credited haben crédit crédits abono abonos avere accrediti " +
                "entrate bij crédito créditos gutschrift")
            .split(' ')
            .toSet()
    private val amountWords = "amount amountgbp betrag montant importe importo bedrag valor".split(' ').toSet()
    private val balanceWords = "balance saldo solde kontostand".split(' ').toSet()
    private val leads = "paid money payments payment amount total".split(' ').toSet()
    private val dateWords = "date dates datum fecha data buchungstag buchung".split(' ').toSet()
    private val nameWords =
        ("description details transaction transactions type particulars reference merchant vorgang verwendungszweck " +
                "beschreibung libellé opération descripción concepto descrizione omschrijving descrição")
            .split(' ')
            .toSet()
    private val otherWords =
        "and posting post value process processed gbp eur running the valuta valeur".split(' ').toSet()

    private val headingWords =
        outWords + inWords + amountWords + balanceWords + leads + dateWords + nameWords + otherWords

    private fun letters(w: Word) = w.text.lowercase(Locale.UK).filter { it.isLetter() }

    private fun columns(row: Row): List<Column> {
        val found = ArrayList<Column>()
        var j = 0
        while (j < row.words.size) {
            val w = row.words[j]
            val t = letters(w)
            val next = row.words.getOrNull(j + 1)?.takeIf { it.left - w.right < 12f }
            val pair = if (t in leads && next != null) letters(next) else ""
            val paired = pair in outWords || pair in inWords
            val kind =
                when {
                    pair in outWords || t in outWords || t.startsWith("withdraw") -> Kind.OUT
                    pair in inWords || t in inWords || t.startsWith("deposit") -> Kind.IN
                    t in balanceWords -> Kind.BALANCE
                    t in amountWords -> Kind.AMOUNT
                    else -> null
                }
            if (kind != null) found += Column(kind, w.left, if (paired) next!!.right else w.right)
            j += if (paired) 2 else 1
        }
        return found
    }

    /** Whether most of a row's words are ones that headings are made of; a sentence's aren't. */
    private fun mostlyHeadings(row: Row): Boolean {
        val words = row.words.map { letters(it) }.filter { it.length > 2 }
        return words.count { it in headingWords } * 2 >= words.size
    }

    /** The table whose headings start in row [i], or null when it isn't a row of headings. They may take two rows. */
    private fun headings(rows: List<Row>, i: Int): Table? {
        val row = rows[i]
        val here = columns(row)
        if (here.isEmpty()) return null
        val under = rows.getOrNull(i + 1)?.takeIf { it.page == row.page && it.top - row.top < 18f }
        val below =
            under
                ?.takeIf { r -> r.words.none { figure(it) != null } }
                ?.let { columns(it) }
                ?.filter { b -> here.none { it.kind == b.kind } }
                .orEmpty()
        val columns = here + below
        val end = columns.maxOf { it.right }
        val inside = Row(row.page, row.words.filter { it.left < end })
        if (!mostlyHeadings(inside) || inside.words.any { figure(it) != null }) return null
        val dated =
            listOf(i, i + 1, i - 1)
                .mapNotNull { rows.getOrNull(it) }
                .filter { it.page == row.page && abs(it.top - row.top) < 30f }
                .firstNotNullOfOrNull { r -> r.words.firstOrNull { letters(it) in dateWords } }
        val kinds = columns.map { it.kind }.toSet()
        val whole = (Kind.OUT in kinds && Kind.IN in kinds) || Kind.AMOUNT in kinds
        if (kinds == setOf(Kind.BALANCE)) return null
        if ((dated == null || !whole) && Kind.BALANCE !in kinds || dated == null && !whole) return null
        val name = row.words.firstOrNull { letters(it) in nameWords && (dated == null || it.left > dated.left + 10f) }
        return Table(columns, dated?.let { startOf(it, rows, row) }, name?.left, null)
    }

    /** Where a heading starts that [word] is the end of: the dates of "Transaction date" stand under its first word. */
    private fun startOf(word: Word, rows: List<Row>, near: Row): Float {
        val words = rows.first { r -> r.page == near.page && r.words.any { it === word } }.words
        var i = words.indexOfFirst { it === word }
        while (i > 0 && words[i].left - words[i - 1].right < 7f && letters(words[i - 1]) in dateLeads) i--
        return words[i].left
    }

    private val dateLeads =
        "transaction trans posting post posted value process processed payment effective".split(' ').toSet()

    // What some rows say

    private val pageNumber = Regex("(?:page )?\\d+ (?:of|/) \\d+|page \\d+", RegexOption.IGNORE_CASE)
    private val balanceLine =
        Regex(
            "\\b(balance (brought|carried|b/?f|c/?f)|(brought|carried) (forward|fwd)|(opening|closing|start|end|" +
                "starting|ending|previous|final|new) balance|balance (at|on|from|as at))\\b"
        )
    private val startBalance =
        Regex(
            "\\b((opening|start|starting|previous|beginning) balance|balance (brought forward|from (your )?(last|previous)))\\b"
        )
    private val endBalance = Regex("\\b((closing|end|ending|new|final) balance|balance carried forward)\\b")
    private val totalLine = Regex("^\\W*(sub)?totals?\\b|\\btotal (payments|money|debits|credits|withdrawals|deposits)")
    private val notDone = Regex("\\b(reverted|pending|declined|upcoming)\\b")
    private val cancelled = Regex("\\b(cancell?ed|declined|failed|reverted)$")
    private val outTitle =
        Regex(
            "\\b(withdrawals?|withdrawn|debits?|purchases?|checks|cheques|fees|charges|subtractions|outgoings?|(payments?|money|paid) out)\\b"
        )
    private val inTitle =
        Regex(
            "\\b(deposits?|credits?|additions|payments? received|(payments?|money|paid) in|interest (paid|earned))\\b"
        )

    // The reading

    fun read(
        pages: List<List<Word>>,
        today: LocalDate = LocalDate.now(),
        monthFirst: Boolean = false,
        learned: Map<String, String> = emptyMap(),
    ): Statement {
        val rows = pages.flatMapIndexed { n, words -> rows(n, words) }
        val turnedDates = monthFirst(rows) ?: monthFirst
        val beside = ArrayList<Total>()
        val last = lastDay(rows, today, turnedDates)
        val laid = Laid()
        var printed = entries(rows, last, turnedDates, beside, laid)
        if (laid.above > laid.below) {
            laid.wordsFollow = true
            beside.clear()
            printed = entries(rows, last, turnedDates, beside, laid)
        }
        if (printed.all { it.start }) return Statement(emptyList())
        val guessed = printed.any { !it.start && it.out == null }
        val turned = settle(printed, rows)
        val items = if (turned) printed else printed.dropLast(printed.size - inTable(printed))
        val moves = items.filter { !it.start }
        if (moves.isEmpty()) return Statement(emptyList())
        val opening = beside.firstOrNull { startBalance.containsMatchIn(it.words) }?.pence
        val closing = beside.lastOrNull { endBalance.containsMatchIn(it.words) }?.pence
        val order = (if (turned) items.reversed() else items).toMutableList()
        if (opening != null && !order.first().start) order.add(0, balance(order.first().day, opening))
        val agreed = prove(order)
        val whole = printed.none { it.lost } && breaks(order) == 0
        val txns = moves.map {
            val words = tidy(it.text)
            Txn("", it.day.toString(), it.signed, words, Cats.guess(words, it.signed, learned), "csv")
        }
        val totals =
            totalsAgree(moves, beside, guessed) ||
                (opening != null && closing != null && abs(closing - opening) == abs(moves.sumOf { it.signed }))
        val proved = if (totals) moves.size else agreed
        // With no opening balance there is nothing to check the first one against but its own column or sign.
        val first = order.first().let { !it.start && it.balance != null && it.plain }
        val all = agreed == moves.size || (first && agreed >= 2 && agreed == moves.size - 1)
        return Statement(txns.sortedBy { it.day }, proved, totals || (whole && all))
    }

    /** How a statement is laid out: how many movements have their sum on their first line, and on a later one. */
    private class Laid {
        var above = 0
        var below = 0
        /** The lines without a sum belong to the movement above them. */
        var wordsFollow = false
    }

    /** The movements in the tables, in the order they are printed. Figures outside the tables go in [beside]. */
    private fun entries(
        rows: List<Row>,
        last: LocalDate,
        monthFirst: Boolean,
        beside: MutableList<Total>,
        laid: Laid,
    ): List<Entry> {
        val out = ArrayList<Entry>()
        var table: Table? = null
        var day: LocalDate? = null
        var title = ""
        // The last row that was part of a table.
        var before: Row? = null
        val waiting = StringBuilder()
        for ((i, row) in rows.withIndex()) {
            val named = headings(rows, i)
            if (named != null) {
                named.out = direction(title)
                // A list of what never went through ("Reverted", "Pending") isn't money that moved.
                table = named.takeUnless { notDone.containsMatchIn(title) }
                title = ""
                before = row
                waiting.clear()
                continue
            }
            val t = table
            // What is printed beside the table isn't part of it.
            val inside =
                if (t == null) emptyList()
                else row.words.filter { it.left < t.end + 8f && it.right > (t.dates ?: 0f) - 6f }
            val placed =
                if (t == null) emptyList()
                else inside.mapNotNull { w -> figure(w)?.let { f -> column(t.columns, w)?.let { f to it } } }
            beside += totals(row, placed.map { it.first.word })
            if (t == null || inside.isEmpty()) {
                title = row.low
                continue
            }
            val dates = t.dates == null || inside.first().left < (t.words?.minus(4f) ?: (t.dates + 40f))
            val printed = if (dates) date(inside.map { it.text }, 0, monthFirst) else null
            if (printed != null) {
                day(printed, last)?.let { day = it }
                waiting.clear()
            }
            val rest = inside.drop(printed?.words ?: 0).filter { w -> placed.none { it.first.word === w } }
            // A line as full of words as this is a sentence, whatever sums are in it.
            if (rest.size > 14) continue
            val text = rest.joinToString(" ") { it.text }
            val low = text.lowercase(Locale.UK)
            val gap = if (before != null && before.page == row.page) row.top - before.bottom else 0f
            val apart = gap > 5 * row.high
            val close = before?.page == row.page && gap < 0.8f * row.high
            if (!apart) before = row
            val balance = placed.lastOrNull { it.second == Kind.BALANCE }?.first?.signed
            val moved = placed.filter { it.second != Kind.BALANCE }
            if (printed != null && !balanceLine.containsMatchIn(low)) {
                if (moved.isNotEmpty()) laid.above++ else if (balance == null && text.isNotBlank()) laid.below++
            }
            when {
                balanceLine.containsMatchIn(low) -> {
                    val b = balance ?: placed.lastOrNull()?.first?.signed
                    if (b != null) out += balance(day ?: last, b)
                    waiting.clear()
                }
                totalLine.containsMatchIn(low) -> beside += totals(row, emptyList())
                cancelled.containsMatchIn(low) -> waiting.clear()
                moved.isEmpty() -> {
                    if (balance != null)
                        out.lastOrNull()?.let { e ->
                            if (e.balance == null) e.balance = balance
                            else if (e.balance != balance) out += balance(e.day, balance).also { it.lost = true }
                        }
                    else if (text.isNotBlank() && !pageNumber.matches(text.trim())) {
                        val above =
                            out.lastOrNull()?.takeIf { laid.wordsFollow && printed == null && !it.start && close }
                        if (above != null) above.text += " $text" else waiting.append(' ').append(text)
                        title = row.low
                        if (printed == null && rest.size < 6) direction(low)?.let { t.out = it }
                    }
                }
                else -> {
                    val at = day ?: continue
                    for ((f, kind) in moved.filter { it.first.pence > 0 }) {
                        val way =
                            when {
                                kind == Kind.OUT -> true
                                kind == Kind.IN || f.credit || f.plus -> false
                                f.minus -> true
                                else -> t.out
                            }
                        val words = (waiting.toString() + " " + text).trim()
                        val entry = Entry(at, words, f.pence, way, f.minus && kind == Kind.AMOUNT)
                        entry.apart = apart
                        out += entry
                    }
                    waiting.clear()
                    if (balance != null) out.lastOrNull()?.balance = balance
                }
            }
        }
        return out
    }

    /** A figure printed outside the tables, and the words before it. */
    private class Total(val pence: Long, val words: String) {
        /** Whether it is of money that went out (true) or came in (false). */
        val out = direction(words)
    }

    private fun totals(row: Row, placed: List<Word>): List<Total> {
        val out = ArrayList<Total>()
        val words = StringBuilder()
        for (w in row.words) {
            val f = figure(w)
            if (f == null) words.append(' ').append(w.text)
            else {
                if (placed.none { it === w }) out += Total(f.signed, words.toString().lowercase(Locale.UK))
                words.clear()
            }
        }
        return out
    }

    /** How many of [items] are in the table: figures well below it, after its last balance, are small print. */
    private fun inTable(items: List<Entry>): Int {
        val last = items.indexOfLast { it.balance != null }
        if (last < 0) return items.size
        val stray = (last + 1 until items.size).firstOrNull { items[it].apart }
        return stray ?: items.size
    }

    private fun balance(day: LocalDate, pence: Long) =
        Entry(day, "", 0, null, false).also {
            it.start = true
            it.balance = pence
        }

    private fun direction(title: String): Boolean? {
        val outgoing = outTitle.containsMatchIn(title)
        val incoming = inTitle.containsMatchIn(title)
        return if (outgoing == incoming) null else outgoing
    }

    /** Which column a figure stands in: the one it is nearest to, or none when it is too far from them all. */
    private fun column(columns: List<Column>, w: Word): Kind? {
        fun gap(c: Column) = max(0f, max(c.left - w.right, w.left - c.right))
        return columns
            .filter { gap(it) < max(45f, w.right - w.left) }
            .minByOrNull { c ->
                gap(c) * 4 + min(abs(c.right - w.right), abs(c.left + c.right - w.left - w.right) / 2)
            }
            ?.kind
    }

    // The proof

    /**
     * Settles which way the money went where the statement doesn't say outright, by what the balances agree with. True
     * when the statement is printed newest first.
     */
    private fun settle(items: List<Entry>, rows: List<Row>): Boolean {
        val unknown = items.filter { !it.start && it.out == null }
        val minus = items.filter { it.minus }
        if (unknown.isNotEmpty()) {
            val card = rows.any { r -> cardWords.any { it in r.low } }
            val credits = items.any { !it.start && it.out == false }
            // On a card's statement what was spent is plain, and what was paid off has a minus or a CR.
            val outgoing = credits || card || minus.isEmpty()
            unknown.forEach { it.out = outgoing }
            if (outgoing && minus.isNotEmpty()) minus.forEach { it.out = false }
            if (best(items) == 0 && items.any { it.balance != null }) {
                val before = items.map { it.out }
                unknown.forEach { it.out = !outgoing }
                if (minus.isNotEmpty()) minus.forEach { it.out = outgoing }
                if (best(items) == 0) items.zip(before).forEach { (e, o) -> e.out = o }
            }
        }
        val turned = prove(items.reversed()) > prove(items)
        mend(if (turned) items.reversed() else items)
        return turned
    }

    private val cardWords = listOf("credit limit", "minimum payment", "available credit")

    private fun best(items: List<Entry>) = max(prove(items), prove(items.reversed()))

    /** How many movements the balances agree with, in this order. */
    private fun prove(items: List<Entry>): Int {
        var proved = 0
        steps(items) { from, step, to -> if (from + step.sumOf { it.signed } == to) proved += step.size }
        return proved
    }

    /** How many balances don't follow from the one before. */
    private fun breaks(items: List<Entry>): Int {
        var off = 0
        steps(items) { from, step, to -> if (from + step.sumOf { it.signed } != to) off++ }
        return off
    }

    /** Goes through the movements between each balance and the next. */
    private fun steps(items: List<Entry>, each: (from: Long, step: List<Entry>, to: Long) -> Unit) {
        var from: Long? = null
        val step = ArrayList<Entry>()
        for (e in items) {
            if (!e.start) step += e
            val b = e.balance ?: continue
            if (from != null && step.isNotEmpty()) each(from, step.toList(), b)
            from = b
            step.clear()
        }
    }

    /** Where one movement turned round makes a step agree, it is turned: its figure stood nearer the wrong heading. */
    private fun mend(items: List<Entry>) =
        steps(items) { from, step, to ->
            val off = to - from - step.sumOf { it.signed }
            if (off != 0L) step.singleOrNull { it.signed * -2 == off }?.let { it.out = it.out == false }
        }

    /**
     * Whether what went out and what came in are both printed on the statement as totals. When the way the money went
     * was [guessed], the words by a total have to bear it out.
     */
    private fun totalsAgree(moves: List<Entry>, beside: List<Total>, guessed: Boolean): Boolean {
        if (moves.size < 3) return false
        val found =
            listOf(true, false).map { way ->
                val sum = moves.filter { (it.signed < 0) == way }.sumOf { it.pence }
                val same = beside.filter { abs(it.pence) == sum && it.out != !way }
                (sum == 0L || same.isNotEmpty()) to same.any { it.out == way }
            }
        return found.all { it.first } && (!guessed || found.any { it.second })
    }

    private val codes =
        setOf("dd", "so", "vis", "bp", "cr", "dr", "atm", "tfr", "obp", "deb", "fpo", "fpi", "bgc", "cpt", "pay", ")))")

    private fun tidy(text: String): String {
        var words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        while (words.size > 1 && words.first().lowercase(Locale.UK) in codes) words = words.drop(1)
        return words.joinToString(" ").take(80).ifBlank { "Payment" }
    }
}
