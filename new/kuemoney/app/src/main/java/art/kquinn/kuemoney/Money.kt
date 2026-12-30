// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** A price a payment was, from a day on (kept when the amount changes, to show a rise). */
data class Price(val from: String, val pence: Long)

/**
 * One regular payment: a subscription, a bill, insurance, a loan. Money in pence, so sums come out exact. Dates are
 * "yyyy-mm-dd"; empty means not set. [every]: "week", "4 weeks", "month", "quarter", "year". [from]: what it is paid
 * from, in the person's own words ("Visa ending 4417", "Joint account"); never a card or account number.
 */
data class Payment(
    val id: String,
    val name: String,
    val pence: Long = 0,
    val every: String = "month",
    val next: String = "",
    val kind: String = "Subscription",
    val from: String = "",
    val site: String = "",
    val trialEnds: String = "",
    val notes: String = "",
    val stopped: Boolean = false,
    val stoppedOn: String = "",
    val prices: List<Price> = emptyList(),
    /**
     * The day of the month it falls on (so one on the 31st goes back to the 31st after a short month); 0 = from [next].
     */
    val onDay: Int = 0,
    /** The budget section it shows in ("" = from its kind), and the person or property it belongs to ("" = shared). */
    val section: String = "",
    val who: String = "",
)

/** Something coming up, for the front page and the reminders. */
data class Coming(val id: String, val what: String, val day: String, val pence: Long, val trial: Boolean = false)

/** Days and money in words, and the sums. Plain Kotlin, so the checks can test them. */
object Sums {
    val everies = listOf("week", "4 weeks", "month", "quarter", "year")
    val kinds = listOf("Subscription", "Bill", "Insurance", "Loan", "Other")

    /** How money is written where the person banks: "£", "€", "kr". */
    var sign by mutableStateOf("£")

    /** "£1,234.50". */
    fun money(pence: Long): String {
        val mark = if (sign.length > 1) "$sign " else sign
        return (if (pence < 0) "-" else "") + mark + "%,.2f".format(Locale.UK, abs(pence) / 100.0)
    }

    /** Typed money ("45", "45.5", "£1,045.50") to pence; null when it isn't a sum. */
    fun pence(typed: String): Long? {
        if (typed.isBlank() || typed.trim() == sign) return 0
        return Read.money(typed)?.takeIf { it >= 0 }
    }

    /** What a payment comes to in an average month (a weekly one is 52 a year, so 52 ÷ 12 a month). */
    fun monthly(p: Payment): Double =
        if (p.stopped) 0.0
        else
            p.pence *
                when (p.every) {
                    "week" -> 52.0 / 12
                    "4 weeks" -> 13.0 / 12
                    "quarter" -> 1.0 / 3
                    "year" -> 1.0 / 12
                    else -> 1.0
                }

    fun monthlyAll(list: List<Payment>): Long = Math.round(list.sumOf { monthly(it) })

    fun yearlyAll(list: List<Payment>): Long = Math.round(list.sumOf { monthly(it) * 12 })

    /**
     * The day after [day] that a payment every [every] falls on. Monthly payments on the 31st fall on the last day of a
     * short month.
     */
    fun step(day: LocalDate, every: String, anchor: Int = day.dayOfMonth): LocalDate =
        when (every) {
            "week" -> day.plusWeeks(1)
            "4 weeks" -> day.plusWeeks(4)
            "quarter" -> day.plusMonths(3).let { it.withDayOfMonth(minOf(anchor, it.lengthOfMonth())) }
            "year" -> day.plusYears(1)
            else -> day.plusMonths(1).let { it.withDayOfMonth(minOf(anchor, it.lengthOfMonth())) }
        }

    /** The next payment day on or after [today], moving on from [next] as each one passes. */
    fun nextFrom(next: String, every: String, today: LocalDate, onDay: Int = 0): String {
        var d = runCatching { LocalDate.parse(next) }.getOrNull() ?: return next
        val anchor = if (onDay > 0) onDay else d.dayOfMonth
        var guard = 0
        while (d.isBefore(today) && guard++ < 2000) d = step(d, every, anchor)
        return d.toString()
    }

    /** Every payment (and trial end) between [today] and [days] days on, soonest first. */
    fun coming(list: List<Payment>, today: LocalDate, days: Long = 30): List<Coming> {
        val end = today.plusDays(days)
        val out = ArrayList<Coming>()
        for (p in list) {
            if (p.stopped) continue
            if (p.trialEnds.isNotEmpty())
                runCatching { LocalDate.parse(p.trialEnds) }
                    .getOrNull()
                    ?.let { t ->
                        if (!t.isBefore(today) && !t.isAfter(end))
                            out += Coming(p.id, p.name, t.toString(), p.pence, trial = true)
                    }
            var d = runCatching { LocalDate.parse(nextFrom(p.next, p.every, today, p.onDay)) }.getOrNull() ?: continue
            val anchor =
                if (p.onDay > 0) p.onDay
                else runCatching { LocalDate.parse(p.next).dayOfMonth }.getOrDefault(d.dayOfMonth)
            var guard = 0
            while (!d.isAfter(end) && guard++ < 60) {
                out += Coming(p.id, p.name, d.toString(), p.pence)
                d = step(d, p.every, anchor)
            }
        }
        return out.sortedWith(compareBy({ it.day }, { it.what.lowercase() }))
    }

