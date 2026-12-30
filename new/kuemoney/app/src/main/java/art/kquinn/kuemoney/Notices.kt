// v2026.12.30.2
package art.kquinn.kuemoney

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * Reads a bank or card app's notification: how much moved, which way, and who it was with. Banks word them each in
 * their own way, so it goes by what the sentence with the sum in it says rather than by whose it is. Where that doesn't
 * say which way the money went the person is asked, once for each wording.
 */
object Notices {
    /**
     * [pence]: below nought is money out. [sure]: the words said which way it went. [wording]: the words with the sum
     * and the names taken out, which the person's answer is remembered by. [card]: the card it was paid with, when a
     * wallet says so. [other]: the sum as it was written, when it is only told in another country's money.
     */
    data class Got(
        val pence: Long,
        val text: String,
        val raw: String = "",
        val sure: Boolean = true,
        val wording: String = "",
        val card: String = "",
        val other: String = "",
    )

    /** What the person said of a wording. */
    const val OUT = "out"
    const val IN = "in"
    const val NOT_MONEY = "no"

    // The words banks use. Those of other languages stand after the English ones.

    private fun anyOf(vararg words: String) =
        Regex("(?<![\\p{L}\\d])(?:" + words.joinToString("|") + ")(?![\\p{L}\\d])")

    private val secret =
        anyOf(
            "one[- ]time",
            "passcode",
            "security code",
            "verification",
            "otp",
            "code is",
            "never share",
            "(?:do not|don't) share",
        )

    private val failed =
        anyOf(
            "declined",
            "failed",
            "unsuccessful",
            "rejected",
            "refused",
            "could(?: not|n't)",
            "can(?:not|'t)",
            "unable",
            "was(?: not|n't)",
            "not (?:been|gone|enough)",
            "insufficient",
            "blocked",
            "cancell?ed",
            "stopped",
            "expired",
            // Curve moving a payment made before to another card.
            "go back in time",
            "abgelehnt",
            "refusé",
            "rechazad[oa]",
            "rifiutat[oa]",
            "geweigerd",
            "recusad[oa]",
        )

    /** Money still to move, or what is owed. */
    private val later =
        anyOf(
            "will",
            "(?:we|it|they|you)'ll",
            "going to",
            "due",
            "upcoming",
            "tomorrow",
            "scheduled",
            "reminder",
            "coming up",
            "about to",
            "please pay",
            "pay by",
            "minimum payment",
            "statement",
            "bill is ready",
            "let you know",
        )

    /** Asking for a yes, or somebody asking for money. */
    private val asking =
        anyOf(
            "approve",
            "confirm",
            "authori[sz]e",
            "verify",
            "request(?:ed|s)?",
            "asked (?:you )?for",
            "was this you",
            "is this you",
            "did you",
            "do you recogni[sz]e",
        )

    private val offer =
        anyOf(
            "offers?",
            "win",
            "won",
            "prize",
            "earn(?:ed|ing)?",
            "up to",
            "save",
            "refer",
            "invite",
            "rewards?",
            "bonus",
            "vouchers?",
            "discount",
            "off",
            "switch",
            "apply",
            "limit",
            "could",
            "when you",
            "interest rate",
            "cashback",
        )

    private val incoming =
        anyOf(
            "received",
            "paid in(?:to)?",
            "refund(?:ed)?",
            "credited",
            "sent you",
            "paid you",
            "deposit(?:ed)?",
            "money in",
            "incoming",
            "(?:been|were|was) paid(?! (?:from|out|by|to (?!you)))",
            "you'?ve got",
            "you got",
            "has arrived",
            "salary",
            "wages",
            "revers(?:al|ed)",
            "returned",
            "payment from",
            "transfer from",
            "credit from",
            "topped up",
            "added to your",
            "erhalten",
            "gutschrift",
            "gutgeschrieben",
            "geldeingang",
            "erstattung",
            "reçu",
            "crédité",
            "remboursement",
            "recibido",
            "ingreso",
            "abono",
            "devolución",
            "ricevuto",
            "accredito",
            "rimborso",
            "ontvangen",
            "bijgeschreven",
            "recebeu",
            "recebido",
            "reembolso",
            "otrzyma\\p{L}*",
            "wpływ",
            "uznanie",
            "zwrot",
            "mottagit",
            "insättning",
            "modtaget",
            "indsat",
            "mottatt",
            "saapunut",
            "vastaanotit",
        )

