package art.kquinn.kuego

// v0.1 (13 December 2026): checks on real answers saved from TfL, Photon and OpenStreetMap's routing on 13 December
// 2026 (central London: Trafalgar Square, Oxford Circus, the British Museum), and on the plain sums and words.

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class GoTest {
    private fun read(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun stopsNearAreReadNearestFirst() {
        val stops = Tfl.parseNear(read("near.json"))
        assertTrue(stops.size >= 10)
        assertTrue(stops.zipWithNext().all { (a, b) -> a.metres <= b.metres })
        val station = stops.first { it.kind == "tube" }
        assertEquals("Oxford Circus", station.name)
        assertTrue(station.lines.contains("Victoria"))
        val bus = stops.first { it.kind == "bus" }
        assertTrue(bus.letter.isNotEmpty() && bus.lines.isNotEmpty())
    }

    @Test fun arrivalsAreReadSoonestFirstAndGrouped() {
        val all = Tfl.parseArrivals(read("arrivals.json"))
        assertTrue(all.isNotEmpty())
        assertTrue(all.zipWithNext().all { (a, b) -> a.seconds <= b.seconds })
        val groups = Tfl.grouped(all)
        assertTrue(groups.all { it.second.size in 1..3 && it.second == it.second.sorted() })
    }

    @Test fun journeysAreReadWithTheirParts() {
        val trips = Tfl.parseJourneys(read("journey.json"))
        assertTrue(trips.isNotEmpty())
        val first = trips.first()
        assertEquals("09:00", first.leaves)
        assertEquals(18, first.minutes)
        assertEquals(185, first.pence)
        assertEquals(listOf("walking", "bus", "walking"), first.legs.map { it.mode })
        val bus = first.legs[1]
        assertEquals("176", bus.line)
        assertTrue(bus.path.size > 2)
        assertTrue(bus.leaves.matches(Regex("\\d\\d:\\d\\d")))
        assertTrue(bus.trouble.isNotEmpty())
        // Walking parts carry each turn; the all-walking journey has no fare.
        assertTrue(first.legs[0].steps.isNotEmpty())
        assertNull(trips.first { it.legs.size == 1 }.pence)
    }

    @Test fun lineStatusPutsProblemsFirst() {
        val lines = Tfl.parseStatus(read("status.json"))
        assertTrue(lines.size >= 20)
        val firstGood = lines.indexOfFirst { it.severity >= 10 }
        assertTrue(lines.drop(firstGood).all { it.severity >= 10 })
        assertTrue(lines.filter { it.severity < 10 }.all { it.reason.isNotEmpty() })
    }

    @Test fun stationsAreReadAsPlaces() {
        val found = Tfl.parseStations(read("stations.json"))
        assertTrue(found.first().name.startsWith("King's Cross"))
        assertNotNull(found.first().pt)
        assertTrue(found.first().line.startsWith("Station"))
    }

    @Test fun placesFromPhotonLeaveOutBusStops() {
        val found = Find.parsePlaces(read("photon.json"))
        assertEquals("British Museum", found.first().name)
        assertTrue(found.first().line.contains("Great Russell Street"))
        assertTrue(found.none { it.line.isEmpty() && it.name.isEmpty() })
    }

    @Test fun aDriveIsReadWithEachTurnInWords() {
        val road = Find.parseRoad(read("car.json"))!!
        assertTrue(road.metres > 1000 && road.seconds > 60)
        assertTrue(road.path.size > 10)
        assertTrue(road.steps.first().startsWith("Set off"))
        assertEquals("You have arrived", road.steps.last())
        assertNull(Find.parseRoad("""{"code":"NoRoute","routes":[]}"""))
    }

    @Test fun turnsInPlainWords() {
        assertEquals("Turn left onto High Road (A1000)", Find.step("turn", "left", 0, Find.roadName("High Road", "A1000")))
        assertEquals("At the roundabout, take the 2nd exit onto A406", Find.step("roundabout", "right", 2, "A406"))
        assertEquals("At the end of the road, turn right onto Market Place", Find.step("end of road", "right", 0, "Market Place"))
        assertEquals("Keep left onto M1", Find.step("fork", "slight left", 0, "M1"))
    }

    @Test fun tflPathTextIsRead() {
        assertEquals(listOf(Pt(51.5, -0.1), Pt(51.6, -0.2)), Tfl.line("[[51.5,-0.1],[51.6,-0.2]]"))
        assertTrue(Tfl.line("not a path").isEmpty())
    }

    @Test fun namesAreTidied() {
        assertEquals("Totteridge & Whetstone", Tfl.tidy("Totteridge & Whetstone Underground Station"))
        assertEquals("Stratford", Tfl.tidy("Stratford (London) Rail Station"))
    }

    @Test fun distancesTimesAndMoney() {
        assertEquals("250 m", Maths.distance(248.0))
        assertEquals("1.4 km", Maths.distance(1408.0))
        assertEquals("17 km", Maths.distance(16_937.0))
        assertEquals("4 min", Maths.minutes(4))
        assertEquals("1 hr 10 min", Maths.minutes(70))
        assertEquals("2 hr", Maths.minutes(120))
        assertEquals("36 min", Maths.seconds(2181.5))
        assertEquals("Due", Maths.due(40))
        assertEquals("4 min", Maths.due(262))
        assertEquals("£1.85", Maths.pounds(185))
        assertEquals("£12.05", Maths.pounds(1205))
        assertEquals(1250, Maths.pence("£12.50"))
        assertEquals(1200, Maths.pence("12"))
        assertNull(Maths.pence("abc"))
        assertNull(Maths.pence(""))
        assertEquals("23:33", Maths.clock("2026-12-13T23:33:00"))
        assertEquals("", Maths.clock(null))
    }

    @Test fun metresBetweenTwoPoints() {
        // Trafalgar Square to the British Museum is about 1.3 km as the crow flies.
        val m = Maths.metres(Pt(51.5080, -0.1281), Pt(51.5194, -0.1270))
        assertTrue(m in 1200.0..1350.0)
    }

    @Test fun aTimeAlreadyGoneIsTomorrow() {
        val now = LocalDateTime.of(2026, 12, 13, 23, 30)
        assertEquals("20261214" to "0900", Maths.nextAt(now, 9, 0))
        assertEquals("20261213" to "2345", Maths.nextAt(now, 23, 45))
        assertEquals("Leave at 09:00 tomorrow", Maths.whenWords(false, now, 9, 0))
        assertEquals("Arrive by 23:45", Maths.whenWords(true, now, 23, 45))
    }

    @Test fun ptIsWrittenAsTflWantsIt() {
        assertEquals("51.507200,-0.127600", Pt(51.5072, -0.1276).text())
    }
}
