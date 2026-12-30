// v2026.12.30.2
package art.kquinn.kuemoney

import java.math.RoundingMode
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatterBuilder
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

// Every field has a default, so Gson builds each one with its defaults first and an older saved copy missing a newer
// field still reads back whole.

/** Money in as an older copy kept it, read only to move it into budget lines. */
data class Income(
    val id: String = "",
    val name: String = "",
    val pence: Long = 0,
    val every: String = "month",
    val next: String = "",
)

/** A monthly allowance as an older copy kept it, read only to move it into budget lines. */
data class Allowance(val category: String = "", val pence: Long = 0)

/**
 * One money movement. [pence]: below nought is money out, above is money in. [source]: "csv" (a bank file), "notice" (a
 * bank app's notification), "typed". [account]: which bank or app it came from, in words.
 */
data class Txn(
    val id: String = "",
    val day: String = "",
    val pence: Long = 0,
    val text: String = "",
    val category: String = "",
    val source: String = "typed",
    val account: String = "",
    /** For one from a notification: the notification's own words, to see why it was read as it was. */
    val raw: String = "",
    /** When its notification came (ms), and the app it came from: what tells one payment told twice from two. */
    val at: Long = 0,
    val app: String = "",
    /** When PayPal or Curve told of the same payment: which of them, the day and the name they gave it. */
    val via: String = "",
)

/** A credit score as one agency gave it on a day. */
data class Score(val id: String = "", val agency: String = "Experian", val score: Int = 0, val day: String = "")

/** A credit card or loan: what is owed, the limit, the yearly rate (APR %), the minimum a month, any 0% deal's end. */
data class Debt(
    val id: String = "",
    val name: String = "",
    val kind: String = "Credit card",
    val balance: Long = 0,
    val limit: Long = 0,
    val apr: Double = 0.0,
    val minimum: Long = 0,
    val promoEnds: String = "",
    /** The day [balance] was last set (typed, or from the card's alert). */
    val balanceDay: String = "",
    /** This month's bill from the card's Direct Debit alert, and the day it is taken. */
    val bill: Long = 0,
    val billDue: String = "",
)

data class PricePoint(val day: String = "", val pence: Long = 0)

/** Something to buy, watched for a lower price. [target]: tell me at or below this (0 = any drop). */
data class Watch(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val target: Long = 0,
    val prices: List<PricePoint> = emptyList(),
    val lastTried: String = "",
    val problem: String = "",
)

/**
 * A money notice that waits for the person: from an app not chosen yet, to use it or ignore it, or ([wording] filled
 * in) one from a bank that didn't say plainly which way the money went, or ([other] filled in) one that told the sum
 * only in another country's money.
 */
data class Waiting(
    val pkg: String = "",
    val app: String = "",
    val day: String = "",
    val pence: Long = 0,
    val text: String = "",
    val key: String = "",
    val raw: String = "",
    val at: Long = 0,
    val wording: String = "",
    val other: String = "",
)

/** A charge that repeats and isn't in Payments yet. [rose]: how much the latest went up on the one before. */
data class Suggestion(
    val key: String,
    val name: String,
    val pence: Long,
    val every: String,
    val last: String,
    val next: String,
    val count: Int,
    val rose: Long = 0,
)

/** One way to save, with roughly how much a month when it can be put as a sum. */
data class Tip(val key: String, val title: String, val detail: String, val monthly: Long = 0)

/** Categories, and the shop words that put spending in each. */
object Cats {
    val all =
        listOf(
            "Groceries",
            "Eating out",
            "Transport",
            "Bills",
            "Subscriptions",
            "Shopping",
            "Entertainment",
            "Health",
            "Home",
            "Family",
            "Cash",
            "Fees and interest",
            "Transfers",
            "Income",
            "Other",
        )