    private val outgoing =
        anyOf(
            "spent",
            "spend",
            "paid",
            "payment",
            "sent",
            "purchased?",
            "bought",
            "withdr[ae]w(?:n|al)?",
            "charged?",
            "debit(?:ed)?",
            "money out",
            "left your",
            "gone out",
            "taken",
            "transfer(?:red)?",
            "transaction",
            "moved",
            "was used",
            "used (?:for|at)",
            "standing order",
            "cash machine",
            "atm",
            "contactless",
            "bezahlt",
            "\\p{L}*zahlung",
            "abbuchung",
            "lastschrift",
            "überwiesen",
            "ausgegeben",
            "payé",
            "paiement",
            "achat",
            "prélèvement",
            "retrait",
            "dépensé",
            "compra",
            "pago",
            "pagado",
            "cargo",
            "gastado",
            "enviado",
            "pagato",
            "pagamento",
            "acquisto",
            "addebito",
            "prelievo",
            "speso",
            "betaald",
            "betaling",
            "afgeschreven",
            "pagou",
            "levantamento",
            "gastou",
            "płatność",
            "zapłacono",
            "obciążenie",
            "wypłata",
            "köp",
            "betalat",
            "betalning",
            "uttag",
            "køb",
            "kjøp",
            "betalt",
            "hævet",
            "osto",
            "maksu",
            "maksoit",
        )

    /** What stands before a sum that is a balance, a total or a saving and not the money that moved. */
    private val aside =
        Regex(
            "(?:balance|available|remaining|left|limit|total|so far|save[ds]?|round(?:ed)?[- ]?up|fees?|saldo|solde|" +
                "kontostand|verfügbar|disponible)\\b[^.]*$"
        )
    private val asideAfter =
        Regex(
            "^\\s*(?:today|so far|this (?:week|month|year)|left|available|remaining|in total|balance|off|cashback|fee)\\b"
        )

    // Sums of money

    private class Sum(val pence: Long, val sign: Char?, val at: IntRange, val other: String = "")

    private const val NUMBER = "(\\d{1,3}(?:[,.\\s']\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)(?![\\d%])"
    private val known = HashMap<Area, Regex>()

    private fun sums(text: String, area: Area): List<Sum> {
        val pattern =
            known.getOrPut(area) {
                val mark = "(?:" + Regex.escape(area.sign) + "|" + area.money + ")"
                Regex(
                    "([-+−–])?\\s?(?<![\\p{L}\\d])$mark\\s?([-+−–])?\\s?$NUMBER|([-+−–])?\\s?(?<![\\d.,])$NUMBER\\s?$mark(?![\\p{L}\\d])"
                )
            }
        return pattern
            .findAll(text)
            .mapNotNull { m ->
                val g = m.groupValues
                val pence = Read.amount(g[3].ifEmpty { g[5] }) ?: return@mapNotNull null
                val sign = (g[1] + g[2] + g[4]).firstOrNull()
                Sum(pence, if (sign == '+') '+' else if (sign != null) '-' else null, m.range)
            }
            .toList()
    }

    private const val MONEYS =
        "[£€$₹¥₺]|EUR|GBP|USD|CAD|AUD|NZD|ZAR|INR|SGD|CHF|DKK|SEK|NOK|ISK|PLN|HUF|CZK|RON|BGN|TRY|THB|JPY|HKD|AED|" +
            "MXN|BRL|ILS|MAD|EGP|MYR|IDR|PHP"
    private val otherMoney =
        Regex(
            "(?<![\\p{L}\\d])(?:$MONEYS)\\s?$NUMBER|(?<![\\d.,])$NUMBER\\s?(?:$MONEYS|kr|zł|Kč|Ft|lei)(?![\\p{L}\\d])"
        )

    /** The sums in some words that are in another country's money. */
    private fun others(text: String): List<Sum> =
        otherMoney
            .findAll(text)
            .mapNotNull { m ->
                Read.amount(m.groupValues[1].ifEmpty { m.groupValues[2] })?.let { Sum(it, null, m.range, m.value) }
            }
            .toList()

