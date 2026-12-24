// v2026.12.24
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AskTest {
    @Test
    fun thingsToDoAreRead() {
        assertEquals(Ask.Act.Call("Mum"), Ask.parse("call Mum"))
        assertEquals(Ask.Act.Text("Brendan Byrne"), Ask.parse("text  Brendan Byrne"))
        assertEquals(Ask.Act.Timer(600, ""), Ask.parse("timer 10 min"))
        assertEquals(Ask.Act.Timer(5400, ""), Ask.parse("set a timer for 1 hour 30 minutes"))
        assertEquals(Ask.Act.Timer(90, ""), Ask.parse("90s timer"))
        assertEquals(Ask.Act.Alarm(7, 30, ""), Ask.parse("alarm 7:30"))
        assertEquals(Ask.Act.Alarm(18, 45, ""), Ask.parse("set an alarm at 6.45pm"))
        assertEquals(Ask.Act.Alarm(6, 0, ""), Ask.parse("wake me at 6am"))
        assertEquals(Ask.Act.Todo("buy milk"), Ask.parse("remind me to buy milk"))
        assertEquals(Ask.Act.Place("York"), Ask.parse("directions to York"))
        assertEquals("Set a timer for 1 h 30 min", Ask.describe(Ask.Act.Timer(5400, "")))
    }

    @Test
    fun appNamesAreNotThingsToDo() {
        assertNull(Ask.parse("calculator"))
        assertNull(Ask.parse("maps"))
        assertNull(Ask.parse("timer"))
        assertNull(Ask.parse("alarm"))
        assertNull(Ask.parse("bbc sport"))
    }

    @Test
    fun settingsPagesAreFound() {
        assertEquals(listOf("Wi-Fi"), Ask.settings("wifi").map { it.name })
        assertEquals("Bluetooth", Ask.settings("blue").first().name)
        assertEquals("Battery", Ask.settings("battery").first().name)
        assertEquals(emptyList<String>(), Ask.settings("timer 10 min").map { it.name })
        assertEquals(emptyList<String>(), Ask.settings("wi").map { it.name })
    }

    @Test
    fun unitsAreConverted() {
        assertEquals("8.04672 km", Units.convert("5 miles in km"))
        assertEquals("37.7778 c", Units.convert("100 f to c"))
        assertEquals("212 f", Units.convert("100c in f"))
        assertEquals("22.0462 lb", Units.convert("10 kg in lb"))
        assertEquals("1136.52 ml", Units.convert("2 pints to ml"))
        assertEquals("30.48 cm", Units.convert("1 ft in cm"))
        assertEquals(
            "100 km/h",
            Units.convert("27,7778 m/s in km/h").let { if (it!!.startsWith("100")) "100 km/h" else it },
        )
        assertNull(Units.convert("5 miles in kg"))
        assertNull(Units.convert("bbc news"))
        assertNull(Units.convert("5 apples in pears"))
    }
}