    // First match wins, so the narrower words (Prime Video) come before the wider (Amazon).
    private val rules: List<Pair<String, List<String>>> =
        listOf(
            "Transfers" to
                listOf(
                    "transfer",
                    " trf ",
                    "standing order to",
                    "to savings",
                    "from savings",
                    " pot ",
                    " isa ",
                    "current account",
                    "savings account",
                    "own account",
                ),
            "Fees and interest" to
                listOf(
                    "overdraft",
                    "interest charged",
                    "late fee",
                    "late payment fee",
                    "annual fee",
                    "account fee",
                    "cash fee",
                    "non-sterling",
                    "foreign fee",
                ),
            "Subscriptions" to
                listOf(
                    "netflix",
                    "spotify",
                    "disney",
                    "prime video",
                    "amazon prime",
                    "apple.com",
                    "itunes",
                    "google one",
                    "google storage",
                    "youtube",
                    "now tv",
                    "nowtv",
                    "paramount",
                    "britbox",
                    "audible",
                    "kindle unlimited",
                    "patreon",
                    "xbox",
                    "playstation",
                    "nintendo",
                    "icloud",
                    "microsoft 365",
                    "adobe",
                    "dropbox",
                    "chatgpt",
                    "openai",
                    "anthropic",
                    "claude.ai",
                    "duolingo",
                    "deezer",
                    "tidal",
                    "apple music",
                    "dazn",
                    "tv licen",
                    " gym ",
                    "puregym",
                    "the gym group",
                ),
            "Groceries" to
                listOf(
                    "tesco",
                    "sainsbury",
                    "asda",
                    "aldi",
                    "lidl",
                    "morrisons",
                    "waitrose",
                    "co-op",
                    " coop ",
                    "iceland",
                    "ocado",
                    "m&s food",
                    "marks & spencer food",
                    "farmfoods",
                    " spar ",
                    "londis",
                    "budgens",
                    "costcutter",
                    "one stop",
                    " nisa ",
                ),
            "Eating out" to
                listOf(
                    "mcdonald",
                    "kfc",
                    "burger king",
                    "nando",
                    "greggs",
                    "costa",
                    "starbucks",
                    "caffe nero",
                    " pret",
                    "subway",
                    "deliveroo",
                    "just eat",
                    "justeat",
                    "uber eats",
                    "ubereats",
                    "domino",
                    "pizza",
                    "wagamama",
                    " pub ",
                    "restaurant",
                    "cafe",
                    "café",
                    "takeaway",
                    "chippy",
                    "wetherspoon",
                    "toby carvery",
                    "five guys",
                    "taco bell",
                    " leon ",
                ),
            "Transport" to
                listOf(
                    "tfl",
                    "trainline",
                    "lner",
                    "avanti",
                    "gwr",
                    "northern",
                    "scotrail",
                    "national rail",
                    "uber",
                    "bolt",
                    "taxi",
                    "shell",
                    "esso",
                    "texaco",
                    " bp ",
                    " jet ",
                    "gulf",
                    "petrol",
                    "fuel",
                    "parking",
                    "ringgo",
                    "paybyphone",
                    "justpark",
                    "dvla",
                    "stagecoach",
                    "arriva",
                    "first bus",
                    "national express",
                    "megabus",
                    "easyjet",
                    "ryanair",
                    "jet2",
                    "british airways",
                ),
            "Bills" to
                listOf(
                    "british gas",
                    "octopus energy",
                    "edf",
                    "e.on",
                    "eon next",
                    "ovo energy",
                    "scottish power",
                    "so energy",
                    " water",
                    "council tax",
                    "bt group",
                    " bt ",
                    " sky ",
                    "virgin media",
                    "vodafone",
                    " ee ",
                    "ee limited",
                    " o2 ",
                    "three.co",
                    "giffgaff",
                    "tesco mobile",
                    "plusnet",
                    "talktalk",
                    "insurance",
                    "aviva",
                    "admiral",
                    "direct line",
                    " rent",
                    "mortgage",
                ),
            "Shopping" to
                listOf(
                    "amazon",
                    "amzn",
                    "ebay",
                    "argos",
                    "primark",
                    " next ",
                    "john lewis",
                    "currys",
                    "boots",
                    "superdrug",
                    "tk maxx",
                    "h&m",
                    "zara",
                    "asos",
                    "shein",
                    "temu",
                    " very ",
                    "matalan",
                    "b&m",
                    "home bargains",
                    "poundland",
                    "the range",
                    "wilko",
                    "ikea",
                    "dunelm",
                    "screwfix",
                    "toolstation",
                    "b&q",
                    "wickes",
                    "homebase",
                    "apple store",
                    "smyths",
                ),
            "Entertainment" to
                listOf(
                    "cinema",
                    "odeon",
                    "cineworld",
                    " vue ",
                    "ticketmaster",
                    "steam",
                    "bet365",
                    "sky bet",
                    "william hill",
                    "paddy power",
                    "lottery",
                    "theatre",
                ),
            "Health" to
                listOf(
                    "pharmacy",
                    "chemist",
                    "dentist",
                    "optician",
                    "specsavers",
                    "vision express",
                    "lloydspharmacy",
                    "nhs",
                ),
            "Cash" to listOf(" atm", "cash withdrawal", "cashpoint", "link atm"),
        )