    /** Still to pay this calendar month, from [today] on. */
    fun leftThisMonth(list: List<Payment>, today: LocalDate): Long =
        coming(list, today, (today.lengthOfMonth() - today.dayOfMonth).toLong()).filter { !it.trial }.sumOf { it.pence }

    /**
     * The reminders due [today], one whole-app switch: a week before and the day before a yearly or quarterly payment;
     * the day before any other; three days before and the day before a free trial ends.
     */
    fun remindToday(list: List<Payment>, today: LocalDate): List<Coming> =
        coming(list, today, 7).filter { c ->
            val days = ChronoUnit.DAYS.between(today, LocalDate.parse(c.day))
            val p = list.first { it.id == c.id }
            when {
                c.trial -> days == 3L || days == 1L
                p.every == "year" || p.every == "quarter" -> days == 7L || days == 1L
                else -> days == 1L
            }
        }

    /** How much a payment has gone up (or down) since its first price, and since when. Null when it hasn't changed. */
    fun change(p: Payment): Pair<Long, String>? {
        val first = p.prices.minByOrNull { it.from } ?: return null
        val diff = p.pence - first.pence
        return if (diff == 0L) null else diff to first.from
    }

    /** A payment with a new amount: the old one kept as a price from its day, the new from [today]. */
    fun withAmount(p: Payment, pence: Long, today: LocalDate): Payment {
        if (pence == p.pence) return p
        val prices =
            (if (p.prices.isEmpty() && p.pence > 0) listOf(Price("", p.pence)) else p.prices) +
                Price(today.toString(), pence)
        return p.copy(pence = pence, prices = prices)
    }

    private val nice = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

    fun nice(day: String?): String =
        day?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it).format(nice) }.getOrNull() } ?: ""

    fun daysTo(day: String?, today: LocalDate = LocalDate.now()): Long? =
        day?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) }.getOrNull() }

    /** "in 8 days", "tomorrow", "today", "3 days ago". */
    fun inWords(days: Long?): String =
        when {
            days == null -> ""
            days == 0L -> "today"
            days == 1L -> "tomorrow"
            days > 1 -> "in $days days"
            days == -1L -> "yesterday"
            else -> "${-days} days ago"
        }

    /** "every month", "every 4 weeks". */
    fun everyWords(every: String) = "every " + every

    /** A website typed without its start gets one. */
    fun site(typed: String): String =
        typed.trim().let { if (it.isEmpty() || it.startsWith("http")) it else "https://$it" }
}

/** The payments, kept on this phone (and in Android's own backup). */
object Money {
    val payments = mutableStateListOf<Payment>()
    var told by mutableStateOf("")
    /** Whole-app switch, on to start: reminders before payments and before free trials end. */
    var remind by mutableStateOf(true)
        private set

    private val gson = Gson()
    private lateinit var app: Context

    fun ready() = ::app.isInitialized

    fun init(context: Context) {
        app = context.applicationContext
        remind = prefs().getBoolean("remind", true)
        if (payments.isEmpty()) payments.addAll(load(context))
        moveOn()
    }

    private fun prefs() = app.getSharedPreferences("money", Context.MODE_PRIVATE)

    /**
     * The payments, from locked storage. The first time, a copy left unlocked by an older KueMoney is locked and the
     * open one removed.
     */
    @Synchronized
    fun load(context: Context): List<Payment> = runCatching {
        val c = context.applicationContext
        val old = c.getSharedPreferences("money", Context.MODE_PRIVATE)
        val text =
            Vault.read(c, "payments")
                ?: old.getString("payments", null)?.also { plain ->
                    Vault.write(c, "payments", plain)
                    old.edit().remove("payments").apply()
                    Report.note("payments moved to locked storage")
                }
                ?: return emptyList()
        val list: List<Payment?> = gson.fromJson(text, object : TypeToken<List<Payment>>() {}.type) ?: emptyList()
        list.filterNotNull().map { p ->
            val pr: List<Price>? = p.prices
            val sec: String? = p.section
            val w: String? = p.who
            p.copy(prices = pr ?: emptyList(), section = sec ?: "", who = w ?: "")
        }
    }
        .getOrElse {
            Report.note("couldn't read the payments: " + it.message)
            emptyList()
        }

    fun save() {
        runCatching { Vault.write(app, "payments", gson.toJson(payments.toList())) }
            .onFailure { Report.note("couldn't save the payments: " + it.message) }
    }

    /** Read again (after a backup file is brought back). */
    fun reload(context: Context) {
        if (!ready()) {
            init(context)
            return
        }
        payments.clear()
        payments.addAll(load(context))
        moveOn()
    }

    fun chooseRemind(on: Boolean) {
        remind = on
        prefs().edit().putBoolean("remind", on).apply()
    }

    /** Payment days that have passed move on to the next one, so each shows when it is next due. */
    fun moveOn(today: LocalDate = LocalDate.now()) {
        var changed = false
        for (i in payments.indices) {
            val p = payments[i]
            if (p.stopped || p.next.isEmpty()) continue
            val n = Sums.nextFrom(p.next, p.every, today, p.onDay)
            if (n != p.next) {
                payments[i] = p.copy(next = n)
                changed = true
            }
        }
        if (changed) save()
    }

    fun get(id: String) = payments.firstOrNull { it.id == id }

    fun put(p: Payment) {
        val i = payments.indexOfFirst { it.id == p.id }
        if (i >= 0) payments[i] = p else payments.add(p)
        save()
    }

    fun remove(id: String) {
        payments.removeAll { it.id == id }
        save()
    }

    fun newId(): String = UUID.randomUUID().toString()
}
