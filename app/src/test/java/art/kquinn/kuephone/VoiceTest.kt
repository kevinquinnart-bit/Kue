// v2026.12.26
package art.kquinn.kuephone

import art.kquinn.kuephone.VoiceWords.Ask
import art.kquinn.kuephone.VoiceWords.Who
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is said to KuePhone, and the talk that follows. */
class VoiceTest {
    private val people =
        listOf(
            Who(1, "Sinead Byrne", true),
            Who(2, "Mary Jones"),
            Who(3, "Mary Smith", true),
            Who(4, "Martin Byrne", true),
            Who(5, "Dr O'Brien"),
            Who(6, "Siobhán Kelly"),
            Who(7, "Alan"),
            Who(8, "Allan Walsh"),
            Who(9, "Mum"),
            Who(10, "Plumber Dave"),
            Who(11, "Barclays Bank"),
            Who(12, "Maryanne Doyle"),
        )

    private fun who(vararg heard: String) = VoiceWords.match(people, heard.toList()).map { it.id }

    @Test
    fun whatIsAsked() {
        assertEquals(Ask.Call("mary smith"), VoiceWords.parse("Call Mary Smith"))
        assertEquals(Ask.Call("martin"), VoiceWords.parse("Can you ring Martin please"))
        assertEquals(Ask.Call("martin"), VoiceWords.parse("Give Martin a ring"))
        assertEquals(Ask.Call("dr obrien"), VoiceWords.parse("I'd like to speak to Dr O'Brien"))
        assertEquals(Ask.Call("alan", VoiceWords.WHATSAPP), VoiceWords.parse("Ring Alan on WhatsApp"))
        assertEquals(Ask.Call("alan", VoiceWords.WHATSAPP), VoiceWords.parse("WhatsApp call Alan"))
        assertEquals(Ask.Call("sinead", clear = false), VoiceWords.parse("Sinead"))
        assertEquals(Ask.Text("martin"), VoiceWords.parse("Send a text to Martin"))
        assertEquals(Ask.Text("martin"), VoiceWords.parse("text Martin"))
        assertEquals(Ask.Text("martin", VoiceWords.WHATSAPP), VoiceWords.parse("Send a WhatsApp message to Martin"))
        assertEquals(
            Ask.Text("martin", null, "I'll be late, OK?"),
            VoiceWords.parse("Text Martin saying I'll be late, OK?"),
        )
        assertEquals(Ask.Text("mary", null, "Dinner is at 6"), VoiceWords.parse("Tell Mary that dinner is at 6"))
        for (s in
            listOf(
                "Read my messages",
                "Read me my new messages",
                "Any messages?",
                "Do I have any new messages",
                "Read messages",
                "read out my texts",
            )) assertEquals(s, Ask.Read, VoiceWords.parse(s))
        for (s in listOf("Stop", "cancel", "Never mind")) assertEquals(Ask.Stop, VoiceWords.parse(s))
        assertEquals(Ask.Nothing, VoiceWords.parse("  "))
        // Said, or heard, a little differently.
        for (s in
            listOf(
                "Message John",
                "message to John",
                "massage John",
                "messages John",
                "Send John a message",
            )) assertEquals(s, Ask.Text("john"), VoiceWords.parse(s))
        assertEquals(Ask.Text("john", VoiceWords.WHATSAPP), VoiceWords.parse("Send John a WhatsApp"))
        assertEquals(Ask.Text(""), VoiceWords.parse("message"))
        assertEquals(Ask.Call(""), VoiceWords.parse("call"))
        assertEquals(Ask.Text("john"), VoiceWords.best(listOf("massive John", "message John")))
        assertEquals(Ask.Call("john", clear = false), VoiceWords.best(listOf("John", "Joan")))
        assertEquals("John, Mary and 2 others", VoiceWords.list(listOf("John", "Mary", "Alan", "Mum")))
        assertEquals("John and Mary", VoiceWords.list(listOf("John", "Mary")))
        assertEquals("999000", VoiceWords.number((VoiceWords.parse("Call 999 000") as Ask.Call).name))
        for (s in
            listOf(
                "Call 999",
                "ring 9 9 9",
                "Call an ambulance",
                "police",
                "get me the police",
                "I need an ambulance please",
            )) assertEquals(s, Ask.Sos(true), VoiceWords.parse(s))
        for (s in listOf("Help", "help me", "S O S", "I've fallen", "I need help")) assertEquals(
            s,
            Ask.Sos(false),
            VoiceWords.parse(s),
        )
        assertEquals(Ask.Call("police constable jones", clear = false), VoiceWords.parse("Police Constable Jones"))
    }

