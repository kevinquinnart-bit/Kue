// v2026.12.30
package art.kquinn.kuemoney

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Statements as banks lay them out, each letter six wide and each line twelve high. */
class StatementTest {
    private fun page(text: String): List<Word> =
        text.trimIndent().lines().flatMapIndexed { row, line ->
            Regex("\\S+").findAll(line).map { m ->
                val left = m.range.first * 6f
                Word(m.value, left, row * 12f, left + m.value.length * 6f, row * 12f + 9f)
            }
        }

    private fun read(vararg pages: String): Statement =
        Statements.read(pages.map { page(it) }, LocalDate.of(2027, 1, 5), false, emptyMap())

    private fun said(s: Statement) = s.txns.map { "${it.day} ${it.pence} ${it.text}" }

    @Test
    fun paidOutAndPaidIn() {
        val s =
            read(
                """
                Your current account statement          1 December 2026 to 31 December 2026
                Example Bank plc. Registered in England. Please check this statement.

                Date      Description                        Paid out    Paid in     Balance
                1 Dec     Balance brought forward                                    1,000.00
                2 Dec     CARD PAYMENT TO TESCO STORES 3012     12.40                  987.60
                          Direct Debit to EXAMPLE ENERGY        85.00                  902.60
                3 Dec     ACME LTD SALARY                                2,100.00    3,002.60
                          Reference 12345678
                5 Dec     Cash machine York                     50.00                2,952.60
                31 Dec    Balance carried forward                                    2,952.60
                """
            )
        assertEquals(
            listOf(
                "2026-12-02 -1240 CARD PAYMENT TO TESCO STORES 3012",
                "2026-12-02 -8500 Direct Debit to EXAMPLE ENERGY",
                "2026-12-03 210000 ACME LTD SALARY Reference 12345678",
                "2026-12-05 -5000 Cash machine York",
            ),
            said(s),
        )
        assertEquals(4, s.proved)
        assertTrue(s.adds)
    }

    /** A sum the balances don't bear out is never called right. */
    @Test
    fun whatDoesntAddUpIsSaid() {
        val s =
            read(
                """
                Date         Description              Money out   Money in     Balance
                01/12/2026   Opening balance                                    100.00
                02/12/2026   COSTA COFFEE                  3.20                  96.80
                03/12/2026   TESCO STORES                 12.40                  80.00
                04/12/2026   PRET A MANGER                 4.20                  75.80
                """
            )
        assertEquals(3, s.txns.size)
        assertFalse(s.adds)
    }

    @Test
    fun oneColumnWithASign() {
        val s =
            read(
                """
                Date          Details                       Amount       Balance
                28 Dec 2026   Pret A Manger                  -4.20        95.80
                29 Dec 2026   Maeve                         +50.00       145.80
                02 Jan 2027   Trainline                     -21.70       124.10
                """
            )
        assertEquals(listOf(-420L, 5000L, -2170L), s.txns.map { it.pence })
        assertEquals("2027-01-02", s.txns.last().day)
        assertTrue(s.adds)
    }

    /** A card's statement counts what is spent as plus and the bill paid as CR. */
    @Test
    fun aCreditCard() {
        val s =
            read(
                """
                Example Card statement                       Statement date 20 December 2026
                Previous balance            £200.00
                New balance                 £36.60

                Transaction date   Description                     Amount
                25 November        PAYMENT RECEIVED THANK YOU      200.00CR
                1 December         TESCO STORES 3012                12.40
                4 December         TRAINLINE                        24.20
                """
            )
        assertEquals(listOf(20000L, -1240L, -2420L), s.txns.map { it.pence })
        assertEquals(listOf("2026-11-25", "2026-12-01", "2026-12-04"), s.txns.map { it.day })
    }

