// v2026.12.30
package art.kquinn.kuemoney

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * PayPal and Curve, which pay from the person's own bank or card. One payment is told of twice: by them, with the shop,
 * and by the bank, often with their name alone. It is kept once, as the bank's, with the shop's name.
 */
object Passing {
    /** How a bank writes that a payment went through one of them. */
    private val marks =
        mapOf(
            "PayPal" to Regex("(?<!\\p{L})pay\\s?pal(?!\\p{L})", RegexOption.IGNORE_CASE),
            "Curve" to Regex("(?<!\\p{L})(?:crv\\s?\\*|curve(?!\\p{L}))", RegexOption.IGNORE_CASE),
        )

    val names: Set<String>
        get() = marks.keys

    /** Money moved between the person's bank and PayPal, with nothing bought. */
    const val MOVED = "Moved to or from PayPal"

    private val before =
        Regex("(?<!\\p{L})(?:CRV|SQ|SumUp|i?ZETTLE_?|PAYPAL|SP|IZ)\\s?\\*+\\s?", RegexOption.IGNORE_CASE)

    /** A bank's words without what cards and tills put before a shop's name ("CRV*TESCO"). */
    fun without(text: String): String = text.replace(before, "")

    /** Which of the two an entry is from. */
    fun wallet(t: Txn): String? = marks.keys.firstOrNull { t.account.startsWith(it, ignoreCase = true) }

    /** Which of the two a bank's entry says the money went through. */
    private fun through(t: Txn): String? =
        if (wallet(t) != null) null
        else marks.entries.firstOrNull { (_, mark) -> mark.containsMatchIn(t.text) || mark.containsMatchIn(t.raw) }?.key

    /** Whether a bank's words name nobody but the wallet: "PAYPAL PAYMENT". */
    private fun nameless(text: String): Boolean {
        val left = Cats.shop(marks.values.fold(without(text)) { t, mark -> t.replace(mark, " ") })
        return left.split(' ').all { it.isEmpty() || it in empty }
    }

    private val empty = setOf("payment", "payments", "europe", "sarl", "et", "cie", "sca", "pte", "ref", "to", "from")

    /**
     * How far apart a wallet's entry and a bank's are, in days, or null when they can't be one payment. A bank can take
     * a Direct Debit for PayPal some days after the payment itself.
     */
    fun apart(a: Txn, b: Txn): Int? {
        val (w, bank) = if (wallet(a) != null) a to b else b to a
        val name = wallet(w) ?: return null
        if (bank.via.isNotEmpty() || through(bank) != name) return null
        if (bank.pence != (if (w.text == MOVED) -w.pence else w.pence)) return null
        val days = late(w, bank) ?: return null
        return 2 * days + if (alike(w.text, bank.text)) 0 else 1
    }

    private fun late(w: Txn, bank: Txn): Int? = runCatching {
        ChronoUnit.DAYS.between(LocalDate.parse(w.day), LocalDate.parse(bank.day))
    }
        .getOrNull()
        ?.takeIf { it in -1L..7L }
        ?.let { abs(it).toInt() }

    /** How many days a wallet's entry is from the one put with [bank]'s before, or null when it isn't that one. */
    fun known(w: Txn, bank: Txn): Int? {
        val told = bank.via.split('|', limit = 3)
        if (told.size < 3 || told[0] != wallet(w) || abs(bank.pence) != abs(w.pence)) return null
        val same = told[2] in setOf(w.text, "Payment") || alike(told[2], w.text) || alike(bank.text, w.text)
        return daysApart(told[1], w.day)?.toInt()?.takeIf { same && it <= 1 }
    }

    /** The one entry for a payment told of by both. */
    private fun join(w: Txn, bank: Txn): Txn {
        val named = w.text != "Payment" && w.text != MOVED
        val category =
            when {
                w.text == MOVED -> "Transfers"
                bank.category in setOf("", "Other") || (nameless(bank.text) && w.category != "Other") -> w.category
                else -> bank.category
            }
        return bank.copy(
            text = if (named) w.text else bank.text,
            raw = if (bank.source == "csv") bank.text else bank.raw,
            category = category,
            via = listOf(wallet(w), w.day, w.text).joinToString("|"),
        )
    }

