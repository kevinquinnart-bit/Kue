// v2026.12.31
package art.kquinn.kuemoney

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** What is to come, on one page of parts: today's safe sum, the days ahead, pots, worth, friends, and what went up. */
object AheadPage {
    private val parts = listOf("To spend", "Calendar", "Pots", "Worth", "Friends", "Gone up")
    private val short = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

    /** The way in, on the front page: what can be spent today, once it can be told. */
    @Composable
    fun Way(onOpen: (Screen) -> Unit) {
        val today = LocalDate.now()
        val b = Books.ahead
        val safe = if (b.balanceDay.isEmpty()) null else Ahead.safe(b, Ahead.now(b, Books.txns.toList()), Money.payments.toList(), Books.debts.toList(), today)
        Spacer(Modifier.height(8.dp))
        Parts.Item(
            MoreIcons.GAUGE,
            if (safe == null) "Looking ahead" else "Safe to spend today",
            if (safe == null) "What you can spend each day, pots, what you're worth, and what has gone up" else "Until " + safe.until.format(short) + ", with everything due paid",
            if (safe == null) "" else Sums.money(safe.each),
            rightColour = if (safe != null && safe.all <= 0) Parts.Bad else Parts.Good,
        ) {
            onOpen(Screen.Ahead)
        }
    }