    /** The part of a bank's words that names the shop: lower case, no card numbers, dates or bank padding. */
    fun shop(text: String): String {
        var t = " " + Passing.without(text).lowercase(Locale.UK) + " "
        for (pad in
            listOf(
                "card payment to",
                "card payment",
                "contactless payment",
                "contactless",
                "direct debit to",
                "direct debit",
                "debit card",
                "visa purchase",
                "purchase",
                "pos ",
                "online payment",
                "payment to",
                "faster payment",
                "bill payment",
                " dd ",
                " so ",
                " bp ",
                " vis ",
                " cpt ",
                " deb ",
                " fpo ",
                " fpi ",
            )) t = t.replace(pad, " ")
        t =
            t.replace(Regex("on \\d{1,2} [a-z]{3}"), " ")
                .replace(Regex("[0-9]+"), " ")
                .replace(Regex("[^\\p{L}&+' ]"), " ")
                .replace(Regex("\\b(gbp|ltd|limited|plc|uk|gb|london|www|com|co|the|rate)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        return t.split(' ').filter { it.length > 1 || it == "&" }.take(3).joinToString(" ")
    }

    /** The category for a money movement: the person's own choice for that shop first, then the shop words. */
    fun guess(text: String, pence: Long, learned: Map<String, String> = emptyMap()): String {
        learned[shop(text)]?.let {
            return it
        }
        val t = " " + text.lowercase(Locale.UK) + " "
        if (pence > 0) {
            return if (rules.first().second.any { t.contains(it) }) "Transfers" else "Income"
        }
        for ((cat, words) in rules) if (words.any { t.contains(it) }) return cat
        return "Other"
    }
}

/** Money and dates as banks write them. */
object Read {
    private val gaps = Regex("[\\s\\x{00A0}\\x{202F}']")
    private const val MARK = "(?:[£€$₹]|GBP|EUR|USD|CAD|AUD|NZD|ZAR|INR|SGD|CHF|DKK|SEK|NOK|PLN|Rs\\.?|kr\\.?|zł|R)"
    // Before the sum or after it; the R of "CR" and "DR" isn't South Africa's money.
    private val marks = Regex("(?<=^[-+(]{0,2})$MARK|(?<![A-Z])$MARK(?=(?:CR|DR|OD|[-+)])*$)", RegexOption.IGNORE_CASE)
    private val number = Regex("\\d{1,3}(?:[.,]\\d{3})*(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?|[.,]\\d{1,2}")

    /** "1,234.56", "1.234,56", "1 234,56" or "12" as pence; null when it isn't written as money is. */
    fun amount(text: String): Long? {
        val t = text.replace(gaps, "")
        if (!number.matches(t)) return null
        val point = t.indexOfLast { it == '.' || it == ',' }
        val small = if (point >= 0 && t.length - point <= 3) t.substring(point + 1).padEnd(2, '0') else ""
        val whole = (if (small.isEmpty()) t else t.substring(0, point)).filter { it.isDigit() }.ifEmpty { "0" }
        return (whole + small.ifEmpty { "00" }).toLongOrNull()
    }

    /**
     * "£1,234.56", "-12.40", "(12.40)", "12.40 DR", "12.40-", "12,40 €": pence, money out below nought. Null when it
     * isn't money.
     */
    fun money(cell: String): Long? {
        var t = cell.replace(gaps, "").replace('−', '-').replace(marks, "")
        var minus = false
        if (t.startsWith("(") && t.endsWith(")")) {
            minus = true
            t = t.substring(1, t.length - 1)
        }
        if (t.endsWith("DR", ignoreCase = true) || t.endsWith("OD", ignoreCase = true)) {
            minus = true
            t = t.dropLast(2)
        } else if (t.endsWith("CR", ignoreCase = true)) t = t.dropLast(2)
        if (t.endsWith("-")) {
            minus = true
            t = t.dropLast(1)
        }
        if (t.startsWith("-")) {
            minus = !minus
            t = t.substring(1)
        }
        val p = amount(t.removePrefix("+")) ?: return null
        return if (minus) -p else p
    }

    private val patterns =
        listOf(
                "yyyy-MM-dd",
                "dd/MM/yyyy",
                "d/M/yyyy",
                "dd/MM/yy",
                "d/M/yy",
                "dd-MM-yyyy",
                "d-M-yyyy",
                "dd.MM.yyyy",
                "d MMM yyyy",
                "dd MMM yyyy",
                "d-MMM-yyyy",
                "dd-MMM-yyyy",
                "dd-MMM-yy",
                "d MMM yy",
                "d MMMM yyyy",
                "yyyy/MM/dd",
            )
            .map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

    private val monthFirst =
        listOf("MM/dd/yyyy", "M/d/yyyy", "MM/dd/yy", "M/d/yy", "MM-dd-yyyy", "MMM d, yyyy", "MMMM d, yyyy").map {
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
        }

    /**
     * A bank's date as "yyyy-mm-dd"; null when it isn't one. A time after it is left off. The day comes first, as in
     * most of the world, unless it is [turned].
     */
    fun day(cell: String, turned: Boolean = false): String? {
        var t = cell.trim().trim('"').replace("Sept", "Sep").replace("sept", "sep")
        if (t.length >= 10 && t[4] == '-' && t.length > 10 && (t[10] == 'T' || t[10] == ' ')) t = t.substring(0, 10)
        else if (Regex("^\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}[ T].*").matches(t))
            t = t.substringBefore(' ').substringBefore('T')
        if (t.isEmpty() || t.length > 20) return null
        for (f in if (turned) monthFirst + patterns else patterns) {
            val d = runCatching { LocalDate.parse(t, f) }.getOrNull() ?: continue
            if (d.year in 1990..2100) return d.toString()
        }
        return null
    }
}

/** A bank's download (CSV): the money movements in it, whatever the bank names its columns. */
object Csv {
    /** The cells of each line, with quoted cells (commas and line breaks inside) kept whole. */
    fun cells(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val firstLines = body.lineSequence().take(10).joinToString("\n")
        val sep = listOf(',', ';', '\t').maxBy { c -> firstLines.count { it == c } }
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                quoted && c == '"' && i + 1 < body.length && body[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                !quoted && c == sep -> {
                    row.add(cell.toString().trim())
                    cell.clear()
                }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < body.length && body[i + 1] == '\n') i++
                    row.add(cell.toString().trim())
                    cell.clear()
                    if (row.any { it.isNotEmpty() }) rows.add(row)
                    row = ArrayList()
                }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString().trim())
        if (row.any { it.isNotEmpty() }) rows.add(row)
        return rows
    }

    /** Which column holds what. -1 when the file hasn't got it. */
    data class Columns(val day: Int, val text: Int, val amount: Int, val out: Int, val inn: Int, val header: Int)

    private val dayNames = listOf("date", "datum", "fecha", "buchungstag", "data ", "dato")
    private val sumNames =
        listOf("betrag", "montant", "importe", "importo", "bedrag", "kwota", "belopp", "beløb", "beløp")

