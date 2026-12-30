// v2026.12.30
package art.kquinn.kuemoney

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BanksTest {
    /** The banks people in the UK expect to find. */
    @Test
    fun theUnitedKingdom() {
        val names = Banks.of(UK).map { it.name }
        for (bank in
            listOf(
                "AIB (GB)",
                "AIB (NI)",
                "Bank of Ireland",
                "Bank of Scotland",
                "Barclays",
                "Capital One",
                "Coutts & Co",
                "Danske Bank",
                "First Direct",
                "Halifax",
                "HSBC",
                "Lloyds",
                "M&S Bank",
                "MBNA",
                "Monzo",
                "NatWest",
                "Nationwide",
                "Revolut",
                "Royal Bank of Scotland",
                "Santander",
                "Starling Bank",
                "Tesco",
                "TSB",
                "Ulster Bank",
            )) assertTrue(bank, bank in names)
        assertEquals("United Kingdom", Banks.areas.first().name)
        assertEquals(UK, Banks.area("gb"))
        assertNull(Banks.area("zz"))
    }

    @Test
    fun theListIsWhole() {
        val app = Regex("[A-Za-z][\\w]*(\\.\\w+)+")
        for (area in Banks.areas) {
            assertTrue(area.name, area.code.length == 2 && area.money.length == 3 && area.sign.isNotEmpty())
            val banks = Banks.of(area)
            assertTrue(area.name, banks.size > 10)
            assertEquals(area.name, banks.size, banks.map { it.name }.toSet().size)
            for (b in banks) {
                assertTrue(b.name, b.kind in setOf("bank", "card", "wallet"))
                for (a in b.apps) assertTrue(a, app.matches(a))
            }
        }
    }

    @Test
    fun whoseAnAppIs() {
        assertEquals("Monzo", Banks.forApp("co.uk.getmondo")?.name)
        assertEquals("GB", Banks.forApp("com.bankofireland.mobilebanking", UK)?.area)
        assertEquals("IE", Banks.forApp("com.bankofireland.mobilebanking", Banks.area("IE"))?.area)
        assertNull(Banks.forApp("com.example.game"))
        assertTrue(Banks.forApp("com.barclays.bca")!!.isCard)
    }

    @Test
    fun aBankNamedInWords() {
        assertEquals("Barclays", Banks.named("Barclays Visa ••1234", UK)?.name)
        assertEquals("Barclaycard", Banks.named("Barclaycard Platinum", UK)?.name)
        assertEquals("Starling Bank", Banks.named("Starling Mastercard", UK)?.name)
        assertEquals("M&S Bank", Banks.named("statement-M&S bank.pdf", UK)?.name)
        assertNull(Banks.named("Visa ••1234", UK))
    }

    @Test
    fun namesInASentence() {
        assertEquals("Barclays", Accounts.inWords(listOf("Barclays")))
        assertEquals("Barclays and Monzo", Accounts.inWords(listOf("Barclays", "Monzo")))
        assertEquals("Barclays, Monzo and TSB", Accounts.inWords(listOf("Barclays", "Monzo", "TSB")))
    }
}
