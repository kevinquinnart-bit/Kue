// v2026.12.30
package art.kquinn.kuemoney

import com.google.gson.JsonParser
import java.io.InputStream
import java.net.ServerSocket
import java.time.Instant
import java.util.Collections
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarlingTest {
    private fun line(
        id: String,
        pence: Long,
        name: String,
        day: String = "2026-12-20",
        way: String = "OUT",
        status: String = "SETTLED",
        more: String = "",
    ) =
        """{"feedItemUid":"$id","amount":{"currency":"GBP","minorUnits":$pence},"direction":"$way",
        "transactionTime":"${day}T12:30:00.000Z","status":"$status","source":"MASTER_CARD",
        "counterPartyType":"MERCHANT","counterPartyName":"$name"$more}"""

    private fun txn(json: String) = Starling.txn(JsonParser.parseString(json).asJsonObject)

    @Test
    fun aLineOfTheAccount() {
        val t =
            txn(
                line("a", 1240, "Tesco", more = ""","reference":"TESCO STORES 3012","spendingCategory":"GROCERIES"""")
            )!!
        assertEquals("starling:a", t.id)
        assertEquals("2026-12-20", t.day)
        assertEquals(-1240L, t.pence)
        assertEquals("Tesco", t.text)
        assertEquals("Groceries", t.category)
        assertEquals("Starling Bank", t.account)
        assertEquals(5000L, txn(line("b", 5000, "Maeve", way = "IN"))!!.pence)
        // The bank's own category where the name says nothing; the shop's name behind a card that passes the money on.
        assertEquals("Transport", txn(line("c", 900, "Zyx", more = ""","spendingCategory":"FUEL""""))!!.category)
        assertEquals("GitHub", txn(line("d", 845, "CRV*GitHub"))!!.text)
        for (status in listOf("DECLINED", "REVERSED", "UPCOMING")) assertNull(txn(line("e", 100, "X", status = status)))
        assertNull(txn(line("f", 0, "Card check")))
        assertNull(txn(line("g", 100, "Holiday").replace("MERCHANT", "CATEGORY")))
    }

    /** The account over the wire: its Spaces too, a year at a time, and the token with every question. */
    @Test
    fun theWholeAccount() {
        val asked = Collections.synchronizedList(ArrayList<String>())
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { s ->
                    val lines = generateSequence {
                        s.getInputStream().readLine()
                    }
                        .takeWhile { it.isNotEmpty() }
                        .toList()
                    asked += lines.first() + (if ("Authorization: Bearer good" in lines) "" else " REFUSED")
                    val path = lines.first().split(' ')[1]
                    val (code, body) =
                        when {
                            asked.last().endsWith("REFUSED") -> 403 to "{}"
                            path == "/api/v2/accounts" ->
                                200 to
                                    """{"accounts":[{"accountUid":"A","defaultCategory":"M","currency":"GBP",
                                    "createdAt":"2025-06-01T00:00:00.000Z"},{"accountUid":"E","currency":"EUR"}]}"""
                            path.endsWith("/spaces") -> 200 to """{"savingsGoals":[{"savingsGoalUid":"S"}]}"""
                            "/category/M/" in path && "min" in path && "=2025-06" in path ->
                                200 to """{"feedItems":[${line("1", 100, "Old", "2025-07-01")}]}"""
                            "/category/M/" in path ->
                                200 to
                                    """{"feedItems":[${line("2", 200, "New")},${line("3", 9, "No", status = "DECLINED")}]}"""
                            "/category/S/" in path -> 200 to """{"feedItems":[${line("4", 300, "Example Energy")}]}"""
                            else -> 404 to "{}"
                        }
                    val bytes = body.toByteArray()
                    s.getOutputStream()
                        .write(
                            ("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n" +
                                    "Connection: close\r\n\r\n")
                                .toByteArray() + bytes
                        )
                }
            }
        }
        val before = Starling.host
        Starling.host = "http://localhost:" + server.localPort
        try {
            val from = Instant.parse("2024-01-01T00:00:00Z")
            val to = Instant.parse("2026-12-30T00:00:00Z")
            val (list, void) = Starling.fetch("good", from, to)
            assertEquals(setOf("Old", "New", "Example Energy"), list.map { it.text }.toSet())
            assertEquals(setOf("starling:3"), void)
            assertTrue(asked.none { it.contains("POST") || it.contains("/E/") })
            assertTrue(runCatching { Starling.fetch("bad", from, to) }.isFailure)
        } finally {
            Starling.host = before
            server.close()
        }
    }

    private fun InputStream.readLine(): String {
        val out = StringBuilder()
        while (true) {
            val c = read()
            if (c < 0 || c == '\n'.code) return out.toString().trimEnd('\r')
            out.append(c.toChar())
        }
    }

    @Test
    fun theBanksOwnTakesTheNotificationsPlace() {
        fun told(
            id: String,
            pence: Long,
            text: String,
            account: String,
            category: String = "Other",
            day: String = "2026-12-20",
        ) = Txn(id, day, pence, text, category, "notice", account)
        val have =
            listOf(
                told("n1", -420, "Pret", "Starling", "Shopping"),
                told("n2", -845, "Payment", "Curve Pay"),
                told("n3", -420, "Pret", "Barclays"),
                Txn("t1", "2026-12-19", -3000, "Example Garage", "Transport", "typed"),
                Txn("starling:old", "2026-12-18", -500, "My words", "Home", Starling.SOURCE, Starling.NAME),
                Txn("starling:gone", "2026-12-18", -700, "Pending", "Home", Starling.SOURCE, Starling.NAME),
            )
        val bank =
            listOf(
                    line("a", 420, "Pret A Manger"),
                    line("b", 845, "CRV*GitHub"),
                    line("c", 3000, "Example Garage"),
                    line("old", 550, "Greggs", "2026-12-18"),
                    line("x", 999, "Taken out"),
                )
                .map { txn(it)!! }
        val now = Starling.merge(have, bank, setOf("starling:gone"), setOf("starling:x"))
        fun one(id: String) = now.single { it.id == id }
        assertEquals(setOf("starling:a", "starling:b", "starling:c", "starling:old", "n3"), now.map { it.id }.toSet())
        assertEquals("Shopping", one("starling:a").category)
        assertEquals("GitHub", one("starling:b").text)
        // What the person changed stays; the sum follows the bank.
        assertEquals("My words", one("starling:old").text)
        assertEquals(-550L, one("starling:old").pence)
        // The same again changes nothing.
        assertEquals(now, Starling.merge(now, bank, emptySet(), setOf("starling:x")))
    }
}