    fun columns(rows: List<List<String>>): Columns? {
        for (h in 0 until minOf(rows.size, 15)) {
            val names = rows[h].map { it.lowercase(Locale.UK).trim() }
            fun isDay(n: String) = n == "data" || dayNames.any { n.contains(it) }
            val day =
                names
                    .indexOfFirst { isDay(it) && !it.contains("value") }
                    .let { if (it >= 0) it else names.indexOfFirst { n -> isDay(n) } }
            if (day < 0) continue
            val amount =
                names
                    .indexOfFirst {
                        it == "amount" || it.startsWith("amount (") || it == "value" || sumNames.any { n -> n in it }
                    }
                    .let {
                        if (it >= 0) it
                        else
                            names.indexOfFirst { n ->
                                n.contains("amount") &&
                                    listOf("local", "balance", "debit", "credit", "out", "in ").none { n.contains(it) }
                            }
                    }
            val out = names.indexOfFirst { n ->
                listOf("debit", "paid out", "money out", "withdrawal", "spent").any { n.contains(it) } || n == "out"
            }
            val inn = names.indexOfFirst { n ->
                listOf("credit", "paid in", "money in", "deposit", "received").any { n.contains(it) } || n == "in"
            }
            if (amount < 0 && out < 0 && inn < 0) continue
            var text = -1
            for (want in
                listOf(
                    "merchant",
                    "payee",
                    "name",
                    "description",
                    "narrative",
                    "details",
                    "memo",
                    "reference",
                    "counter party",
                    "counterparty",
                    "verwendungszweck",
                    "beschreibung",
                    "libellé",
                    "libelle",
                    "concepto",
                    "descripci",
                    "descrizione",
                    "omschrijving",
                    "naam",
                    "descri",
                    "opis",
                    "tekst",
                    "text",
                )) {
                text = names.indexOfFirst {
                    it.contains(want) && !it.contains("account") && !it.contains("date") && !it.contains("type")
                }
                if (text >= 0) break
            }
            return Columns(day, text, amount, out, inn, h)
        }
        // No names at the top (HSBC): a date, the words, and the money, found from the first line itself.
        val first = rows.firstOrNull() ?: return null
        val day = first.indexOfFirst { Read.day(it) != null }
        val amount = first.indices.lastOrNull { it != day && Read.money(first[it]) != null }
        if (day < 0 || amount == null) return null
        val text = first.indices.filter { it != day && it != amount }.maxByOrNull { first[it].length } ?: -1
        return Columns(day, text, amount, -1, -1, -1)
    }

    /** The money movements in a bank's file, oldest first; an empty list when nothing in it could be read. */
    fun read(
        text: String,
        account: String = "",
        learned: Map<String, String> = emptyMap(),
        monthFirst: Boolean = false,
        money: String = "GBP",
    ): List<Txn> {
        val rows = cells(text)
        val firstDays by lazy { turned(rows.mapNotNull { it.firstOrNull() }) ?: monthFirst }
        WalletFiles.read(rows, money, learned) { Read.day(it, firstDays) }
            ?.let {
                return it
            }
        val c = columns(rows) ?: return emptyList()
        val out = ArrayList<Txn>()
        val turned = turned(rows.mapNotNull { it.getOrNull(c.day) }) ?: monthFirst
        for (r in rows.drop(c.header + 1)) {
            val day = r.getOrNull(c.day)?.let { Read.day(it, turned) } ?: continue
            val pence =
                when {
                    c.amount >= 0 -> Read.money(r.getOrNull(c.amount) ?: "")
                    else -> {
                        val o = r.getOrNull(c.out)?.let { Read.money(it) }?.let { -abs(it) }
                        val i = r.getOrNull(c.inn)?.let { Read.money(it) }?.let { abs(it) }
                        if (o != null && o != 0L) o else i
                    }
                } ?: continue
            if (pence == 0L) continue
            val words = (r.getOrNull(c.text) ?: "").ifBlank { "Payment" }.replace(Regex("\\s+"), " ").take(80)
            out += Txn("", day, pence, words, Cats.guess(words, pence, learned), "csv", account)
        }
        return out.sortedBy { it.day }
    }

    /** Whether the dates have the month first, when one of them can only be read one way. */
    private fun turned(dates: List<String>): Boolean? {
        val pairs = dates.mapNotNull { Regex("^(\\d{1,2})[/.-](\\d{1,2})[/.-]").find(it.trim())?.destructured }
        return when {
            pairs.any { (a, _) -> a.toInt() > 12 } -> false
            pairs.any { (_, b) -> b.toInt() > 12 } -> true
            else -> null
        }
    }

    /**
     * [incoming] less those already in [have]; two of the same on one day in a file stay two. A statement gives a card
     * payment its own day a few days after the notification of it came, and often another name, so those are matched by
     * the sum, the nearest day and, where there is a choice, the name.
     */
    fun fresh(incoming: List<Txn>, have: List<Txn>): List<Txn> {
        val known = same(incoming, have)
        return incoming.filterIndexed { i, _ -> i !in known }
    }

    /** Which of [have] each of [incoming] is, by their places, for those that are there. */
    fun same(incoming: List<Txn>, have: List<Txn>): Map<Int, Int> {
        val sums = have.withIndex().groupBy { it.value.pence }
        val pairs =
            incoming
                .flatMapIndexed { i, t ->
                    sums[t.pence].orEmpty().mapNotNull { (j, h) -> distance(t, h)?.let { Triple(it, i, j) } }
                }
                .sortedBy { it.first }
        val known = HashMap<Int, Int>()
        val taken = HashSet<Int>()
        for ((_, i, j) in pairs) if (i !in known && taken.add(j)) known[i] = j
        return known
    }

