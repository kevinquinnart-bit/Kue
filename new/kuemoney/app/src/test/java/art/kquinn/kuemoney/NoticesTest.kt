// v2026.12.30.2
package art.kquinn.kuemoney

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticesTest {
    private val day = LocalDate.of(2026, 12, 22)

    private fun bank(name: String) = Banks.of(UK).first { it.name == name }

    private fun read(title: String, body: String, whose: String? = null, learned: Map<String, String> = emptyMap()) =
        Notices.read(title, body, UK, whose?.let { bank(it) }, learned)

    /** The sum and the name read from a notification, as "-12.40 Tesco". */
    private fun said(title: String, body: String, whose: String? = null): String? =
        read(title, body, whose)?.let { "%.2f ".format(it.pence / 100.0) + it.text + if (it.sure) "" else " ?" }

    @Test
    fun paymentsHoweverABankWordsThem() {
        val told =
            listOf(
                Triple("Monzo", "You spent £12.40 at Tesco Metro", "Monzo"),
                Triple("Tesco Metro", "You spent £12.40", "Monzo"),
                Triple("Tesco Metro", "£12.40 spent. You've spent £31.15 today.", "Monzo"),
                Triple("Monzo", "You spent £12.40 at Tesco Metro. Your remaining balance is £984.21", "Monzo"),
                Triple("Tesco Metro", "You spent £12.40\nGBP balance: £285.97", "Revolut"),
                Triple("Card payment", "£12.40 to TESCO METRO 3012 on 20 Dec from account ending 1234", "Barclays"),
                Triple("Barclays", "You've paid £12.40 to TESCO METRO with your debit card ending 1234.", "Barclays"),
                Triple("Debit card payment", "£12.40 at TESCO METRO from your Classic account", "Lloyds"),
                Triple("NatWest", "Your card ending 1234 was used for £12.40 at TESCO METRO on 20 Dec.", "NatWest"),
                Triple("Transaction alert", "£12.40 was spent at Tesco Metro on your card ending 1234", "Nationwide"),
                Triple("HSBC UK", "A card payment of £12.40 has been made to TESCO METRO.", "HSBC"),
                Triple("Santander", "You've just spent £12.40 at Tesco Metro using your debit card", "Santander"),
                Triple(
                    "American Express",
                    "A purchase of £12.40 at TESCO METRO was made on your Card",
                    "American Express",
                ),
                Triple("Tesco Metro", "£12.40 with Barclays Visa ••1234", "Google Wallet"),
                Triple("🛒 Tesco Metro", "💳 You spent £12.40", "Monzo"),
                Triple("Payment made", "GBP 12.40 paid to Tesco Metro", "Danske Bank"),
                Triple("Barclays", "£12.40 at TESCO METRO on your card", "Barclays"),
            )
        for ((title, body, whose) in told) assertEquals(
            "$title / $body",
            "-12.40 Tesco Metro",
            said(title, body, whose),
        )
    }

    @Test
    fun moneyIn() {
        assertEquals("50.00 John Smith", said("Payment received", "You received £50.00 from John Smith"))
        assertEquals("25.00 Maeve", said("Money received", "Maeve sent you £25.00", "Revolut"))
        assertEquals("2100.00 Acme Ltd", said("Barclays", "£2,100.00 has been paid into your account from ACME LTD."))
        assertEquals("9.99 Argos", said("Refund", "You've had a refund of £9.99 from Argos"))
        assertEquals("20.00 Maeve", said("NatWest", "Payment from Maeve: £20.00", "NatWest"))
    }

    /** A shop paid through PayPal or Curve is named by itself, wherever in the notification it stands. */
    @Test
    fun throughPayPalAndCurve() {
        val curve = Banks.forApp("com.imaginecurve.curve.prd")
        val payPal = Banks.forApp("com.paypal.android.p2pmobile")
        fun told(bank: Bank?, title: String, body: String) =
            Notices.read(title, body, UK, bank)?.let { (if (it.sure) "" else "? ") + it.pence + " " + it.text }
        assertEquals("-999 Example Music AB", told(payPal, "PayPal", "You paid £9.99 GBP to Example Music AB"))
        assertEquals("-999 Example Music", told(payPal, "Your payment to Example Music", "£9.99 GBP. Tap to view it."))
        assertEquals("2500 Maeve", told(payPal, "You've got money", "Maeve sent you £25.00 GBP"))
        assertEquals("-1250 Tesco", told(curve, "£12.50 at Tesco", "Charged to your debit card ending 1234"))
        assertNull(told(curve, "Go Back in Time", "Tesco £12.50 has been moved from Barclays to Monzo"))
        assertEquals("-12.50 Tesco Stores", said("Barclays", "£12.50 was spent at CRV*TESCO STORES on your card"))
        assertEquals("-9.99 Examplemus", said("You've spent £9.99", "At PAYPAL *EXAMPLEMUS on card ending 1234"))
        assertEquals(
            "-45.00 Example Energy",
            said("Direct Debit", "A Direct Debit of £45.00 to EXAMPLE ENERGY has been paid from your account"),
        )
        assertEquals("80.00 Maeve", said("Barclays", "£80.00 has been paid to you from Maeve"))
    }

    @Test
    fun oneSumAmongSeveral() {
        assertEquals("-8.65 Café Sol", said("Card payment", "You spent €10.00 (£8.65) at Café Sol", "Starling Bank"))
        assertEquals("-12.40 Tesco", said("Tesco", "You spent £12.40. 60p round-up: £0.60 saved", "Starling Bank"))
        assertEquals("-10.00 Netflix.com", said("Monzo", "Balance £90.00. You spent £10.00 at Netflix.com", "Monzo"))
    }

    @Test
    fun namesOfEveryKind() {
        assertEquals("-9.00 The Range", said("Monzo", "You spent £9.00 at The Range", "Monzo"))
        assertEquals("-9.00 Amazon.co.uk", said("Monzo", "You spent £9.00 at Amazon.co.uk.", "Monzo"))
        assertEquals("-9.00 Godwin & Sons", said("Monzo", "You spent £9.00 at Godwin & Sons", "Monzo"))
        assertEquals("-10.99 Netflix", said("Direct Debit", "Direct Debit of £10.99 to Netflix has left your account"))
        assertEquals("-30.00 Cash", said("Cash withdrawal", "You withdrew £30.00 at a cash machine", "Monzo"))
        // A sentence after "to" isn't a shop.
        assertEquals("-8.45 Curve", said("Curve", "Paid £8.45 to make your day"))
        assertTrue(Notices.sentence("let you know that we'll take a Direct De"))
        assertFalse(Notices.sentence("The Range"))
    }

    @Test
    fun whatIsntMoneyMoving() {
        for ((title, body) in
            listOf(
                "Card declined" to "£5.00 at Shop was declined",
                "Payment declined" to "£12.40 at Tesco. Not enough money in your account.",
                "Balance" to "Your balance is £1,234.56",
                "New message" to "See you at 5",
                "Barclaycard" to
                    "We're writing to let you know that we'll take a Direct Debit of £3,773.36 on 2 January.",
                "Barclaycard" to "Your statement is ready. Statement balance £5,721.10. Minimum payment £57.21.",
                "Barclaycard" to "Your new balance is £5,721.10",
                "Council tax" to "£150.00 will be taken from your account on 1 January",
                "Upcoming payment" to "Netflix, £10.99 tomorrow",
                "Approve payment" to "Approve the £120.00 payment at Example Shop in the app",
                "Security code" to "Your code is 482913 for a payment of £120.00 to Example Shop. Never share it.",
                "Money request" to "Maeve requested £10.00 for pizza",
                "Invite a friend" to "Get £50 when you refer a friend by 6 January",
                "Special offer" to "£5 off your next shop",
                "Monzo" to "You've spent £73 today",
                "Did you make this payment?" to "£120.00 at Example Shop. Reply Y or N.",
            )) assertNull("$title / $body", read(title, body, "Monzo"))
    }

    /** What isn't said outright is asked about once, and the answer does for every one worded the same. */
    @Test
    fun anAnswerIsRemembered() {
        val first = read("Kontoinfo", "Umsatz REWE £12.40", "Danske Bank")!!
        assertFalse(first.sure)
        val out = mapOf(first.wording to Notices.OUT)
        assertEquals(-890L, read("Kontoinfo", "Umsatz REWE £8.90", "Danske Bank", out)?.pence)
        assertTrue(read("Kontoinfo", "Umsatz REWE £8.90", "Danske Bank", out)!!.sure)
        val into = mapOf(first.wording to Notices.IN)
        assertEquals(890L, read("Kontoinfo", "Umsatz REWE £8.90", "Danske Bank", into)?.pence)
        assertNull(read("Kontoinfo", "Umsatz REWE £8.90", "Danske Bank", mapOf(first.wording to Notices.NOT_MONEY)))
    }

    @Test
    fun otherMoneyAndOtherLanguages() {
        val ireland = Banks.area("ie")!!
        assertEquals("€", ireland.sign)
        fun at(code: String, title: String, body: String) = Notices.read(title, body, Banks.area(code)!!)
        assertEquals(-1240L, at("IE", "AIB", "You spent €12.40 at Dunnes Stores")?.pence)
        // A sum in other money isn't taken for one's own, nor lost.
        assertEquals("£12.40", at("IE", "Monzo", "You spent £12.40 at Tesco")?.other)
        assertEquals("€12.40", read("Café Sol", "You spent €12.40\nEUR balance: €285.97", "Revolut")?.other)
        assertEquals("1,250 HUF", read("Metró", "You spent 1,250 HUF. HUF balance: 42,285.97 HUF", "Revolut")?.other)
        assertEquals("", read("Monzo", "You spent €10.00 (£8.65) at Café Sol", "Monzo")?.other)
        assertNull(read("New message", "Room 101 at 7", "Monzo"))
        assertEquals(-123456L, at("DE", "Kartenzahlung", "1.234,56 € bei MediaMarkt")?.pence)
        assertEquals("MediaMarkt", at("DE", "Kartenzahlung", "1.234,56 € bei MediaMarkt")?.text)
        assertEquals(5000L, at("DE", "Geldeingang", "50,00 € von Anna Schmidt erhalten")?.pence)
        assertEquals(-850L, at("FR", "Paiement", "Paiement de 8,50 € chez Monoprix")?.pence)
        assertEquals(-2030L, at("ES", "BBVA", "Compra de 20,30 EUR en Mercadona")?.pence)
        assertEquals(-19900L, at("SE", "Köp", "Köp 199,00 kr hos ICA")?.pence)
        assertEquals(-25000L, at("ZA", "FNB", "R250.00 paid to Checkers")?.pence)
        assertEquals(-450L, at("US", "Chase", "You made a \$4.50 transaction with Starbucks")?.pence)
    }

    @Test
    fun cardAlerts() {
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
        // What is in a current account isn't owed.
        assertNull(Notices.card("NatWest", "Your balance is £1,234.56", day, UK, bank("NatWest")))
        assertNotNull(Notices.card("NatWest", "Your credit card balance is £1,234.56", day, UK, bank("NatWest")))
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

    /** The wallet and the bank each tell of a payment within seconds; two coffees an hour apart are two. */
    @Test
    fun twoCoffeesStayTwo() {
        val noon = 1_797_940_800_000L
        fun told(minutes: Int, app: String, text: String = "Costa") =
            Txn("$app$minutes", "2026-12-22", -350, text, "", "notice", "Barclays", "", noon + minutes * 60_000L, app)
        val first = told(0, "wallet")
        assertNotNull(Notices.twin(told(0, "bank", "COSTA COFFEE 43"), listOf(first)))
        assertNull(Notices.twin(told(60, "wallet"), listOf(first)))
        assertNull(Notices.twin(told(5, "wallet"), listOf(first)))
        // The bank tells of it hours later, by the shop's own name.
        assertNotNull(Notices.twin(told(300, "bank", "COSTA COFFEE 43"), listOf(first)))
        assertNull(Notices.twin(told(300, "bank", "Greggs"), listOf(first)))
        assertEquals(2, Notices.tidy(listOf(first, told(60, "wallet")), emptyMap()).size)
    }
}