    /** The entries with each payment that a wallet and a bank both told of kept once, the nearest days first. */
    fun settle(list: List<Txn>): List<Txn> {
        val wallets = list.withIndex().filter { wallet(it.value) != null && it.value.source != "typed" }
        if (wallets.isEmpty()) return list
        val banks = list.withIndex().filter { it.value.via.isEmpty() && through(it.value) != null }
        val sums = banks.groupBy { abs(it.value.pence) }
        val pairs =
            wallets
                .flatMap { (i, w) ->
                    sums[abs(w.pence)].orEmpty().mapNotNull { (j, b) -> apart(w, b)?.let { Triple(it, i, j) } }
                }
                .sortedBy { it.first }
        val gone = HashSet<Int>()
        val joined = HashMap<Int, Txn>()
        for ((_, i, j) in pairs) if (i !in gone && j !in joined) {
            gone += i
            joined[j] = join(list[i], list[j])
        }
        return if (gone.isEmpty()) list else list.mapIndexedNotNull { i, t -> if (i in gone) null else joined[i] ?: t }
    }
}

/** The files PayPal and Curve give of their payments, which aren't laid out as a bank's are. */
object WalletFiles {
    /** What is in a file of theirs, oldest first; null when it is another's. [money]: the currency kept. */
    fun read(
        rows: List<List<String>>,
        money: String,
        learned: Map<String, String>,
        day: (String) -> String?,
    ): List<Txn>? {
        val head = rows.take(15).indexOfFirst { it.size > 5 }
        if (head < 0) return null
        val names = rows[head].map { it.lowercase().trim() }
        val below = rows.drop(head + 1)
        val found =
            when {
                names.any { it.startsWith("txn amount") } && names.any { it.contains("funding card") } ->
                    curve(names, below, money, day)
                isPayPal(names, below, day) -> paypal(names, below, money, day)
                else -> return null
            }
        return found
            .map { if (it.text == Passing.MOVED) it else it.copy(category = Cats.guess(it.text, it.pence, learned)) }
            .sortedBy { it.day }
    }

    // Curve

    private val curveNot = Regex("declin|refunded|fail|cancel|revers|abgelehnt|erstattet|refus|rembours")

    /** Curve's writes what was spent as plus and what came back as minus, with the time in UTC. */
    private fun curve(
        names: List<String>,
        rows: List<List<String>>,
        money: String,
        day: (String) -> String?,
    ): List<Txn> {
        fun column(vararg starts: String) = names.indexOfFirst { n -> starts.any { n.startsWith(it) } }
        val date = column("date", "created date")
        val time = column("time")
        val shop = column("merchant")
        val sum = column("txn amount")
        val currency = column("txn currency")
        val type = column("type")
        val notes = column("notes")
        return rows.mapNotNull { r ->
            fun cell(i: Int) = r.getOrNull(i).orEmpty()
            // What Curve's own points paid for, or earned, isn't the person's money.
            if (cell(currency).uppercase() != money || curveNot.containsMatchIn(cell(type).lowercase()))
                return@mapNotNull null
            val pence = Read.money(cell(sum))?.takeIf { it != 0L } ?: return@mapNotNull null
            val on = here(cell(date), cell(time)) ?: day(cell(date).substringBefore(' ')) ?: return@mapNotNull null
            Txn(
                "",
                on,
                -pence,
                cell(shop).ifBlank { "Payment" }.take(80),
                "Other",
                "csv",
                "Curve",
                cell(notes).take(200),
            )
        }
    }

    /** A day and time in UTC as the day it was here. */
    private fun here(date: String, time: String): String? =
        Regex("^(\\d{4}-\\d{2}-\\d{2})[ T]?(\\d{2}:\\d{2}(?::\\d{2})?)?").find(date.trim())?.let { m ->
            val clock =
                m.groupValues[2]
                    .ifEmpty { time.trim() }
                    .ifEmpty {
                        return m.groupValues[1]
                    }
            runCatching {
                LocalDateTime.parse(m.groupValues[1] + "T" + clock)
                    .atOffset(ZoneOffset.UTC)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            }
                .getOrNull()
        }

    // PayPal

    private val clock = Regex("^\\d{1,2}:\\d{2}(?::\\d{2})?(?: ?[AP]M)?$")
    private val zone = Regex("^(?:[A-Z]{2,5}|(?:GMT|UTC)?[+-]\\d{1,2}(?::?\\d{2})?|[A-Z]\\w+/\\w+)$")
    private val currencyCode = Regex("^[A-Z]{3}$")

    /** PayPal's first columns are the same in every language: date, time, zone, name, type, status, currency, sum. */
    private fun isPayPal(names: List<String>, rows: List<List<String>>, day: (String) -> String?): Boolean {
        val first = rows.take(5)
        return names.size >= 8 &&
            "type" !in names[2] &&
            first.isNotEmpty() &&
            first.all { r ->
                r.size >= 8 &&
                    clock.matches(r[1]) &&
                    zone.matches(r[2]) &&
                    currencyCode.matches(r[6]) &&
                    day(r[0]) != null &&
                    Read.money(r[7]) != null
            }
    }

