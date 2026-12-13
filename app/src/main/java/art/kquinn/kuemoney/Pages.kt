package art.kquinn.kuemoney

// v0.1 (13 December 2026): the first KueMoney. No box buttons, no boxes round rows (Kevin, 12 December 2026).

import android.app.DatePickerDialog
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Shared pieces of KueMoney's pages. */
object Bits {
    val Late = Color(0xFFE5534B)
    val Up = Color(0xFFE5534B)
    val Down = Color(0xFF66BB6A)

    /** The colour for something due in [days]: yellow within a week, soft otherwise. */
    fun dueColour(days: Long?): Color = when {
        days == null -> K.Soft
        days <= 7 -> K.Accent
        else -> K.Soft
    }

    /** A drawn icon for each kind of payment. */
    fun iconOf(kind: String) = when (kind) {
        "Bill" -> MoneyIcons.BILL
        "Insurance" -> MoneyIcons.SHIELD
        "Loan" -> MoneyIcons.BANK
        "Other" -> MoneyIcons.COINS
        else -> MoneyIcons.REPEAT
    }

    /** A typed field with its name above, an edge round the box (fields keep their edge). */
    @Composable
    fun Field(label: String, value: String, example: String = "", number: Boolean = false, onChange: (String) -> Unit) {
        val focus = LocalFocusManager.current
        Column {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().border(1.dp, K.Edge, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 14.dp)) {
                if (value.isEmpty() && example.isNotEmpty()) Words(example, 16, K.Soft.copy(alpha = 0.55f))
                BasicTextField(
                    value = value, onValueChange = onChange, singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done,
                        keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    /** A date as words that open Android's own date picker, with a cross to clear it when [clear] is set. */
    @Composable
    fun DateRow(label: String, day: String, empty: String, clear: Boolean, onPick: (String) -> Unit) {
        val context = LocalContext.current
        Column {
            Words(label, 13, K.Soft)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Choose $label") { pickDate(context, day, onPick) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(MoneyIcons.CAL, 20.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Words(if (day.isEmpty()) empty else Sums.nice(day), 16, if (day.isEmpty()) K.Soft else K.KueBlue)
                }
                if (clear && day.isNotEmpty()) KueSettings.CloseButton(K.look, "Clear $label", 40.dp) { onPick("") }
            }
        }
    }

    /** Android's own date picker, starting on [day] (or today). */
    fun pickDate(context: android.content.Context, day: String?, onPick: (String) -> Unit) {
        val d = day?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        @Suppress("DEPRECATION")
        DatePickerDialog(context, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK, { _, y, m, dd -> onPick(LocalDate.of(y, m + 1, dd).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
}

/** The front page: what it all comes to, what is coming up, and every payment. */
object MoneyPage {
    @Composable
    fun Show(onSettings: () -> Unit, onOpen: (String) -> Unit) {
        val look = K.look
        val today = LocalDate.now()
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueMoney: under the title, as KueSounds shows it (Kevin, 13 December 2026).
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            val list = Money.payments.toList()
            if (list.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    KueSettings.Icon(MoneyIcons.REPEAT, 72.dp, K.KueBlue, 1.6f)
                    Spacer(Modifier.height(18.dp))
                    Words("No payments yet", 22, bold = true)
                    Spacer(Modifier.height(8.dp))
                    Words("Add your subscriptions and bills to see what they come to, and get a nudge before each one.", 15, K.Soft)
                    Spacer(Modifier.height(20.dp))
                    Button("Add a payment", main = true, icon = KueSettings.Icons.PLUS) { onOpen("") }
                }
                return@Column
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                val live = list.filter { !it.stopped }
                Words(Sums.money(Sums.monthlyAll(live)) + " a month", 30, bold = true)
                Words(Sums.money(Sums.yearlyAll(live)) + " a year · " + live.size + (if (live.size == 1) " payment" else " payments"), 14, K.Soft)
                Words(Sums.money(Sums.leftThisMonth(live, today)) + " still to go this month", 14, K.KueBlue, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(10.dp))
                Button("Add a payment", icon = KueSettings.Icons.PLUS) { onOpen("") }

                val coming = Sums.coming(live, today, 14)
                if (coming.isNotEmpty()) {
                    KueSettings.GroupLabel("Next two weeks", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    for (c in coming) Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpen(c.id) }.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val days = Sums.daysTo(c.day, today)
                        Column(Modifier.width(92.dp)) {
                            Words(Sums.nice(c.day).substringBeforeLast(' '), 14, bold = true)
                            Words(Sums.inWords(days), 12, Bits.dueColour(days))
                        }
                        Words(if (c.trial) c.what + " free trial ends" else c.what, 15, if (c.trial) K.Accent else K.Ink, modifier = Modifier.weight(1f))
                        if (!c.trial) Words(Sums.money(c.pence), 15)
                    }
                }

                for (kind in Sums.kinds) {
                    val ofKind = live.filter { it.kind == kind }.sortedBy { it.next.ifEmpty { "9999" } }
                    if (ofKind.isEmpty()) continue
                    KueSettings.GroupLabel((if (kind == "Other" || kind == "Insurance") kind else kind + "s") + " · " + Sums.money(Sums.monthlyAll(ofKind)) + " a month", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    for (p in ofKind) PaymentRow(p, today) { onOpen(p.id) }
                }
                val stopped = list.filter { it.stopped }
                if (stopped.isNotEmpty()) {
                    KueSettings.GroupLabel("Cancelled", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    for (p in stopped) PaymentRow(p, today) { onOpen(p.id) }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    @Composable
    private fun PaymentRow(p: Payment, today: LocalDate, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = p.name, onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(Bits.iconOf(p.kind), 22.dp, if (p.stopped) K.Soft else K.KueBlue)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(p.name, 15, if (p.stopped) K.Soft else K.Ink, bold = true)
                val days = Sums.daysTo(p.next, today)
                val line = when {
                    p.stopped -> "Cancelled" + (if (p.stoppedOn.isNotEmpty()) " " + Sums.nice(p.stoppedOn) else "")
                    p.trialEnds.isNotEmpty() && (Sums.daysTo(p.trialEnds, today) ?: -1) >= 0 -> "Free trial ends " + Sums.nice(p.trialEnds)
                    p.next.isEmpty() -> Sums.everyWords(p.every)
                    else -> "Next " + Sums.nice(p.next) + " · " + Sums.inWords(days)
                }
                Words(line, 12, if (p.trialEnds.isNotEmpty() && !p.stopped) K.Accent else Bits.dueColour(if (p.stopped) null else days))
            }
            Column(horizontalAlignment = Alignment.End) {
                Words(Sums.money(p.pence), 15, if (p.stopped) K.Soft else K.Ink)
                Words(p.every, 12, K.Soft)
            }
        }
    }
}

/** One payment: typed in place, saved with Save. A new one when [id] is blank. */
object PaymentPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val look = K.look
        val old = Money.get(id)
        val today = LocalDate.now()
        var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
        var amount by rememberSaveable { mutableStateOf(old?.let { if (it.pence == 0L) "" else "%.2f".format(it.pence / 100.0) } ?: "") }
        var every by rememberSaveable { mutableStateOf(old?.every ?: "month") }
        var next by rememberSaveable { mutableStateOf(old?.next ?: "") }
        var kind by rememberSaveable { mutableStateOf(old?.kind ?: "Subscription") }
        var from by rememberSaveable { mutableStateOf(old?.from ?: "") }
        var site by rememberSaveable { mutableStateOf(old?.site ?: "") }
        var trial by rememberSaveable { mutableStateOf(old?.trialEnds ?: "") }
        var notes by rememberSaveable { mutableStateOf(old?.notes ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        var removing by rememberSaveable { mutableStateOf(false) }

        fun save() {
            val pence = Sums.pence(amount)
            when {
                name.isBlank() -> { said = "Give it a name."; return }
                pence == null -> { said = "The amount isn't a sum of money."; return }
            }
            val base = old ?: Payment(Money.newId(), name.trim())
            val p = Sums.withAmount(base, pence!!, today).copy(
                name = name.trim(), every = every, next = next, kind = kind, from = from.trim(), site = Sums.site(site),
                trialEnds = trial, notes = notes.trim(),
                onDay = next.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it).dayOfMonth } ?: 0,
            )
            Money.put(p)
            Money.moveOn()
            Money.told = if (old == null) p.name + " added." else p.name + " saved."
            onBack()
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title(if (old == null) "Add a payment" else old.name, onBack)
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (old != null) {
                    Sums.change(old)?.let { (diff, since) ->
                        Words((if (diff > 0) "Up " else "Down ") + Sums.money(kotlin.math.abs(diff)) + (if (since.isNotEmpty()) " since " + Sums.nice(since) else " since it was added"), 14, if (diff > 0) Bits.Up else Bits.Down)
                    }
                    if (old.stopped) Words("Cancelled" + (if (old.stoppedOn.isNotEmpty()) " on " + Sums.nice(old.stoppedOn) else "") + ". It isn't counted.", 14, K.Soft)
                }
                Bits.Field("Name", name, "Google One") { name = it.take(60) }
                Bits.Field("Amount", amount, "£7.99", number = true) { amount = it.take(12) }
                Column {
                    Words("How often", 13, K.Soft)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (e in Sums.everies) KueSettings.SubChip("Every " + e, every == e, look) { every = e }
                    }
                }
                Bits.DateRow("Next payment", next, "Choose the date", clear = false) { next = it }
                Column {
                    Words("Kind", 13, K.Soft)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in Sums.kinds) KueSettings.SubChip(k, kind == k, look) { kind = k }
                    }
                }
                Bits.DateRow("Free trial ends", trial, "No free trial", clear = true) { trial = it }
                Bits.Field("Paid from", from, "Visa ending 4417") { from = it.take(40) }
                Bits.Field("Website to manage or cancel it", site, "one.google.com") { site = it.take(200).trim() }
                Bits.Field("Notes", notes, "Shared with family") { notes = it.take(300) }
                if (said.isNotEmpty()) Words(said, 14, Bits.Late)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) { save() }
                    Button("Not now", onClick = onBack)
                }
                if (old != null) {
                    KueSettings.GroupLabel("This payment", look, Modifier.padding(top = 8.dp))
                    if (old.site.isNotEmpty()) Button("Open its website", icon = KueSettings.Icons.OPEN) {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(old.site)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    if (!old.stopped) Button("Mark as cancelled", icon = MoneyIcons.STOP) {
                        Money.put(old.copy(stopped = true, stoppedOn = today.toString())); Money.told = old.name + " marked as cancelled."; onBack()
                    } else Button("It's going again", icon = MoneyIcons.REPEAT) {
                        Money.put(old.copy(stopped = false, stoppedOn = "")); Money.moveOn(); Money.told = old.name + " counted again."; onBack()
                    }
                    if (!removing) Button("Remove", icon = KueSettings.Icons.BIN) { removing = true }
                    else {
                        Words("Remove " + old.name + " for good?", 14)
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Button("Remove", main = true) { Money.remove(old.id); Money.told = old.name + " removed."; onBack() }
                            Button("Not now") { removing = false }
                        }
                    }
                }
            }
        }
    }
}
