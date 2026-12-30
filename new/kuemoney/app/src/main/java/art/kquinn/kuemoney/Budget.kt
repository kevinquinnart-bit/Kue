// v2026.12.24
package art.kquinn.kuemoney

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * One line of the budget, money in or out. [who]: the person or property it belongs to ("" = shared). [category]: a
 * spending category to compare it with ("" = none). [match]: the shop words of the bank movements it is (wages from an
 * employer, a charge found repeating), so the sum can follow them. [checked]: the day the sum was last set or
 * confirmed.
 */
data class Line(
    val id: String = "",
    val section: String = "",
    val name: String = "",
    val pence: Long = 0,
    val every: String = "month",
    val who: String = "",
    val category: String = "",
    val match: String = "",
    val checked: String = "",
    /** When it was last changed (ms), so the joint budget knows which side is newer. */
    val changed: Long = 0,
)

/** One row as the budget shows it: a typed line, a payment, or a card or loan's monthly payment. */
data class BudgetRow(
    val kind: String,
    val id: String,
    val section: String,
    val name: String,
    val monthly: Long,
    val who: String,
    val note: String = "",
)

/** Money in, money out and what's left, for one column or the whole. */
data class Totals(val inMonth: Long, val outMonth: Long) {
    val left
        get() = inMonth - outMonth
}

/** Something that has changed and needs a yes: a sum to update, a line to check, money in or out found. */
data class Update(
    val key: String,
    val kind: String,
    val id: String,
    val title: String,
    val detail: String,
    val pence: Long = 0,
    val every: String = "month",
)

object Budget {
    const val IN = "Money in"
    const val SUBS = "Subscriptions"
    const val OTHER = "Savings and other"

    /** Sections, in order, and the usual lines in each with the spending category they compare with. */
    val sections: List<Pair<String, List<Pair<String, String>>>> =
        listOf(
            IN to
                listOf(
                    "Wages" to "",
                    "Self-employed income" to "",
                    "Pension" to "",
                    "Benefits" to "",
                    "Child Benefit" to "",
                    "Rental income" to "",
                    "Maintenance received" to "",
                    "Other income" to "",
                ),
            "Housing and debts" to
                listOf(
                    "Mortgage" to "",
                    "Rent" to "",
                    "Car finance" to "",
                    "Personal loan" to "",
                    "Loan from family or friends" to "",
                    "Ground rent or service charge" to "",
                ),
            "Utilities" to
                listOf(
                    "Gas and electricity" to "",
                    "Water" to "",
                    "Council tax" to "",
                    "Broadband and landline" to "",
                    "Mobile phones" to "",
                    "TV package" to "",
                    "TV Licence" to "",
                    "Heating oil" to "",
                ),
            "Household" to
                listOf(
                    "Food shopping" to "Groceries",
                    "Toiletries and cleaning" to "",
                    "Clothing and footwear" to "Shopping",
                    "Childcare" to "Family",
                    "Repairs and maintenance" to "Home",
                    "Pets" to "",
                ),
            "Transport" to
                listOf(
                    "Fuel" to "Transport",
                    "Car tax" to "",
                    "Car insurance" to "",
                    "Servicing and repairs" to "",
                    "Parking" to "",
                    "Bus, train and taxi" to "",
                    "Breakdown cover" to "",
                ),
            "Insurance and protection" to
                listOf(
                    "Home insurance" to "",
                    "Life insurance" to "",
                    "Income protection" to "",
                    "Pet insurance" to "",
                    "Phone or gadget insurance" to "",
                ),
            "Children and education" to
                listOf(
                    "School or nursery fees" to "",
                    "School meals" to "",
                    "Uniforms" to "",
                    "Clubs and activities" to "",
                    "School trips" to "",
                    "Pocket money" to "",
                    "Books and equipment" to "",
                ),
            "Health" to listOf("Prescriptions" to "Health", "Dentist" to "", "Optician" to "", "Health cover" to ""),
            "Social and leisure" to
                listOf(
                    "Eating out and takeaways" to "Eating out",
                    "Going out" to "Entertainment",
                    "Hobbies" to "",
                    "Gym" to "",
                    "Holidays" to "",
                    "Christmas and birthdays" to "",
                    "Gifts" to "",
                    "Travel to see family" to "",
                ),
            SUBS to listOf(),
            OTHER to
                listOf(
                    "Pension contributions" to "",
                    "Emergency fund" to "",
                    "Savings" to "",
                    "Charity" to "",
                    "Tax to set aside" to "",
                    "Letting or management fees" to "",
                    "Cash spending" to "Cash",
                ),
        )

