// v2026.12.31
package art.kquinn.kuemoney

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

object CreditPage {
    /** Free places to see a score, and to check eligibility without leaving a mark on the file. */
    private val links =
        listOf(
            Triple("Experian", "Your Experian score, free", "https://www.experian.co.uk"),
            Triple("ClearScore", "Your Equifax score, free", "https://www.clearscore.com"),
            Triple("Credit Karma", "Your TransUnion score, free", "https://www.creditkarma.co.uk"),
            Triple(
                "MoneySavingExpert eligibility",
                "Cards and loans you're likely to get, without affecting your score",
                "https://www.moneysavingexpert.com/eligibility/",
            ),
            Triple("StepChange", "Free debt advice, before taking a consolidation loan", "https://www.stepchange.org"),
            Triple(
                "MoneyHelper",
                "Free, impartial money guidance (government-backed)",
                "https://www.moneyhelper.org.uk",
            ),
        )

    /** The quickest way out of what is owed: two orders to pay in, beside paying only the least. */
    @Composable
    private fun Clearing(debts: List<Debt>) {
        val live = debts.filter { it.balance > 0 }
        if (live.isEmpty()) return
        KueSettings.GroupLabel("Clear it all", K.look, Modifier.padding(top = 16.dp, bottom = 6.dp))
        if (live.any { it.minimum <= 0 }) {
            Words("Put in the least each one takes a month, and the quickest way out is worked out here.", 13, K.Soft)
            return
        }
        val extra = Books.ahead.extra
        var typed by rememberSaveable { mutableStateOf(Parts.typed(extra)) }
        Bits.Field("How much more a month could you pay?", typed, "50", number = true) {
            typed = it
            Sums.pence(it)?.let { p -> Books.look { b -> b.copy(extra = p) } }
        }
        val least = Ahead.clear(live, 0, true)
        val dear = Ahead.clear(live, extra, true)
        val small = Ahead.clear(live, extra, false)
        Spacer(Modifier.height(8.dp))
        if (dear == null) {
            Words("At this rate the interest grows faster than it is paid off. StepChange, below, gives free advice.", 15, Parts.Bad)
            return
        }
        Words("Clear in " + Ahead.long(dear.months), 20, Parts.Good, bold = true)
        if (least != null && extra > 0)
            Words(
                Ahead.long(least.months - dear.months) + " sooner, and " + Sums.money(least.interest - dear.interest) + " less interest, than only the minimums.",
                13,
                K.Soft,
            )
        else if (least == null) Words("The minimums alone would never clear it.", 13, K.Soft)
        Words(
            "Pay the minimum on each, and everything over that on the first here. As one is cleared, its money goes to the next.",
            13,
            K.Soft,
            modifier = Modifier.padding(top = 6.dp),
        )
        for ((i, o) in dear.order.withIndex()) Parts.Line((i + 1).toString() + ". " + o.first, "gone in " + Ahead.long(o.second))
        if (small != null && live.size > 1 && small.order.first().second < dear.order.first().second)
            Words(
                "Or the smallest first: " + small.order.first().first + " is gone in " + Ahead.long(small.order.first().second) + ", for " + Sums.money(small.interest - dear.interest) + " more interest. Some people keep going better that way.",
                13,
                K.Soft,
            )
    }

