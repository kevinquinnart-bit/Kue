// v2026.12.25
package art.kquinn.kuemoney

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** The person's choices that aren't money: which apps' notices to use, shops' categories, hunter answers. */
data class BookChoices(
    val useApps: List<String> = emptyList(),
    val ignoreApps: List<String> = emptyList(),
    /** Shop words → the category the person chose for it. */
    val learned: Map<String, String> = emptyMap(),
    /** Repeating charges the person said aren't subscriptions. */
    val notSubs: List<String> = emptyList(),
    /** Ways to save the person put away, and budget updates answered. */
    val hiddenTips: List<String> = emptyList(),
    /** Budget sections the person has closed. */
    val closed: List<String> = emptyList(),
    /** Budget lines removed, by id, with when (ms), so the joint budget removes them on the other phone too. */
    val gone: Map<String, Long> = emptyMap(),
    /** Check watched prices once a day. */
    val watchDaily: Boolean = true,
)

object Books {
    val lines = mutableStateListOf<Line>()
    val txns = mutableStateListOf<Txn>()
    val scores = mutableStateListOf<Score>()
    val debts = mutableStateListOf<Debt>()
    val watches = mutableStateListOf<Watch>()
    val waiting = mutableStateListOf<Waiting>()
    var choices by mutableStateOf(BookChoices())
        private set

    private val gson = Gson()
    private lateinit var app: Context
    val names =
        listOf("lines", "incomes", "allowances", "txns", "scores", "debts", "watches", "waiting", "choices", "payments")

    fun ready() = ::app.isInitialized

    @Synchronized
    fun init(context: Context) {
        if (ready()) return
        app = context.applicationContext
        reload()
    }

    /** A saved copy from an older KueMoney may miss a list; Gson leaves it out, so it is put back empty. */
    private fun clean(c: BookChoices): BookChoices {
        val a: List<String>? = c.useApps
        val b: List<String>? = c.ignoreApps
        val l: Map<String, String>? = c.learned
        val n: List<String>? = c.notSubs
        val h: List<String>? = c.hiddenTips
        val x: List<String>? = c.closed
        val g: Map<String, Long>? = c.gone
        return c.copy(
            gone = g ?: emptyMap(),
            useApps = a ?: emptyList(),
            ignoreApps = b ?: emptyList(),
            learned = l ?: emptyMap(),
            notSubs = n ?: emptyList(),
            hiddenTips = h ?: emptyList(),
            closed = x ?: emptyList(),
        )
    }

    private fun <T> fill(list: SnapshotStateList<T>, items: List<T>) {
        list.clear()
        list.addAll(items)
    }

    private fun <T> readList(name: String, type: Class<T>): List<T> = runCatching {
        val text = Vault.read(app, name) ?: return emptyList()
        val list: List<T?> = gson.fromJson(text, TypeToken.getParameterized(List::class.java, type).type) ?: emptyList()
        list.filterNotNull()
    }
        .getOrElse {
            Report.note("couldn't read $name: " + it.message)
            emptyList()
        }

    private fun write(name: String, value: Any) {
        runCatching { Vault.write(app, name, gson.toJson(value)) }
            .onFailure { Report.note("couldn't save $name: " + it.message) }
    }

    /** Saves the lines, and tells the joint budget unless the change came from it. */
    fun saveLines(fromJoint: Boolean = false) {
        write("lines", lines.toList())
        if (!fromJoint) JointSync.soon(app)
    }

    fun saveTxns() = write("txns", txns.toList())

    fun saveScores() = write("scores", scores.toList())

    fun saveDebts() = write("debts", debts.toList())

    fun saveWatches() = write("watches", watches.toList())

    fun saveWaiting() = write("waiting", waiting.toList())

    fun choose(change: (BookChoices) -> BookChoices) {
        choices = change(choices)
        write("choices", choices)
    }

    fun newId(): String = UUID.randomUUID().toString()

    // Changes, each saved straight away

    fun <T> put(list: SnapshotStateList<T>, item: T, same: (T) -> Boolean, save: () -> Unit) {
        val i = list.indexOfFirst(same)
        if (i >= 0) list[i] = item else list.add(item)
        save()
    }

    /** Saves a line. It always counts as later than the copy it was made from, even if a phone's clock is wrong. */
    fun putLine(x: Line) {
        val now = maxOf(System.currentTimeMillis(), x.changed + 1)
        put(lines, x.copy(changed = now), { it.id == x.id }, { saveLines() })
    }