    /** How far apart two movements of the same sum are, or null when they can't be the same one. */
    private fun distance(t: Txn, h: Txn): Int? {
        Passing.known(t, h)?.let {
            return it
        }
        // One that PayPal or Curve told of and the bank tells of too: put together afterwards, not left out.
        if (Passing.apart(t, h) != null) return null
        val words = if (h.via.isNotEmpty() && h.source == "csv") h.raw else h.text
        val named = Cats.shop(t.text) == Cats.shop(words)
        if (t.day == h.day && named) return 0
        val alike = named || alike(t.text, words)
        val account = sameAccount(t.account, h.account)
        // The same bank's statement brought in twice, once as another kind of file.
        if (t.source == h.source) return if (t.day == h.day && alike && account == true) 1 else null
        val (told, printed) = if (h.source == "csv") t to h else h to t
        val late = runCatching {
            ChronoUnit.DAYS.between(LocalDate.parse(told.day), LocalDate.parse(printed.day))
        }
            .getOrNull()
        val days = if (late != null && late in -1L..6L) abs(late).toInt() else return null
        return when {
            account == false && !alike -> null
            alike -> 1 + days
            days <= 4 -> 10 + days
            else -> null
        }
    }

    /** Whether two accounts are one bank's ("HSBC" and "HSBC current account"); null when one has no name. */
    private fun sameAccount(a: String, b: String): Boolean? {
        val x = a.lowercase(Locale.UK).trim()
        val y = b.lowercase(Locale.UK).trim()
        if (x.isEmpty() || y.isEmpty()) return null
        return x.contains(y) || y.contains(x) || x.substringBefore(' ') == y.substringBefore(' ')
    }
}

/** Whether two shop names are likely the same shop's ("Tesco Express" and "TESCO STORES 3012"). */
internal fun alike(a: String, b: String): Boolean {
    val x = Cats.shop(a).split(' ').filter { it.length > 2 }
    val y = Cats.shop(b).split(' ').filter { it.length > 2 }
    return x.isNotEmpty() && y.isNotEmpty() && (x.first() in y || y.first() in x)
}

internal fun daysApart(a: String, b: String): Long? = runCatching {
    abs(ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b)))
}
    .getOrNull()

/** The other files banks offer beside a CSV: OFX (also QFX and "Money") and QIF. */
object BankFiles {
    fun isOfx(text: String) = text.contains("<OFX>", ignoreCase = true) || text.contains("OFXHEADER")

    fun isQif(text: String) = text.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("!Type:", ignoreCase = true)

    fun ofx(text: String, learned: Map<String, String> = emptyMap()): List<Txn> {
        fun field(block: String, name: String) =
            Regex("<$name>([^<\r\n]*)", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.trim() ?: ""
        return text
            .split(Regex("<STMTTRN>", RegexOption.IGNORE_CASE))
            .drop(1)
            .mapNotNull { block ->
                val date = field(block, "DTPOSTED").take(8).takeIf { it.length == 8 } ?: return@mapNotNull null
                val day = Read.day(date.take(4) + "-" + date.substring(4, 6) + "-" + date.drop(6))
                val words = listOf(field(block, "NAME"), field(block, "MEMO")).filter { it.isNotEmpty() }.distinct()
                entry(day, field(block, "TRNAMT"), words.joinToString(" "), learned)
            }
            .sortedBy { it.day }
    }

    fun qif(text: String, learned: Map<String, String> = emptyMap(), monthFirst: Boolean = false): List<Txn> =
        text
            .lines()
            .fold(mutableListOf(mutableMapOf<Char, String>())) { all, line ->
                val l = line.trim()
                if (l == "^") all += mutableMapOf<Char, String>()
                else if (l.length > 1 && l[0] in "DTPM") all.last().putIfAbsent(l[0], l.drop(1).trim())
                all
            }
            .mapNotNull { f ->
                val day = f['D']?.let { Read.day(it.replace("'", "/").replace(" ", ""), monthFirst) }
                entry(day, f['T'] ?: "", f['P'] ?: f['M'] ?: "", learned)
            }
            .sortedBy { it.day }

    private fun entry(day: String?, sum: String, words: String, learned: Map<String, String>): Txn? {
        val pence = Read.money(sum)?.takeIf { it != 0L } ?: return null
        val text = words.replace("&amp;", "&").replace(Regex("\\s+"), " ").take(80).ifBlank { "Payment" }
        return day?.let { Txn("", it, pence, text, Cats.guess(text, pence, learned), "csv") }
    }
}

/** Money sums for the budget and spending. */
object Plan {
    fun perMonth(pence: Long, every: String): Double =
        pence *
            when (every) {
                "week" -> 52.0 / 12
                "4 weeks" -> 13.0 / 12
                "quarter" -> 1.0 / 3
                "year" -> 1.0 / 12
                else -> 1.0
            }

    /** Planned spending by category: budget lines compared with spending, added up per category. */
    fun tracked(lines: List<Line>): List<Pair<String, Long>> =
        lines
            .filter { it.category.isNotEmpty() && it.section != Budget.IN }
            .groupBy { it.category }
            .map { (c, l) -> c to l.sumOf { Budget.monthly(it) } }
            .sortedByDescending { it.second }

    /** Money out in a category (positive pence) between two days, both counted. Transfers aren't spending. */
    fun spent(txns: List<Txn>, from: LocalDate, to: LocalDate, category: String? = null): Long =
        txns
            .filter {
                it.pence < 0 &&
                    it.category != "Transfers" &&
                    (category == null || it.category == category) &&
                    inRange(it.day, from, to)
            }
            .sumOf { -it.pence }

    fun moneyIn(txns: List<Txn>, from: LocalDate, to: LocalDate): Long =
        txns.filter { it.pence > 0 && it.category != "Transfers" && inRange(it.day, from, to) }.sumOf { it.pence }

