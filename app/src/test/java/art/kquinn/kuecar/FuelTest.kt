// v2026.12.25
package art.kquinn.kuecar

// Checks on real rows of the government's Fuel Finder file (fuel.csv: stations round Belfast, and ones sent with
// mistakes in them), and on the sums and words.

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelTest {
    private val all by lazy {
        FuelMaths.parseFile(javaClass.classLoader!!.getResource("fuel.csv")!!.openStream().bufferedReader())!!
    }
    private val belfast = Pt(54.5970, -5.9300)

    @Test
    fun theFileIsRead() {
        // 15 rows, one of them closed.
        assertEquals(14, all.size)
        val s = all.first { it.postcode == "BT11 9AE" }
        assertEquals("Sainsbury's", s.brand)
        assertEquals("Belfast", s.town)
        assertEquals(1209, s.prices[FuelKind.PETROL]!!.tenths)
        assertEquals(1289, s.prices[FuelKind.DIESEL]!!.tenths)
        assertEquals(1329, s.prices[FuelKind.SUPER_PETROL]!!.tenths)
        assertNull(s.prices[FuelKind.SUPER_DIESEL])
        assertEquals("2026-01-29T10:03:47Z", Instant.ofEpochMilli(s.prices[FuelKind.PETROL]!!.set).toString())
    }

    @Test
    fun closedStationsAreLeftOut() = assertFalse(all.any { it.postcode == "PO9 6BB" })

    @Test
    fun pricesSentInPoundsOrTenthsAreRead() {
        val pounds = all.first { it.postcode == "GL20 6HP" }
        assertEquals(1290, pounds.prices[FuelKind.PETROL]!!.tenths)
        assertEquals(1390, pounds.prices[FuelKind.DIESEL]!!.tenths)
        val tenths = all.first { it.postcode == "SW14 7ED" }
        assertEquals(1319, tenths.prices[FuelKind.PETROL]!!.tenths)
        // 0.1p super petrol isn't a price; the petrol beside it is.
        val odd = all.first { it.postcode == "OL12 0RA" }
        assertNull(odd.prices[FuelKind.SUPER_PETROL])
        assertEquals(1249, odd.prices[FuelKind.PETROL]!!.tenths)
        assertNull(FuelMaths.tenths(""))
        assertNull(FuelMaths.tenths("n/a"))
        assertEquals(1399, FuelMaths.tenths("£1.399"))
        assertEquals(1339, FuelMaths.tenths("133.9p"))
    }

    @Test
    fun placesSentWrongArePutRight() {
        // Near Criccieth: its longitude came without the minus.
        assertEquals(-4.23844, all.first { it.town == "Criccieth" || it.brand == "Spar" }.at.lon, 0.0001)
        assertEquals(Pt(54.6, -5.9), FuelMaths.placed(-5.9, 54.6))
        assertNull(FuelMaths.placed(0.0, 0.0))
        assertNull(FuelMaths.placed(48.85, 2.35))
    }

    @Test
    fun anotherFileIsTurnedDown() {
        assertNull(FuelMaths.parseFile("<!DOCTYPE html>\n<html><body>Sorry, no</body></html>".reader()))
        assertNull(FuelMaths.parseFile("a,b,c\n1,2,3\n".reader()))
        assertNull(FuelMaths.parseFile("".reader()))
    }

    @Test
    fun quotedPartsMayHoldCommasQuotesAndLines() {
        val got = ArrayList<List<String>>()
        FuelMaths.rows("a,\"b, c\",\"say \"\"hi\"\"\",\"two\nlines\"\r\n\r\n1,,3".reader()) { got += it }
        assertEquals(listOf(listOf("a", "b, c", "say \"hi\"", "two\nlines"), listOf("1", "", "3")), got)
    }

    @Test
    fun cheapestFirstThenNearest() {
        val near = FuelMaths.near(all, belfast, FuelKind.PETROL, 5)
        assertEquals(listOf(1209, 1209, 1239), near.map { it.price.tenths })
        assertTrue(near[0].miles <= near[1].miles)
        assertTrue(near.all { it.miles <= 5 })
        val close = FuelMaths.near(all, belfast, FuelKind.PETROL, 20, nearest = true)
        assertTrue(close.zipWithNext().all { (a, b) -> a.miles <= b.miles })
        assertTrue(close.size > near.size)
        assertTrue(FuelMaths.near(all, Pt(60.1, -1.2), FuelKind.PETROL, 20).isEmpty())
    }

    @Test
    fun milesAreRight() {
        // Belfast City Hall to Bangor's Sainsbury's.
        assertEquals(10.9, FuelMaths.miles(belfast, Pt(54.64539, -5.67041)), 0.1)
    }

    @Test
    fun whatTheCheapestSaves() {
        fun at(id: String, tenths: Int, miles: Double) =
            Near(Station(id, id, "", "", "", belfast, emptyMap()), miles, Price(tenths, 0))
        val list = listOf(at("far", 1209, 4.0), at("near", 1279, 0.5))
        assertEquals(280L, FuelMaths.saves(list, 40.0))
        assertEquals(0L, FuelMaths.saves(listOf(at("one", 1209, 1.0)), 40.0))
        assertEquals(0L, FuelMaths.saves(emptyList(), 40.0))
        assertEquals(5138L, FuelMaths.cost(1209, 42.5))
    }

    @Test
    fun aUsualFillIsTheMiddleOne() {
        assertEquals(40.0, FuelMaths.usualFill(emptyList()), 0.0)
        val c =
            Car(
                "1",
                "AB12CDE",
                fills =
                    listOf(Fill("a", "2026-01-01", 50.0), Fill("b", "2026-01-08", 30.0), Fill("c", "2026-01-15", 45.0)),
            )
        assertEquals(45.0, FuelMaths.usualFill(listOf(c)), 0.0)
    }

    @Test
    fun theFuelACarTakes() {
        fun kind(word: String) = FuelMaths.kindFor(Car("1", "A1", fuel = word))
        assertEquals(FuelKind.DIESEL, kind("Diesel"))
        assertEquals(FuelKind.PETROL, kind("Petrol"))
        assertEquals(FuelKind.PETROL, kind("Hybrid electric (clean)"))
        assertEquals(FuelKind.PETROL, kind(""))
        assertNull(kind("Electric"))
    }

    @Test
    fun keptAndReadBackTheSame() {
        assertEquals(all, FuelMaths.read(FuelMaths.write(all).lineSequence()))
        assertTrue(FuelMaths.read(sequenceOf("", "nonsense", "a\tb")).isEmpty())
    }

    @Test
    fun livePricesGoOverTheKeptOnes() {
        val s = all.first { it.postcode == "BT11 9AE" }
        val page =
            FuelMaths.list(
                """[{ "node_id": "${s.id}", "trading_name": "X", "fuel_prices": [
                { "fuel_type": "E10", "price": 119.9, "price_last_updated": "2026-12-25T17:30:00.000Z" },
                { "fuel_type": "B7_PREMIUM", "price": "145.90", "price_last_updated": null },
                { "fuel_type": "HVO", "price": 170 } ] }, { "node_id": "unknown", "fuel_prices": [] }]"""
            )
        val now = FuelMaths.withPrices(all, page).first { it.id == s.id }
        assertEquals(1199, now.prices[FuelKind.PETROL]!!.tenths)
        assertEquals("2026-12-25T17:30:00Z", Instant.ofEpochMilli(now.prices[FuelKind.PETROL]!!.set).toString())
        assertEquals(1459, now.prices[FuelKind.SUPER_DIESEL]!!.tenths)
        assertEquals(1289, now.prices[FuelKind.DIESEL]!!.tenths)
        assertEquals(all.size, FuelMaths.withPrices(all, page).size)
    }

    @Test
    fun liveStationsAreAddedChangedAndTakenOut() {
        val s = all.first { it.postcode == "BT11 9AE" }
        val gone = all.first { it.postcode == "BT8 6FX" }
        val page =
            FuelMaths.list(
                """{ "data": [
                { "node_id": "${s.id}", "brand_name": "ASDA", "temporary_closure": false, "permanent_closure": null,
                  "location": { "address_line_1": "NEW ROAD", "city": "BELFAST", "postcode": "BT11 9AE",
                    "latitude": "54.58", "longitude": "-5.97" } },
                { "node_id": "${gone.id}", "temporary_closure": true },
                { "node_id": "new", "brand_name": "", "trading_name": "HILL GARAGE", "location": { "postcode": "bt1 1aa",
                    "latitude": 54.6, "longitude": -5.93 } } ] }"""
            )
        val now = FuelMaths.withStations(all, page)
        assertEquals(all.size, now.size)
        assertEquals("Asda", now.first { it.id == s.id }.brand)
        assertEquals(s.prices, now.first { it.id == s.id }.prices)
        assertFalse(now.any { it.id == gone.id })
        assertEquals("Hill Garage", now.first { it.id == "new" }.brand)
    }

    @Test
    fun placesTypedIn() {
        assertEquals("BT7 1NN", FuelMaths.postcode("bt71nn"))
        assertEquals("SW1A 1AA", FuelMaths.postcode(" sw1a 1aa"))
        assertNull(FuelMaths.postcode("Belfast"))
        assertEquals("Belfast", FuelMaths.around("belfast", all)!!.first)
        assertEquals("BT11", FuelMaths.around("BT11 8XX", all)!!.first)
        assertEquals("BT11", FuelMaths.around("bt11", all)!!.first)
        assertNull(FuelMaths.around("Atlantis", all))
        assertNull(FuelMaths.around("", all))
    }

    @Test
    fun namesAreTidied() {
        assertEquals("Stoke-on-Trent", FuelMaths.tidy("STOKE-ON-TRENT"))
        assertEquals("BP", FuelMaths.tidy("bp"))
        assertEquals("Circle K", FuelMaths.tidy("Circle K "))
        assertEquals("Bury St Edmunds", FuelMaths.tidy("BURY ST EDMUNDS"))
        assertEquals("Isle of Man Road", FuelMaths.tidy("ISLE  OF MAN ROAD"))
        assertEquals("", FuelMaths.tidy(" "))
    }

    @Test
    fun theTownAndPostcodeAreSaidOnce() {
        val s = all.first { it.postcode == "BT4 3EU" }
        assertEquals("Ballyhackamore Service Station, 276, Upper Newtownards Road, Belfast", s.line)
    }

    @Test
    fun superIsAChoiceOnEither() {
        assertEquals(FuelKind.SUPER_DIESEL, FuelKind.of(diesel = true, isSuper = true))
        assertEquals(FuelKind.PETROL, FuelKind.of(diesel = false, isSuper = false))
        assertEquals(4, FuelKind.entries.map { FuelKind.of(it.diesel, it.isSuper) }.distinct().size)
    }

    @Test
    fun wordsOnTheRow() {
        assertEquals("131.9p", FuelMaths.shown(1319))
        assertEquals("0.4 miles", FuelMaths.shownMiles(0.42))
        assertEquals("12 miles", FuelMaths.shownMiles(12.2))
        fun at(t: String) = Instant.parse(t).toEpochMilli()
        val now = at("2026-12-25T18:00:00Z")
        assertEquals("today", FuelMaths.setWords(at("2026-12-25T08:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("yesterday", FuelMaths.setWords(at("2026-12-24T23:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("4 days ago", FuelMaths.setWords(at("2026-12-21T09:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("3 Dec", FuelMaths.setWords(at("2026-12-03T09:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("3 Dec 2025", FuelMaths.setWords(at("2025-12-03T09:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("", FuelMaths.setWords(0, now, ZoneOffset.UTC))
        assertEquals("08:00", FuelMaths.readWords(at("2026-12-25T08:00:00Z"), now, ZoneOffset.UTC))
        assertEquals("yesterday 23:00", FuelMaths.readWords(at("2026-12-24T23:00:00Z"), now, ZoneOffset.UTC))
    }

    @Test
    fun timesAreRead() {
        assertEquals(0L, FuelMaths.time(null))
        assertEquals(0L, FuelMaths.time("soon"))
        assertEquals(
            "2026-06-30T15:04:28Z",
            Instant.ofEpochMilli(FuelMaths.time("Tue Jun 30 2026 16:04:28 GMT+0100 (British Summer Time)")).toString(),
        )
        assertEquals(
            "2026-09-03T09:00:00Z",
            Instant.ofEpochMilli(FuelMaths.time("Thu Sep 03 2026 09:00:00 GMT+0000 (Coordinated Universal Time)"))
                .toString(),
        )
        assertEquals("2026-01-29 16:04:28", FuelMaths.since(Instant.parse("2026-01-29T16:04:28Z").toEpochMilli()))
        assertNotNull(FuelMaths.time("2026-01-29 16:04:28").takeIf { it > 0 })
    }
}