    /** The first sum that is the money that moved, and the sentence it is in. */
    private fun moved(sentences: List<String>, sums: (String) -> List<Sum>): Pair<String, Sum>? =
        sentences.firstNotNullOfOrNull { s ->
            val low = s.lowercase(Locale.UK)
            sums(s)
                .firstOrNull {
                    !aside.containsMatchIn(low.substring(0, it.at.first)) &&
                        !asideAfter.containsMatchIn(low.substring(it.at.last + 1))
                }
                ?.let { s to it }
        }

    // Reading

    private val pictures = Regex("[\\p{So}\\p{Sk}\\p{Cs}\\x{FE0F}\\x{200B}-\\x{200F}\\x{2060}\\x{1F000}-\\x{1FAFF}]")

    private fun clean(text: String): String =
        text
            .replace(pictures, " ")
            .replace('’', '\'')
            .replace(Regex("[\\s\\x{00A0}\\x{202F}\\x{2009}&&[^\n]]+"), " ")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()

    private val sentenceEnd = Regex("(?<=[.!?])\\s+(?=[\\p{Lu}£€$\"'])|\n+|\\s+[·|]\\s+")

    /**
     * What a notification says moved, or null when it says nothing did. [bank]: whose app it is, when it is known.
     * [learned]: the person's answers, by wording.
     */
    fun read(
        title: String,
        body: String,
        area: Area = UK,
        bank: Bank? = null,
        learned: Map<String, String> = emptyMap(),
    ): Got? {
        val head = clean(title)
        val text = clean(body)
        val all = (head + "\n" + text).trim()
        if (secret.containsMatchIn(all.lowercase(Locale.UK))) return null
        val sentences = all.split(sentenceEnd).filter { it.isNotBlank() }
        val (sentence, sum) = moved(sentences) { sums(it, area) } ?: moved(sentences, ::others) ?: return null
        if (sum.pence == 0L) return null
        val raw = (head + ". " + text.replace("\n", ". ")).take(200)
        val said = (if (sentence == head) head else "$head\n$sentence").lowercase(Locale.UK)
        val inSaid = incoming.containsMatchIn(said)
        val outSaid = outgoing.containsMatchIn(said)
        if (failed.containsMatchIn(said) || later.containsMatchIn(said) || asking.containsMatchIn(said)) return null
        val low = sentence.lowercase(Locale.UK)
        val moved = incoming.containsMatchIn(low) || outgoing.containsMatchIn(low)
        if (offer.containsMatchIn(low) && !moved) return null

        val wallet = if (bank?.isWallet == true) cardIn(sentence.substring(sum.at.last + 1)) else ""
        val way =
            when {
                inSaid && sum.sign != '-' -> IN
                outSaid || sum.sign == '-' || wallet.isNotEmpty() -> OUT
                sum.sign == '+' -> IN
                // "£7.10 at Boots", from a bank
                bank != null && atShop.containsMatchIn(sentence.substring(sum.at.last + 1)) -> OUT
                else -> ""
            }
        val name = name(head, sentence, sum, way != IN, bank, sentences)
        val wording = wording(head, sentence, name)
        val answer = learned[wording]
        if (answer == NOT_MONEY) return null
        val out = (answer ?: way) != IN
        val sure = answer != null || way.isNotEmpty()
        return Got(if (out) -sum.pence else sum.pence, name, raw, sure, wording, wallet, sum.other)
    }

    private val atShop = Regex("^\\s+at\\s+\\S")

    /** "with Barclays Visa ••1234", as Google Wallet puts it after the sum. */
    private fun cardIn(after: String): String =
        Regex("^\\s*(?:with|using|on|–|-|,)\\s+(.{2,40})").find(after)?.groupValues?.get(1)?.trim() ?: ""

    // Who it was with