    /** Money out by category, biggest first. */
    fun byCategory(txns: List<Txn>, from: LocalDate, to: LocalDate): List<Pair<String, Long>> =
        txns
            .filter { it.pence < 0 && it.category != "Transfers" && inRange(it.day, from, to) }
            .groupBy { it.category.ifEmpty { "Other" } }
            .map { (k, v) -> k to v.sumOf { -it.pence } }
            .sortedByDescending { it.second }

    fun inRange(day: String, from: LocalDate, to: LocalDate): Boolean = day >= from.toString() && day <= to.toString()

    fun monthStart(d: LocalDate): LocalDate = d.withDayOfMonth(1)

    fun monthEnd(d: LocalDate): LocalDate = d.withDayOfMonth(d.lengthOfMonth())
}

/** Finds charges that repeat and aren't in Payments: the forgotten subscriptions. */
object Hunter {
    /** Whether [shop] is one of [names] already (a payment's or budget line's name), by its first word. */
    private fun matches(shop: String, names: List<String>): Boolean {
        val first = shop.substringBefore(' ')
        if (first.length < 3) return false
        return names.any { name ->
            val n = Cats.shop(name).ifEmpty { name.lowercase(Locale.UK) }
            n.contains(first) || first.contains(n.substringBefore(' ').takeIf { it.length >= 3 } ?: "\u0000")
        }
    }

    private fun everyFor(gap: Long): String? =
        when (gap) {
            in 6L..8L -> "week"
            in 26L..33L -> "month"
            in 85L..95L -> "quarter"
            in 355L..375L -> "year"
            else -> null
        }

    private fun stepDays(every: String): Long =
        when (every) {
            "week" -> 7
            "4 weeks" -> 28
            "quarter" -> 91
            "year" -> 365
            else -> 30
        }

    /**
     * Money that repeats: out (charges; [incoming] false) or in (wages, a pension; [incoming] true). Leaves out shops
     * in [dismissed] and those already in [payments] or the budget's [lines].
     */
    fun hunt(
        txns: List<Txn>,
        payments: List<Payment>,
        dismissed: Set<String>,
        today: LocalDate,
        incoming: Boolean = false,
        lines: List<Line> = emptyList(),
    ): List<Suggestion> {
        val since = today.minusDays(400).toString()
        val out = ArrayList<Suggestion>()
        val names =
            payments.filter { !it.stopped }.map { it.name } +
                lines.filter { (it.section == Budget.IN) == incoming }.map { it.name }
        fun size(t: Txn) = if (incoming) t.pence else -t.pence
        val groups =
            txns
                .filter {
                    size(it) > 0 &&
                        it.day >= since &&
                        it.category !in setOf("Transfers", "Cash") &&
                        (incoming || it.category != "Income")
                }
                .groupBy { Cats.shop(it.text) }
        for ((shop, all) in groups) {
            if (shop.length < 3 || shop in dismissed || matches(shop, names)) continue
            val sorted = all.sortedBy { it.day }
            val latest = sorted.last()
            val a = size(latest)
            // Wages move about more than a subscription does.
            val near = sorted.filter { abs(size(it) - a) <= maxOf(100L, a * (if (incoming) 25 else 15) / 100) }
            if (near.size < 2) continue
            val days = near.map { LocalDate.parse(it.day) }.distinct()
            if (days.size < 2) continue
            val gaps = days.zipWithNext { x, y -> ChronoUnit.DAYS.between(x, y) }.sorted()
            val gap = gaps[gaps.size / 2]
            var every = everyFor(gap) ?: continue
            if (every == "month" && gaps.size >= 2 && gaps.all { it in 27L..29L }) every = "4 weeks"
            if (every == "week" && days.size < 3) continue
            val slack = if (every == "year") 12L else if (every == "quarter") 8L else 4L
            if (gaps.count { abs(it - gap) <= slack } * 2 < gaps.size + 1) continue
            // Still being taken: the last one within one and a half gaps of today.
            val lastDay = days.last()
            if (ChronoUnit.DAYS.between(lastDay, today) > gap * 3 / 2 + 3) continue
            val prev = near.dropLast(1).lastOrNull()
            val rose = if (prev != null) a - size(prev) else 0L
            val next =
                Sums.step(lastDay, every).let {
                    var d = it
                    while (d.isBefore(today)) d = d.plusDays(stepDays(every))
                    d
                }
            out +=
                Suggestion(
                    shop,
                    nice(latest.text),
                    a,
                    every,
                    lastDay.toString(),
                    next.toString(),
                    near.size,
                    maxOf(0L, rose),
                )
        }
        return out.sortedByDescending { Plan.perMonth(it.pence, it.every) }
    }

    /** "NETFLIX.COM 0123" → "Netflix.com". */
    fun nice(text: String): String {
        val t = Passing.without(text).replace(Regex("[0-9]{3,}"), "").replace(Regex("\\s+"), " ").trim().take(40)
        return if (t == t.uppercase(Locale.UK))
            t.lowercase(Locale.UK).split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.UK) } }
        else t
    }
}

/** Debts: interest a month and how long a card takes to clear. */
object Owed {
    /** Rough interest a month at the card's APR on today's balance. */
    fun interestMonthly(d: Debt): Long =
        if (d.balance <= 0 || d.apr <= 0) 0 else (d.balance * d.apr / 100.0 / 12.0).roundToLong()

    /** How much of the limit is used, 0 to 100; null when there is no limit. */
    fun used(d: Debt): Int? = if (d.limit <= 0) null else ((d.balance * 100.0) / d.limit).roundToLong().toInt()

