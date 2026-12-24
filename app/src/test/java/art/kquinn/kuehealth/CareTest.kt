// v2026.12.24
package art.kquinn.kuehealth

// Health numbers, addresses, countries, and older saved copies.

import com.google.gson.Gson
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CareTest {
    @Test
    fun healthNumbersAreChecked() {
        // The published example, spaced or not.
        assertEquals("9434765919", Care.number("943 476 5919"))
        assertEquals("9434765919", Care.number("943-476-5919"))
        assertEquals("943 476 5919", Care.spaced("9434765919"))
        // One digit wrong, two swapped, too short, letters, all the same.
        for (t in listOf("943 476 5918", "943 467 5919", "943 476 591", "943 476 591O", "0000000000", "")) assertNull(
            t,
            Care.number(t),
        )
    }

    @Test
    fun eachCountryFindsItsOwn() {
        assertEquals("England", Care.land("", "GB")!!.name)
        assertEquals("Scotland", Care.land("GB-SCT", "GB")!!.name)
        assertEquals("Ireland", Care.land("", "IE")!!.name)
        assertNull(Care.land("", "ZZ"))
        assertNull(Care.land(Care.NONE, "GB"))
        assertEquals("CHI number", Care.numberName(Care.land("GB-SCT", "GB")))
        assertNull(Care.numberName(Care.land("", "US")))
        assertEquals(Care.lands.size, Care.lands.map { it.code }.toSet().size)
        for (l in Care.lands) for (w in l.links.map { it.web } + l.cover.map { it.second }) {
            assertTrue(w, w.startsWith("https://"))
            assertEquals(w, Care.web(w))
        }
    }

    @Test
    fun addressesAndPhones() {
        assertEquals("https://bupa.co.uk", Care.web(" bupa.co.uk "))
        assertEquals("http://surgery.example/a?b=1", Care.web("http://surgery.example/a?b=1"))
        assertEquals("", Care.web(""))
        // Only ever a web page.
        for (t in
            listOf(
                "javascript:alert(1)",
                "intent://x#Intent;end",
                "file:///sdcard/a",
                "the surgery",
                "bupa",
            )) assertNull(t, Care.web(t))
        assertEquals("+44 (0)20 7946 0000", Care.phone("+44 (0)20 7946 0000"))
        assertNull(Care.phone("ask at desk"))
        assertEquals("", Care.phone(" "))
    }

    @Test
    fun anOlderCopyStillOpens() {
        val k = Mine.read("{\"born\":\"1970-03-04\",\"appointments\":[]}")!!
        assertTrue(k.care.isEmpty())
        assertEquals("", k.health)
        assertEquals("", k.land)
        val new = Kept(care = listOf(Carer("a", "GP", "The surgery")), health = "9434765919", land = "GB-WLS")
        assertEquals(new, Mine.read(Gson().toJson(new)))
    }

    @Test
    fun theSummaryOnlyCarriesTheNumberWhenAsked() {
        val k = Kept(health = "9434765919")
        val z = ZoneId.of("Europe/London")
        assertFalse("943" in Readings.doctor(k, null, z))
        assertTrue("NHS number: 943 476 5919" in Readings.doctor(k, null, z, number = "NHS number: 943 476 5919"))
    }
}
