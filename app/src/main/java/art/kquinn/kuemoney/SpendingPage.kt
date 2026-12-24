// v2026.12.24
package art.kquinn.kuemoney

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A bank file read and waiting to be checked before it's brought in. */
object Importing {
    var list by mutableStateOf<List<Txn>>(emptyList())
    var name by mutableStateOf("")

    /** A bank's file as text: UTF-8, or the older Windows kind some banks still use (where £ is one byte). */
    fun text(bytes: ByteArray): String = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }
        .getOrElse { String(bytes, charset("windows-1252")) }

    /** Reads a picked file; true when it held movements. */
    suspend fun read(context: Context, uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            val bytes =
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { s -> s.readNBytesCompat(20_000_000) }
                }
                    .getOrNull() ?: return@withContext false
            val label =
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c
                        ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }
                    .getOrNull() ?: "Bank file"
            val got = Csv.read(text(bytes), "", Books.choices.learned)
            withContext(Dispatchers.Main) {
                list = got
                name = label
            }
            got.isNotEmpty()
        }

    private fun InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

object SpendingPage {
    private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

    @Composable
    fun Show(onOpen: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        val today = LocalDate.now()
        var back by rememberSaveable { mutableIntStateOf(0) }
        var only by rememberSaveable { mutableStateOf("") }
        val pick =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null)
                    scope.launch {
                        Money.told = "Reading the file…"
                        if (Importing.read(context, uri)) {
                            Money.told = ""
                            onOpen(Screen.Import)
                        } else
                            Money.told =
                                "No money movements found in that file. It needs to be a CSV download from a bank."
                    }
            }
        val month = today.minusMonths(back.toLong())
        val from = Plan.monthStart(month)
        val to = if (back == 0) today else Plan.monthEnd(month)
        val all = Books.txns.toList()
        val inMonth = all.filter { Plan.inRange(it.day, from, to) }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (all.isEmpty()) {
                Parts.Hero {
                    Words("Bring in your spending", 20, bold = true)
                    Words(
                        "Two ways, both without a bank login: a download (CSV) from your bank's website or app, or KueMoney reading your bank apps' notifications as they come. Either way it stays on this phone.",
                        13,
                        K.Soft,
                    )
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

            Waiting()

            KueSettings.GroupLabel("Bring in", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
            Button("A bank file (CSV)", icon = KueSettings.Icons.DOCUMENT) {
                Lock.expectAway()
                pick.launch(
                    arrayOf(
                        "text/*",
                        "text/csv",
                        "text/comma-separated-values",
                        "application/csv",
                        "application/vnd.ms-excel",
                        "application/octet-stream",
                    )
                )
            }
            if (!NoticeListener.allowed(context)) {
                Button("Read my bank apps' notifications", icon = MoreIcons.BELL) {
                    Lock.expectAway()
                    NoticeListener.openSettings(context)
                }
                Words(
                    "Turn on KueMoney in Android's notification access. If Android says it's a restricted setting, open KueMoney's App info, tap the three dots (top right), then Allow restricted settings, and try again.",
                    12,
                    K.Soft,
                )
                Button("Open KueMoney's App info", icon = KueSettings.Icons.OPEN) {
                    Lock.expectAway()
                    NoticeListener.openAppInfo(context)
                }
            } else
                Words(
                    "Reading bank app notifications: on. New ones are added as they come.",
                    13,
                    Parts.Good,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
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

    /** Money notices from apps not chosen yet: use them, or ignore that app from now on. */
    @Composable
    private fun Waiting() {
        val groups = Books.waiting.toList().groupBy { it.pkg }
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

/** One money movement: its words, sum, day and category. A new one when [id] is blank. */
object TxnPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val old = Books.txns.firstOrNull { it.id == id }
        var text by rememberSaveable { mutableStateOf(old?.text ?: "") }
        var amount by rememberSaveable { mutableStateOf(Parts.typed(abs(old?.pence ?: 0))) }
        var way by rememberSaveable { mutableStateOf(if ((old?.pence ?: -1) > 0) "Money in" else "Money out") }
        var day by rememberSaveable { mutableStateOf(old?.day ?: LocalDate.now().toString()) }
        var cat by rememberSaveable { mutableStateOf(old?.category ?: "Other") }
        var every by rememberSaveable { mutableStateOf(true) }
        var said by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Add spending" else Hunter.nice(old.text), onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (old != null && old.source != "typed")
                    Words(
                        (if (old.source == "csv") "From a bank file" else "From a notification") +
                            if (old.account.isNotEmpty()) " · " + old.account else "",
                        13,
                        K.Soft,
                    )
                if (old != null && old.raw.isNotEmpty())
                    Words("The notification said: \u201c" + old.raw + "\u201d", 13, K.Soft)
                if (old != null && old.source == "notice")
                    Words("Not spending (a reminder or a statement)? Remove it at the bottom.", 12, K.Soft)
                Bits.Field("What", text, "Tesco") { text = it.take(80) }
                Bits.Field("Amount", amount, "£12.40", number = true) { amount = it.take(12) }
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
                                    (old ?: Txn(id = Books.newId(), source = "typed")).copy(
                                        text = text.trim(),
                                        pence = signed,
                                        day = day,
                                        category = cat,
                                    )
                                )
                                Books.sortTxns()
                                if (every) Books.learn(text.trim(), cat)
                                Money.told = "Saved."
                                onBack()
                            }
                        }
                    }
                    Button("Not now", onClick = onBack)
                }
                if (old != null)
                    Button("Remove", icon = KueSettings.Icons.BIN) {
                        Books.txns.removeAll { it.id == old.id }
                        Books.saveTxns()
                        Money.told = "Removed."
                        onBack()
                    }
            }
        }
    }
}