    val names = sections.map { it.first }

    /** Where a payment goes when it hasn't been put in a section. */
    fun sectionFor(p: Payment): String =
        p.section.takeIf { it in names }
            ?: when (p.kind) {
                "Bill" -> "Utilities"
                "Insurance" -> "Insurance and protection"
                "Loan" -> "Housing and debts"
                "Other" -> OTHER
                else -> SUBS
            }

    fun monthly(l: Line): Long = Plan.perMonth(l.pence, l.every).roundToLong()

    private fun firstWord(s: String) = Cats.shop(s).ifEmpty { s.lowercase(Locale.UK) }.substringBefore(' ')

    /** Cards and loans with a monthly payment, unless a payment already stands for them (same first word). */
    fun debtsCounted(debts: List<Debt>, payments: List<Payment>): List<Debt> {
        val paid = payments.filter { !it.stopped }.map { firstWord(it.name) }.filter { it.length >= 3 }.toSet()
        return debts.filter { it.balance > 0 && it.minimum > 0 && firstWord(it.name) !in paid }
    }

    /** Every row of the budget, in section order. */
    fun rows(lines: List<Line>, payments: List<Payment>, debts: List<Debt>): List<BudgetRow> {
        val out = ArrayList<BudgetRow>()
        for (l in lines) out +=
            BudgetRow("line", l.id, l.section.takeIf { it in names } ?: OTHER, l.name, monthly(l), l.who)
        for (p in payments.filter { !it.stopped }) out +=
            BudgetRow("payment", p.id, sectionFor(p), p.name, Math.round(Sums.monthly(p)), p.who, "From Payments")
        for (d in debtsCounted(debts, payments)) out +=
            BudgetRow("debt", d.id, "Housing and debts", d.name, d.minimum, "", "From Credit")
        return out.sortedWith(compareBy<BudgetRow> { names.indexOf(it.section) }.thenByDescending { it.monthly })
    }

    fun totals(rows: List<BudgetRow>): Totals =
        Totals(
            rows.filter { it.section == IN }.sumOf { it.monthly },
            rows.filter { it.section != IN }.sumOf { it.monthly },
        )

    /** Totals for each person or property, "" (shared) last. Only worth showing with two columns or more. */
    fun byWho(rows: List<BudgetRow>): List<Pair<String, Totals>> =
        rows
            .groupBy { it.who }
            .map { (w, r) -> w to totals(r) }
            .sortedWith(compareBy({ it.first.isEmpty() }, { it.first }))

    fun whos(lines: List<Line>, payments: List<Payment>): List<String> =
        (lines.map { it.who } + payments.map { it.who }).filter { it.isNotBlank() }.distinct().sorted()

    /** The usual lines of a section not added yet. */
    fun missing(section: String, rows: List<BudgetRow>): List<Pair<String, String>> {
        val have = rows.filter { it.section == section }.map { it.name.lowercase(Locale.UK) }.toSet()
        return sections
            .firstOrNull { it.first == section }
            ?.second
            .orEmpty()
            .filter { it.first.lowercase(Locale.UK) !in have }
    }

    // Keeping it up to date

    /** Months of spending brought in, counted back from today (0 when too little to go on). */
    fun monthsKnown(txns: List<Txn>, today: LocalDate): Int {
        val first = txns.minOfOrNull { it.day } ?: return 0
        val days = ChronoUnit.DAYS.between(LocalDate.parse(first), today)
        return (days / 30).toInt().coerceAtMost(3)
    }

    /** What really goes out a month in [category], over the months known. */
    fun actualMonthly(txns: List<Txn>, category: String, months: Int, today: LocalDate): Long =
        if (months <= 0) 0 else Plan.spent(txns, today.minusDays(30L * months), today, category) / months

    private fun differs(planned: Long, actual: Long): Boolean = abs(actual - planned) >= maxOf(1000L, planned / 7)

