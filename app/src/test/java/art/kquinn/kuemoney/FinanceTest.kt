// v2026.12.24
package art.kquinn.kuemoney

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun moneyAsBanksWriteIt() {
        assertEquals(123456L, Read.money("£1,234.56"))
        assertEquals(-1240L, Read.money("-12.40"))
        assertEquals(-1240L, Read.money("(12.40)"))
        assertEquals(-1240L, Read.money("12.40 DR"))
        assertEquals(1240L, Read.money("12.40 CR"))
        assertEquals(-1240L, Read.money("12.40-"))
        assertNull(Read.money("abc"))
        assertNull(Read.money(""))
    }

    @Test
    fun datesAsBanksWriteThem() {
        assertEquals("2026-12-03", Read.day("03/12/2026"))
        assertEquals("2026-12-03", Read.day("3/12/2026"))
        assertEquals("2026-12-03", Read.day("2026-12-03"))
        assertEquals("2026-12-03", Read.day("3 Dec 2026"))
        assertEquals("2026-12-03", Read.day("2026-12-03T10:15:00Z"))
        assertEquals("2026-12-03", Read.day("03/12/2026 10:15"))
        assertNull(Read.day("Tesco"))
    }

    @Test
    fun aMonzoStyleFile() {
        val file =
            "Transaction ID,Date,Time,Type,Name,Emoji,Category,Amount,Currency\n" +
                "tx_1,01/12/2026,09:00:00,Card payment,Tesco,,groceries,-12.40,GBP\n" +
                "tx_2,02/12/2026,10:00:00,Faster payment,Acme Ltd,,income,2100.00,GBP\n" +
                "tx_3,03/12/2026,11:00:00,Card payment,Netflix,,entertainment,-10.99,GBP\n"
        val t = Csv.read(file)
        assertEquals(3, t.size)
        assertEquals(listOf(-1240L, 210000L, -1099L), t.map { it.pence })
        assertEquals(listOf("Tesco", "Acme Ltd", "Netflix"), t.map { it.text })
        assertEquals(listOf("Groceries", "Income", "Subscriptions"), t.map { it.category })
    }

    @Test
    fun aFileWithPaidOutAndPaidInAndLinesAboveTheNames() {
        val file =
            "\"Account Name:\",\"FlexDirect ****1234\"\n" +
                "\"Account Balance:\",\"£100.00\"\n\n" +
                "\"Date\",\"Transaction type\",\"Description\",\"Paid out\",\"Paid in\",\"Balance\"\n" +
                "\"01 Dec 2026\",\"Contactless\",\"Greggs\",\"£3.20\",\"\",\"£96.80\"\n" +
                "\"02 Dec 2026\",\"Bank credit\",\"Salary\",\"\",\"£2,000.00\",\"£2,096.80\"\n"
        val t = Csv.read(file)
        assertEquals(2, t.size)
        assertEquals("2026-12-01", t[0].day)
        assertEquals(-320L, t[0].pence)
        assertEquals("Eating out", t[0].category)
        assertEquals(200000L, t[1].pence)
    }

    @Test
    fun aFileWithNoNames() {
        val t = Csv.read("03/12/2026,TESCO STORES 3012,-25.10\n04/12/2026,NETFLIX.COM,-10.99\n")
        assertEquals(2, t.size)
        assertEquals(-2510L, t[0].pence)
        assertEquals("TESCO STORES 3012", t[0].text)
    }

    @Test
    fun theSameOneIsntBroughtInTwice() {
        val a = Txn("1", "2026-12-01", -350, "Costa")
        assertEquals(1, Csv.fresh(listOf(a, a), listOf(a)).size)
        assertEquals(0, Csv.fresh(listOf(a), listOf(a)).size)
    }

    @Test
    fun shopsAndCategories() {
        assertEquals("tesco stores", Cats.shop("CARD PAYMENT TO TESCO STORES 3012 ON 01 DEC"))
        assertEquals("netflix", Cats.shop("NETFLIX.COM"))
        assertEquals("Home", Cats.guess("TESCO STORES 3012", -100, mapOf("tesco stores" to "Home")))
        assertEquals("Groceries", Cats.guess("VISA PURCHASE TESCO", -100))
        assertEquals("Other", Cats.guess("Coffee Corner", -100))
    }

    @Test
    fun bankNotifications() {
        assertEquals(
            Notices.Got(-1240, "Tesco Metro"),
            Notices.read("Monzo", "You spent £12.40 at Tesco Metro")?.copy(raw = ""),
        )
        assertEquals(
            Notices.Got(5000, "John Smith"),
            Notices.read("Payment received", "You received £50.00 from John Smith")?.copy(raw = ""),
        )
        assertEquals(Notices.Got(-1240, "Tesco"), Notices.read("Tesco", "£12.40")?.copy(raw = ""))
        assertNull(Notices.read("Card declined", "£5.00 at Shop was declined")?.copy(raw = ""))
        assertNull(Notices.read("Balance", "Your balance is £1,234.56")?.copy(raw = ""))
        assertNull(Notices.read("New message", "See you at 5")?.copy(raw = ""))
        // Telling, not spending.
        assertNull(
            Notices.read(
                    "Barclaycard",
                    "We're writing to let you know that we'll take a Direct Debit of £3,773.36 on 2 January.",
                )
                ?.copy(raw = "")
        )
        assertNull(
            Notices.read("Barclaycard", "Your statement is ready. Statement balance £5,721.10. Minimum payment £57.21.")
                ?.copy(raw = "")
        )
        assertNull(Notices.read("Barclaycard", "Your new balance is £5,721.10")?.copy(raw = ""))
        assertNull(Notices.read("Council tax", "£150.00 will be taken from your account on 1 January")?.copy(raw = ""))
        // A sentence after "to" isn't a shop.
        assertEquals("Curve", Notices.read("Curve", "Paid £8.45 to make your day")?.text)
    }

    @Test
    fun cardAlerts() {
        val day = LocalDate.of(2026, 12, 22)
        val bill =
            Notices.card(
                "Barclaycard",
                "We're writing to let you know that we'll take a Direct Debit of £3,773.36 on 2 January.",
                day,
            )!!
        assertEquals(Notices.Card("Barclaycard", "bill", 377336, "2027-01-02"), bill)
        val bal = Notices.card("Barclaycard", "Your current balance is £5,721.10. Available credit £4,278.90.", day)!!
        assertEquals("balance", bal.kind)
        assertEquals(572110L, bal.pence)
        assertNull(Notices.card("Tesco", "You spent £12.40 at Tesco", day))
        val card = Debt("d", "Barclaycard", "Credit card", 100000)
        val after = Notices.apply(Notices.apply(card, bill, day), bal, day)
        assertEquals(572110L, after.balance)
        assertEquals(377336L, after.bill)
        assertEquals("2027-01-02", after.billDue)
        assertEquals("2026-12-22", after.balanceDay)
    }

    @Test
    fun oneMoneyToldByTwoApps() {
        val curve = Txn("c", "2026-12-22", -845, "Payment", "Other", "notice", "Curve Pay")
        val mail = Txn("g", "2026-12-22", -845, "GitHub", "Other", "notice", "Gmail")
        val junk =
            Txn("j", "2026-12-22", -377336, "let you know that we'll take a Direct De", "Other", "notice", "Messages")
        val own =
            Txn("o", "2026-12-21", -5000, "Martin Byrne - Barclays Current Account (", "Other", "notice", "Starling")
        val t = Notices.tidy(listOf(curve, mail, junk, own), emptyMap())
        assertEquals(2, t.size)
        assertEquals("GitHub", t.first { it.pence == -845L }.text)
        assertEquals("Transfers", t.first { it.pence == -5000L }.category)
        assertEquals(curve, Notices.twin(mail.copy(id = "x"), listOf(curve)))
        assertNull(Notices.twin(curve.copy(day = "2026-12-25"), listOf(curve)))
    }

    @Test
    fun theWholeBudget() {
        val lines =
            listOf(
                Line("w", Budget.IN, "Wages", 200000, "month", who = "Sam"),
                Line("r", Budget.IN, "Rental income", 90000, "month", who = "Flat 2"),
                Line("f", "Household", "Food shopping", 40000, category = "Groceries"),
                Line("x", "Social and leisure", "Christmas and birthdays", 120000, "year"),
            )
        val payments = listOf(Payment("n", "Netflix", 1099), Payment("c", "Car loan", 27500, kind = "Loan"))
        val debts =
            listOf(
                Debt("d", "Barclaycard", "Credit card", 100000, 300000, 24.9, 3000),
                Debt("l", "Car loan", "Loan", 500000, 0, 7.0, 27500),
            )
        val rows = Budget.rows(lines, payments, debts)
        // The car loan counts once (as a payment), the card's minimum as its own row.
        assertEquals(1, rows.count { it.name == "Car loan" })
        assertEquals("Housing and debts", rows.first { it.name == "Car loan" }.section)
        val t = Budget.totals(rows)
        assertEquals(290000L, t.inMonth)
        assertEquals(40000L + 10000 + 1099 + 27500 + 3000, t.outMonth)
        assertEquals(t.inMonth - t.outMonth, t.left)
        val cols = Budget.byWho(rows).toMap()
        assertEquals(200000L, cols["Sam"]!!.inMonth)
        assertEquals(90000L, cols["Flat 2"]!!.inMonth)
        assertEquals(t.outMonth, cols[""]!!.outMonth)
        assertTrue(Budget.missing("Household", rows).none { it.first == "Food shopping" })
        assertEquals(216667L, Math.round(Plan.perMonth(50000, "week")))
    }

    @Test
    fun theBudgetKeepsUpToDate() {
        // Food planned at £300; spending says £500 (£150 every 10 days).
        val food =
            (0..110 step 10).map { Txn("g$it", today.minusDays(it.toLong()).toString(), -15000, "TESCO", "Groceries") }
        val wages =
            listOf("2026-09-28", "2026-10-28", "2026-11-28").map { Txn(it, it, 215000, "ACME LTD SALARY", "Income") }
        val lines =
            listOf(
                Line("f", "Household", "Food shopping", 30000, category = "Groceries"),
                Line("o", "Utilities", "Water", 2000, checked = "2026-01-10"),
            )
        val u = Budget.updates(lines, emptyList(), food + wages, emptySet(), today)
        val track = u.first { it.kind == "track" }
        assertEquals(50000L, track.pence)
        val found = u.first { it.kind == "in" }
        assertEquals(215000L, found.pence)
        assertEquals("month", found.every)
        assertTrue(u.any { it.kind == "check" && it.id == "o" })
        // Once wages are a line following the bank, a rise is offered and the money in isn't found again.
        val w = Line("w", Budget.IN, "Wages", 200000, match = found.id)
        val u2 = Budget.updates(lines + w, emptyList(), food + wages, emptySet(), today)
        assertTrue(u2.none { it.kind == "in" })
        assertEquals(215000L, u2.first { it.kind == "match" }.pence)
        // Answered ones stay answered.
        assertTrue(
            Budget.updates(lines, emptyList(), food + wages, setOf(track.key), today).none { it.kind == "track" }
        )
    }

    @Test
    fun forgottenSubscriptionsAreFound() {
        val txns =
            listOf("2026-09-05", "2026-10-05", "2026-11-05", "2026-12-05").map {
                Txn(it, it, -1099, "NETFLIX.COM", "Subscriptions")
            } +
                listOf(
                    Txn("t1", "2026-12-01", -2500, "TESCO", "Groceries"),
                    Txn("t2", "2026-12-03", -4000, "TESCO", "Groceries"),
                    Txn("t3", "2026-12-10", -2600, "TESCO", "Groceries"),
                )
        val found = Hunter.hunt(txns, emptyList(), emptySet(), today)
        assertEquals(1, found.size)
        assertEquals("Netflix.com", found[0].name)
        assertEquals("month", found[0].every)
        assertEquals("2027-01-05", found[0].next)
        assertEquals(4, found[0].count)
        // Already a payment, or said not to be one: not offered.
        assertTrue(Hunter.hunt(txns, listOf(Payment("p", "Netflix", 1099)), emptySet(), today).isEmpty())
        assertTrue(Hunter.hunt(txns, emptyList(), setOf("netflix"), today).isEmpty())
    }

    @Test
    fun waysToSave() {
        val payments = listOf(Payment("a", "Netflix", 1099), Payment("b", "Disney+", 899), Payment("c", "NOW TV", 999))
        val video = Savings.tips(payments, emptyList(), emptyList(), emptyList(), today).first { it.key == "video" }
        assertEquals(1898L, video.monthly)
        val card = Debt("d", "Barclaycard", "Credit card", 120000, 300000, 24.0, 3600)
        assertTrue(Savings.tips(emptyList(), emptyList(), emptyList(), listOf(card), today).any { it.key == "card:d" })
    }

    @Test
    fun debts() {
        assertEquals(2400L, Owed.interestMonthly(Debt(balance = 120000, apr = 24.0)))
        assertEquals(10 to 0L, Owed.payoff(Debt(balance = 100000), 10000))
        assertNull(Owed.payoff(Debt(balance = 100000, apr = 24.0), 1500))
        assertEquals(40, Owed.used(Debt(balance = 120000, limit = 300000)))
    }

    @Test
    fun pricesOnPages() {
        assertEquals(
            3999L,
            Prices.find(
                "<script type=\"application/ld+json\">{\"@type\":\"Product\",\"name\":\"Kettle\",\"offers\":{\"@type\":\"Offer\",\"price\":\"39.99\",\"priceCurrency\":\"GBP\"}}</script>"
            ),
        )
        assertEquals(2450L, Prices.find("<meta property=\"product:price:amount\" content=\"24.50\">"))
        assertEquals(129900L, Prices.find("<span class=\"a-offscreen\">£1,299.00</span>"))
        assertNull(Prices.find("<p>No price here</p>"))
        assertEquals("Kettle | Argos", Prices.title("<title>Kettle | Argos</title>"))
        val w = Watch(prices = listOf(PricePoint("2026-12-01", 3999)))
        assertTrue(Prices.worthTelling(w, 3499))
        assertFalse(Prices.worthTelling(w, 3999))
        assertFalse(Prices.worthTelling(w.copy(target = 3000), 3499))
        assertTrue(Prices.worthTelling(Watch(target = 3000), 2900))
    }

    @Test
    fun discountCodeSearches() {
        assertEquals("https://www.hotukdeals.com/search?q=Argos", Deals.codeSearches("Argos")[1].second)
    }
}