    @Test
    fun overTwoPages() {
        val s =
            read(
                """
                Date      Description                   Debit      Credit     Balance
                30 Nov    Opening balance                                      500.00
                1 Dec     EXAMPLE HOMES RENT           450.00                   50.00
                """,
                """
                Page 2 of 2
                Date      Description                   Debit      Credit     Balance
                2 Dec     ACME LTD                                 900.00      950.00
                3 Dec     COUNCIL TAX                  150.00                  800.00
                """,
            )
        assertEquals(listOf(-45000L, 90000L, -15000L), s.txns.map { it.pence })
        assertTrue(s.adds)
    }

    /** The same five movements under the headings, dates and figures of one bank after another. */
    @Test
    fun headingsOfEveryKind() {
        val layouts =
            listOf(
                """
                Date       Description                       £ Out       £ In    £ Balance
                           Balance from statement 41 dated 30/11/2026               100.00
                01 Dec     Payment to TESCO STORES           12.40                   87.60
                           Contactless Payment COSTA          3.20                   84.40
                02 Dec     Bank credit ACME LTD                        900.00       984.40
                03 Dec     Direct debit EXAMPLE ENERGY       85.00                  899.40
                04 Dec     Transfer to Maeve                100.00                  799.40
                2026
                """,
                """
                                                                              31 December 2026
                Date       Description                      Money in   Money out   £ Balance
                1st Dec    Balance brought forward from previous statement            100.00
                1st Dec    CARD PAYMENT TO TESCO STORES                    12.40       87.60
                1st Dec    CARD PAYMENT TO COSTA                            3.20       84.40
                2nd Dec    FASTER PAYMENTS RECEIPT ACME LTD   900.00                  984.40
                3rd Dec    DIRECT DEBIT PAYMENT TO EXAMPLE ENERGY          85.00      899.40
                4th Dec    BILL PAYMENT TO MAEVE                          100.00      799.40
                """,
                """
                Date        Payment type     Details           Money Out (£)   Money In (£)   Balance (£)
                30 Nov 26   STATEMENT OPENING BALANCE                                            100.00
                01 Dec 26   DEBIT CARD       TESCO STORES              12.40                      87.60
                01 Dec 26   DEBIT CARD       COSTA                      3.20                      84.40
                02 Dec 26   FASTER PAYMENT   ACME LTD                               900.00       984.40
                03 Dec 26   DIRECT DEBIT     EXAMPLE ENERGY            85.00                     899.40
                04 Dec 26   TRANSFER         MAEVE                    100.00                     799.40
                """,
                """
                Date          Transaction                Amount         Balance
                04/12/2026    Maeve                    -£100.00         £799.40
                03/12/2026    Example Energy            -£85.00         £899.40
                02/12/2026    Acme Ltd                 +£900.00         £984.40
                01/12/2026    Costa                      -£3.20          £84.40
                01/12/2026    Tesco Stores              -£12.40          £87.60
                """,
                """
                Datum        Verwendungszweck             Soll        Haben       Saldo
                30.11.2026   Alter Saldo                                          100,00
                01.12.2026   TESCO STORES                 12,40                    87,60
                01.12.2026   COSTA                         3,20                    84,40
                02.12.2026   ACME LTD                                900,00       984,40
                03.12.2026   EXAMPLE ENERGY               85,00                   899,40
                04.12.2026   MAEVE                       100,00                   799,40
                """,
            )
        for (layout in layouts) {
            val s = read(layout)
            val sums =
                s.txns.sortedWith(compareBy({ it.day }, { it.pence })).map { it.day.takeLast(2) + " " + it.pence }
            assertEquals(layout, listOf("01 -1240", "01 -320", "02 90000", "03 -8500", "04 -10000"), sums)
            assertTrue(layout, s.adds)
        }
    }

    @Test
    fun whatIsntAStatement() {
        assertEquals(0, read("Dear Maeve, thank you for your payment of £12.40 on 1 December 2026.").txns.size)
        assertEquals(
            0,
            read(
                    """
                    Invoice 1042                     1 December 2026
                    Item             Quantity        Price       Total
                    Paint                   2        12.40       24.80
                    Total                                        24.80
                    """
                )
                .txns
                .size,
        )
        assertEquals(0, Statements.read(emptyList(), LocalDate.of(2027, 1, 5), false, emptyMap()).txns.size)
    }
}
