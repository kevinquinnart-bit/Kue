// v2026.12.31
package art.kquinn.kuevault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.TimeZone
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test

/** Sealed files, clouds by WebDAV, boxes, what runs out and the lists. */
class KeepsTest {
    @Before
    fun zone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))

    private fun Seal.locked(b: ByteArray) = ByteArrayOutputStream().also { lock(ByteArrayInputStream(b), it) }.toByteArray()

    private fun Seal.opened(b: ByteArray) = ByteArrayOutputStream().also { open(ByteArrayInputStream(b), it) }.toByteArray()

    private val seal = Seal.make("four small wet dogs", 1000)

    @Test
    fun aSealedFileComesBackTheSameAtEverySize() {
        for (n in listOf(0, 1, 65_535, 65_536, 65_537, 131_072, 300_001)) {
            val b = Random(n).nextBytes(n)
            val s = seal.locked(b)
            assertArrayEquals("$n bytes", b, seal.opened(s))
            assertNotEquals("the same file never looks the same twice", s.toList(), seal.locked(b).toList())
        }
    }

    @Test
    fun nothingCanBeChangedCutOffOrSwappedRound() {
        val b = Random(5).nextBytes(200_000)
        val s = seal.locked(b)
        val start = 8 + 16 + 4 + 16 + 32
        for (at in listOf(start, start + 70_000, s.size - 1, start - 5)) assertThrows(IOException::class.java) { seal.opened(s.clone().also { it[at] = (it[at] + 1).toByte() }) }
        // The last piece left off, exactly at a join.
        val piece = 65_536 + 16
        assertThrows(IOException::class.java) { seal.opened(s.copyOf(start + piece * 3)) }
        assertThrows(IOException::class.java) { seal.opened(s + s.copyOfRange(start, start + piece)) }
        // Two pieces changed over.
        val t = s.copyOf(start) + s.copyOfRange(start + piece, start + piece * 2) + s.copyOfRange(start, start + piece) + s.copyOfRange(start + piece * 2, s.size)
        assertThrows(IOException::class.java) { seal.opened(t) }
        // A piece out of another file of the same seal.
        val u = seal.locked(Random(6).nextBytes(200_000))
        assertThrows(IOException::class.java) { seal.opened(s.copyOf(start) + u.copyOfRange(start, start + piece) + s.copyOfRange(start + piece, s.size)) }
        assertThrows(IOException::class.java) { seal.opened("just a file".toByteArray()) }
    }

    @Test
    fun anyFileOpensOnANewPhoneWithThePasswordAlone() {
        val s = seal.locked("the will".toByteArray())
        val h = Seal.head(ByteArrayInputStream(s))
        assertNull(Seal.from("four small wet cats", h))
        val again = Seal.from("four small wet dogs", h)!!
        assertEquals("the will", String(again.opened(s)))
        assertEquals("Passport.pdf", again.unname(seal.name("Passport.pdf")))
        assertEquals("the will", String(Seal.from(again.kept())!!.opened(s)))
        val other = Seal.make("four small wet dogs", 1000)
        assertNull("the same password makes a different seal each time", other.unname(seal.name("Passport.pdf")))
        assertFalse(other.fits(h))
        assertNull(Seal.from("x", h.copy(times = Int.MAX_VALUE)))
    }

    @Test
    fun aJumbledNameFitsAnyDriveAndSaysNothing() {
        val n = seal.name("Mum's passport.jpg")
        assertFalse("passport" in n.lowercase())
        assertTrue(n.matches(Regex("[A-Za-z0-9_-]+\\.kueseal")))
        val long = seal.name("é".repeat(300) + ".pdf")
        assertTrue(long.length < 240)
        assertTrue(seal.unname(long)!!.endsWith("é.pdf"))
        assertNull(seal.unname("holiday.jpg"))
    }

    @Test
    fun twoHalvesOpenItTogetherAndNotApart() {
        val s = seal.locked("where the money is".toByteArray())
        val h = Seal.head(ByteArrayInputStream(s))
        val (a, b) = seal.halves()
        assertEquals("where the money is", String(Seal.from(a, b, h)!!.opened(s)))
        assertNotNull("in either order, however typed", Seal.from(b.lowercase().replace(" ", ""), a.replace('0', 'o').replace('1', 'l'), h))
        val (c, _) = seal.halves()
        assertNull("halves of different pairs", Seal.from(c, b, h))
        assertNull(Seal.from(a, a, h))
        val slip = (if (a[0] == 'A') "B" else "A") + a.drop(1)
        assertNull("a slip of the pen is noticed", Seal.read(slip))
        assertNull(Seal.read(a.dropLast(1)))
        assertNotNull(Qr.of(a))
    }

    @Test
    fun aCloudsFolderIsRead() {
        val x =
            """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:oc="http://owncloud.org/ns">
            <d:response><d:href>/remote.php/dav/files/anna/KueVault/My%20things/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype><d:quota-used-bytes>1000</d:quota-used-bytes><d:quota-available-bytes>-3</d:quota-available-bytes></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
            <d:response><d:href>/remote.php/dav/files/anna/KueVault/My%20things/Kettle%20%2B%20toaster%20%E2%82%AC.pdf</d:href><d:propstat><d:prop><d:resourcetype/><d:getcontentlength>2048</d:getcontentlength><d:getlastmodified>Wed, 30 Dec 2026 10:15:00 GMT</d:getlastmodified></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>"""
        val (dir, f) = DavStore.read(x)
        assertTrue(dir.folder)
        assertEquals(1000L, dir.used)
        assertEquals("/remote.php/dav/files/anna/KueVault/My things/Kettle + toaster €.pdf", f.path)
        assertEquals(2048L, f.size)
        assertEquals(1_798_625_700_000L, f.modifiedMs)
        assertThrows(IOException::class.java) { DavStore.read("<!DOCTYPE a [<!ENTITY b SYSTEM \"file:///etc/passwd\">]><a>&b;</a>") }
    }

    @Test
    fun whereACloudsFilesAreLikelyToBe() {
        assertEquals(listOf("https://cloud.example.org/remote.php/dav/files/anna%20b", "https://cloud.example.org/remote.php/webdav", "https://cloud.example.org"), DavStore.tries(" cloud.example.org/login ", "anna b"))
        assertEquals(listOf("https://app.koofr.net/dav/Koofr"), DavStore.tries("https://app.koofr.net/dav/Koofr", "a"))
        assertTrue("a password never goes in the open", DavStore.tries("http://nas.local:8080", "a").all { it.startsWith("https://") })
        assertTrue(DavStore.tries("what is it", "a").isEmpty())
        assertEquals("cloud.example.org", DavStore.placeAt("https://cloud.example.org/remote.php/dav/files/anna", "anna").label)
    }

    /** Against a real WebDAV server when there is one at KUE_DAV (http://127.0.0.1:8099); name and password "anna", "secret". */
    @Test
    fun aRealServerTakesAFileGivesItBackAndBinsIt() {
        val at = System.getenv("KUE_DAV")
        Assume.assumeTrue(at != null)
        val place = Place("d:x", PlaceKind.CLOUD, "x", at!!, "", "anna")
        assertThrows(HomeStore.Unreachable::class.java) { DavStore(place, "wrong").check() }
        val d = DavStore(place, "secret")
        d.check()
        d.check()
        assertTrue(d.list(Section.FILMS).isEmpty())
        val b = Random(1).nextBytes(700_000)
        val seen = ArrayList<Int>()
        val one = d.put(Section.THINGS, "Kettle + toaster: 50% off #1 é.pdf", "application/pdf", b.size.toLong(), { seen += it }) { ByteArrayInputStream(b) }
        val two = d.put(Section.THINGS, "Kettle + toaster: 50% off #1 é.pdf", "application/pdf", -1, {}) { ByteArrayInputStream(b) }
        assertEquals(100, seen.last())
        assertEquals("Kettle + toaster_ 50_ off _1 é.pdf", one.name)
        assertEquals("Kettle + toaster_ 50_ off _1 é (2).pdf", two.name)
        assertEquals(setOf(one.name, two.name), d.list(Section.THINGS).map { it.name }.toSet())
        val f = File.createTempFile("dav", null)
        d.download(d.list(Section.THINGS).first { it.name == one.name }, f) {}
        assertArrayEquals(b, f.readBytes())
        d.bin(one)
        assertEquals(listOf(two.name), d.list(Section.THINGS).map { it.name })
        d.delete(two)
        assertTrue(d.list(Section.THINGS).isEmpty())
    }

    @Test
    fun whatIsInWhichBox() {
        val l = listOf(Box("a", "Christmas 1", "Loft", "Tree lights\nStar"), Box("b", "Camping", "Garage", "Tent, pegs"), Box("c", "Christmas 2", "Loft", "Baubles"))
        assertEquals(listOf("a"), Keeps.find(l, "lights loft").map { it.id })
        assertEquals(listOf("b"), Keeps.find(l, "TENT").map { it.id })
        assertEquals(3, Keeps.find(l, " ").size)
        assertTrue(Keeps.find(l, "tent loft").isEmpty())
    }

    @Test
    fun aPassportSaysWhenItRunsOut() {
        val today = LocalDate.of(2026, 12, 31)
        // The made-up passport in the international standard (ICAO 9303), its date moved on to one still to come.
        assertEquals(LocalDate.of(2032, 4, 15), Keeps.runsOut("P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F3204153ZE184226B<<<<<10", today))
        assertEquals("as the standard has it", LocalDate.of(2012, 4, 15), Keeps.runsOut("L898902C36UTO7408122F1204159ZE184226B<<<<<10", today))
        assertEquals("a wrong check number isn't believed", null, Keeps.runsOut("L898902C36UTO7408122F1204158ZE184226B<<<<<10", today))
        assertEquals(LocalDate.of(2031, 5, 3), Keeps.runsOut("3. 14.02.1970\n4a. 04.05.2021 4b. 03.05.2031", today))
        assertNull(Keeps.runsOut("Issued 04/05/2021", today))
    }

    @Test
    fun whatRunsOutIsSaidThreeTimesInGoodTime() {
        val today = LocalDate.of(2026, 12, 31)
        val r = Renewal("p", "Passport", today.plusDays(80).toEpochDay())
        assertEquals(listOf(80), Keeps.due(listOf(r), emptySet(), today).map { it.second })
        val said = setOf("p:90:" + r.day)
        assertTrue(Keeps.due(listOf(r), said, today).isEmpty())
        assertEquals(1, Keeps.due(listOf(r), said, today.plusDays(55)).size)
        assertTrue(Keeps.due(listOf(r), said, today.plusDays(100)).isEmpty())
        assertTrue(Keeps.due(listOf(r.copy(day = today.plusDays(200).toEpochDay())), emptySet(), today).isEmpty())
        assertEquals("in 2 months", Keeps.inWords(80))
        assertEquals("tomorrow", Keeps.inWords(1))
    }

    @Test
    fun somethingLentIsAskedAfterOnceAMonth() {
        val day = LocalDate.of(2026, 11, 20)
        val t = Thing("d", "Drill", lent = "Sam", lentDay = day.toEpochDay())
        assertTrue(Keeps.out(listOf(t), emptySet(), day.plusDays(20)).isEmpty())
        assertEquals(1, Keeps.out(listOf(t), emptySet(), LocalDate.of(2026, 12, 31)).single().second)
        assertTrue(Keeps.out(listOf(t), setOf(Keeps.lentMark(t, 1)), LocalDate.of(2026, 12, 31)).isEmpty())
        assertTrue(Keeps.out(listOf(t.copy(lent = "")), emptySet(), LocalDate.of(2026, 12, 31)).isEmpty())
    }

    @Test
    fun whatItAllCost() {
        assertEquals(104_550L, Keeps.pence("£1,045.50"))
        assertEquals(44_900L, Keeps.pence("449"))
        assertNull(Keeps.pence("a present"))
        val l = listOf(Thing("a", "Washer", price = "£449.00", serial = "X1"), Thing("b", "Telly", price = "£1,045.50"), Thing("c", "Vase"))
        assertEquals("£1,494.50", Keeps.total(l))
        assertEquals("*Telly  £1,045.50", Keeps.owned(l).first())
        assertTrue("Serial X1" in Keeps.owned(l))
    }

    @Test
    fun thePaperForSomeoneTrustedNamesPlacesAndNoPasswords() {
        val l = Keeps.trusted("Ring Kelly's", listOf("Google Drive, a@b.c" to listOf("Photos", "Documents")), 2, listOf(Thing("a", "Drill", lent = "Sam", price = "£20")), listOf(Box("x", "Camping", "Garage", "Tent")), listOf(Renewal("p", "Passport", 22_000)))
        assertEquals("Ring Kelly's", l.first())
        assertTrue("Google Drive, a@b.c: Photos, Documents" in l)
        assertTrue(l.any { it.startsWith("2 files are sealed") })
        assertTrue("Camping, Garage: Tent" in l)
        assertTrue("Drill, to Sam" in l)
    }

    @Test
    fun theSameFileKeptTwiceIsFound() {
        fun f(name: String, size: Long, place: String = "g", s: Section = Section.DOCUMENTS) = Store.Item(name + place, name, size, 0, "", place, s)
        val l = listOf(f("Tax.pdf", 10), f("Tax (2).pdf", 10), f("Tax.pdf", 10, "home"), f("Tax (3).pdf", 11), f("Big.mp4", 99), f("Copy of Big.mp4", 99), f("a", 5, s = Section.SEALED), f("a (2)", 5, s = Section.SEALED))
        assertEquals(listOf("Big.mp4", "Copy of Big.mp4", "Tax.pdf", "Tax (2).pdf"), Library.twice(l).map { it.name })
    }
}