    @Composable
    fun Show(onOpen: (Screen) -> Unit) {
        val context = LocalContext.current
        val look = K.look
        val today = LocalDate.now()
        val debts = Books.debts.toList()
        val scores = Books.scores.toList()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // Scores.
            val latest = Agencies.all.mapNotNull { (a, _) -> scores.filter { it.agency == a }.maxByOrNull { it.day } }
            Parts.Hero {
                Words("Credit score", 13, K.Soft)
                if (latest.isEmpty()) {
                    Words("Not added yet", 24, bold = true)
                    Words(
                        "Read it free from Experian, ClearScore or Credit Karma (below) and add it here to watch it over time.",
                        13,
                        K.Soft,
                    )
                }
                for (s in latest) {
                    val history = scores.filter { it.agency == s.agency }.sortedBy { it.day }
                    val before = history.dropLast(1).lastOrNull()
                    val change = if (before != null) s.score - before.score else 0
                    Row {
                        Words(s.agency, 15, modifier = Modifier.weight(1f))
                        Words(s.score.toString() + " / " + Agencies.top(s.agency), 15, bold = true)
                    }
                    Words(
                        Sums.nice(s.day) +
                            if (change != 0) " · " + (if (change > 0) "up " else "down ") + abs(change) else "",
                        12,
                        if (change > 0) Parts.Good else if (change < 0) Parts.Bad else K.Soft,
                    )
                    Parts.Bar(s.score.toFloat() / Agencies.top(s.agency))
                    if (history.size >= 2)
                        Parts.Chart(
                            history.map { it.score.toLong() },
                            history.minOf { it.score }.toLong() - 10,
                            history.maxOf { it.score }.toLong() + 10,
                        )
                    Spacer(Modifier.height(8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Add a score", icon = KueSettings.Icons.PLUS) { onOpen(Screen.ScoreEdit("")) }
                if (scores.isNotEmpty())
                    Button("Edit scores", icon = KueSettings.Icons.EDIT) { onOpen(Screen.ScoreEdit("list")) }
            }

            Clearing(debts)

            // Cards and loans.
            val owed = debts.sumOf { it.balance }
            val interest = debts.sumOf { Owed.interestMonthly(it) }
            KueSettings.GroupLabel(
                "Cards and loans · " + Sums.money(owed),
                look,
                Modifier.padding(top = 16.dp, bottom = 4.dp),
            )
            if (debts.isEmpty())
                Words(
                    "Add credit cards and loans to see what they cost a month and the cheapest order to clear them.",
                    13,
                    K.Soft,
                )
            else {
                Parts.Line("Interest, about", Sums.money(interest) + " a month", if (interest > 0) Parts.Bad else K.Ink)
                val limits = debts.filter { it.kind == "Credit card" && it.limit > 0 }
                if (limits.isNotEmpty()) {
                    val used = (limits.sumOf { it.balance } * 100 / limits.sumOf { it.limit }).toInt()
                    Parts.Line("Card limits used", "$used%", if (used > 75) Parts.Bad else K.Ink)
                }
            }
            for (d in debts.sortedByDescending { it.apr }) {
                val i = Owed.interestMonthly(d)
                val payoff = if (d.minimum > 0) Owed.payoff(d, d.minimum) else null
                val detail =
                    listOfNotNull(
                            if (d.apr > 0) "%.1f".format(Locale.UK, d.apr) + "% APR" else "0%",
                            Owed.used(d)?.let { "$it% of limit" },
                            if (i > 0) Sums.money(i) + " interest a month" else null,
                            if (d.minimum > 0)
                                when {
                                    payoff == null -> "the minimum doesn't clear it"
                                    payoff.first <= 1 -> "clear next month"
                                    else -> "clear in " + years(payoff.first) + " at the minimum"
                                }
                            else null,
                            Sums.daysTo(d.promoEnds, today)
                                ?.takeIf { it >= 0 }
                                ?.let { "0% ends " + Sums.nice(d.promoEnds) },
                            if (d.bill > 0)
                                "bill " +
                                    Sums.money(d.bill) +
                                    (if (d.billDue.isNotEmpty()) " taken " + Sums.nice(d.billDue) else "")
                            else null,
                            if (d.balanceDay.isNotEmpty()) "balance as of " + Sums.nice(d.balanceDay) else null,
                        )
                        .joinToString(" · ")
                Parts.Item(MoreIcons.CARD, d.name, detail, Sums.money(d.balance), d.kind) {
                    onOpen(Screen.DebtEdit(d.id))
                }
            }
            Button("Add a card or loan", icon = KueSettings.Icons.PLUS) { onOpen(Screen.DebtEdit("")) }

            // Switching and consolidating.
            if (debts.any { it.apr > 0 && it.balance > 0 }) {
                KueSettings.GroupLabel("Paying less interest", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                Words(
                    "A 0% balance transfer card moves card debt somewhere it costs nothing for a while, usually for a one-off fee. A consolidation loan puts several debts into one payment, which only helps if its rate is lower than what you pay now. Check eligibility first: it leaves no mark on your credit file.",
                    13,
                    K.Soft,
                )
            }

            KueSettings.GroupLabel("Free checks and advice", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
            for ((name, what, url) in links) Parts.Item(KueSettings.Icons.OPEN, name, what) { Parts.open(context, url) }
            Words(
                "KueMoney isn't a lender or a broker, isn't paid for these links, and doesn't give financial advice.",
                12,
                K.Soft,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    /** "2 years 3 months", "8 months". */
    fun years(months: Int): String {
        val y = months / 12
        val m = months % 12
        return listOfNotNull(
                if (y > 0) "$y year" + (if (y == 1) "" else "s") else null,
                if (m > 0) "$m month" + (if (m == 1) "" else "s") else null,
            )
            .joinToString(" ")
    }
}

/** A credit card or loan. */
object DebtPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val old = Books.debts.firstOrNull { it.id == id }
        var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
        var kind by rememberSaveable { mutableStateOf(old?.kind ?: "Credit card") }
        var balance by rememberSaveable { mutableStateOf(Parts.typed(old?.balance ?: 0)) }
        var limit by rememberSaveable { mutableStateOf(Parts.typed(old?.limit ?: 0)) }
        var apr by rememberSaveable {
            mutableStateOf(old?.apr?.takeIf { it > 0 }?.let { "%.1f".format(Locale.UK, it) } ?: "")
        }
        var minimum by rememberSaveable { mutableStateOf(Parts.typed(old?.minimum ?: 0)) }
        var promo by rememberSaveable { mutableStateOf(old?.promoEnds ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Add a card or loan" else old.name, onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Words("Names only, never card or account numbers.", 13, K.Soft)
                Bits.Field("Name", name, "Barclaycard") { name = it.take(40) }
                Parts.Chips("Kind", listOf("Credit card", "Loan", "Overdraft", "Buy now pay later", "Other"), kind) {
                    kind = it
                }
                Bits.Field("Owed now", balance, Sums.money(125000), number = true) { balance = it.take(12) }
                if (kind == "Credit card" || kind == "Overdraft")
                    Bits.Field("Limit", limit, Sums.money(300000), number = true) { limit = it.take(12) }
                Bits.Field("Interest rate (APR %)", apr, "24.9", number = true) { apr = it.take(6) }
                Bits.Field("Minimum or monthly payment", minimum, Sums.money(3500), number = true) {
                    minimum = it.take(12)
                }
                if (kind == "Credit card")
                    Bits.DateRow("0% deal ends", promo, "No 0% deal", clear = true) { promo = it }
                Words("The monthly payment is counted in your budget under Housing and debts.", 12, K.Soft)
                if (said.isNotEmpty()) Words(said, 15, Parts.Bad)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) {
                        val b = Sums.pence(balance)
                        val l = Sums.pence(limit)
                        val m = Sums.pence(minimum)
                        val r = apr.replace("%", "").trim().ifEmpty { "0" }.toDoubleOrNull()
                        when {
                            name.isBlank() -> said = "Give it a name."
                            b == null || l == null || m == null -> said = "One of the sums isn't money."
                            r == null || r < 0 || r > 200 -> said = "The rate should be a number like 24.9."
                            else -> {
                                val base = old ?: Debt(id = Books.newId())
                                Books.putDebt(
                                    base.copy(
                                        name = name.trim(),
                                        kind = kind,
                                        balance = b,
                                        limit = l,
                                        apr = r,
                                        minimum = m,
                                        promoEnds = promo,
                                        balanceDay =
                                            if (b != base.balance) LocalDate.now().toString() else base.balanceDay,
                                    )
                                )
                                Money.told = name.trim() + " saved."
                                onBack()
                            }
                        }
                    }
                    Button("Not now", onClick = onBack)
                }
                if (old != null)
                    Button("Remove", icon = KueSettings.Icons.BIN) {
                        Books.debts.removeAll { it.id == old.id }
                        Books.saveDebts()
                        Money.told = old.name + " removed."
                        onBack()
                    }
            }
        }
    }
}

/** A credit score reading; "list" shows them all to remove one. */
object ScorePage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        if (id == "list") {
            All(onBack)
            return
        }
        var agency by rememberSaveable { mutableStateOf(Books.scores.maxByOrNull { it.day }?.agency ?: "Experian") }
        var score by rememberSaveable { mutableStateOf("") }
        var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var said by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxSize()) {
            Title("Add a score", onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Parts.Chips("From", Agencies.all.map { it.first }, agency) { agency = it }
                Bits.Field("Score (out of " + Agencies.top(agency) + ")", score, "", number = true) {
                    score = it.filter { c -> c.isDigit() }.take(4)
                }
                Bits.DateRow("Day", day, "Choose the date", clear = false) { day = it }
                if (said.isNotEmpty()) Words(said, 15, Parts.Bad)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) {
                        val n = score.toIntOrNull()
                        if (n == null || n < 0 || n > Agencies.top(agency))
                            said = "A score from 0 to " + Agencies.top(agency) + "."
                        else {
                            Books.putScore(Score(Books.newId(), agency, n, day))
                            Money.told = "Score saved."
                            onBack()
                        }
                    }
                    Button("Not now", onClick = onBack)
                }
            }
        }
    }

    @Composable
    private fun All(onBack: () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Title("Scores", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                if (Books.scores.isEmpty()) Words("None yet.", 13, K.Soft)
                for (s in Books.scores.toList().sortedByDescending { it.day }) Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Words(s.agency + " · " + s.score, 15, bold = true)
                        Words(Sums.nice(s.day), 12, K.Soft)
                    }
                    KueSettings.CloseButton(K.look, "Remove", 40.dp) {
                        Books.scores.removeAll { it.id == s.id }
                        Books.saveScores()
                    }
                }
            }
        }
    }
}
