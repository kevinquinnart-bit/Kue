// v2026.12.31
package art.kquinn.kuemoney

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Looking ahead: what is safe to spend, the days to come, pots, clearing debts, worth, friends, and what went up. */
class AheadTest {
    private val today = LocalDate.of(2026, 12, 31)

    private val book = AheadBook(balance = 90_000, balanceDay = "2026-12-30", payday = "2026-12-25", pay = 200_000)
    private val bills =
        listOf(
            Payment("r", "Rent", 70_000, "month", "2027-01-01"),
            Payment("p", "Phone", 1_000, "month", "2027-01-20"),
            Payment("n", "Netflix", 1_300, "month", "2027-01-28"),
        )

    @Test
    fun safeToSpend() {
        // Paid next on 25 January: 25 days. Rent and phone come first, Netflix after.
        val s = Ahead.safe(book, 90_000, bills, emptyList(), today)!!
        assertEquals(LocalDate.of(2027, 1, 25), s.until)
        assertEquals(25, s.days)
        assertEquals(71_000, s.bills)
        assertEquals(19_000L to 760L, s.all to s.each)
        // A pot's share for this month comes off too; none of it counts once it is put in.
        val pot = Pot("h", "Holiday", 60_000, "2027-06-15")
        assertEquals(10_000L, Ahead.monthly(pot, today))
        assertEquals(9_000, Ahead.safe(book.copy(pots = listOf(pot)), 90_000, bills, emptyList(), today)!!.all)
        assertEquals(0L, Ahead.stillThisMonth(pot.copy(puts = listOf(PricePoint("2026-12-05", 10_000))), today))
        assertNull(Ahead.safe(book.copy(payday = ""), 90_000, bills, emptyList(), today))
        assertEquals(0L, Ahead.safe(book, 10_000, bills, emptyList(), today)!!.each)
    }

    @Test
    fun theBalanceFollowsSpending() {
        val t = listOf(Txn("a", "2026-12-30", -500), Txn("b", "2026-12-31", -1_250), Txn("c", "2026-12-31", -9_999, category = "Transfers"))
        // What was spent on the day it was typed is in it already.
        assertEquals(88_750, Ahead.now(book, t))
    }

    @Test
    fun daysAhead() {
        val f = Ahead.flow(book, 90_000, bills, emptyList(), 500, today, 60)
        assertEquals(60, f.size)
        assertEquals(LocalDate.of(2027, 1, 1) to 19_500L, f[0].day to f[0].left)
        // On payday: 25 days of 5.00, rent and phone gone, pay in.
        assertEquals(90_000L - 71_000 - 25 * 500 + 200_000, f.first { it.day == LocalDate.of(2027, 1, 25) }.left)
        assertEquals(LocalDate.of(2027, 1, 24), f.minByOrNull { it.left }!!.day)
        // A card's own bill the first time, then its minimum.
        val card = Debt("c", "Barclaycard", balance = 50_000, minimum = 2_500, bill = 4_000, billDue = "2027-01-10")
        val g = Ahead.flow(book, 90_000, emptyList(), listOf(card), 0, today, 60).flatMap { it.moves }.filter { it.first == "Barclaycard" }
        assertEquals(listOf(-4_000L, -2_500L), g.map { it.second })
    }

    @Test
    fun canIAfford() {
        val f = Ahead.flow(book, 90_000, bills, emptyList(), 500, today, 60)
        val low = f.minOf { it.left }
        assertEquals(today, Ahead.afford(low, 90_000, f, today))
        // More than there is before payday waits for payday.
        assertEquals(LocalDate.of(2027, 1, 25), Ahead.afford(50_000, 90_000, f, today))
        assertNull(Ahead.afford(5_000_000, 90_000, f, today))
    }