    fun removeLine(id: String) {
        lines.removeAll { it.id == id }
        val now = System.currentTimeMillis()
        choose { c -> c.copy(gone = (c.gone + (id to now)).filterValues { now - it < Joint.KEEP_GONE_MS }) }
        saveLines()
    }

    fun putDebt(x: Debt) = put(debts, x, { it.id == x.id }, ::saveDebts)

    fun putScore(x: Score) = put(scores, x, { it.id == x.id }, ::saveScores)

    fun putWatch(x: Watch) = put(watches, x, { it.id == x.id }, ::saveWatches)

    fun putTxn(x: Txn) = put(txns, x, { it.id == x.id }, ::saveTxns)

    /** Newest first (a sorted copy put back; the list itself isn't sorted in place). */
    fun sortTxns() {
        val sorted = txns.sortedByDescending { it.day }
        txns.clear()
        txns.addAll(sorted)
    }

    /** New movements in, those already here left out. How many were added. */
    fun addTxns(incoming: List<Txn>): Int {
        val fresh = Csv.fresh(incoming, txns).map { it.copy(id = newId()) }
        if (fresh.isEmpty()) return 0
        txns.addAll(fresh)
        sortTxns()
        saveTxns()
        return fresh.size
    }

    /** One shop's category, chosen by the person: kept for the future and put on every movement from that shop. */
    fun learn(text: String, category: String) {
        val shop = Cats.shop(text)
        if (shop.isEmpty()) return
        choose { it.copy(learned = it.learned + (shop to category)) }
        for (i in txns.indices) if (Cats.shop(txns[i].text) == shop && txns[i].category != category)
            txns[i] = txns[i].copy(category = category)
        saveTxns()
    }

    // Bank app notices

    /** A money notice from [pkg]: used now if the app is chosen, kept waiting if not asked about yet, else dropped. */
    fun notice(pkg: String, app: String, day: LocalDate, got: Notices.Got, key: String) {
        if (pkg in choices.ignoreApps) return
        if (pkg in choices.useApps) {
            addNotice(
                Txn(
                    "",
                    day.toString(),
                    got.pence,
                    got.text,
                    Cats.guess(got.text, got.pence, choices.learned),
                    "notice",
                    app,
                    got.raw,
                )
            )
            return
        }
        if (waiting.any { it.key == key }) return
        waiting.add(Waiting(pkg, app, day.toString(), got.pence, got.text, key, got.raw))
        while (waiting.size > 300) waiting.removeAt(0)
        saveWaiting()
    }

    /** A card company's alert: the card it's about is updated, or added if it isn't in Credit yet. */
    fun cardAlert(pkg: String, day: LocalDate, c: Notices.Card) {
        if (pkg in choices.ignoreApps) return
        val first = c.issuer.lowercase(Locale.UK).substringBefore(' ')
        val old = debts.firstOrNull {
            it.kind == "Credit card" && it.name.lowercase(Locale.UK).contains(first)
        }
        putDebt(Notices.apply(old ?: Debt(newId(), c.issuer, "Credit card"), c, day))
        Report.note("card alert: ${c.kind} for ${c.issuer}")
    }

    /** A notice's money, unless another app has told of it already; a better shop name than "Payment" is kept. */
    private fun addNotice(t: Txn) {
        if (Notices.sentence(t.text)) return
        val twin = Notices.twin(t, txns)
        if (twin == null) {
            addTxns(listOf(t))
            return
        }
        if (twin.text == "Payment" && t.text != "Payment") putTxn(twin.copy(text = t.text, category = t.category))
    }

    fun useApp(pkg: String) {
        choose { it.copy(useApps = (it.useApps + pkg).distinct(), ignoreApps = it.ignoreApps - pkg) }
        val mine = waiting.filter { it.pkg == pkg }
        for (w in mine) addNotice(
            Txn("", w.day, w.pence, w.text, Cats.guess(w.text, w.pence, choices.learned), "notice", w.app, w.raw)
        )
        waiting.removeAll { it.pkg == pkg }
        saveWaiting()
    }

    fun ignoreApp(pkg: String) {
        choose { it.copy(ignoreApps = (it.ignoreApps + pkg).distinct(), useApps = it.useApps - pkg) }
        waiting.removeAll { it.pkg == pkg }
        saveWaiting()
    }

    // The backup file

