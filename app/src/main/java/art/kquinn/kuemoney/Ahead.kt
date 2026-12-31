// v2026.12.31
package art.kquinn.kuemoney

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Money put by for something. [puts] is what went in (or came out) and when. */
data class Pot(val id: String = "", val name: String = "", val target: Long = 0, val by: String = "", val puts: List<PricePoint> = emptyList()) {
    val saved: Long
        get() = puts.sumOf { it.pence }
}

/** Something owned: savings, a house, a car, a pension. */
data class Own(val id: String = "", val name: String = "", val kind: String = "Savings", val pence: Long = 0)

/** Money between friends: above nought they owe the person, below it the person owes them. */
data class Iou(val id: String = "", val who: String = "", val pence: Long = 0, val what: String = "", val day: String = "")

/** What looking ahead needs that isn't kept anywhere else. */
data class AheadBook(
    /** What was in the bank on [balanceDay]. */
    val balance: Long = 0,
    val balanceDay: String = "",
    val payday: String = "",
    val payEvery: String = "month",
    val pay: Long = 0,
    val pots: List<Pot> = emptyList(),
    val owns: List<Own> = emptyList(),
    /** What everything came to, one for each month. */
    val worth: List<PricePoint> = emptyList(),
    val ious: List<Iou> = emptyList(),
    /** What more than the minimums could go to cards and loans each month. */
    val extra: Long = 0,
)

/** One day to come: what is in the bank at its end, and what came and went. */
data class DayAhead(val day: LocalDate, val left: Long, val moves: List<Pair<String, Long>>)

/** One way of clearing every card and loan: how many months, the interest on the way, and which goes when. */
data class Clear(val months: Int, val interest: Long, val order: List<Pair<String, Int>>)

/** Something paid again and again that costs more than it did a year ago. */
data class Rise(val name: String, val before: Long, val now: Long, val times: Int)

/** Looking ahead: the sums. Plain Kotlin, so the checks can test them. */
object Ahead {
    /** What is in the bank now: what was typed, and everything that has gone in or out on the days since. */
    fun now(b: AheadBook, txns: List<Txn>): Long = b.balance + txns.filter { it.day > b.balanceDay && it.category != "Transfers" }.sumOf { it.pence }

    /** The next payday on or after [today]. */
    fun payday(b: AheadBook, today: LocalDate): LocalDate? = if (b.payday.isEmpty()) null else runCatching { LocalDate.parse(Sums.nextFrom(b.payday, b.payEvery, today)) }.getOrNull()

    /** What goes each day on food, travel and the rest: the budget's own sums for them, or what was really spent. */
    fun everyday(lines: List<Line>, txns: List<Txn>, payments: List<Payment>, today: LocalDate): Long {
        val planned = Plan.tracked(lines).sumOf { it.second }
        val month =
            if (planned > 0) planned
            else {
                val from = today.minusDays(60)
                val known = txns.filter { it.day >= from.toString() }
                val days = known.minOfOrNull { it.day }?.let { ChronoUnit.DAYS.between(LocalDate.parse(it), today) } ?: 0
                if (days < 14) 0 else ((Plan.spent(known, from, today) * 30.4 / days) - Sums.monthlyAll(payments)).coerceAtLeast(0.0).roundToLong()
            }
        return (month * 12 / 365.0).roundToLong()
    }

    /** Every day from tomorrow for [days]: pay in, payments out, cards' and loans' minimums, and everyday spending. */
    fun flow(b: AheadBook, start: Long, payments: List<Payment>, debts: List<Debt>, each: Long, today: LocalDate, days: Int = 90): List<DayAhead> {
        val moves = HashMap<LocalDate, ArrayList<Pair<String, Long>>>()
        fun put(d: LocalDate, what: String, p: Long) = moves.getOrPut(d) { ArrayList() }.add(what to p)
        for (c in Sums.coming(payments, today.plusDays(1), days.toLong())) if (!c.trial) put(LocalDate.parse(c.day), c.what, -c.pence)
        for (d in Budget.debtsCounted(debts, payments)) {
            var on = runCatching { LocalDate.parse(d.billDue) }.getOrNull() ?: today.plusMonths(1).withDayOfMonth(1)
            val first = on
            while (!on.isAfter(today)) on = Sums.step(on, "month")
            while (!on.isAfter(today.plusDays(days.toLong()))) {
                put(on, d.name, -(if (on == first && d.bill > 0) d.bill else d.minimum))
                on = Sums.step(on, "month")
            }
        }
        var p = payday(b, today.plusDays(1))
        val anchor = runCatching { LocalDate.parse(b.payday).dayOfMonth }.getOrDefault(1)
        while (p != null && b.pay > 0 && !p.isAfter(today.plusDays(days.toLong()))) {
            put(p, "Pay", b.pay)
            p = Sums.step(p, b.payEvery, anchor)
        }
        var left = start
        return (1..days).map { n ->
            val d = today.plusDays(n.toLong())
            val m = moves[d].orEmpty()
            left += m.sumOf { it.second } - each
            DayAhead(d, left, m)
        }
    }

