// v2026.12.31.3
package art.kquinn.kuemoney

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** The person's choices that aren't money: which apps' notices to use, shops' categories, hunter answers. */
data class BookChoices(
    val useApps: List<String> = emptyList(),
    /** Bank apps' notifications whose words Android hid, "app|2026-12-30" each, the newest last. */
    val hidden: List<String> = emptyList(),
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
    /** The country whose banks are listed and whose money is used; blank for the one the phone is in. */
    val area: String = "",
    /** Entries read from the bank itself that the person took out, so that they stay out. */
    val takenOut: List<String> = emptyList(),
    /** An app and a wording of its notifications → what the person said it means: "out", "in" or "no". */
    val wordings: Map<String, String> = emptyMap(),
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

    /** The country whose banks are listed, and whose money every sum is in. */
    var area by mutableStateOf(UK)
        private set

    /** The bank balance, payday, pots, what is owned, and money between friends. */
    var ahead by mutableStateOf(AheadBook())
        private set

    private val gson = Gson()
    private lateinit var app: Context
    val names =
        listOf("lines", "incomes", "allowances", "txns", "scores", "debts", "watches", "waiting", "choices", "payments", "ahead")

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
        val place: String? = c.area
        val w: Map<String, String>? = c.wordings
        return c.copy(
            area = place ?: "",
            wordings = w ?: emptyMap(),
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

    /** Lists the banks of another country and puts every sum in its money; blank goes back to the phone's own. */
    fun chooseArea(code: String) {
        choose { it.copy(area = code) }
        settleArea()
        hearAgain(true)
        if (JointSync.on) JointSync.soon(app)
    }

    /**
     * What was kept before a country could be chosen is in pounds, and stays so whatever country the phone is in. Done
     * once; a copy without a word on countries is one from before.
     */
    private fun settleMoney() {
        val kept = Vault.read(app, "choices")
        if (kept == null && Vault.has(app, "choices") || kept?.contains("\"area\"") == true) return
        val used = names.any { it != "choices" && (Vault.read(app, it)?.length ?: 0) > 2 }
        choose { it.copy(area = if (used) UK.code else "") }
    }

    private fun settleArea() {
        area = Banks.area(choices.area) ?: Banks.here(app)
        Sums.sign = area.sign
    }

    fun look(change: (AheadBook) -> AheadBook) {
        ahead = change(ahead)
        write("ahead", ahead)
    }

    private fun readAhead(): AheadBook {
        val b = runCatching { gson.fromJson(Vault.read(app, "ahead") ?: "{}", AheadBook::class.java) }.getOrNull() ?: AheadBook()
        val p: List<Pot>? = b.pots
        val o: List<Own>? = b.owns
        val w: List<PricePoint>? = b.worth
        val i: List<Iou>? = b.ious
        return b.copy(
            pots = p.orEmpty(),
            owns = o.orEmpty(),
            worth = w.orEmpty(),
            ious = i.orEmpty(),
        )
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

    /**
     * New movements in, those already here left out, though one kept without a shop's name takes the statement's. How
     * many were added, and how many of the payments here were told of by PayPal or Curve and the bank both.
     */
    fun addTxns(incoming: List<Txn>): Pair<Int, Int> {
        val same = Csv.same(incoming, txns)
        var named = false
        for ((i, j) in same) {
            val shop = incoming[i].text
            if (txns[j].text != "Payment" || shop == "Payment") continue
            txns[j] = txns[j].let { it.copy(text = shop, category = Cats.guess(shop, it.pence, choices.learned)) }
            named = true
        }
        val fresh = incoming.filterIndexed { i, _ -> i !in same }.map { it.copy(id = newId()) }
        if (fresh.isEmpty() && !named) return 0 to 0
        val both = settle(txns + fresh)
        saveTxns()
        return fresh.size to both
    }

    /** [list] in the spending's place, with what PayPal or Curve and the bank both told of kept once. How many were. */
    private fun settle(list: List<Txn>): Int {
        val settled = Passing.settle(list)
        fill(txns, settled.sortedByDescending { it.day })
        return list.size - settled.size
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

    /** Whether an app's notifications are read: a listed bank's are unless it is left out, another's once chosen. */
    fun reads(app: String): Boolean =
        app !in choices.ignoreApps && (Banks.forApp(app, area) != null || app in choices.useApps)

    /**
     * A notification from [from], which the phone calls [label], put up at [at] (ms). A payment in it goes in the
     * spending. One worded so that it isn't plain which way the money went waits to be asked about, and so does one
     * only told in another country's money. Only bank apps are heard, and any app chosen by the person; a text only
     * when a bank sent it.
     */
    fun hear(from: String, label: String, at: Long, title: String, body: String) {
        if (!reads(from)) return
        val bank = Banks.forApp(from, area) ?: if (Talk.isTexts(app, from)) sender(title) ?: return else null
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        val answers = choices.wordings.filterKeys { it.startsWith("$from|") }.mapKeys { it.key.substringAfter('|') }
        val got = Notices.read(title, body, area, bank, answers)
        if (got == null) {
            Notices.card(title, body, day, area, bank)?.let { cardAlert(day, it) }
            return
        }
        val account = (if (got.card.isEmpty()) null else Banks.named(got.card, area)?.name) ?: bank?.name ?: label
        // An account that is linked says it better itself.
        if (Starling.on && account == Starling.NAME) {
            Starling.soon(app)
            return
        }
        val t = Txn("", day.toString(), got.pence, got.text, "", "notice", account, got.raw, at, from)
        when {
            got.other.isNotEmpty() -> wait(t, label, "", got.other)
            got.sure -> addNotice(t)
            else -> wait(t, label, got.wording)
        }
    }

    /** The bank a text is from: its sender is the bank's name and nothing else ("Barclaycard", "NatWest Bank"). */
    private fun sender(title: String): Bank? =
        Banks.named(title, area)?.takeIf { bank ->
            val low = title.lowercase(Locale.UK).removeSuffix(" bank").trim()
            low == bank.name.lowercase(Locale.UK).removeSuffix(" bank")
        }

    /**
     * Takes out what was read from mail, chats, browsers and the like, which are prices and headlines and not payments,
     * and stops listening to any of them.
     */
    private fun dropTalk() {
        val chosen = choices.useApps.filter { Talk.isTalk(app, it) }
        if (chosen.isNotEmpty()) choose { it.copy(useApps = it.useApps - chosen.toSet()) }
        val old = txns.size
        if (txns.removeAll { Talk.wrote(app, it) }) {
            saveTxns()
            Report.note("not payments, taken out: " + (old - txns.size))
        }
        if (waiting.removeAll { !reads(it.pkg) }) saveWaiting()
    }

    /**
     * Notices that wait with no question of their own to answer, read again: those of an app that has become a listed
     * bank's since and, with [foreign], those in another country's money, once the country is changed.
     */
    private fun hearAgain(foreign: Boolean) {
        val old = waiting.filter {
            it.wording.isEmpty() && it.raw.isNotEmpty() && (foreign || it.other.isEmpty()) && reads(it.pkg)
        }
        if (old.isEmpty()) return
        drop(old)
        for (w in old) {
            val noon = Read.day(w.day)?.let { LocalDate.parse(it).atTime(12, 0).atZone(ZoneId.systemDefault()) }
            val at = if (w.at > 0) w.at else noon?.toInstant()?.toEpochMilli() ?: continue
            hear(w.pkg, w.app, at, w.raw.substringBefore(". "), w.raw.substringAfter(". ", ""))
        }
    }

    private fun wait(t: Txn, label: String, wording: String, other: String = "") {
        val key = t.app + "|" + t.at + "|" + t.pence
        if (waiting.any { it.key == key }) return
        waiting.add(Waiting(t.app, label, t.day, t.pence, t.text, key, t.raw, t.at, wording, other))
        while (waiting.size > 300) waiting.removeAt(0)
        saveWaiting()
    }

    /** A card company's alert: the card it's about is updated, or added if it isn't in Credit yet. */
    private fun cardAlert(day: LocalDate, c: Notices.Card) {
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
        if (twin != null && Passing.apart(twin, t) == null) {
            if (twin.text == "Payment" && t.text != "Payment") putTxn(twin.copy(text = t.text, category = category(t)))
            return
        }
        // One that a statement or the bank itself brought in already.
        if (Csv.fresh(listOf(t), txns.filter { it.source == "csv" }).isEmpty()) return
        if (txns.any { it.source == Starling.SOURCE && it.pence == t.pence && Starling.apart(t, it) != null }) return
        if (Starling.on) Starling.soon(app)
        settle(txns + t.copy(id = newId(), category = category(t)))
        saveTxns()
    }

    /** What comes in to a credit card is its own bill being paid, not income. */
    private fun category(t: Txn): String =
        if (t.pence > 0 && Banks.forApp(t.app, area)?.isCard == true) "Transfers"
        else Cats.guess(t.text, t.pence, choices.learned)

    /** What a waiting notice tells of, as a movement that isn't kept yet. */
    fun Waiting.txn(pence: Long = this.pence): Txn {
        val account = Banks.forApp(pkg, area)?.name ?: app
        return Txn("", day, pence, text, "", "notice", account, raw, at, pkg)
    }

    /** What the person said a notice means, for it and for every one from that app worded the same, now and later. */
    fun answer(w: Waiting, said: String) {
        choose { it.copy(wordings = it.wordings + (w.pkg + "|" + w.wording to said)) }
        val same = waiting.filter { it.pkg == w.pkg && it.wording == w.wording }
        if (said != Notices.NOT_MONEY)
            for (x in same) addNotice(x.txn(if (said == Notices.IN) abs(x.pence) else -abs(x.pence)))
        drop(same)
    }

    /** Forgets some waiting notices. */
    fun drop(list: List<Waiting>) {
        waiting.removeAll(list)
        saveWaiting()
    }

    /** A bank app's notification came with its words hidden: Android 15 took a number in it for a security code. */
    fun heardHidden(pkg: String, at: Long) {
        if (!reads(pkg)) return
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        choose { it.copy(hidden = (it.hidden + "$pkg|$day").takeLast(50)) }
    }

    fun useApp(pkg: String) {
        choose { it.copy(useApps = (it.useApps + pkg).distinct(), ignoreApps = it.ignoreApps - pkg) }
        val mine = waiting.filter { it.pkg == pkg && it.wording.isEmpty() && it.other.isEmpty() }
        for (w in mine) addNotice(w.txn())
        drop(mine)
    }

    fun ignoreApp(pkg: String) {
        choose { it.copy(ignoreApps = (it.ignoreApps + pkg).distinct(), useApps = it.useApps - pkg) }
        waiting.removeAll { it.pkg == pkg }
        saveWaiting()
    }

    /** What a linked bank says: its movements, and the ids of those that came to nothing. */
    fun fromBank(list: List<Txn>, void: Set<String>) {
        val merged =
            Passing.settle(Starling.merge(txns.toList(), list, void, choices.takenOut.toSet())).sortedByDescending {
                it.day
            }
        if (merged == txns.toList()) return
        fill(txns, merged)
        saveTxns()
    }

    /** Takes a notice's movement out and, with [always], leaves out every one from that app worded the same. */
    fun removeTxn(t: Txn, always: Boolean) {
        if (t.source == Starling.SOURCE) choose { it.copy(takenOut = (it.takenOut + t.id).takeLast(2000)) }
        txns.removeAll { it.id == t.id }
        saveTxns()
        if (!always || t.app.isEmpty()) return
        val head = t.raw.substringBefore(". ")
        val got = Notices.read(head, t.raw.substringAfter(". ", ""), area, Banks.forApp(t.app, area)) ?: return
        choose { it.copy(wordings = it.wordings + (t.app + "|" + got.wording to Notices.NOT_MONEY)) }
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
                val a: String? = t.app
                val v: String? = t.via
                t.copy(raw = r ?: "", app = a ?: "", via = v ?: "")
            }
        choices = cleanChoices()
        settleMoney()
        settleArea()
        val tidied = Passing.settle(Notices.tidy(stored, choices.learned))
        fill(txns, tidied)
        if (tidied != stored.sortedByDescending { it.day }) {
            saveTxns()
            Report.note("spending tidied: ${stored.size} to ${tidied.size}")
        }
        ahead = readAhead()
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
                val s: String? = w.wording
                val o: String? = w.other
                w.copy(raw = r ?: "", wording = s ?: "", other = o ?: "")
            },
        )
        dropTalk()
        hearAgain(false)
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
