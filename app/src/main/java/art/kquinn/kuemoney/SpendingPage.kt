// v2026.12.30
package art.kquinn.kuemoney

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object SpendingPage {
    private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    @Composable
    fun Show(onOpen: (Screen) -> Unit) {
        val look = K.look
        val today = LocalDate.now()
        var back by rememberSaveable { mutableIntStateOf(0) }
        var only by rememberSaveable { mutableStateOf("") }
        val pick = Importing.picker { onOpen(Screen.Import) }
        val here = accountsHere()
        val month = today.minusMonths(back.toLong())
        val from = Plan.monthStart(month)
        val to = if (back == 0) today else Plan.monthEnd(month)
        val all = Books.txns.toList()
        val inMonth = all.filter { Plan.inRange(it.day, from, to) }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (all.isEmpty()) {
                Parts.Hero {
                    Words("Bring in your spending", 20, bold = true)
                    Words("No bank login is needed, and it stays on this phone.", 13, K.Soft)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(MoreIcons.LEFT, "Month before") {
                        back++
                        only = ""
                    }
                    Words(
                        month.format(monthName),
                        17,
                        bold = true,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    if (back > 0)
                        IconButton(MoreIcons.RIGHT, "Month after") {
                            back--
                            only = ""
                        }
                }
                Parts.Hero {
                    Words("Spent", 13, K.Soft)
                    Words(Sums.money(Plan.spent(all, from, to)), 32, bold = true)
                    Parts.Line("Money in", Sums.money(Plan.moneyIn(all, from, to)), Parts.Good)
                    val tracked = Plan.tracked(Books.lines.toList())
                    val budget = tracked.sumOf { it.second }
                    if (budget > 0) {
                        val everyday = tracked.sumOf { Plan.spent(all, from, to, it.first) }
                        Parts.Line(
                            "Against your budget",
                            Sums.money(everyday) + " of " + Sums.money(budget),
                            if (everyday > budget) Parts.Bad else K.Ink,
                        )
                    }
                }
                val cats = Plan.byCategory(all, from, to)
                if (cats.isNotEmpty()) {
                    KueSettings.GroupLabel("By category", look, Modifier.padding(top = 16.dp, bottom = 6.dp))
                    val top = cats.first().second.coerceAtLeast(1)
                    for ((c, p) in cats) Column(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .then(with(KueSettings) { Modifier.nowMark(only == c, look) })
                            .padding(start = 8.dp)
                    ) {
                        Box(Modifier.fillMaxWidth()) {
                            Button(c + " · " + Sums.money(p), icon = if (only == c) KueSettings.Icons.TICK else null) {
                                only = if (only == c) "" else c
                            }
                        }
                        Parts.Bar(p.toFloat() / top)
                    }
                }
            }

            Asked()
            Abroad(onOpen)
            Waiting()

            KueSettings.GroupLabel("Bring in", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
            YourBanks(here) { onOpen(Screen.Banks) }
            Button("A statement (PDF or CSV)", icon = KueSettings.Icons.DOCUMENT) {
                Lock.expectAway()
                pick.launch(Importing.kinds)
            }
            Button("Add one by hand", icon = KueSettings.Icons.PLUS) { onOpen(Screen.TxnEdit("")) }

            if (all.isNotEmpty()) {
                val shown = inMonth.filter { only.isEmpty() || it.category == only }.sortedByDescending { it.day }
                KueSettings.GroupLabel(
                    if (only.isEmpty()) "Every movement" else only,
                    look,
                    Modifier.padding(top = 16.dp, bottom = 4.dp),
                )
                if (shown.isEmpty()) Words("Nothing this month.", 13, K.Soft)
                var day = ""
                for (t in shown.take(400)) {
                    if (t.day != day) {
                        day = t.day
                        Words(
                            Sums.nice(t.day) + " · " + Sums.inWords(Sums.daysTo(t.day, today)),
                            12,
                            K.Soft,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Parts.Item(
                        null,
                        t.text,
                        t.category + if (t.account.isNotEmpty()) " · " + t.account else "",
                        (if (t.pence > 0) "+" else "") + Sums.money(abs(t.pence)),
                        rightColour = if (t.pence > 0) Parts.Good else K.Ink,
                    ) {
                        onOpen(Screen.TxnEdit(t.id))
                    }
                }
                if (shown.size > 400) Words("Showing the latest 400.", 12, K.Soft)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    /** The banks on this phone and whether they are read. */
    @Composable
    private fun YourBanks(here: List<Account>?, onOpen: () -> Unit) {
        val context = LocalContext.current
        val names = here.orEmpty().map { it.name }
        val reading = NoticeListener.allowed(context)
        Parts.Item(
            MoneyIcons.BANK,
            "Your banks",
            when {
                here == null -> ""
                names.isEmpty() -> "None found on this phone yet"
                reading -> Accounts.inWords(names) + ": read as payments are made"
                else -> Accounts.inWords(names) + (if (names.size == 1) " is" else " are") + " on this phone"
            },
            onClick = onOpen,
        )
        if (here != null) ReadThem(names)
        Hidden()
    }

    /** Notices from a bank that don't say plainly which way the money went: asked once for each wording. */
    @Composable
    private fun Asked() {
        val groups = Books.waiting.filter { it.wording.isNotEmpty() }.groupBy { it.pkg + "|" + it.wording }
        if (groups.isEmpty()) return
        KueSettings.GroupLabel("What were these?", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
        Words("Asked once. The next ones worded the same go in by themselves.", 12, K.Soft)
        for (list in groups.values) {
            val w = list.last()
            Column(Modifier.padding(vertical = 6.dp)) {
                Words(w.app + ": " + Sums.money(abs(w.pence)), 15, bold = true)
                Words("\u201c" + w.raw + "\u201d", 13, K.Soft)
                if (list.size > 1) Words("And " + (list.size - 1) + " more like it.", 12, K.Soft)
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Button("Money out", main = true) { Books.answer(w, Notices.OUT) }
                    Button("Money in") { Books.answer(w, Notices.IN) }
                    Button("Neither") { Books.answer(w, Notices.NOT_MONEY) }
                }
            }
        }
    }

    /** Payments a bank told of only in another country's money: what each came to at home isn't in the notice. */
    @Composable
    private fun Abroad(onOpen: (Screen) -> Unit) {
        val list = Books.waiting.filter { it.other.isNotEmpty() }
        if (list.isEmpty()) return
        KueSettings.GroupLabel("In other money", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
        Words("Tap one to put in what it came to in " + Sums.sign + ".", 12, K.Soft)
        for (w in list.reversed()) Parts.Item(null, w.text, Sums.nice(w.day) + " · " + w.app, w.other) {
            onOpen(Screen.TxnEdit(w.key))
        }
        Button(if (list.size == 1) "Leave it out" else "Leave these out") { Books.drop(list) }
    }

    /** Money notices from apps not chosen yet: use them, or ignore that app from now on. */
    @Composable
    private fun Waiting() {
        val groups = Books.waiting.filter { it.wording.isEmpty() && it.other.isEmpty() }.groupBy { it.pkg }
        if (groups.isEmpty()) return
        KueSettings.GroupLabel("Found in notifications", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
        for ((pkg, list) in groups) {
            val app = list.first().app
            Column(Modifier.padding(vertical = 6.dp)) {
                Words(
                    app + ": " + list.size + (if (list.size == 1) " money notice" else " money notices"),
                    15,
                    bold = true,
                )
                Words(
                    list.takeLast(3).joinToString(" · ") { Sums.money(abs(it.pence)) + " " + it.text },
                    12,
                    K.Soft,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Use this app", main = true, icon = MoneyIcons.TICK) {
                        Books.useApp(pkg)
                        Money.told = app + " added to your spending."
                    }
                    Button("Ignore it") {
                        Books.ignoreApp(pkg)
                        Money.told = app + " ignored."
                    }
                }
            }
        }
    }
}

/**
 * One money movement: its words, sum, day and category. A new one when [id] is blank, or a waiting notice's when [id]
 * is its key.
 */
object TxnPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val old = Books.txns.firstOrNull { it.id == id }
        val waits = Books.waiting.firstOrNull { it.key == id }
        val told = remember(waits) { waits?.let { with(Books) { it.txn() } } }
        val from = old ?: told
        var text by rememberSaveable { mutableStateOf(from?.text ?: "") }
        var amount by rememberSaveable { mutableStateOf(Parts.typed(abs(old?.pence ?: 0))) }
        var way by rememberSaveable { mutableStateOf(if ((from?.pence ?: -1) > 0) "Money in" else "Money out") }
        var day by rememberSaveable { mutableStateOf(from?.day ?: LocalDate.now().toString()) }
        var cat by rememberSaveable {
            mutableStateOf(
                old?.category ?: told?.let { Cats.guess(it.text, it.pence, Books.choices.learned) } ?: "Other"
            )
        }
        var every by rememberSaveable { mutableStateOf(true) }
        var said by rememberSaveable { mutableStateOf("") }
        var never by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Add spending" else Hunter.nice(old.text), onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (from != null && from.source != "typed")
                    Words(
                        (if (from.source == "csv") "From a statement" else "From a notification") +
                            if (from.account.isNotEmpty()) " · " + from.account else "",
                        13,
                        K.Soft,
                    )
                if (from != null && from.raw.isNotEmpty())
                    Words("The notification said: \u201c" + from.raw + "\u201d", 13, K.Soft)
                Bits.Field("What", text, "Tesco") { text = it.take(80) }
                Bits.Field("Amount", amount, Sums.money(1240), number = true) { amount = it.take(12) }
                Parts.Chips("", listOf("Money out", "Money in"), way) { way = it }
                Bits.DateRow("Day", day, "Choose the date", clear = false) { day = it }
                Parts.Chips("Category", Cats.all, cat) { cat = it }
                if (Cats.shop(text).isNotEmpty())
                    KueSettings.Toggle(
                        "Same for every " + Cats.shop(text),
                        "Everything from this shop goes in " + cat.lowercase() + ", now and later.",
                        every,
                        K.look,
                    ) {
                        every = it
                    }
                if (said.isNotEmpty()) Words(said, 15, Parts.Bad)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) {
                        val p = Sums.pence(amount)
                        when {
                            text.isBlank() -> said = "Say what it was."
                            p == null || p == 0L -> said = "Type the amount."
                            else -> {
                                val signed = if (way == "Money in") p else -p
                                Books.putTxn(
                                    (old ?: (told ?: Txn(source = "typed")).copy(id = Books.newId())).copy(
                                        text = text.trim(),
                                        pence = signed,
                                        day = day,
                                        category = cat,
                                    )
                                )
                                Books.sortTxns()
                                if (waits != null) Books.drop(listOf(waits))
                                if (every) Books.learn(text.trim(), cat)
                                Money.told = "Saved."
                                onBack()
                            }
                        }
                    }
                    Button("Not now", onClick = onBack)
                }
                if (old != null) {
                    Button("Remove", icon = KueSettings.Icons.BIN) {
                        Books.removeTxn(old, never)
                        Money.told = if (never) "Removed, and any more worded like it will be left out." else "Removed."
                        onBack()
                    }
                    if (old.source == "notice" && old.app.isNotEmpty())
                        KueSettings.Toggle(
                            "Leave out any more like it",
                            "For a notification that isn't of a payment. Every one from " +
                                old.account +
                                " worded the same is left out.",
                            never,
                            K.look,
                        ) {
                            never = it
                        }
                }
            }
        }
    }
}