    /** Everything, as one text, for a backup file. */
    fun everything(): String = gson.toJson(names.associateWith { Vault.read(app, it) ?: "" })

    /** Everything back from a backup file's text. False when it isn't one. */
    fun bringBack(context: Context, text: String): Boolean {
        val map: Map<String, String> =
            runCatching {
                gson.fromJson<Map<String, String>>(
                    text,
                    TypeToken.getParameterized(Map::class.java, String::class.java, String::class.java).type,
                )
            }
                .getOrNull() ?: return false
        if (map.keys.none { it in names }) return false
        // A list missing from an older backup is emptied, so nothing from before is mixed in.
        for (n in names) {
            val text = map[n]?.takeIf { it.isNotEmpty() } ?: if (n == "choices") continue else "[]"
            Vault.write(context, n, text)
        }
        if (!ready()) app = context.applicationContext
        reload()
        Money.reload(context)
        return true
    }

    private fun reload() {
        fill(lines, readList("lines", Line::class.java).map { clean(it) })
        moveOld()
        val stored =
            readList("txns", Txn::class.java).map { t ->
                val r: String? = t.raw
                t.copy(raw = r ?: "")
            }
        val tidied = Notices.tidy(stored, cleanChoices().learned)
        fill(txns, tidied)
        if (tidied != stored.sortedByDescending { it.day }) {
            saveTxns()
            Report.note("spending tidied: ${stored.size} to ${tidied.size}")
        }
        fill(scores, readList("scores", Score::class.java))
        fill(
            debts,
            readList("debts", Debt::class.java).map { d ->
                val a: String? = d.balanceDay
                val b: String? = d.billDue
                val n: String? = d.promoEnds
                d.copy(balanceDay = a ?: "", billDue = b ?: "", promoEnds = n ?: "")
            },
        )
        fill(
            watches,
            readList("watches", Watch::class.java).map { w ->
                val pr: List<PricePoint>? = w.prices
                w.copy(prices = pr ?: emptyList())
            },
        )
        fill(
            waiting,
            readList("waiting", Waiting::class.java).map { w ->
                val r: String? = w.raw
                w.copy(raw = r ?: "")
            },
        )
        choices = cleanChoices()
    }

    private fun cleanChoices(): BookChoices =
        Vault.read(app, "choices")
            ?.let { runCatching { gson.fromJson(it, BookChoices::class.java) }.getOrNull() }
            ?.let { clean(it) } ?: BookChoices()

    private fun clean(l: Line): Line {
        val sec: String? = l.section
        val w: String? = l.who
        val c: String? = l.category
        val m: String? = l.match
        val ch: String? = l.checked
        val e: String? = l.every
        val n: String? = l.name
        return l.copy(
            section = sec ?: Budget.OTHER,
            who = w ?: "",
            category = c ?: "",
            match = m ?: "",
            checked = ch ?: "",
            every = e ?: "month",
            name = n ?: "",
        )
    }

    /** Money in and allowances from an older copy become budget lines, once, and the old lists are emptied. */
    private fun moveOld() {
        val oldIn = readList("incomes", Income::class.java)
        val oldAllow = readList("allowances", Allowance::class.java)
        if (oldIn.isEmpty() && oldAllow.isEmpty()) return
        val today = LocalDate.now().toString()
        for (i in oldIn) lines.add(Line(newId(), Budget.IN, i.name, i.pence, i.every, checked = today))
        for (a in oldAllow) {
            val (section, name) =
                when (a.category) {
                    "Groceries" -> "Household" to "Food shopping"
                    "Transport" -> "Transport" to "Fuel"
                    "Eating out" -> "Social and leisure" to "Eating out and takeaways"
                    "Entertainment" -> "Social and leisure" to "Going out"
                    "Health" -> "Health" to "Health"
                    "Home",
                    "Family",
                    "Shopping" -> "Household" to a.category
                    else -> Budget.OTHER to a.category
                }
            lines.add(Line(newId(), section, name, a.pence, "month", category = a.category, checked = today))
        }
        saveLines()
        write("incomes", emptyList<Income>())
        write("allowances", emptyList<Allowance>())
        Report.note("moved ${oldIn.size} money in and ${oldAllow.size} allowances into the budget")
    }

    /** Removes every movement (spending) brought in; the rest stays. */
    fun clearSpending() {
        txns.clear()
        waiting.clear()
        saveTxns()
        saveWaiting()
    }
}