    /** What can be spent, in all and each day, before the next pay, with the payments before it and the pots seen to. */
    data class Safe(val until: LocalDate, val days: Int, val bills: Long, val pots: Long, val all: Long) {
        val each: Long
            get() = if (all <= 0) 0 else all / days.coerceAtLeast(1)
    }

    fun safe(b: AheadBook, start: Long, payments: List<Payment>, debts: List<Debt>, today: LocalDate): Safe? {
        val until = payday(b, today.plusDays(1)) ?: return null
        val days = ChronoUnit.DAYS.between(today, until).toInt()
        val bills = flow(b, 0, payments, debts, 0, today, days).flatMap { it.moves }.filter { it.second < 0 }.sumOf { -it.second }
        val pots = b.pots.sumOf { stillThisMonth(it, today) }
        return Safe(until, days, bills, pots, start - bills - pots)
    }

    /** What a pot needs each month to be full by its day; null with no day, or once it is full. */
    fun monthly(p: Pot, today: LocalDate): Long? {
        val by = runCatching { LocalDate.parse(p.by) }.getOrNull() ?: return null
        val need = p.target - p.saved
        if (need <= 0) return null
        val months = ChronoUnit.MONTHS.between(today.withDayOfMonth(1), by.withDayOfMonth(1)).coerceAtLeast(1)
        return (need + months - 1) / months
    }

    /** What this month's share still wants. */
    fun stillThisMonth(p: Pot, today: LocalDate): Long {
        val m = today.toString().take(7)
        val put = p.puts.filter { it.day.startsWith(m) }.sumOf { it.pence }
        val before = p.copy(puts = p.puts.filter { !it.day.startsWith(m) })
        return ((monthly(before, today) ?: return 0) - put).coerceAtLeast(0)
    }

    /** The first day [price] could be paid and never leave less than nothing in the days known, or null. */
    fun afford(price: Long, start: Long, flow: List<DayAhead>, today: LocalDate): LocalDate? {
        // The least there is from each day on.
        var least = Long.MAX_VALUE
        val from = LongArray(flow.size + 1)
        for (i in flow.indices.reversed()) {
            least = minOf(least, flow[i].left)
            from[i + 1] = least
        }
        from[0] = minOf(start, least)
        for (i in from.indices) if (from[i] >= price) return today.plusDays(i.toLong())
        return null
    }

    // Clearing what is owed

    /** Every card and loan paid its minimum, and [extra] on one at a time: the dearest first, or the smallest. */
    fun clear(debts: List<Debt>, extra: Long, dearest: Boolean): Clear? {
        val live = debts.filter { it.balance > 0 }.sortedWith(if (dearest) compareByDescending<Debt> { it.apr }.thenBy { it.balance } else compareBy { it.balance })
        if (live.isEmpty() || live.any { it.minimum <= 0 }) return null
        val left = live.map { it.balance.toDouble() }.toDoubleArray()
        val done = LinkedHashMap<String, Int>()
        val all = live.sumOf { it.minimum } + extra
        var interest = 0.0
        for (month in 1..600) {
            for (i in live.indices) if (left[i] > 0) {
                    val more = left[i] * live[i].apr / 1200
                    interest += more
                    left[i] += more
                }
            var money = all.toDouble()
            for (i in live.indices) if (left[i] > 0) {
                    val pay = minOf(left[i], live[i].minimum.toDouble(), money)
                    left[i] -= pay
                    money -= pay
                }
            for (i in live.indices) if (left[i] > 0 && money > 0) {
                    val pay = minOf(left[i], money)
                    left[i] -= pay
                    money -= pay
                }
            for (i in live.indices) if (left[i] < 0.5 && live[i].name !in done) done[live[i].name] = month
            if (left.all { it < 0.5 }) return Clear(month, interest.roundToLong(), done.toList())
        }
        return null
    }