    /** Months to clear [d] paying [pence] a month, and the interest paid on the way. Null when it never clears. */
    fun payoff(d: Debt, pence: Long): Pair<Int, Long>? {
        if (d.balance <= 0) return 0 to 0L
        var bal = d.balance.toDouble()
        val rate = d.apr / 100.0 / 12.0
        var interest = 0.0
        var months = 0
        while (bal > 0.5 && months < 600) {
            val i = bal * rate
            if (pence <= i) return null
            interest += i
            bal = bal + i - pence
            months++
        }
        return if (months >= 600) null else months to interest.roundToLong()
    }
}

/** Ways to save, from what is in KueMoney. */
object Savings {
    private val video =
        listOf(
            "netflix",
            "disney",
            "prime video",
            "now tv",
            "nowtv",
            "apple tv",
            "paramount",
            "britbox",
            "discovery",
            "dazn",
            "sky go",
        )
    private val music = listOf("spotify", "apple music", "youtube music", "amazon music", "tidal", "deezer")

    private fun matching(payments: List<Payment>, words: List<String>) = payments.filter { p ->
        !p.stopped && words.any { p.name.lowercase(Locale.UK).contains(it) }
    }

    fun tips(
        payments: List<Payment>,
        txns: List<Txn>,
        lines: List<Line>,
        debts: List<Debt>,
        today: LocalDate,
    ): List<Tip> {
        val out = ArrayList<Tip>()
        val live = payments.filter { !it.stopped }

        matching(live, video).let { v ->
            if (v.size >= 3) {
                val total = Sums.monthlyAll(v)
                val keep = v.maxOf { Math.round(Sums.monthly(it)) }
                out +=
                    Tip(
                        "video",
                        "${v.size} video streaming services, ${Sums.money(total)} a month",
                        v.joinToString(", ") { it.name } +
                            ". Keeping one at a time and swapping each month could save about " +
                            Sums.money(total - keep) +
                            " a month.",
                        total - keep,
                    )
            }
        }
        matching(live, music).let { m ->
            if (m.size >= 2) {
                val total = Sums.monthlyAll(m)
                val keep = m.maxOf { Math.round(Sums.monthly(it)) }
                out +=
                    Tip(
                        "music",
                        "${m.size} music services",
                        m.joinToString(", ") { it.name } +
                            ". One is usually enough: about " +
                            Sums.money(total - keep) +
                            " a month back.",
                        total - keep,
                    )
            }
        }
        for (p in live) {
            val d = Sums.daysTo(p.trialEnds, today) ?: continue
            if (d in 0..7)
                out +=
                    Tip(
                        "trial:" + p.id,
                        p.name + " free trial ends " + Sums.inWords(d),
                        "Then it's " +
                            Sums.money(p.pence) +
                            " " +
                            Sums.everyWords(p.every) +
                            ". Cancel before then if you won't use it.",
                        Math.round(Sums.monthly(p)),
                    )
        }
        for (p in live) {
            val (diff, since) = Sums.change(p) ?: continue
            if (diff > 0)
                out +=
                    Tip(
                        "rise:" + p.id,
                        p.name + " went up " + Sums.money(diff),
                        (if (since.isNotEmpty()) "Since " + Sums.nice(since) + ". " else "") +
                            "Worth asking for a better price or looking at a cheaper plan.",
                    )
        }
        for (p in live) {
            if (p.every != "year" || (p.kind != "Insurance" && p.kind != "Bill")) continue
            val d = Sums.daysTo(p.next, today) ?: continue
            if (d in 0..45)
                out +=
                    Tip(
                        "renew:" + p.id,
                        p.name + " renews " + Sums.inWords(d),
                        Sums.money(p.pence) + " a year. Get a few quotes before it renews by itself.",
                    )
        }

        val from = Plan.monthStart(today)
        for ((category, planned) in Plan.tracked(lines)) {
            if (planned <= 0) continue
            val spent = Plan.spent(txns, from, today, category)
            if (spent > planned)
                out +=
                    Tip(
                        "over:" + category,
                        category + ": " + Sums.money(spent - planned) + " over this month",
                        Sums.money(spent) + " spent against " + Sums.money(planned) + " planned.",
                    )
        }
        val last30 = today.minusDays(30)
        val eatingOut = Plan.spent(txns, last30, today, "Eating out")
        if (eatingOut >= 15000)
            out +=
                Tip(
                    "eating",
                    Sums.money(eatingOut) + " on eating out and takeaways in 30 days",
                    "Cutting it by half would keep about " + Sums.money(eatingOut / 2) + " a month.",
                    eatingOut / 2,
                )
        val fees = Plan.spent(txns, today.minusDays(90), today, "Fees and interest")
        if (fees > 0)
            out +=
                Tip(
                    "fees",
                    Sums.money(fees) + " in bank fees and interest in 3 months",
                    "Staying out of an overdraft, or moving to an account with a cheaper one, would save this.",
                    fees / 3,
                )

        val cards = debts.filter { it.balance > 0 }
        for (d in cards) {
            val i = Owed.interestMonthly(d)
            if (d.kind == "Credit card" && i >= 1000)
                out +=
                    Tip(
                        "card:" + d.id,
                        d.name + " costs about " + Sums.money(i) + " a month in interest",
                        "At " +
                            "%.1f".format(Locale.UK, d.apr) +
                            "% on " +
                            Sums.money(d.balance) +
                            ". A 0% balance transfer card could stop most of that, usually for a one-off fee. Check your eligibility first (Credit page).",
                        i,
                    )
            val ends = Sums.daysTo(d.promoEnds, today)
            if (ends != null && ends in 0..60)
                out +=
                    Tip(
                        "promo:" + d.id,
                        d.name + ": the 0% deal ends " + Sums.inWords(ends),
                        Sums.money(d.balance) +
                            " will then start costing interest. Clear or move it before " +
                            Sums.nice(d.promoEnds) +
                            ".",
                    )
        }
        if (cards.count { it.apr > 0 } >= 2) {
            val top = cards.filter { it.apr > 0 }.maxBy { it.apr }
            out +=
                Tip(
                    "order",
                    "Pay extra off " + top.name + " first",
                    "It has the highest rate (" +
                        "%.1f".format(Locale.UK, top.apr) +
                        "%). Paying the minimum on the rest and anything spare on this one costs least overall.",
                )
        }
        return out
    }
}

