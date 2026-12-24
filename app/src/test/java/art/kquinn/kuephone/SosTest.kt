// v2026.12.24
package art.kquinn.kuephone

import art.kquinn.kuephone.SosTalk.Said
import art.kquinn.kuephone.VoiceWords.Who
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SOS: who is rung, when, and what is said. Nothing here rings or texts anyone. */
class SosTest {
    private class Fake(
        vararg heard: String,
        val who: List<Who> = listOf(Who(1, "Martin Byrne"), Who(2, "Sinead Byrne")),
        override val anyway: Boolean = true,
        val rings: Boolean = true,
    ) : SosTalk.Doer {
        val hears = ArrayDeque(heard.toList())
        val said = ArrayList<String>()
        val did = ArrayList<String>()
        private var told = false

        override suspend fun say(words: String) {
            said += words
        }

        override suspend fun hear(): List<String> =
            hears.removeFirstOrNull()?.takeIf { it.isNotEmpty() }?.split('|') ?: emptyList()

        override suspend fun people() = who

        override suspend fun call(who: Who): Boolean {
            did += "call " + who.name
            return rings
        }

        override suspend fun tellAll(): String? {
            if (told) return null
            told = true
            did += "text"
            return "I am texting where you are."
        }

        override fun dial(number: String) {
            did += "dial $number"
        }

        override val emergency = "999"

        fun go(services: Boolean = false) = apply {
            val t = SosTalk(this)
            runBlocking { t.run(services) }
            assertTrue(t.over)
        }
    }

    @Test
    fun whatIsHeard() {
        for (h in
            listOf(
                "999",
                "9 9 9",
                "nine nine nine",
                "ambulance",
                "get the police",
                "I need an ambulance",
            )) assertEquals(h, Said.EMERGENCY, SosTalk.said(listOf(h)))
        assertEquals(Said.YES, SosTalk.said(listOf("yes please")))
        assertEquals(Said.NO, SosTalk.said(listOf("no")))
        assertEquals(Said.STOP, SosTalk.said(listOf("stop")))
        assertEquals(Said.STOP, SosTalk.said(listOf("cancel that")))
        assertEquals(Said.NOTHING, SosTalk.said(emptyList()))
        assertEquals(Said.OTHER, SosTalk.said(listOf("oh dear")))
    }

    @Test
    fun ringsTheFirstThenTheNext() {
        val f = Fake("yes", "yes").go()
        assertEquals(listOf("text", "call Martin Byrne"), f.did)
        assertEquals(
            listOf(
                "S O S. Shall I call Martin?",
                "Calling Martin. I am texting where you are.",
                "Did you get through to Martin?",
                "Good.",
            ),
            f.said,
        )
        // Not got through to: the next, and one text only.
        assertEquals(listOf("text", "call Martin Byrne", "call Sinead Byrne"), Fake("yes", "no", "yes", "yes").go().did)
        assertEquals(listOf("text", "call Sinead Byrne"), Fake("no", "yes", "yes").go().did)
        // Nobody could be rung: on to the emergency services, agreed to.
        assertEquals(
            listOf("text", "call Martin Byrne", "call Sinead Byrne", "dial 999"),
            Fake("yes", "yes", "yes", rings = false).go().did,
        )
    }

    @Test
    fun saidNothingTo() {
        val f = Fake().go()
        assertEquals("call Martin Byrne", f.did[1])
        assertTrue(f.said[1].contains("If I hear nothing, I will call Martin."))
        // Only the first is rung without a yes, and an emergency number is never made ready by silence when there is
        // someone.
        assertEquals(listOf("text", "call Martin Byrne"), f.did)
        assertEquals(emptyList<String>(), Fake(anyway = false).go().did)
        assertEquals(listOf("dial 999", "text"), Fake(who = emptyList()).go().did)
    }

    @Test
    fun emergencyServices() {
        assertEquals(listOf("dial 999", "text"), Fake("ambulance", "yes").go().did)
        assertEquals(listOf("dial 999", "text"), Fake("yes").go(services = true).did)
        assertEquals("Press the green button to call 9 9 9.", Fake("ambulance", "yes").go().said.last())
        // Thought better of: back to the people.
        assertEquals(listOf("text", "call Sinead Byrne"), Fake("police", "no", "yes", "yes").go().did)
        assertEquals(emptyList<String>(), Fake("stop").go().did)
        assertEquals(emptyList<String>(), Fake("no", "no", "no").go().did)
    }

    @Test
    fun whereThePhoneIs() {
        assertEquals(
            listOf("999", "999", "112", "911", "000", "111", "112", "112"),
            listOf("gb", "IE", "fr", "us", "au", "nz", "", "es").map { SosTalk.number(it) },
        )
        assertEquals(
            "SOS. I need help. This was sent from my phone. I am near 1 High Road, London. Map: https://m/x (within 12 metres)",
            SosTalk.message("1 High Road, London", "https://m/x", 12),
        )
        assertEquals(
            "SOS. I need help. This was sent from my phone. My phone could not find where I am.",
            SosTalk.message(null, null, null),
        )
    }

    @Test
    fun numbersForASim() {
        assertEquals("+447700900123", Sim.number(" +44 7700 900-123"))
        assertEquals("07700900123", Sim.number("07700 900 123"))
        assertEquals("*100#", Sim.number("*100#"))
        assertEquals(null, Sim.number(" - "))
        assertEquals("12", Sim.number("1+2"))
    }
}