    // Everything there is

    fun worth(b: AheadBook, bank: Long, debts: List<Debt>): Long = (if (b.balanceDay.isEmpty()) 0 else bank) + b.owns.sumOf { it.pence } + b.ious.sumOf { it.pence } - debts.sumOf { it.balance }

    /** The months kept, with this one put right. */
    fun kept(worth: List<PricePoint>, now: Long, today: LocalDate): List<PricePoint> = (worth.filter { it.day.take(7) != today.toString().take(7) } + PricePoint(today.toString(), now)).sortedBy { it.day }.takeLast(240)

    /** What each friend owes, or is owed, all put together. */
    fun between(ious: List<Iou>): List<Pair<String, Long>> = ious.groupBy { it.who.trim() }.map { (w, l) -> w to l.sumOf { it.pence } }.filter { it.second != 0L }.sortedByDescending { abs(it.second) }

    /** A bill split evenly: the odd pennies go one each to the first few, so that it comes to the whole. */
    fun split(pence: Long, ways: Int): List<Long> = List(ways) { pence / ways + if (it < pence % ways) 1 else 0 }

    // What has gone up

    /**
     * What is paid again and again to the same place, set beside the same three months a year before. Only where the
     * sums hardly vary from one time to the next, so that it is the price that changed and not what was bought.
     */
    fun rises(txns: List<Txn>, today: LocalDate): List<Rise> {
        val out = ArrayList<Rise>()
        fun steady(l: List<Long>): Long? {
            if (l.size < 2) return null
            val s = l.sorted()
            val mid = s[s.size / 2]
            return if (s.last() - s.first() <= mid * 0.12) mid else null
        }
        val spent = txns.filter { it.pence < 0 && it.category != "Transfers" }
        fun within(t: Txn, a: LocalDate, b: LocalDate) = t.day > a.toString() && t.day <= b.toString()
        val lately = spent.filter { within(it, today.minusDays(95), today) }.groupBy { Cats.shop(it.text) }
        val before = spent.filter { within(it, today.minusDays(95 + 365), today.minusDays(365)) }.groupBy { Cats.shop(it.text) }
        for ((shop, l) in lately) {
            if (shop.isEmpty()) continue
            val now = steady(l.map { -it.pence }) ?: continue
            val was = steady(before[shop].orEmpty().map { -it.pence }) ?: continue
            // More than doubled is something else bought there, not a rise.
            if (now > was * 2 || was > now * 2) continue
            out += Rise(l.first().text, was, now, l.size)
        }
        return out.sortedByDescending { (it.now - it.before) * it.times }
    }

    /** The person's own inflation from [rises], each counting for as much as is spent on it. In percent. */
    fun inflation(rises: List<Rise>): Double? {
        val was = rises.sumOf { it.before * it.times }
        return if (rises.size < 3 || was == 0L) null else (rises.sumOf { it.now * it.times } - was) * 100.0 / was
    }

    /** What rounding every payment up to the next pound would have put by in the last [days]. */
    fun roundUps(txns: List<Txn>, today: LocalDate, days: Long = 30): Long = txns.filter { it.pence < 0 && it.category != "Transfers" && Plan.inRange(it.day, today.minusDays(days), today) }.sumOf { (100 - (-it.pence) % 100) % 100 }

    // Out of KueMoney

    /** The spending as a table any spreadsheet opens. */
    fun table(txns: List<Txn>): String {
        fun cell(s: String) = if (s.any { it in ",\"\n" }) "\"" + s.replace("\"", "\"\"") + "\"" else s
        return "Date,Amount,What,Category,Account\n" + txns.sortedBy { it.day }.joinToString("\n") { listOf(it.day, "%.2f".format(Locale.UK, it.pence / 100.0), it.text, it.category, it.account).joinToString(",", transform = ::cell) } + "\n"
    }

    /** "2 years 3 months". */
    fun long(months: Int): String =
        listOfNotNull((months / 12).takeIf { it > 0 }?.let { if (it == 1) "1 year" else "$it years" }, (months % 12).takeIf { it > 0 || months < 12 }?.let { if (it == 1) "1 month" else "$it months" }).joinToString(" ")

    fun percent(p: Double): String = "%.1f%%".format(Locale.UK, (p * 10).roundToInt() / 10.0)
}
