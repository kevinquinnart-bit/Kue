// v2026.12.30
package art.kquinn.kuemoney

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

object BudgetPage {
    /** Everyone; "-" = shared only; else one person or property. */
    private const val ALL = ""

    @Composable
    fun Show(onOpen: (Screen) -> Unit) {
        val look = K.look
        val today = LocalDate.now()
        val lines = Books.lines.toList()
        val payments = Money.payments.toList()
        val debts = Books.debts.toList()
        val txns = Books.txns.toList()
        val allRows = Budget.rows(lines, payments, debts)
        val whos = Budget.whos(lines, payments)
        var col by rememberSaveable { mutableStateOf(ALL) }
        if (col != ALL && col != "-" && col !in whos) col = ALL
        val rows =
            when (col) {
                ALL -> allRows
                "-" -> allRows.filter { it.who.isEmpty() }
                else -> allRows.filter { it.who == col }
            }
        val total = Budget.totals(rows)

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (whos.isNotEmpty())
                FlowRow(
                    Modifier.padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KueSettings.SubChip("Everyone", col == ALL, look) { col = ALL }
                    for (w in whos) KueSettings.SubChip(w, col == w, look) { col = w }
                    if (allRows.any { it.who.isEmpty() }) KueSettings.SubChip("Shared", col == "-", look) { col = "-" }
                }
            Parts.Hero {
                Words(if (total.left >= 0) "Left each month" else "Short each month", 13, K.Soft)
                Words(
                    Sums.money(abs(total.left)),
                    32,
                    if (total.inMonth == 0L) K.Ink else if (total.left < 0) Parts.Bad else Parts.Good,
                    bold = true,
                )
                Spacer(Modifier.height(8.dp))
                Parts.Line("Money in", Sums.money(total.inMonth))
                Parts.Line("Money out", Sums.money(total.outMonth))
                if (total.inMonth > 0) {
                    Spacer(Modifier.height(8.dp))
                    Parts.Bar(total.outMonth.toFloat() / total.inMonth)
                    Words(
                        (total.outMonth * 100 / total.inMonth).toString() + "% of money in goes out",
                        12,
                        K.Soft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                // One column per person or property, as on a paper sheet.
                if (col == ALL && whos.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row {
                        for (h in listOf("", "In", "Out", "Left")) Words(
                            h,
                            12,
                            K.Soft,
                            modifier = Modifier.weight(if (h.isEmpty()) 1.6f else 1f),
                        )
                    }
                    for ((w, t) in Budget.byWho(allRows)) Row(Modifier.padding(vertical = 2.dp)) {
                        Words(w.ifEmpty { "Shared" }, 13, modifier = Modifier.weight(1.6f))
                        Words(Sums.money(t.inMonth), 13, modifier = Modifier.weight(1f))
                        Words(Sums.money(t.outMonth), 13, modifier = Modifier.weight(1f))
                        Words(
                            Sums.money(t.left),
                            13,
                            if (t.left < 0) Parts.Bad else K.Ink,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (JointSync.on)
                Words(
                    "Shared with " +
                        JointSync.partner.ifEmpty { "your partner" } +
                        " · " +
                        (if (JointSync.busy) "syncing…"
                        else if (JointSync.problem.isNotEmpty()) JointSync.problem
                        else if (JointSync.last > 0) "synced " + DateUtils.getRelativeTimeSpanString(JointSync.last)
                        else "not synced yet"),
                    12,
                    K.Soft,
                    modifier = Modifier.padding(top = 8.dp),
                )

            UpToDate(lines, payments, txns, today, onOpen)

            for (section in Budget.names) Section(section, rows, lines, txns, today, onOpen, col)

            // Ways to save.
            val hidden = Books.choices.hiddenTips
            val tips = Savings.tips(payments, txns, lines, debts, today).filter { it.key !in hidden }
            KueSettings.GroupLabel("Ways to save", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
            if (tips.isEmpty())
                Words(
                    if (allRows.isEmpty() && txns.isEmpty())
                        "Fill in your budget, or bring in your spending, and ideas to save will show here."
                    else "Nothing stands out right now.",
                    13,
                    K.Soft,
                )
            val possible = tips.sumOf { it.monthly }
            if (possible > 0)
                Words(
                    "Up to about " + Sums.money(possible) + " a month",
                    15,
                    Parts.Good,
                    bold = true,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            for (t in tips) TipRow(t)
            Spacer(Modifier.height(24.dp))
        }
    }

    /** What needs a yes to keep the budget true. Five at a time. */
    @Composable
    private fun UpToDate(
        lines: List<Line>,
        payments: List<Payment>,
        txns: List<Txn>,
        today: LocalDate,
        onOpen: (Screen) -> Unit,
    ) {
        val look = K.look
        var more by rememberSaveable { mutableStateOf(false) }
        val all =
            Budget.updates(
                lines,
                payments,
                txns,
                Books.choices.hiddenTips.toSet(),
                today,
                Books.choices.notSubs.toSet(),
            )
        KueSettings.GroupLabel(
            "Keep it up to date" + if (all.isNotEmpty()) " · " + all.size else "",
            look,
            Modifier.padding(top = 16.dp, bottom = 4.dp),
        )
        if (all.isEmpty()) {
            Words(
                when {
                    lines.isEmpty() && payments.isEmpty() ->
                        "Start below: tap the usual items in each section to add what you have, and add anything else of your own."
                    txns.isEmpty() ->
                        "All set. Bring in your spending (Spending tab) and KueMoney will spot sums that have changed, and money in or out you haven't added."
                    else -> "Nothing has changed. KueMoney checks again as spending comes in."
                },
                13,
                K.Soft,
            )
            return
        }
        fun put(u: Update) = Books.choose { it.copy(hiddenTips = (it.hiddenTips + u.key).takeLast(300)) }
        fun checked(u: Update) {
            Books.lines.firstOrNull { it.id == u.id }?.let { Books.putLine(it.copy(checked = today.toString())) }
        }
        for (u in if (more) all else all.take(5)) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Words(u.title, 15, bold = true)
            Words(u.detail, 13, K.Soft)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                when (u.kind) {
                    "track",
                    "match" -> {
                        Button("Update to " + Sums.money(u.pence), main = true, icon = MoneyIcons.TICK) {
                            Books.lines
                                .firstOrNull { it.id == u.id }
                                ?.let { l ->
                                    Books.putLine(l.copy(pence = u.pence, every = u.every, checked = today.toString()))
                                    Money.told = l.name + " updated."
                                }
                        }
                        Button("Keep as it is") {
                            put(u)
                            checked(u)
                        }
                    }
                    "check" -> {
                        Button("Still right", main = true, icon = MoneyIcons.TICK) { checked(u) }
                        Button("Change it") { onOpen(Screen.LineEdit(u.id, "", "", "", "")) }
                    }
                    "in" -> {
                        Button("Add to money in", main = true, icon = KueSettings.Icons.PLUS) {
                            val name = u.title.removePrefix("Money in found: ")
                            Books.putLine(
                                Line(
                                    Books.newId(),
                                    Budget.IN,
                                    name,
                                    u.pence,
                                    u.every,
                                    match = u.id,
                                    checked = today.toString(),
                                )
                            )
                            Money.told = name + " added to money in."
                        }
                        Button("Leave it out") { put(u) }
                    }
                    "charges" -> {
                        Button("Open Payments", main = true, icon = MoneyIcons.REPEAT) { Ui.tab = "payments" }
                        Button("Hide") { put(u) }
                    }
                }
            }
        }
        if (all.size > 5 && !more) Button("Show " + (all.size - 5) + " more") { more = true }
    }

    /** One section: its rows, its total, and the usual items not added yet. Tap the heading to fold it. */
    @Composable
    private fun Section(
        section: String,
        rows: List<BudgetRow>,
        lines: List<Line>,
        txns: List<Txn>,
        today: LocalDate,
        onOpen: (Screen) -> Unit,
        col: String,
    ) {
        val look = K.look
        val mine = rows.filter { it.section == section }
        val sum = mine.sumOf { it.monthly }
        val open = section !in Books.choices.closed
        Row(
            Modifier.fillMaxWidth()
                .padding(top = 14.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = if (open) "Fold" else "Open") {
                    Books.choose { c ->
                        c.copy(closed = if (open) (c.closed + section).distinct() else c.closed - section)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val turn by
                animateFloatAsState(
                    if (open) 90f else 0f,
                    tween(KueMotion.FOLD),
                    label = "fold",
                )
            Box(Modifier.graphicsLayer { rotationZ = turn }) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
            }
            Spacer(Modifier.width(8.dp))
            Words(section, 15, bold = true, modifier = Modifier.weight(1f))
            Words(
                if (sum == 0L) "" else (if (section == Budget.IN) "" else "-") + Sums.money(sum),
                15,
                if (section == Budget.IN) Parts.Good else K.Ink,
                bold = true,
            )
        }
        KueMotion.Fold(open) {
            Column {
                val monthStart = Plan.monthStart(today)
                for (r in mine) {
                    val line = if (r.kind == "line") lines.firstOrNull { it.id == r.id } else null
                    val detail =
                        listOfNotNull(
                                r.who.ifEmpty { null }?.takeIf { col.isEmpty() },
                                r.note.ifEmpty { null },
                                line
                                    ?.takeIf { it.category.isNotEmpty() && txns.isNotEmpty() }
                                    ?.let {
                                        Sums.money(Plan.spent(txns, monthStart, today, it.category)) +
                                            " spent this month"
                                    },
                                line?.takeIf { it.match.isNotEmpty() }?.let { "follows your bank" },
                            )
                            .joinToString(" · ")
                    val rightDetail =
                        line
                            ?.takeIf { it.every != "month" }
                            ?.let { Sums.money(it.pence) + " " + Sums.everyWords(it.every) } ?: "a month"
                    Parts.Item(
                        null,
                        r.name,
                        detail,
                        Sums.money(r.monthly),
                        rightDetail,
                        rightColour = if (section == Budget.IN) Parts.Good else K.Ink,
                    ) {
                        when (r.kind) {
                            "payment" -> onOpen(Screen.Payment(r.id))
                            "debt" -> onOpen(Screen.DebtEdit(r.id))
                            else -> onOpen(Screen.LineEdit(r.id, "", "", "", ""))
                        }
                    }
                }
                val who = if (col == "-") "" else col
                FlowRow(
                    Modifier.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((name, category) in Budget.missing(section, rows)) KueSettings.SubChip(
                        "+ $name",
                        false,
                        look,
                    ) {
                        onOpen(Screen.LineEdit("", section, name, category, who))
                    }
                    when (section) {
                        Budget.SUBS ->
                            KueSettings.SubChip("+ Add in Payments", false, look) { onOpen(Screen.Payment("")) }
                        "Housing and debts" ->
                            KueSettings.SubChip("+ Credit card or loan", false, look) { onOpen(Screen.DebtEdit("")) }
                    }
                    KueSettings.SubChip("+ Something else", false, look) {
                        onOpen(Screen.LineEdit("", section, "", "", who))
                    }
                }
            }
        }
    }

    @Composable
    private fun TipRow(t: Tip) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            KueSettings.Icon(MoreIcons.BULB, 22.dp, K.Accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(t.title, 15, bold = true)
                Words(t.detail, 13, K.Soft)
            }
            KueSettings.CloseButton(K.look, "Put away", 36.dp) {
                Books.choose { it.copy(hiddenTips = (it.hiddenTips + t.key).takeLast(300)) }
            }
        }
    }
}

/** One budget line. A new one when [id] is blank, started from [section], [name0], [category0] and [who0]. */
object LinePage {
    private val yearly =
        listOf(
            "Christmas and birthdays",
            "Holidays",
            "Car tax",
            "TV Licence",
            "Breakdown cover",
            "Home insurance",
            "Car insurance",
        )

    @Composable
    fun Show(id: String, section: String, name0: String, category0: String, who0: String, onBack: () -> Unit) {
        val look = K.look
        val today = LocalDate.now()
        val old = Books.lines.firstOrNull { it.id == id }
        var name by rememberSaveable { mutableStateOf(old?.name ?: name0) }
        var amount by rememberSaveable { mutableStateOf(Parts.typed(old?.pence ?: 0)) }
        var every by rememberSaveable { mutableStateOf(old?.every ?: if (name0 in yearly) "year" else "month") }
        var sec by rememberSaveable { mutableStateOf(old?.section ?: section.ifEmpty { Budget.OTHER }) }
        var who by rememberSaveable { mutableStateOf(old?.who ?: who0) }
        var category by rememberSaveable { mutableStateOf(old?.category ?: category0) }
        var follow by rememberSaveable { mutableStateOf(old?.match?.isNotEmpty() == true) }
        var said by rememberSaveable { mutableStateOf("") }
        val incoming = sec == Budget.IN
        Column(Modifier.fillMaxSize()) {
            Title(old?.name ?: name0.ifEmpty { "Add to " + sec.lowercase() }, onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (incoming) Words("After tax: what lands in the account.", 13, K.Soft)
                Bits.Field("Name", name, if (incoming) "Wages" else "Gas and electricity") { name = it.take(60) }
                Bits.Field("Amount", amount, Sums.money(12000), number = true) { amount = it.take(12) }
                Parts.Chips("How often", Sums.everies, every) { every = it }
                Sums.pence(amount)
                    ?.takeIf { it > 0 && every != "month" }
                    ?.let {
                        Words("That's " + Sums.money(Math.round(Plan.perMonth(it, every))) + " a month.", 13, K.Soft)
                    }
                Parts.Who(who) { who = it }
                if (!incoming) {
                    Parts.Chips(
                        "Compare with spending",
                        listOf("No") + Cats.all.filter { it != "Income" && it != "Transfers" },
                        category.ifEmpty { "No" },
                    ) {
                        category = if (it == "No") "" else it
                    }
                    if (category.isNotEmpty()) {
                        val months = Budget.monthsKnown(Books.txns.toList(), today)
                        Words(
                            if (months == 0)
                                "Once spending is brought in, KueMoney compares it with this line and offers an update when it changes."
                            else
                                "Lately about " +
                                    Sums.money(Budget.actualMonthly(Books.txns.toList(), category, months, today)) +
                                    " a month goes on " +
                                    category.lowercase() +
                                    ".",
                            13,
                            K.Soft,
                        )
                    }
                }
                if (old != null && old.match.isNotEmpty())
                    KueSettings.Toggle(
                        "Follow my bank",
                        "An update is offered when what comes from " + old.match + " changes.",
                        follow,
                        look,
                    ) {
                        follow = it
                    }
                Parts.Chips("Section", Budget.names, sec) { sec = it }
                if (said.isNotEmpty()) Words(said, 15, Parts.Bad)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) {
                        val p = Sums.pence(amount)
                        when {
                            name.isBlank() -> said = "Give it a name."
                            p == null || p == 0L -> said = "Type the amount."
                            else -> {
                                val base = old ?: Line(id = Books.newId())
                                Books.putLine(
                                    base.copy(
                                        section = sec,
                                        name = name.trim(),
                                        pence = p,
                                        every = every,
                                        who = who.trim(),
                                        category = if (sec == Budget.IN) "" else category,
                                        match = if (follow) base.match else "",
                                        checked = today.toString(),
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
                        Books.removeLine(old.id)
                        Money.told = old.name + " removed."
                        onBack()
                    }
            }
        }
    }
}
