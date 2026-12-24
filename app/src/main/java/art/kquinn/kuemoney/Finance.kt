// v2026.12.24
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

/** A money notice from an app not chosen yet, kept until the person says use it or ignore it. */
data class Waiting(
    val pkg: String = "",
    val app: String = "",
    val day: String = "",
    val pence: Long = 0,
    val text: String = "",
    val key: String = "",
    val raw: String = "",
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
        var t = " " + text.lowercase(Locale.UK) + " "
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
                "paypal *",
                "sumup *",
                "sq *",
                "zettle_*",
                "izettle*",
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
                .replace(Regex("[^a-z&+' ]"), " ")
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
    /**
     * "£1,234.56", "-12.40", "(12.40)", "12.40 DR", "12.40-": pence, money out below nought. Null when it isn't money.
     */
    fun money(cell: String): Long? {
        var t =
            cell
                .trim()
                .replace("\u00a0", "")
                .replace(" ", "")
                .replace("£", "")
                .replace(",", "")
                .replace("GBP", "", ignoreCase = true)
        if (t.isEmpty()) return null
        var minus = false
        if (t.startsWith("(") && t.endsWith(")")) {
            minus = true
            t = t.substring(1, t.length - 1)
        }
        if (t.endsWith("DR", ignoreCase = true)) {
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
        if (t.startsWith("+")) t = t.substring(1)
        if (!Regex("[0-9]+(\\.[0-9]{1,2})?|\\.[0-9]{1,2}").matches(t)) return null
        val p = t.toBigDecimal().movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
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

    /** A bank's date (UK order: day first) as "yyyy-mm-dd"; null when it isn't one. A time after it is left off. */
    fun day(cell: String): String? {
        var t = cell.trim().trim('"').replace("Sept", "Sep").replace("sept", "sep")
        if (t.length >= 10 && t[4] == '-' && t.length > 10 && (t[10] == 'T' || t[10] == ' ')) t = t.substring(0, 10)
        else if (Regex("^\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}[ T].*").matches(t))
            t = t.substringBefore(' ').substringBefore('T')
        if (t.isEmpty() || t.length > 20) return null
        for (f in patterns) {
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

    fun columns(rows: List<List<String>>): Columns? {
        for (h in 0 until minOf(rows.size, 15)) {
            val names = rows[h].map { it.lowercase(Locale.UK).trim() }
            val day =
                names
                    .indexOfFirst { it.contains("date") && !it.contains("value") }
                    .let { if (it >= 0) it else names.indexOfFirst { it.contains("date") } }
            if (day < 0) continue
            val amount =
                names
                    .indexOfFirst {
                        it == "amount" || it.startsWith("amount (") || it == "amount (gbp)" || it == "value"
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
    fun read(text: String, account: String = "", learned: Map<String, String> = emptyMap()): List<Txn> {
        val rows = cells(text)
        val c = columns(rows) ?: return emptyList()
        val out = ArrayList<Txn>()
        for (r in rows.drop(c.header + 1)) {
            val day = r.getOrNull(c.day)?.let { Read.day(it) } ?: continue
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

    /** What makes two movements the same one, to skip those already brought in. */
    fun same(t: Txn): String = t.day + "|" + t.pence + "|" + Cats.shop(t.text)

    /** [incoming] less those already in [have]; two of the same on one day in a file stay two. */
    fun fresh(incoming: List<Txn>, have: List<Txn>): List<Txn> {
        val left = have.groupingBy { same(it) }.eachCount().toMutableMap()
        return incoming.filter { t ->
            val k = same(t)
            val n = left[k] ?: 0
            if (n > 0) {
                left[k] = n - 1
                false
            } else true
        }
    }
}

/** A bank or card app's notification ("You spent £12.40 at Tesco"): the money and the shop. */
object Notices {
    data class Got(val pence: Long, val text: String, val raw: String = "")

    private val amount = Regex("(-?)£\\s?([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+(?:\\.[0-9]{1,2})?)")
    private val inWords =
        listOf(
            "received",
            "paid in",
            "refund",
            "credited",
            "deposit",
            "added to your",
            "incoming",
            "sent you",
            "you've got",
            "you got",
            "salary",
            "has arrived",
            "money in",
            "paid you",
        )
    private val moved =
        listOf(
            "spent",
            "paid",
            "payment",
            "purchase",
            "received",
            "sent",
            "transfer",
            "refund",
            "withdraw",
            "debit",
            "credit",
            " at ",
            " to ",
        )
    private val nothing =
        listOf(
            "declined",
            "failed",
            "unsuccessful",
            "couldn't",
            "could not",
            "was not",
            "wasn't",
            "insufficient",
            "offer",
            "win ",
            "prize",
            "cashback offer",
            "% ",
            "limit",
            "statement is ready",
            "minimum payment",
            "bill is ready",
            "due on",
            // Telling of money still to move, or of what is owed, not money that has moved.
            "statement",
            "we'll take",
            "we will take",
            "will be taken",
            "will take",
            "we'll collect",
            "will be collected",
            "will collect",
            "going to take",
            "is due",
            "amount due",
            "payment due",
            "due date",
            "due by",
            "please pay",
            "pay by",
            "let you know",
            "reminder",
            "upcoming",
            "scheduled",
            "will leave your account",
            "will be paid",
            "your balance is",
            "balance is now",
            "outstanding balance",
            "new balance",
        )
    /** Words a shop's name doesn't start with: the regex found a sentence ("to let you know…") not a shop. */
    private val notShop =
        setOf(
            "let",
            "you",
            "your",
            "be",
            "pay",
            "take",
            "help",
            "keep",
            "see",
            "check",
            "make",
            "get",
            "find",
            "view",
            "use",
            "manage",
            "avoid",
            "stop",
            "this",
            "that",
            "it",
            "us",
            "our",
            "we",
            "the",
            "a",
            "an",
            "an",
            "date",
            "day",
            "account",
        )

    fun read(title: String, body: String): Got? {
        val all = (title.trim() + ". " + body.trim()).replace("\n", " ")
        val t = all.lowercase(Locale.UK)
        val m = amount.find(all) ?: return null
        if (nothing.any { t.contains(it) }) return null
        if (t.contains("balance") && moved.none { t.contains(it) }) return null
        val p = Read.money(m.groupValues[2]) ?: return null
        if (p == 0L) return null
        val incoming = inWords.any { t.contains(it) } && m.groupValues[1] != "-"
        val shopRegex =
            if (incoming) Regex("\\b(?:from)\\s+([^.,!\\n£]+)", RegexOption.IGNORE_CASE)
            else Regex("\\b(?:at|to|with)\\s+([^.,!\\n£]+)", RegexOption.IGNORE_CASE)
        var shop =
            shopRegex
                .find(all)
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.replace(Regex("\\s+(on|using|with) (your|the) .*$", RegexOption.IGNORE_CASE), "")
                ?.replace(Regex("\\s+on \\d.*$", RegexOption.IGNORE_CASE), "")
        if (shop != null && sentence(shop)) shop = null
        if (shop.isNullOrBlank()) {
            val words = title.lowercase(Locale.UK).split(Regex("[^a-z']+")).toSet()
            shop =
                title.trim().takeIf {
                    it.isNotEmpty() && !it.contains('£') && it.length <= 40 && moved.none { w -> w.trim() in words }
                }
        }
        return Got(if (incoming) p else -p, (shop ?: "Payment").take(40), all.take(200))
    }

    /** A card company's alert: the bill to be taken by Direct Debit, or the balance now. */
    data class Card(val issuer: String, val kind: String, val pence: Long, val due: String = "")

    private val issuers =
        listOf(
            "Barclaycard",
            "American Express",
            "Amex",
            "Capital One",
            "MBNA",
            "Tesco Bank",
            "Sainsbury's Bank",
            "Virgin Money",
            "HSBC",
            "Lloyds",
            "Halifax",
            "NatWest",
            "Santander",
            "Nationwide",
            "Vanquis",
            "Aqua",
            "Marbles",
            "Zopa",
            "John Lewis",
            "M&S Bank",
            "Bank of Scotland",
            "RBS",
            "TSB",
            "Monzo Flex",
            "Jaja",
            "Fluid",
            "Ocean",
            "Luma",
            "Chase",
        )

    /** Reads a card alert; null when it isn't one. [day] is the day it came, to find the year of "on 2 January". */
    fun card(title: String, body: String, day: LocalDate): Card? {
        val all = (title.trim() + ". " + body.trim()).replace("\n", " ")
        val t = all.lowercase(Locale.UK)
        val issuer = issuers.firstOrNull { t.contains(it.lowercase(Locale.UK)) } ?: return null
        val isBill =
            t.contains("direct debit") && listOf("take", "collect", "will be paid", "due").any { t.contains(it) }
        val isBalance = !isBill && t.contains("balance")
        if (!isBill && !isBalance) return null
        // The sum after "direct debit" or "balance" when there is one, else the first in the alert.
        val from = if (isBill) t.indexOf("direct debit") else t.indexOf("balance")
        val m = amount.find(all, from.coerceAtLeast(0)) ?: amount.find(all) ?: return null
        val p = Read.money(m.groupValues[2])?.takeIf { it > 0 } ?: return null
        var due = ""
        if (isBill)
            Regex("\\bon\\s+(\\d{1,2})(?:st|nd|rd|th)?\\s+([A-Za-z]{3,9})(?:\\s+(\\d{4}))?").find(all)?.let { d ->
                val y = d.groupValues[3].ifEmpty { day.year.toString() }
                var date = Read.day(d.groupValues[1] + " " + d.groupValues[2] + " " + y)?.let { LocalDate.parse(it) }
                if (date != null && d.groupValues[3].isEmpty() && date.isBefore(day.minusDays(7)))
                    date = date.plusYears(1)
                due = date?.toString() ?: ""
            }
        return Card(issuer, if (isBill) "bill" else "balance", p, due)
    }

    /** [d] with a card alert's news put in. */
    fun apply(d: Debt, c: Card, day: LocalDate): Debt =
        if (c.kind == "bill") d.copy(bill = c.pence, billDue = c.due.ifEmpty { day.toString() })
        else d.copy(balance = c.pence, balanceDay = day.toString())

    /**
     * Another app's notice of the same money (Curve, then the card's bank, then an emailed receipt): same sum, a day
     * either side.
     */
    fun twin(t: Txn, have: List<Txn>): Txn? {
        val d = runCatching { LocalDate.parse(t.day) }.getOrNull() ?: return null
        return have.firstOrNull { h ->
            h.source == "notice" &&
                h.pence == t.pence &&
                h.account != t.account &&
                runCatching { abs(ChronoUnit.DAYS.between(LocalDate.parse(h.day), d)) <= 1 }.getOrDefault(false)
        }
    }

    /** A shop name that is really part of a sentence ("let you know that we'll take a Direct De"). */
    fun sentence(text: String): Boolean = text.trim().lowercase(Locale.UK).substringBefore(' ') in notShop

    /**
     * Notices read some time ago, tidied by today's rules: sentences read as shops taken out, the same money told by
     * two apps kept once (with the better name), and "Other" put in a category where the shop words now say one.
     */
    fun tidy(list: List<Txn>, learned: Map<String, String>): List<Txn> {
        val kept = ArrayList<Txn>()
        for (t in list.sortedBy { it.day }) {
            if (t.source == "notice" && sentence(t.text)) continue
            val twin = if (t.source == "notice") twin(t, kept) else null
            if (twin != null) {
                if (twin.text == "Payment" && t.text != "Payment")
                    kept[kept.indexOf(twin)] = twin.copy(text = t.text, category = Cats.guess(t.text, t.pence, learned))
                continue
            }
            kept += if (t.category == "Other") t.copy(category = Cats.guess(t.text, t.pence, learned)) else t
        }
        return kept.sortedByDescending { it.day }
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
        val t = text.replace(Regex("[0-9]{3,}"), "").replace(Regex("\\s+"), " ").trim().take(40)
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