    @Test
    fun clearing() {
        val a = Debt("a", "Store card", balance = 40_000, apr = 39.9, minimum = 2_000)
        val b = Debt("b", "Loan", balance = 20_000, apr = 6.0, minimum = 2_000)
        val dear = Ahead.clear(listOf(b, a), 5_000, true)!!
        val small = Ahead.clear(listOf(b, a), 5_000, false)!!
        assertEquals("Store card", dear.order.first().first)
        assertEquals("Loan", small.order.first().first)
        assertTrue("$dear $small", dear.interest < small.interest && dear.months <= small.months)
        // The same as one card's own sum when there is only one.
        val one = Ahead.clear(listOf(a), 3_000, true)!!
        assertEquals(Owed.payoff(a, 5_000)!!.first, one.months)
        assertTrue(kotlin.math.abs(Owed.payoff(a, 5_000)!!.second - one.interest) < 3_000)
        assertTrue(Ahead.clear(listOf(a), 0, true)!!.months > one.months)
        assertNull(Ahead.clear(listOf(a.copy(minimum = 100)), 0, true))
        assertNull(Ahead.clear(listOf(a.copy(minimum = 0)), 0, true))
        assertEquals("2 years 3 months", Ahead.long(27))
        assertEquals("1 year", Ahead.long(12))
        assertEquals("1 month", Ahead.long(1))
    }

    @Test
    fun worthAndFriends() {
        val b = book.copy(owns = listOf(Own("i", "ISA", "Savings", 420_000)), ious = listOf(Iou("1", "Sam", 2_000), Iou("2", "Sam ", -500), Iou("3", "Jo", -300)))
        assertEquals(90_000L + 420_000 + 1_200 - 50_000, Ahead.worth(b, 90_000, listOf(Debt(balance = 50_000))))
        assertEquals(listOf("Sam" to 1_500L, "Jo" to -300L), Ahead.between(b.ious))
        val kept = Ahead.kept(listOf(PricePoint("2026-11-30", 1), PricePoint("2026-12-02", 2)), 3, today)
        assertEquals(listOf(1L, 3L), kept.map { it.pence })
        // A bill of 10.00 between three: nothing lost.
        assertEquals(listOf(334L, 333L, 333L), Ahead.split(1_000, 3))
    }

    @Test
    fun myOwnInflation() {
        fun every(shop: String, now: List<Long>, then: List<Long>) =
            now.mapIndexed { i, p -> Txn("$shop$i", today.minusDays(5L + 30 * i).toString(), -p, shop) } + then.mapIndexed { i, p -> Txn("$shop-$i", today.minusDays(370L + 30 * i).toString(), -p, shop) }
        val t =
            every("Netflix", listOf(1_300, 1_300, 1_300), listOf(1_100, 1_100, 1_100)) +
                every("Virgin Media", listOf(4_500, 4_500), listOf(4_000, 4_000)) +
                every("Pure Gym", listOf(2_500, 2_500), listOf(2_500, 2_500)) +
                // The weekly shop is never the same twice: no telling.
                every("Tesco", listOf(5_210, 8_840, 1_200), listOf(3_000, 9_000, 4_500)) +
                // More than doubled: something else bought there.
                every("Apple", listOf(999, 999), listOf(299, 299))
        val r = Ahead.rises(t, today)
        assertEquals(listOf("Virgin Media", "Netflix", "Pure Gym"), r.map { it.name })
        assertEquals((3 * 200 + 2 * 500) * 100.0 / (3 * 1_100 + 2 * 4_000 + 2 * 2_500), Ahead.inflation(r)!!, 0.01)
        assertNull(Ahead.inflation(r.take(2)))
    }

    @Test
    fun smallThings() {
        assertEquals(70L, Ahead.roundUps(listOf(Txn("a", "2026-12-20", -1_250), Txn("b", "2026-12-21", -400), Txn("c", "2026-12-22", -980), Txn("d", "2026-10-22", -980)), today))
        assertEquals("Date,Amount,What,Category,Account\n2026-12-20,-12.50,\"Bread, milk\",Groceries,Monzo\n", Ahead.table(listOf(Txn("a", "2026-12-20", -1_250, "Bread, milk", "Groceries", account = "Monzo"))))
    }
}