/** The bank file, checked before it's brought in. */
object ImportPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val list = Importing.list
        var account by rememberSaveable { mutableStateOf(Importing.name.substringBeforeLast('.').take(30)) }
        var flip by rememberSaveable { mutableStateOf(false) }
        val shown =
            if (flip)
                list.map {
                    it.copy(pence = -it.pence, category = Cats.guess(it.text, -it.pence, Books.choices.learned))
                }
            else list
        val fresh = Csv.fresh(shown, Books.txns.toList())
        Column(Modifier.fillMaxSize()) {
            Title("Bring in a bank file", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (list.isEmpty()) {
                    Words("Nothing to bring in.", 15)
                    return@Column
                }
                Words(Importing.name, 13, K.Soft)
                Parts.Hero {
                    Words(list.size.toString() + " movements", 20, bold = true)
                    Words(Sums.nice(list.first().day) + " to " + Sums.nice(list.last().day), 13, K.Soft)
                    Spacer(Modifier.height(6.dp))
                    Parts.Line("Money out", Sums.money(shown.filter { it.pence < 0 }.sumOf { -it.pence }))
                    Parts.Line("Money in", Sums.money(shown.filter { it.pence > 0 }.sumOf { it.pence }), Parts.Good)
                    if (fresh.size < list.size) Parts.Line("Already in KueMoney", (list.size - fresh.size).toString())
                }
                Words("First few:", 13, K.Soft)
                for (t in shown.takeLast(4).reversed()) Parts.Item(
                    null,
                    t.text,
                    Sums.nice(t.day) + " · " + t.category,
                    (if (t.pence > 0) "+" else "") + Sums.money(abs(t.pence)),
                    rightColour = if (t.pence > 0) Parts.Good else K.Ink,
                )
                KueSettings.Toggle(
                    "Swap money in and out",
                    "Some credit card files show spending as plus. Turn this on if the sums above look the wrong way round.",
                    flip,
                    K.look,
                ) {
                    flip = it
                }
                Bits.Field("Which account is this?", account, "Barclays current account") { account = it.take(40) }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Bring in " + fresh.size, main = true, icon = MoneyIcons.TICK) {
                        val n = Books.addTxns(fresh.map { it.copy(account = account.trim()) })
                        Importing.list = emptyList()
                        Money.told = if (n == 0) "Nothing new in that file." else "$n brought in."
                        onBack()
                    }
                    Button("Not now") {
                        Importing.list = emptyList()
                        onBack()
                    }
                }
            }
        }
    }
}