/** A shop's product page: the price on it. */
object Prices {
    private fun pence(number: String): Long? =
        number
            .replace(",", "")
            .trim()
            .toBigDecimalOrNull()
            ?.takeIf { it.signum() > 0 }
            ?.movePointRight(2)
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.toLong()

    /** The price on a product page, in pence; null when it can't be read. */
    fun find(html: String): Long? {
        // 1. The page's own product data (JSON-LD), used by most shops.
        Regex(
                "<script[^>]*application/ld\\+json[^>]*>(.*?)</script>",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
            .findAll(html)
            .forEach { s ->
                val j = s.groupValues[1]
                if (!j.contains("offers", ignoreCase = true) && !j.contains("\"price\"")) return@forEach
                Regex("\"(?:price|lowPrice)\"\\s*:\\s*\"?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\"?").find(j)?.let { m ->
                    pence(m.groupValues[1])?.let {
                        return it
                    }
                }
            }
        // 2. Price tags in the page's heading.
        listOf(
                Regex(
                    "<meta[^>]+(?:property|name)=[\"'](?:product:price:amount|og:price:amount|twitter:data1)[\"'][^>]*content=[\"']£?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
                    RegexOption.IGNORE_CASE,
                ),
                Regex(
                    "<meta[^>]+content=[\"']£?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)[\"'][^>]*(?:property|name)=[\"'](?:product:price:amount|og:price:amount)[\"']",
                    RegexOption.IGNORE_CASE,
                ),
                Regex(
                    "itemprop=[\"']price[\"'][^>]*content=[\"']([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
                    RegexOption.IGNORE_CASE,
                ),
                Regex(
                    "content=[\"']([0-9][0-9,]*(?:\\.[0-9]{1,2})?)[\"'][^>]*itemprop=[\"']price[\"']",
                    RegexOption.IGNORE_CASE,
                ),
                // Amazon.
                Regex("class=[\"']a-offscreen[\"']>\\s*£([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE),
            )
            .forEach { r ->
                r.find(html)?.let { m ->
                    pence(m.groupValues[1])?.let {
                        return it
                    }
                }
            }
        return null
    }

    /** The page's title, for a watched item's name. */
    fun title(html: String): String {
        val og =
            Regex("<meta[^>]+property=[\"']og:title[\"'][^>]*content=[\"']([^\"']+)", RegexOption.IGNORE_CASE)
                .find(html)
                ?.groupValues
                ?.get(1)
        val t =
            og
                ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)
                    ?.groupValues
                    ?.get(1)
                ?: ""
        return t.replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(80)
    }

    /** Whether a new price is worth a notice: at or below the target, or else lower than the price before. */
    fun worthTelling(w: Watch, now: Long): Boolean {
        val before = w.prices.lastOrNull()?.pence ?: return w.target > 0 && now <= w.target
        if (now >= before) return false
        return w.target <= 0 || now <= w.target
    }

    /** The lowest price seen. */
    fun lowest(w: Watch): Long? = w.prices.minOfOrNull { it.pence }
}

/** Web searches for discount codes and price comparisons (opened in the browser; nothing is sent from KueMoney). */
object Deals {
    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")

    fun codeSearches(shop: String): List<Pair<String, String>> =
        listOf(
            "Search the web" to "https://www.google.com/search?q=" + enc("$shop discount code UK"),
            "HotUKDeals" to "https://www.hotukdeals.com/search?q=" + enc(shop),
        )

    fun compare(item: String): String = "https://www.google.com/search?tbm=shop&q=" + enc(item)

    /** The shops spent at most in the last 90 days, for one-tap code searches. */
    fun topShops(txns: List<Txn>, today: LocalDate, count: Int = 8): List<String> =
        txns
            .filter {
                it.pence < 0 &&
                    it.day >= today.minusDays(90).toString() &&
                    it.category in
                        setOf(
                            "Groceries",
                            "Shopping",
                            "Eating out",
                            "Entertainment",
                            "Home",
                            "Family",
                            "Other",
                            "Subscriptions",
                        )
            }
            .groupBy { Cats.shop(it.text).substringBefore(' ') }
            .filterKeys { it.length >= 3 }
            .map { (k, v) -> k to v.sumOf { -it.pence } }
            .sortedByDescending { it.second }
            .take(count)
            .map { it.first.replaceFirstChar { c -> c.titlecase(Locale.UK) } }
}

/** Credit score agencies and the top of each one's scale. */
object Agencies {
    val all = listOf("Experian" to 999, "Equifax" to 1000, "TransUnion" to 710)

    fun top(agency: String): Int = all.firstOrNull { it.first == agency }?.second ?: 1000
}
