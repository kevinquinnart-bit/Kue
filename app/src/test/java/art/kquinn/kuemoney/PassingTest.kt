// v2026.12.30
package art.kquinn.kuemoney

import java.util.TimeZone
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassingTest {
    private fun sum(pence: Long) = (if (pence < 0) "-" else "") + "%d.%02d".format(abs(pence) / 100, abs(pence) % 100)

    private fun said(list: List<Txn>) = list.map { it.day.drop(5) + " " + sum(it.pence) + " " + it.text }

    private val top =
        "\"Date\",\"Time\",\"TimeZone\",\"Name\",\"Type\",\"Status\",\"Currency\",\"Gross\",\"Fee\",\"Net\"," +
            "\"From Email Address\",\"Item Title\",\"Shipping and Handling Amount\",\"Balance\",\"Balance Impact\"\n"

    private fun line(
        at: String,
        name: String,
        type: String,
        net: String,
        currency: String = "GBP",
        status: String = "Completed",
        impact: String = if (net.startsWith("-")) "Debit" else "Credit",
        title: String = "",
    ) =
        listOf(at.substringBefore(' '), at.substringAfter(' '), "GMT", name, type, status, currency, net, "0.00", net)
            .plus(listOf("maeve@example.com", title, "0.00", "0.00", impact))
            .joinToString(",") { "\"$it\"" } + "\n"

    /** PayPal's own list: the shops once each, at what they cost here, and none of the lines beside them. */
    @Test
    fun payPal() {
        val file =
            "\uFEFF" +
                top +
                line(
                    "20/12/2026 10:15:02",
                    "Example Music AB",
                    "PreApproved Payment Bill User Payment",
                    "-9.99",
                    title = "Family plan",
                ) +
                line("20/12/2026 10:15:02", "", "Bank Deposit to PP Account ", "9.99", status = "Pending") +
                // In dollars, paid from the bank in pounds.
                line("19/12/2026 08:11:15", "Guitar Lessons LLC", "Express Checkout Payment", "-3.99", "USD") +
                line("19/12/2026 08:11:15", "", "Bank Deposit to PP Account ", "3.21") +
                line("19/12/2026 08:11:15", "", "General Currency Conversion", "-3.21") +
                line("19/12/2026 08:11:15", "", "General Currency Conversion", "3.99", "USD") +
                // Held, then paid for less.
                line(
                    "18/12/2026 20:15:00",
                    "City Cabs",
                    "General Authorization",
                    "-30.00",
                    status = "Pending",
                    impact = "Memo",
                ) +
                line("18/12/2026 21:02:00", "City Cabs", "Express Checkout Payment", "-1,022.50") +
                line("18/12/2026 21:02:00", "", "General Card Deposit", "1,022.50") +
                // Half from the balance, half from the bank.
                line("17/12/2026 12:00:00", "Book Shop", "Website Payment", "-50.00") +
                line("17/12/2026 12:00:00", "", "General Card Deposit", "30.00") +
                line("16/12/2026 09:00:00", "Maeve Example", "Mobile Payment", "25.00") +
                line("15/12/2026 09:00:00", "", "General Withdrawal", "-40.00") +
                line("14/12/2026 09:00:00", "Not Yet", "Website Payment", "-12.00", status = "Pending") +
                line("13/12/2026 09:00:00", "Shoe Shop", "Payment Refund", "15.00") +
                line("13/12/2026 09:00:00", "", "General Credit Card Withdrawal", "-15.00")
        val got = Csv.read(file)
        assertEquals(
            listOf(
                "12-13 15.00 Shoe Shop",
                "12-15 -40.00 " + Passing.MOVED,
                "12-16 25.00 Maeve Example",
                "12-17 -50.00 Book Shop",
                "12-17 30.00 " + Passing.MOVED,
                "12-18 -1022.50 City Cabs",
                "12-19 -3.21 Guitar Lessons LLC",
                "12-20 -9.99 Example Music AB",
            ),
            said(got),
        )
        assertTrue(got.all { it.account == "PayPal" && it.source == "csv" })
        assertEquals("Family plan", got.last().raw)
        assertEquals("Transfers", got[1].category)
    }

    /** The month first, the shop's line a second after the ones beside it, and those with words for a name. */
    @Test
    fun payPalInAmerica() {
        val told = "To get contact details, please visit your order"
        val file =
            top +
                line("12/28/2026 6:55:46 PM", told, "Funds Payable", "161.41", "USD") +
                line("12/28/2026 6:55:46 PM", told, "General Currency Conversion", "-161.41", "USD") +
                line("12/28/2026 6:55:46 PM", told, "General Currency Conversion", "120.00", "CAD") +
                line("12/28/2026 6:55:47 PM", "Bike Shop", "eBay Auction Payment", "-120.00", "CAD") +
                line("12/29/2026 7:08:39 AM", "", "Funds Receivable", "-20.00", "USD") +
                line("12/29/2026 7:08:40 AM", "", "Bank Deposit to PP Account ", "20.00", "USD") +
                line("12/30/2026 7:08:39 AM", "ACME LTD PAYROLL", "Direct Deposit", "1,850.00", "USD")
        assertEquals(
            listOf("12-28 -161.41 Bike Shop", "12-30 1850.00 ACME LTD PAYROLL"),
            said(Csv.read(file, monthFirst = true, money = "USD")),
        )
    }

    /** The same columns in another language, with commas in the sums. */
    @Test
    fun payPalInGerman() {
        fun row(vararg cells: String) = cells.joinToString(",") { "\"$it\"" } + "\n"
        fun line(name: String, type: String, status: String, sum: String) =
            row("20.12.2026", "10:15:02", "CET", name, type, status, "EUR", sum, "0,00", sum)
        val file =
            row("Datum", "Uhrzeit", "Zeitzone", "Name", "Typ", "Status", "Währung", "Brutto", "Gebühr", "Netto") +
                line("Example Musik", "Zahlung", "Abgeschlossen", "-1.009,99") +
                line("", "Bankgutschrift auf PayPal-Konto", "Ausstehend", "1.009,99")
        assertEquals(listOf("12-20 -1009.99 Example Musik"), said(Csv.read(file, money = "EUR")))
    }

    /** Curve's list: spending is plus in it, and its own points aren't money. */
    @Test
    fun curve() {
        val before = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        try {
            val file =
                "Export Format,Date (YYYY-MM-DD as UTC),Time (HH:MM:SS as UTC),Merchant,Txn Amount (Funding Card)," +
                    "Txn Currency (Funding Card),Txn Amount (Foreign Spend),Txn Currency (Foreign Spend),Card Name," +
                    "Card Last 4 Digits,Type,Category,Notes,Fees\n" +
                    "CSV,2026-07-20,19:46:03,Curve Cash: Bus,9,CPT,,,Curve Cash,,,,,\n" +
                    "CSV,2026-07-20,23:30:00,Late Shop,3.69,GBP,,,Debit Card,1234,Personal,Groceries,,\n" +
                    "CSV,2026-07-21,08:12:30,Café Sol,8.65,GBP,10,EUR,Debit Card,1234,Personal,Food,with Maeve,\n" +
                    "CSV,2026-07-23,11:44:54,Car Park,180,CPT,1.8,GBP,Curve Cash,,Personal,Travel,,\n" +
                    "CSV,2026-07-24,09:00:00,No Shop,5.00,GBP,,,Debit Card,1234,Declined,Shopping,,\n" +
                    "CSV,2026-07-25,13:05:11,Shoe Shop,-5.00,GBP,,,Debit Card,1234,Personal,Shopping,,\n"
            val got = Csv.read(file)
            assertEquals(listOf("07-21 -3.69 Late Shop", "07-21 -8.65 Café Sol", "07-25 5.00 Shoe Shop"), said(got))
            assertEquals("with Maeve", got[1].raw)
            assertTrue(got.all { it.account == "Curve" })
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun anotherBanksFileIsStillABanks() {
        val file =
            "Number,Date,Account,Amount,Subcategory,Memo\n" +
                ",20/12/2026,12-34-56 12345678,-9.99,Card Purchase,PAYPAL *EXAMPLEMUS ON 19 DEC\n"
        assertEquals(listOf("12-20 -9.99 PAYPAL *EXAMPLEMUS ON 19 DEC"), said(Csv.read(file)))
        // Laid out much as PayPal's is, by another bank.
        val near =
            "Date,Time,Transaction type,Description,Category,Status,Currency,Amount\n" +
                "20/12/2026,10:15:02,POS,Example Shop,Food,Settled,GBP,-9.99\n"
        assertEquals("", Csv.read(near).single().account)
        assertEquals("Examplemus On 19 Dec", Hunter.nice("PAYPAL *EXAMPLEMUS ON 19 DEC"))
        assertEquals("Tesco Stores", Hunter.nice("CRV*TESCO STORES 3012"))
        assertEquals("tesco stores", Cats.shop("CRV*TESCO STORES 3012"))
    }

    private fun bank(id: String, day: String, pence: Long, text: String, source: String = "csv", raw: String = "") =
        Txn(id, "2026-12-$day", pence, text, "Other", source, "Barclays", raw)

    private fun wallet(
        id: String,
        day: String,
        pence: Long,
        text: String,
        name: String = "PayPal",
        source: String = "csv",
    ) = Txn(id, "2026-12-$day", pence, text, Cats.guess(text, pence), source, name)

    /** One payment told of by both is one, whichever was first, and stays one when either file is brought in again. */
    @Test
    fun oncePerPayment() {
        val banks =
            listOf(
                bank("b1", "22", -999, "PAYPAL PAYMENT"),
                bank("b2", "20", -1250, "CRV*TESCO STORES 3012"),
                bank("b3", "20", -999, "Example Gym"),
                bank("b4", "17", 4000, "PAYPAL TRANSFER"),
                bank("b5", "18", -3000, "PAYPAL *BOOKSHOP"),
            )
        val wallets =
            listOf(
                wallet("w1", "20", -999, "Spotify AB"),
                wallet("w2", "19", -1250, "Tesco", "Curve"),
                wallet("w3", "15", -4000, Passing.MOVED).copy(category = "Transfers"),
                wallet("w4", "17", -5000, "Book Shop"),
                wallet("w5", "17", 3000, Passing.MOVED).copy(category = "Transfers"),
                wallet("w6", "10", -999, "Spotify AB"),
            )
        for (list in listOf(banks + wallets, wallets + banks)) {
            assertTrue(Csv.fresh(wallets, banks).size == wallets.size)
            val now = Passing.settle(list)
            fun one(id: String) = now.single { it.id == id }
            assertEquals(setOf("b1", "b2", "b3", "b4", "b5", "w4", "w6"), now.map { it.id }.toSet())
            assertEquals("Spotify AB", one("b1").text)
            assertEquals("PAYPAL PAYMENT", one("b1").raw)
            assertEquals("Subscriptions", one("b1").category)
            assertEquals("Tesco", one("b2").text)
            assertEquals("Example Gym", one("b3").text)
            assertEquals("Transfers", one("b4").category)
            assertEquals("Transfers", one("b5").category)
            // What was really spent: 9.99 twice at Spotify, Tesco, the gym and the books.
            assertEquals(
                -999L - 999 - 1250 - 999 - 5000,
                now.filter { it.pence < 0 && it.category != "Transfers" }.sumOf { it.pence },
            )
            assertEquals(0L, now.filter { it.pence > 0 && it.category != "Transfers" }.sumOf { it.pence })
            assertEquals(emptyList<Txn>(), Csv.fresh(banks, now))
            assertEquals(emptyList<Txn>(), Csv.fresh(wallets.filter { it.text != Passing.MOVED }, now))
            assertEquals(now, Passing.settle(now))
        }
    }

    @Test
    fun notificationsToo() {
        val hour = 3_600_000L
        val told = wallet("w", "20", -999, "Spotify", source = "notice").copy(at = 100 * hour, app = "p")
        val bank =
            bank("b", "20", -999, "PayPal", "notice", "Barclays. You paid £9.99 to PayPal")
                .copy(at = 100 * hour, app = "b")
        assertNotNull(Passing.apart(told, bank))
        assertEquals("Spotify", Passing.settle(listOf(bank, told)).single().text)
        assertEquals("Spotify", Notices.tidy(listOf(bank, told), emptyMap()).let { Passing.settle(it) }.single().text)
        // Another sum, another month, or a bank that says nothing of PayPal.
        assertNull(Passing.apart(told, bank.copy(pence = -998)))
        assertNull(Passing.apart(told, bank.copy(day = "2026-12-29")))
        assertNull(Passing.apart(told, bank.copy(text = "Gym", raw = "")))
        // A second one from the same shop is a second one.
        val joined = Passing.settle(listOf(bank.copy(source = "csv", raw = ""), told)).single()
        assertNull(Passing.known(told.copy(day = "2026-12-23"), joined))
        assertEquals(0, Passing.known(told, joined))
    }
}