    /** Round to the nearest pound, or £5 above £100, so suggestions read like a budget. */
    fun tidy(pence: Long): Long = if (pence >= 10000) (pence + 250) / 500 * 500 else (pence + 50) / 100 * 100

    /**
     * What needs a yes to keep the budget true, most useful first: sums that real spending or money in says have
     * changed, money in or out that repeats and isn't in the budget, and lines not looked at for half a year.
     */
    fun updates(
        lines: List<Line>,
        payments: List<Payment>,
        txns: List<Txn>,
        put: Set<String>,
        today: LocalDate,
        notSubs: Set<String> = emptySet(),
    ): List<Update> {
        val out = ArrayList<Update>()
        val months = monthsKnown(txns, today)

        // Lines compared with a spending category.
        for (l in lines.filter { it.category.isNotEmpty() && it.section != IN }) {
            if (months < 1) break
            val planned = monthly(l)
            val actual = tidy(actualMonthly(txns, l.category, months, today))
            if (actual > 0 && differs(planned, actual))
                out +=
                    Update(
                        "track:${l.id}:$actual",
                        "track",
                        l.id,
                        l.name + ": about " + Sums.money(actual) + " a month",
                        "You planned " +
                            Sums.money(planned) +
                            ". " +
                            l.category +
                            " spending over the last " +
                            (if (months == 1) "month" else "$months months") +
                            " says " +
                            Sums.money(actual) +
                            ".",
                        actual,
                        "month",
                    )
        }
        // Lines that follow bank movements (wages from an employer, a regular charge).
        for (l in lines.filter { it.match.isNotEmpty() }) {
            val latest =
                txns
                    .filter { Cats.shop(it.text) == l.match && (it.pence > 0) == (l.section == IN) }
                    .maxByOrNull { it.day } ?: continue
            if (latest.day < today.minusDays(70).toString()) continue
            val now = abs(latest.pence)
            if (now != l.pence && abs(now - l.pence) * 50 >= l.pence)
                out +=
                    Update(
                        "match:${l.id}:$now",
                        "match",
                        l.id,
                        l.name + " is now " + Sums.money(now),
                        "Last " +
                            (if (l.section == IN) "came in" else "went out") +
                            " " +
                            Sums.nice(latest.day) +
                            ". The budget has " +
                            Sums.money(l.pence) +
                            ".",
                        now,
                        l.every,
                    )
        }
        // Money in that repeats and isn't in the budget.
        for (s in Hunter.hunt(txns, emptyList(), lines.map { it.match }.toSet(), today, incoming = true)) {
            if (lines.any { it.section == IN && firstWord(it.name) == s.key.substringBefore(' ') }) continue
            out +=
                Update(
                    "in:" + s.key,
                    "in",
                    s.key,
                    "Money in found: " + s.name,
                    Sums.money(s.pence) + " " + Sums.everyWords(s.every) + ", seen " + s.count + " times.",
                    s.pence,
                    s.every,
                )
        }
        // Charges that repeat and are in neither Payments nor the budget.
        val charges = Hunter.hunt(txns, payments, lines.map { it.match }.toSet() + notSubs, today, lines = lines)
        if (charges.isNotEmpty())
            out +=
                Update(
                    "charges:" + charges.joinToString(",") { it.key },
                    "charges",
                    "",
                    charges.size.toString() +
                        (if (charges.size == 1) " repeating charge" else " repeating charges") +
                        " not in your budget",
                    charges.take(3).joinToString(", ") { it.name + " " + Sums.money(it.pence) } +
                        ". Add them in Payments.",
                )
        // Lines with nothing to check them against, not looked at for six months.
        val stale = today.minusMonths(6).toString()
        for (l in
            lines
                .filter { it.category.isEmpty() && it.match.isEmpty() && it.checked.isNotEmpty() && it.checked < stale }
                .sortedBy { it.checked }) out +=
            Update(
                "check:${l.id}:${l.checked}",
                "check",
                l.id,
                "Still " + Sums.money(l.pence) + " for " + l.name + "?",
                "Last checked " +
                    Sums.nice(l.checked) +
                    ". Prices change: a bill or wage can move without you noticing.",
                l.pence,
                l.every,
            )
        return out.filter { it.key !in put }
    }
}