    @Test
    fun yesAndNo() {
        for (s in listOf("Yes", "yeah", "Yes please", "OK", "aye", "that's right", "go on")) assertEquals(
            s,
            true,
            VoiceWords.yes(s),
        )
        for (s in listOf("No", "nope", "no that's wrong", "not her", "don't", "no no", "yes no stop")) assertEquals(
            s,
            false,
            VoiceWords.yes(s),
        )
        for (s in listOf("", "Mary", "what was that", "call Mary")) assertNull(s, VoiceWords.yes(s))
    }

    @Test
    fun whoIsMeant() {
        assertEquals(1L, who("Sinead").first())
        assertEquals(1L, who("Sinaid").first())
        assertEquals(1L, who("shade", "Sinéad").first())
        assertEquals(4L, who("Martin").first())
        assertEquals(6L, who("Siobhan").first())
        assertEquals(5L, who("doctor O'Brien").first())
        // Two Marys: the one on quick dial first, the other next.
        assertEquals(listOf(3L, 2L), who("Mary").take(2))
        assertEquals(2L, who("Mary Jones").first())
        assertEquals(3L, who("Mary Smith").first())
        assertEquals(12L, who("Mary Anne").first())
        assertEquals(setOf(7L, 8L), who("Alan").toSet())
        assertEquals(9L, who("Mammy").first())
        assertEquals(9L, who("my mum").first())
        assertEquals(10L, who("the plumber").first())
        assertEquals(emptyList<Long>(), who("Beatrice"))
        assertEquals(emptyList<Long>(), who("washing machine"))
    }

    @Test
    fun numbersAndLinks() {
        assertEquals("447700900123", VoiceWords.world("07700 900123"))
        assertEquals("353871234567", VoiceWords.world("+353 87 123 4567"))
        assertNull(VoiceWords.world("900123"))
        assertEquals("See a link now", VoiceWords.aloud("See https://x.y/z?q=1  now"))
    }

    /** A phone that says and hears what it is told to. */
    private inner class Fake(vararg heard: String) : VoiceTalk.Doer {
        val hears = ArrayDeque(heard.toList())
        val said = ArrayList<String>()
        val did = ArrayList<String>()
        val known = HashMap<String, Long>()
        var waiting: List<Messages.Waiting>? = emptyList()
        var new: List<Messages.Waiting> = emptyList()
        val read = ArrayList<String>()

        override suspend fun say(words: String) {
            said += words
        }

        override suspend fun hear(long: Boolean): List<String> =
            hears.removeFirstOrNull()?.takeIf { it.isNotEmpty() }?.split('|') ?: emptyList()

        override suspend fun people() = this@VoiceTest.people

        override suspend fun call(who: Who, by: String?): String? {
            did += "call ${who.name}" + (by?.let { " by $it" } ?: "")
            return null
        }

        override fun dial(number: String) {
            did += "dial $number"
        }

        override suspend fun text(who: Who, words: String, by: String?): VoiceTalk.Sent {
            did += "text ${who.name}: $words" + (by?.let { " by $it" } ?: "")
            return VoiceTalk.Sent("Sent.", true)
        }

        override fun sos(services: Boolean) {
            did += "sos" + if (services) " services" else ""
        }

        override fun messages() = waiting

        override fun unheard() = new

        override fun wasHeard(list: List<Messages.Waiting>) {
            read += list.map { it.key }
        }

        override fun answer(w: Messages.Waiting, words: String): Boolean {
            did += "answer ${w.from}: $words"
            return true
        }

        override fun learn(heard: String, who: Who) {
            known[heard] = who.id
        }

        override fun learned(heard: String) = known[heard]

        fun talk(first: Ask? = null): VoiceTalk =
            VoiceTalk(this).also { t ->
                runBlocking { t.run(first) }
                assertTrue(t.over)
            }
    }