    /** Sums only put aside until a shop takes them. */
    private val aside = Regex("authori[sz]ation|autoris|autoriz|\\bhold\\b|einbehalt")

    private val notDone =
        Regex(
            "pending|denied|declin|cancel|expired|fail|void|placed|removed|\\bheld\\b|unclaimed|returned|" +
                "ausstehend|offen|storniert|abgelehnt|abgebrochen|en attente|annul|refus|pendiente|rechazad|" +
                "sospeso|rifiutat|behandeling|geweigerd"
        )

    private val ownMove =
        Regex("deposit to pp|card deposit|withdrawal|transfer to bank|bank transfer|funds payable|funds receivable")
    private val turning = Regex("currency|währung|devise|divisa|valuta|moneda|moeda")

    private class Row(
        /** Its place in time, in seconds; only the difference between two of them is used. */
        val at: Long,
        val day: String,
        val name: String,
        val type: String,
        val done: Boolean,
        val home: Boolean,
        val pence: Long,
        val item: String,
    )

    /**
     * PayPal's lists beside each payment the lines that fund it, turn it into another currency or hold it. Those of one
     * payment have its day and time, to a second or two. A payment in another currency is kept at what it cost in
     * [money].
     */
    private fun paypal(
        names: List<String>,
        rows: List<List<String>>,
        money: String,
        day: (String) -> String?,
    ): List<Txn> {
        fun column(name: String, usual: Int = -1) = names.indexOf(name).takeIf { it >= 0 } ?: usual
        val net = listOf("net", "total", "netto").firstNotNullOfOrNull { n -> column(n).takeIf { it >= 0 } }
        val title = column("item title")
        val impact = column("balance impact")
        val found = ArrayList<Row>()
        for (r in rows) {
            fun cell(i: Int) = r.getOrNull(i).orEmpty()
            val type = cell(column("type", 4)).lowercase()
            if (cell(impact).equals("memo", ignoreCase = true) || aside.containsMatchIn(type)) continue
            val on = day(cell(0)) ?: continue
            val pence = Read.money(cell(net ?: 7)) ?: Read.money(cell(7)) ?: continue
            if (pence == 0L) continue
            val done = !notDone.containsMatchIn(cell(column("status", 5)).lowercase())
            val home = cell(column("currency", 6)) == money
            val own = turning.containsMatchIn(type) || ownMove.containsMatchIn(type) && "payment" !in type
            val name =
                if (own) "" else cell(3).ifEmpty { if ("payment" in type) cell(title).ifEmpty { "Payment" } else "" }
            found += Row(seconds(on, cell(1)), on, name, type, done, home, pence, cell(title))
        }
        val moments = ArrayList<MutableList<Row>>()
        for (row in found.sortedBy { it.at }) {
            val last = moments.lastOrNull()
            if (last != null && row.at - last.last().at <= 2) last += row else moments += mutableListOf(row)
        }
        return moments.flatMap { moment(it) }
    }

    private fun seconds(day: String, time: String): Long {
        val parts = time.substringBefore(' ').split(':').map { it.filter(Char::isDigit).toLong() }
        val late = if (time.endsWith("PM") && parts[0] < 12) 12 else 0
        return ((LocalDate.parse(day).toEpochDay() * 24 + parts[0] + late) * 60 + parts[1]) * 60 +
            (parts.getOrNull(2) ?: 0)
    }

    /** What happened at one moment: the payments, and what moved between PayPal and the bank besides them. */
    private fun moment(rows: List<Row>): List<Txn> {
        val (beside, paid) = rows.partition { it.name.isEmpty() }
        val turned = beside.filter { it.home && turning.containsMatchIn(it.type) }.toMutableList()
        val moved = beside.filter { it.home && !turning.containsMatchIn(it.type) }.sumOf { it.pence }
        val out = ArrayList<Txn>()
        for (p in paid.filter { it.done }) {
            val cost = if (p.home) null else turned.firstOrNull { (it.pence < 0) == (p.pence < 0) }
            if (cost != null) turned -= cost
            val pence =
                when {
                    p.home -> p.pence
                    cost != null -> cost.pence
                    paid.size == 1 && moved != 0L && (moved > 0) == (p.pence < 0) -> -moved
                    else -> continue
                }
            out += Txn("", p.day, pence, p.name.take(80), "Other", "csv", "PayPal", p.item.take(200))
        }
        if (moved != 0L && moved != -out.sumOf { it.pence } && paid.all { it.done })
            out += Txn("", rows.first().day, moved, Passing.MOVED, "Transfers", "csv", "PayPal")
        return out
    }
}