    private val stop =
        "(?=\\s+(?:on|using|with|via|from your|from account|has|have|was|were|is|by|for|of|ending|ref|in|and)\\b" +
            "|\\s+[-–(]|[,;!?(]|\\.(?:\\s|$)|\\s*[£€$₹]|$)"
    private val withWhom = Regex("\\b(?:at|to)\\s+(.+?)$stop", RegexOption.IGNORE_CASE)
    private val fromWhom = Regex("\\bfrom\\s+(.+?)$stop", RegexOption.IGNORE_CASE)
    private val sender = Regex("^(.{2,40}?)\\s+(?:has\\s+|just\\s+)?(?:sent|paid)\\s+you\\b", RegexOption.IGNORE_CASE)
    private val abroad =
        Regex(
            "(?<![\\p{L}\\d])(?:bei|an|chez|à|presso|bij|aan|hos|til|till|em|en|von|van|från|fra|da)\\s+(\\p{Lu}.+?)$stop"
        )

    /** Words a name doesn't start with: "to your account", "at a cash machine". */
    private val notNames =
        setOf(
            "a",
            "account",
            "an",
            "avoid",
            "be",
            "check",
            "date",
            "day",
            "find",
            "get",
            "help",
            "it",
            "keep",
            "let",
            "make",
            "manage",
            "our",
            "pay",
            "see",
            "stop",
            "take",
            "that",
            "this",
            "us",
            "use",
            "view",
            "we",
            "you",
            "your",
        )

    /** Whether some words are part of a sentence and not a name ("let you know that we'll take a Direct De"). */
    fun sentence(text: String): Boolean {
        val first = text.trim().substringBefore(' ')
        // "The Range" is a shop; "the card" isn't.
        if (first.equals("the", ignoreCase = true)) return text.trim().drop(4).firstOrNull()?.isUpperCase() != true
        return first.lowercase(Locale.UK) in notNames
    }

    private val titleWords =
        anyOf(
            "payments?",
            "transactions?",
            "alerts?",
            "notifications?",
            "money",
            "cards?",
            "accounts?",
            "debit",
            "credit",
            "purchases?",
            "spending",
            "spent",
            "received",
            "transfers?",
            "balance",
            "cash",
            "refund",
            "standing order",
            "update",
            "bank",
            "you",
            "your",
            "new",
        )

    private fun isTitle(head: String, bank: Bank?): Boolean {
        val low = head.lowercase(Locale.UK)
        val own = bank?.name?.lowercase(Locale.UK)?.removeSuffix(" bank")
        return head.isEmpty() ||
            head.length > 40 ||
            titleWords.containsMatchIn(low) ||
            outgoing.containsMatchIn(low) ||
            incoming.containsMatchIn(low) ||
            head.any { it in "£€$₹" } ||
            (own != null && low.startsWith(own))
    }

    /** A sentence that only says who: "At Tesco on card ending 1234". */
    private val onlyWhom = Regex("^(?:at|to|from)\\s", RegexOption.IGNORE_CASE)

    private fun name(
        head: String,
        sentence: String,
        sum: Sum,
        out: Boolean,
        bank: Bank?,
        all: List<String>,
    ): String {
        fun named(words: String): String? {
            val found = if (out) withWhom.findAll(words) else sender.findAll(words) + fromWhom.findAll(words)
            return (found + abroad.findAll(words))
                .map { it.groupValues[1].trim(' ', '.', ':', '"', '\'') }
                .firstOrNull {
                    it.length > 1 && !sentence(it) && it.first().let { c -> c.isLetterOrDigit() }
                }
        }
        val shop =
            named(sentence)
                ?: head.takeIf { !isTitle(it, bank) }
                ?: named(head)
                ?: all.filter { onlyWhom.containsMatchIn(it) }.firstNotNullOfOrNull { named(it) }
                ?: about(head + " " + sentence.removeRange(sum.at))
        return Hunter.nice(shop).ifBlank { "Payment" }
    }

    /** What a payment with nobody named in it was. */
    private fun about(words: String): String {
        val low = words.lowercase(Locale.UK)
        return listOf(
                "direct debit" to "Direct Debit",
                "standing order" to "Standing order",
                "cash" to "Cash",
                "atm" to "Cash",
                "withdr" to "Cash",
                "interest" to "Interest",
                "salary" to "Salary",
                "wages" to "Wages",
                "refund" to "Refund",
            )
            .firstOrNull { low.contains(it.first) }
            ?.second ?: "Payment"
    }