    @Test
    fun ringsWhoIsAskedFor() {
        val f = Fake("call Sinead", "yes")
        val t = f.talk()
        assertEquals(
            listOf("Who would you like to call or message?", "Call Sinead Byrne?", "Calling Sinead Byrne."),
            f.said,
        )
        assertEquals(listOf("call Sinead Byrne"), f.did)
        assertTrue(t.went)
        // The wrong Mary, then the right one; and no by name.
        assertEquals(listOf("call Mary Jones"), Fake("call Mary", "no", "yes").also { it.talk() }.did)
        assertEquals(listOf("call Martin Byrne"), Fake("call Mary", "no, Martin", "yes").also { it.talk() }.did)
        assertEquals(listOf("call Alan by com.whatsapp"), Fake("ring Alan on WhatsApp", "yes").also { it.talk() }.did)
        assertEquals(listOf("dial 02079460000"), Fake("call 020 7946 0000", "yes").also { it.talk() }.did)
        assertEquals(listOf("sos services"), Fake("call 999").also { it.talk() }.did)
        assertEquals(listOf("sos"), Fake("help").also { it.talk() }.did)
        // "Call Mary" while the person is asked about is not a yes.
        assertEquals(listOf("call Mary Smith"), Fake("call Martin", "call Mary", "yes").also { it.talk() }.did)
        assertEquals(listOf("call Martin Byrne"), Fake("call Martin", "yes Martin").also { it.talk() }.did)
        assertEquals(
            Ask.Text("mary", null, "I am on the phone"),
            VoiceWords.parse("text Mary saying I am on the phone"),
        )
        // The second way it was heard is the one that is a name.
        assertEquals(listOf("call Sinead Byrne"), Fake("shade|Sinead", "call").also { it.talk() }.did)
    }

    /** A name and nothing else: whether to call or to message is asked, never taken for granted. */
    @Test
    fun aNameAloneIsAskedWhich() {
        val f = Fake("Martin", "message", "I am home now", "yes")
        assertTrue(f.talk().went)
        assertEquals(
            listOf(
                "Who would you like to call or message?",
                "Call or message Martin Byrne?",
                "Say your message to Martin.",
                "Your message is: I am home now. Would you like to send this message to Martin Byrne?",
                "Sent.",
            ),
            f.said,
        )
        assertEquals(listOf("text Martin Byrne: I am home now"), f.did)
        for (s in
            listOf("call", "Call him", "ring", "phone call", "yes, call", "Call Martin", "a call please")) assertEquals(
            s,
            listOf("call Martin Byrne"),
            Fake("Martin", s).also { it.talk() }.did,
        )
        for (s in
            listOf(
                "message",
                "Message him",
                "messages",
                "text",
                "send a message",
                "a text",
                "Yes, message Martin",
            )) assertEquals(
            s,
            listOf("text Martin Byrne: Hello"),
            Fake("Martin", s, "hello", "yes").also { it.talk() }.did,
        )
        assertEquals(
            listOf("text Martin Byrne: Hello by com.whatsapp"),
            Fake("Martin", "WhatsApp", "hello", "yes").also { it.talk() }.did,
        )
        // Only a yes says neither: asked once more.
        val y = Fake("Martin", "yes", "message", "hello", "yes").also { it.talk() }
        assertEquals("Say call, or say message.", y.said[2])
        assertEquals(listOf("text Martin Byrne: Hello"), y.did)
        assertNull(VoiceWords.which("call or message"))
        assertNull(VoiceWords.which("Martin"))
        // The other Mary, and someone else altogether.
        assertEquals(listOf("call Mary Jones"), Fake("Mary", "no", "call").also { it.talk() }.did)
        assertEquals(
            listOf("text Mary Smith: Hello"),
            Fake("Martin", "message Mary", "yes", "hello", "yes").also { it.talk() }.did,
        )
        assertEquals(listOf("call Alan"), Fake("Martin", "no, Alan", "call").also { it.talk() }.did)
    }

    @Test
    fun nothingWithoutAYes() {
        for (f in
            listOf(
                Fake("Martin", "no", "stop"),
                Fake("Martin", "", ""),
                Fake("Martin", "what", "eh"),
                Fake("Martin", "yes", "yes"),
                Fake("", "", ""),
                Fake("stop"),
                Fake("Beatrice", "", "", ""),
                Fake("text Martin", "yes", "I am home", "no", "stop"),
                Fake("text Martin", "yes", "I am home", "", ""),
                Fake("text Martin", "no", "cancel"),
                Fake("no"),
            )) {
            f.talk()
            assertEquals(f.said.toString(), emptyList<String>(), f.did)
        }
    }