    @Composable
    fun Show(onOpen: (Screen) -> Unit, onBack: () -> Unit) {
        var part by rememberSaveable { mutableStateOf(parts[0]) }
        Column(Modifier.fillMaxSize()) {
            Title("Looking ahead", onBack, form = true)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Parts.Chips("", parts, part) { part = it }
                when (part) {
                    "Calendar" -> Calendar(onOpen)
                    "Pots" -> Pots()
                    "Worth" -> Worth()
                    "Friends" -> Friends()
                    "Gone up" -> GoneUp()
                    else -> Spend()
                }
            }
        }
    }

    @Composable
    private fun Spend() {
        val today = LocalDate.now()
        val b = Books.ahead
        val txns = Books.txns.toList()
        val payments = Money.payments.toList()
        val debts = Books.debts.toList()
        var editing by rememberSaveable { mutableStateOf(b.balanceDay.isEmpty() || b.payday.isEmpty()) }
        if (!editing) {
            val now = Ahead.now(b, txns)
            val each = Ahead.everyday(Books.lines.toList(), txns, payments, today)
            val flow = remember(b, now, payments, debts, each) { Ahead.flow(b, now, payments, debts, each, today) }
            val safe = Ahead.safe(b, now, payments, debts, today)
            if (safe != null)
                Parts.Hero {
                    Words("Safe to spend each day", 13, K.Soft)
                    Words(Sums.money(safe.each), 40, if (safe.all <= 0) Parts.Bad else Parts.Good, bold = true)
                    Words(if (safe.all <= 0) "What is due before then comes to more than there is." else Sums.money(safe.all) + " in all until " + safe.until.format(short), 13, K.Soft)
                    Spacer(Modifier.height(8.dp))
                    Parts.Line("In the bank, about", Sums.money(now))
                    Parts.Line("Due before then", "-" + Sums.money(safe.bills))
                    if (safe.pots > 0) Parts.Line("For your pots this month", "-" + Sums.money(safe.pots))
                }
            val low = flow.minByOrNull { it.left }
            KueSettings.GroupLabel("The next three months", K.look, Modifier.padding(top = 10.dp))
            Line(flow)
            if (low != null)
                Words(
                    if (low.left < 0) "It runs out on " + flow.first { it.left < 0 }.day.format(short) + ", and is lowest on " + low.day.format(short) + " at " + Sums.money(low.left) + "." else "Lowest on " + low.day.format(short) + ", at " + Sums.money(low.left) + ".",
                    15,
                    if (low.left < 0) Parts.Bad else K.Ink,
                )
            if (each > 0) Words("Counts " + Sums.money(each) + " a day for food, travel and the rest.", 13, K.Soft)

            KueSettings.GroupLabel("Can I afford it?", K.look, Modifier.padding(top = 10.dp))
            var price by rememberSaveable { mutableStateOf("") }
            Bits.Field("What it costs", price, "250", number = true) { price = it }
            val p = Sums.pence(price)?.takeIf { it > 0 }
            if (p != null) {
                val day = Ahead.afford(p, now, flow, today)
                Words(
                    when {
                        day == null -> "Not in the next three months, without going under."
                        day == today -> "Yes, today."
                        else -> "From " + day.format(short) + "."
                    },
                    24,
                    if (day == today) Parts.Good else if (day == null) Parts.Bad else K.Accent,
                    bold = true,
                )
                if (safe != null && safe.each > 0) Words("It is " + (p / safe.each.toDouble()).roundToLong().coerceAtLeast(1).let { if (it == 1L) "a day" else "$it days" } + " of your safe spending.", 13, K.Soft)
            }
            Button("Change the balance or payday", icon = KueSettings.Icons.EDIT) { editing = true }
            return
        }
        Words("Three things, and KueMoney works out what you can safely spend each day until you're paid.", 15, K.Soft)
        var bal by rememberSaveable { mutableStateOf(if (b.balanceDay.isEmpty()) "" else Parts.typed(Ahead.now(b, txns))) }
        var pay by rememberSaveable { mutableStateOf(Parts.typed(b.pay)) }
        var day by rememberSaveable { mutableStateOf(b.payday) }
        var every by rememberSaveable { mutableStateOf(b.payEvery) }
        Bits.Field("In the bank now", bal, "842.10", number = true) { bal = it }
        Bits.Field("What you're paid", pay, "1,950", number = true) { pay = it }
        Bits.DateRow("Next payday", day, "Choose the day", false) { day = it }
        Parts.Chips("Paid every", listOf("week", "4 weeks", "month"), every) { every = it }
        val over = bal.trim().startsWith("-")
        val held = Sums.pence(bal.trim().removePrefix("-"))
        if (held != null && bal.isNotBlank() && day.isNotEmpty())
            Button("Work it out", main = true, icon = KueSettings.Icons.TICK) {
                Books.look { it.copy(balance = if (over) -held else held, balanceDay = today.toString(), pay = Sums.pence(pay) ?: 0, payday = day, payEvery = every) }
                editing = false
            }
        if (Books.txns.isNotEmpty()) Words("Spending KueMoney hears about after today is taken off by itself.", 13, K.Soft)
    }

    /** The bank balance day by day: red below nothing. */
    @Composable
    private fun Line(flow: List<DayAhead>) {
        if (flow.size < 2) return
        val (blue, red, grey) = Triple(K.KueBlue, Parts.Bad, K.Raised)
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(vertical = 6.dp)) {
            val top = maxOf(flow.maxOf { it.left }, 1L).toFloat()
            val bottom = minOf(flow.minOf { it.left }, 0L).toFloat()
            fun y(v: Float) = size.height * (top - v) / (top - bottom)
            fun x(i: Int) = size.width * i / (flow.size - 1)
            drawLine(grey, Offset(0f, y(0f)), Offset(size.width, y(0f)), 3f)
            for (i in 1 until flow.size) {
                val a = flow[i - 1].left.toFloat()
                val b = flow[i].left.toFloat()
                // Stepped, as money moves: along, then up or down.
                val c = if (b < 0) red else blue
                drawPath(Path().apply { moveTo(x(i - 1), y(a)); lineTo(x(i), y(a)); lineTo(x(i), y(b)) }, c, style = Stroke(5f, cap = StrokeCap.Round))
            }
        }
        Row {
            Words("Now", 12, K.Soft, modifier = Modifier.weight(1f))
            Words(flow.last().day.format(short), 12, K.Soft)
        }
    }

    /** What is due and coming in, on a month's page. */
    @Composable
    private fun Calendar(onOpen: (Screen) -> Unit) {
        val today = LocalDate.now()
        var on by rememberSaveable { mutableIntStateOf(0) }
        var chosen by rememberSaveable { mutableStateOf(today.toString()) }
        val first = today.withDayOfMonth(1).plusMonths(on.toLong())
        val payments = Money.payments.toList()
        val b = Books.ahead
        val from = if (on == 0) today else first
        val due = Sums.coming(payments, from, (first.lengthOfMonth() - from.dayOfMonth).toLong()).groupBy { it.day }
        val paid = generateSequence(Ahead.payday(b, from)) { Sums.step(it, b.payEvery, runCatching { LocalDate.parse(b.payday).dayOfMonth }.getOrDefault(it.dayOfMonth)) }.takeWhile { it.month == first.month && it.year == first.year }.take(6).map { it.toString() }.toSet()
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (on > 0) IconButton(MoreIcons.LEFT, "Month before") { on-- }
            Words(first.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)), 17, bold = true, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            if (on < 12) IconButton(MoreIcons.RIGHT, "Month after") { on++ }
        }
        Words(Sums.money(due.values.flatten().filter { !it.trial }.sumOf { it.pence }) + (if (on == 0) " still to pay this month" else " to pay"), 15, K.Soft)
        Row { for (d in listOf("M", "T", "W", "T", "F", "S", "S")) Words(d, 12, K.Soft, centre = true, modifier = Modifier.weight(1f)) }
        val lead = first.dayOfWeek.value - 1
        val cells = (List(lead) { null } + (1..first.lengthOfMonth()).toList()).chunked(7)
        for (week in cells) Row {
            for (i in 0..6) {
                val n = week.getOrNull(i)
                val day = n?.let { first.withDayOfMonth(it).toString() }
                val out = due[day]?.filter { !it.trial }?.sumOf { it.pence } ?: 0
                Column(
                    Modifier.weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (day != null && day == chosen) K.Raised else Color.Transparent)
                        .then(if (day != null) Modifier.clickable(onClickLabel = Sums.nice(day)) { chosen = day } else Modifier)
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (n == null) return@Column
                    Words(n.toString(), 15, if (day == today.toString()) K.Accent else K.Ink, bold = day == today.toString())
                    if (day in paid) Words("Pay", 12, Parts.Good) else if (out > 0) Words((out / 100).toString(), 12, K.KueBlue)
                }
            }
        }
        val here = due[chosen].orEmpty()
        KueSettings.GroupLabel(Sums.nice(chosen), K.look, Modifier.padding(top = 8.dp))
        if (chosen in paid) Parts.Item(MoneyIcons.COINS, "Payday", "", Sums.money(b.pay), rightColour = Parts.Good)
        if (here.isEmpty() && chosen !in paid) Words("Nothing due.", 15, K.Soft)
        for (c in here) Parts.Item(MoneyIcons.CAL, c.what, if (c.trial) "The free trial ends" else "", if (c.trial) "" else Sums.money(c.pence)) { onOpen(Screen.Payment(c.id)) }
    }

    /** Pots: what is being saved for. */
    @Composable
    private fun Pots() {
        val today = LocalDate.now()
        val b = Books.ahead
        var adding by rememberSaveable { mutableStateOf(b.pots.isEmpty()) }
        var open by rememberSaveable { mutableStateOf("") }
        var sum by rememberSaveable { mutableStateOf("") }
        if (b.pots.isNotEmpty()) Words(Sums.money(b.pots.sumOf { it.saved }) + " put by", 24, Parts.Good, bold = true)
        for (p in b.pots) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = p.name) { open = if (open == p.id) "" else p.id }.padding(vertical = 8.dp)) {
            Row {
                Words(p.name, 17, bold = true, modifier = Modifier.weight(1f))
                Words(Sums.money(p.saved) + (if (p.target > 0) " of " + Sums.money(p.target) else ""), 15)
            }
            Spacer(Modifier.height(6.dp))
            if (p.target > 0) Parts.Bar((p.saved.toFloat() / p.target).coerceAtMost(1f), if (p.saved >= p.target) Parts.Good else K.Accent)
            val m = Ahead.monthly(p, today)
            Words(if (p.target > 0 && p.saved >= p.target) "Full" else if (m != null) Sums.money(m) + " a month fills it by " + Sums.nice(p.by) else if (p.by.isEmpty()) "No date set" else "", 13, K.Soft, modifier = Modifier.padding(top = 4.dp))
            if (open == p.id) {
                Spacer(Modifier.height(8.dp))
                Bits.Field("Put in or take out", sum, "50", number = true) { sum = it }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    fun move(way: Int) {
                        val s = Sums.pence(sum)?.takeIf { it > 0 } ?: return
                        val by = if (way < 0) minOf(s, p.saved) else s
                        Books.look { k -> k.copy(pots = k.pots.map { if (it.id == p.id) it.copy(puts = it.puts + PricePoint(today.toString(), way * by)) else it }) }
                        sum = ""
                    }
                    Button("Put in", main = true, icon = KueSettings.Icons.PLUS) { move(1) }
                    Button("Take out") { move(-1) }
                    Button("Remove", icon = KueSettings.Icons.BIN) { Books.look { k -> k.copy(pots = k.pots.filter { it.id != p.id }) } }
                }
            }
        }
        val ups = Ahead.roundUps(Books.txns.toList(), today)
        if (ups > 0 && b.pots.isNotEmpty()) {
            Words("Rounding each payment up to the next pound would have put by " + Sums.money(ups) + " in the last month.", 13, K.Soft)
            Button("Put that in " + b.pots[0].name) { Books.look { k -> k.copy(pots = k.pots.mapIndexed { i, p -> if (i == 0) p.copy(puts = p.puts + PricePoint(today.toString(), ups)) else p }) } }
        }
        if (!adding) {
            Button("Add a pot", icon = KueSettings.Icons.PLUS) { adding = true }
            return
        }
        KueSettings.GroupLabel("A new pot", K.look, Modifier.padding(top = 10.dp))
        var name by rememberSaveable { mutableStateOf("") }
        var target by rememberSaveable { mutableStateOf("") }
        var by by rememberSaveable { mutableStateOf("") }
        Bits.Field("For", name, "Christmas, a holiday, a rainy day") { name = it.take(40) }
        Bits.Field("How much", target, "600", number = true) { target = it }
        Bits.DateRow("By", by, "Any time", true) { by = it }
        Button("Add it", main = true, icon = KueSettings.Icons.PLUS) {
            if (name.isBlank()) return@Button
            Books.look { it.copy(pots = it.pots + Pot(Books.newId(), name.trim(), Sums.pence(target) ?: 0, by)) }
            name = ""
            target = ""
            by = ""
            adding = false
        }
        Words("KueMoney only keeps count: the money stays in your bank.", 13, K.Soft)
    }

    /** Everything owned less everything owed, and how it has gone month by month. */
    @Composable
    private fun Worth() {
        val today = LocalDate.now()
        val b = Books.ahead
        val bank = Ahead.now(b, Books.txns.toList())
        val debts = Books.debts.toList()
        val now = Ahead.worth(b, bank, debts)
        LaunchedEffect(now) { if (b.owns.isNotEmpty() || b.balanceDay.isNotEmpty() || debts.isNotEmpty()) Books.look { it.copy(worth = Ahead.kept(it.worth, now, today)) } }
        Parts.Hero {
            Words("All you own, less all you owe", 13, K.Soft)
            Words(Sums.money(now), 32, if (now < 0) Parts.Bad else Parts.Good, bold = true)
            val was = b.worth.dropLast(1).lastOrNull()
            if (was != null) Words((if (now >= was.pence) "Up " else "Down ") + Sums.money(abs(now - was.pence)) + " since " + Sums.nice(was.day), 13, K.Soft)
            if (b.worth.size > 1) Parts.Chart(b.worth.map { it.pence }, b.worth.minOf { it.pence }, b.worth.maxOf { it.pence })
        }
        if (b.balanceDay.isNotEmpty()) Parts.Line("In the bank", Sums.money(bank))
        for (o in b.owns) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Words(o.name, 15)
                Words(o.kind, 12, K.Soft)
            }
            Words(Sums.money(o.pence), 15)
            KueSettings.CloseButton(K.look, "Take off " + o.name, 40.dp) { Books.look { k -> k.copy(owns = k.owns.filter { it.id != o.id }) } }
        }
        val friends = b.ious.sumOf { it.pence }
        if (friends != 0L) Parts.Line("Between friends", Sums.money(friends))
        for (d in debts) if (d.balance > 0) Parts.Line(d.name, "-" + Sums.money(d.balance), Parts.Bad)
        KueSettings.GroupLabel("Add something you own", K.look, Modifier.padding(top = 10.dp))
        var name by rememberSaveable { mutableStateOf("") }
        var kind by rememberSaveable { mutableStateOf("Savings") }
        var sum by rememberSaveable { mutableStateOf("") }
        Parts.Chips("", listOf("Savings", "Home", "Car", "Pension", "Shares", "Other"), kind) { kind = it }
        Bits.Field("Name", name, "Cash ISA") { name = it.take(40) }
        Bits.Field("Worth about", sum, "4,200", number = true) { sum = it }
        Button("Add it", main = true, icon = KueSettings.Icons.PLUS) {
            val p = Sums.pence(sum)?.takeIf { it > 0 } ?: return@Button
            Books.look { it.copy(owns = it.owns.filter { o -> o.name != name.trim() || name.isBlank() } + Own(Books.newId(), name.trim().ifEmpty { kind }, kind, p)) }
            name = ""
            sum = ""
        }
        Words("Added again with the same name, it takes the old one's place. A mortgage goes in Credit, as a loan.", 13, K.Soft)
    }

    /** Who owes whom, a bill split between friends, and a word to send them. */
    @Composable
    private fun Friends() {
        val context = LocalContext.current
        val today = LocalDate.now()
        val b = Books.ahead
        for ((who, p) in Ahead.between(b.ious)) Column(Modifier.padding(vertical = 4.dp)) {
            Row {
                Words(if (p > 0) "$who owes you" else "You owe $who", 17, bold = true, modifier = Modifier.weight(1f))
                Words(Sums.money(abs(p)), 17, if (p > 0) Parts.Good else Parts.Bad, bold = true)
            }
            for (i in b.ious.filter { it.who.trim() == who }) Words(listOf(Sums.nice(i.day), i.what, Sums.money(i.pence)).filter { it.isNotEmpty() }.joinToString(" · "), 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Settled", icon = KueSettings.Icons.TICK) { Books.look { k -> k.copy(ious = k.ious.filter { it.who.trim() != who }) } }
                if (p > 0)
                    Button("Remind them") {
                        val whats = b.ious.filter { it.who.trim() == who && it.what.isNotEmpty() }.map { it.what }.distinct()
                        send(context, "Hi " + who + ", could you send me " + Sums.money(p) + " when you get a minute?" + (if (whats.isEmpty()) "" else " It's for " + whats.joinToString(" and ") + ".") + " Thanks!")
                    }
            }
        }
        KueSettings.GroupLabel("Split a bill", K.look, Modifier.padding(top = 10.dp))
        var sum by rememberSaveable { mutableStateOf("") }
        var what by rememberSaveable { mutableStateOf("") }
        var who by rememberSaveable { mutableStateOf("") }
        var mine by rememberSaveable { mutableStateOf("I paid") }
        Parts.Chips("", listOf("I paid", "They paid"), mine) { mine = it }
        Bits.Field("The whole bill", sum, "86.40", number = true) { sum = it }
        Bits.Field("For", what, "dinner on Friday") { what = it.take(40) }
        Bits.Field("With", who, if (mine == "I paid") "Sam, Priya, Jo" else "Sam") { who = it.take(120) }
        val names = who.split(',').map { it.trim() }.filter { it.isNotEmpty() }.let { if (mine == "I paid") it else it.take(1) }
        val p = Sums.pence(sum)?.takeIf { it > 0 }
        if (p != null && names.isNotEmpty()) {
            // The person is one of those sharing it.
            val shares = Ahead.split(p, names.size + 1)
            Words(if (mine == "I paid") "Each owes you " + Sums.money(shares.last()) else "You owe " + names[0] + " " + Sums.money(shares.last()), 17, K.Accent, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                fun add(each: (Int) -> Long) {
                    Books.look { k -> k.copy(ious = k.ious + names.mapIndexed { i, n -> Iou(Books.newId(), n, if (mine == "I paid") each(i) else -each(i), what.trim(), today.toString()) }) }
                    sum = ""
                    what = ""
                }
                Button("Split it evenly", main = true, icon = KueSettings.Icons.PLUS) { add { i -> shares[i + 1] } }
                if (names.size == 1) Button("All of it") { add { p } }
            }
        }
    }

    /** The person's own inflation: what the same things cost now and a year ago. */
    @Composable
    private fun GoneUp() {
        val today = LocalDate.now()
        val txns = Books.txns.toList()
        val all = remember(txns.size) { Ahead.rises(txns, today) }
        val rate = Ahead.inflation(all)
        if (all.isEmpty()) {
            Words("With a bit over a year of spending here, KueMoney sets what you pay for the same things beside what they cost a year ago, and works out your own inflation. A bank statement can bring in the past (Spending tab).", 15, K.Soft)
            return
        }
        if (rate != null)
            Parts.Hero {
                Words("Your own inflation", 13, K.Soft)
                Words(Ahead.percent(rate), 40, if (rate > 0) Parts.Bad else Parts.Good, bold = true)
                Words("On the " + all.size + " things you pay for again and again, since a year ago. The one on the news is for everybody; this one is yours.", 13, K.Soft)
            }
        val up = all.filter { it.now > it.before }
        val down = all.filter { it.now < it.before }
        for (r in up) Parts.Item(null, r.name, "Was " + Sums.money(r.before) + ", now " + Sums.money(r.now), "+" + Sums.money(r.now - r.before), "+" + Ahead.percent((r.now - r.before) * 100.0 / r.before), rightColour = Parts.Bad)
        for (r in down) Parts.Item(null, r.name, "Was " + Sums.money(r.before) + ", now " + Sums.money(r.now), "-" + Sums.money(r.before - r.now), rightColour = Parts.Good)
        val same = all.count { it.now == it.before }
        if (same > 0) Words(if (same == 1) "1 other costs the same." else "$same others cost the same.", 13, K.Soft)
        if (up.isNotEmpty()) Words("Before you ring about one, look up what a new customer pays: it's the best thing to have in your hand.", 13, K.Soft)
    }

    fun send(context: Context, text: String) {
        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Money.told = "Nothing on this phone can send it." }
    }

    /** All the spending, as a spreadsheet, to wherever the person chooses. */
    fun sendTable(context: Context) {
        runCatching {
                val f = File(File(context.cacheDir, "share").apply { mkdirs() }, "Spending.csv")
                f.writeText(Ahead.table(Books.txns.toList()))
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            .onFailure { Money.told = "Nothing on this phone can take it." }
    }
}