    /**
     * The words of a notification with its sums, numbers and names taken out: the same for every payment told alike.
     */
    private fun wording(head: String, sentence: String, name: String): String {
        val names = name.lowercase(Locale.UK).split(' ').toSet()
        return (if (sentence == head) head else "$head $sentence")
            .lowercase(Locale.UK)
            .split(Regex("[^\\p{L}']+"))
            .filter { it.length > 1 && it !in names }
            .take(14)
            .joinToString(" ")
    }

    // A card company's alerts

    /** A card company's alert: the bill to be taken by Direct Debit, or the balance now. */
    data class Card(val issuer: String, val kind: String, val pence: Long, val due: String = "")

    /**
     * Reads a card alert; null when it isn't one. It has to be a card's own app, or name a card or a card company: a
     * current account's balance isn't owed. [day] is the day it came, to find the year of "on 2 January".
     */
    fun card(title: String, body: String, day: LocalDate, area: Area = UK, bank: Bank? = null): Card? {
        val all = clean("$title. $body").replace("\n", " ")
        val low = all.lowercase(Locale.UK)
        val issuer = issuer(all, area, bank) ?: return null
        val isBill =
            low.contains("direct debit") && listOf("take", "collect", "will be paid", "due").any { low.contains(it) }
        val isBalance = !isBill && low.contains("balance")
        if (!isBill && !isBalance) return null
        // The sum after "direct debit" or "balance" when there is one, else the first in the alert.
        val from = low.indexOf(if (isBill) "direct debit" else "balance")
        val sums = sums(all, area)
        val sum = sums.firstOrNull { it.at.first >= from } ?: sums.firstOrNull() ?: return null
        if (sum.pence == 0L) return null
        return Card(issuer, if (isBill) "bill" else "balance", sum.pence, if (isBill) dueDay(all, day) else "")
    }

    private fun issuer(all: String, area: Area, bank: Bank?): String? {
        if (bank?.isCard == true) return bank.name
        val named = Banks.named(all, area) ?: return null
        return named.name.takeIf { named.isCard || all.contains("credit card", ignoreCase = true) }
    }

    private fun dueDay(all: String, day: LocalDate): String {
        val on = Regex("\\bon\\s+(\\d{1,2})(?:st|nd|rd|th)?\\s+([A-Za-z]{3,9})(?:\\s+(\\d{4}))?").find(all) ?: return ""
        val (d, month, year) = on.destructured
        val date = Read.day(d + " " + month + " " + year.ifEmpty { day.year.toString() }) ?: return ""
        val found = LocalDate.parse(date)
        val past = year.isEmpty() && found.isBefore(day.minusDays(7))
        return (if (past) found.plusYears(1) else found).toString()
    }

    /** [d] with a card alert's news put in. */
    fun apply(d: Debt, c: Card, day: LocalDate): Debt =
        if (c.kind == "bill") d.copy(bill = c.pence, billDue = c.due.ifEmpty { day.toString() })
        else d.copy(balance = c.pence, balanceDay = day.toString())

    // The same money told of twice

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /**
     * The movement that [t] tells of again: another app's notice of the same payment (a wallet's, then the bank's, then
     * an emailed receipt), or the same app's put up again. Two coffees at the same price on one day stay two.
     */
    fun twin(t: Txn, have: List<Txn>): Txn? = have.firstOrNull { h ->
        h.source == "notice" && h.pence == t.pence && again(h, t)
    }

    private fun again(a: Txn, b: Txn): Boolean {
        val apart = daysApart(a.day, b.day) ?: return false
        // Kept without the time it came: another account's, on the same day or the next.
        if (a.at == 0L || b.at == 0L) return a.account != b.account && apart <= 1
        val gap = abs(a.at - b.at)
        if (a.app == b.app) return gap < MINUTE && a.text == b.text
        return gap <= 10 * MINUTE || (gap <= 36 * HOUR && alike(a.text, b.text))
    }

    /**
     * Notices read some time ago, tidied by today's rules: sentences read as shops taken out, the same money told by
     * two apps kept once (with the better name), and "Other" put in a category where the shop words now say one.
     */
    fun tidy(list: List<Txn>, learned: Map<String, String>): List<Txn> {
        val kept = ArrayList<Txn>()
        for (t in list.sortedBy { it.day }) {
            if (t.source == "notice" && sentence(t.text)) continue
            val twin = if (t.source == "notice") twin(t, kept)?.takeIf { Passing.apart(it, t) == null } else null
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