    /** Stopped or told no, the screen goes there and then with nothing more said. */
    @Test
    fun clearsWhenStoppedOrToldNo() {
        for ((f, last) in
            listOf(
                Fake("stop") to "Who would you like to call or message?",
                Fake("no") to "Who would you like to call or message?",
                Fake("call Martin", "no") to "Call Martin Byrne?",
                Fake("call Martin", "stop") to "Call Martin Byrne?",
                Fake("Martin", "no") to "Call or message Martin Byrne?",
                Fake("Martin", "stop") to "Call or message Martin Byrne?",
                Fake("message Martin", "no") to "Would you like to message Martin Byrne?",
                Fake("message Martin", "yes", "stop") to "Say your message to Martin.",
                Fake("message Martin", "yes", "I am home", "no") to
                    "Your message is: I am home. Would you like to send this message to Martin Byrne?",
            )) {
            val t = f.talk()
            assertTrue(f.said.toString(), t.cleared)
            assertEquals(last, f.said.last())
            assertEquals(emptyList<String>(), f.did)
        }
        // Nothing heard at all: that is said, and then it goes.
        val t = Fake("", "", "").talk()
        assertTrue(t.went && !t.cleared)
        assertTrue(Fake("Martin", "call").talk().let { it.went && !it.cleared })
    }

    @Test
    fun writesAndSends() {
        val f = Fake("message Martin", "yes", "I am home now", "yes")
        val t = f.talk()
        assertEquals(
            listOf(
                "Who would you like to call or message?",
                "Would you like to message Martin Byrne?",
                "Say your message to Martin.",
                "Your message is: I am home now. Would you like to send this message to Martin Byrne?",
                "Sent.",
            ),
            f.said,
        )
        assertEquals(listOf("text Martin Byrne: I am home now"), f.did)
        assertTrue(t.went)
        // Only the one word, and then who.
        assertEquals(
            listOf("text Martin Byrne: Hello"),
            Fake("message", "Martin", "yes", "hello", "yes").also { it.talk() }.did,
        )
        assertEquals(listOf("call Martin Byrne"), Fake("call", "Martin", "yes").also { it.talk() }.did)
        // The words said again when they came out wrong.
        assertEquals(
            listOf("text Martin Byrne: Ring me"),
            Fake("text Martin", "yes", "wring tea", "change it", "ring me", "send it").also { it.talk() }.did,
        )
        assertEquals(
            listOf("text Martin Byrne: I'll be late"),
            Fake("yes", "yes").also { it.talk(VoiceWords.parse("Text Martin saying I'll be late")) }.did,
        )
    }

    private fun from(name: String, key: String, vararg said: String) =
        Messages.Waiting(key, "com.whatsapp", name, null, said.map { name to it }, 1, null)

    /** What has come in is offered first when Voice is tapped: who it is from, then read if it is wanted. */
    @Test
    fun offersWhatHasComeIn() {
        val f = Fake("yes").apply { new = listOf(from("Martin Byrne", "m", "Are you in?")) }
        val t = f.talk()
        assertEquals(
            listOf(
                "You have a new message from Martin Byrne. Shall I read it?",
                "Martin Byrne says: Are you in?",
                "That's all your messages.",
            ),
            f.said,
        )
        assertEquals(listOf("m"), f.read)
        assertTrue(t.went)
        val two = listOf(from("Martin Byrne", "m", "Hi", "Are you in?"), from("Mum", "u", "Ring me"))
        val no = Fake("no").apply { new = two }
        assertTrue(no.talk().cleared)
        assertEquals(listOf("You have 3 new messages from Martin Byrne and Mum. Shall I read them?"), no.said)
        // Not offered again.
        assertEquals(listOf("m", "u"), no.read)
        // Something else asked for instead: they are still there to offer.
        val call = Fake("call Mary Smith", "yes").apply { new = two }
        call.talk()
        assertEquals(listOf("call Mary Smith"), call.did)
        assertEquals(emptyList<String>(), call.read)
    }

    @Test
    fun readsAndAnswers() {
        val f = Fake("yes", "I am well", "yes")
        f.waiting =
            listOf(
                Messages.Waiting(
                    "k",
                    "com.whatsapp",
                    "Sinead Byrne",
                    null,
                    listOf("Sinead Byrne" to "How are you", "Sinead Byrne" to "See https://a.b/c"),
                    1,
                    null,
                ),
                Messages.Waiting("g", "com.whatsapp", "Alan", "Family", listOf("Alan" to "Dinner?"), 2, null),
            )
        f.talk(Ask.Read)
        assertEquals(
            listOf(
                "2 new messages.",
                "Sinead Byrne says: How are you. See a link.",
                "In Family. Alan says: Dinner?",
                "That's all your messages.",
            ),
            f.said,
        )
        assertEquals(listOf("No new messages."), Fake().also { it.talk(Ask.Read) }.said)
        assertEquals(
            listOf("I can't see your messages yet. Allow notification access."),
            Fake()
                .also {
                    it.waiting = null
                    it.talk(Ask.Read)
                }
                .said,
        )
    }
}
