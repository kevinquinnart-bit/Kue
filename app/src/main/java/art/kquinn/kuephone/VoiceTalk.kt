// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select

/**
 * The talk itself: what is asked, what is made of the answer, and what is done. Every question can be answered by
 * speaking or by a tap, and nothing is rung or sent without a yes.
 */
class VoiceTalk(private val phone: Doer) {
    /** The phone's side of it: speaking, listening, and doing what was agreed. */
    interface Doer {
        /** Says it aloud (nothing when speaking back is off) and comes back when it is said. */
        suspend fun say(words: String)

        /** What was heard, the likeliest first; empty when nothing was. [long]: a message, with pauses in it. */
        suspend fun hear(long: Boolean): List<String>

        suspend fun people(): List<VoiceWords.Who>

        /** Rings, and says how it went when it can't as asked; null when it is ringing. */
        suspend fun call(who: VoiceWords.Who, by: String?): String?

        fun dial(number: String)

        /** Sends, and what to say after. */
        suspend fun text(who: VoiceWords.Who, words: String, by: String?): String

        /** SOS: help was asked for, or ([services]) the emergency services by name. */
        fun sos(services: Boolean)

        fun messages(): List<Messages.Waiting>?

        fun answer(w: Messages.Waiting, words: String): Boolean

        /** Someone picked by hand after being misheard as [heard]: known by it from now on. */
        fun learn(heard: String, who: VoiceWords.Who)

        fun learned(heard: String): Long?
    }

    enum class Kind {
        NAME,
        YES_NO,
        WORDS,
        DONE,
    }

    private sealed class Reply {
        data class Heard(val words: List<String>) : Reply()

        data class Tapped(val yes: Boolean) : Reply()

        data class Picked(val who: VoiceWords.Who) : Reply()
    }

    /** What the screen shows. */
    var prompt by mutableStateOf("")
        private set

    var kind by mutableStateOf(Kind.NAME)
        private set

    var who by mutableStateOf<VoiceWords.Who?>(null)
        private set

    var others by mutableStateOf<List<VoiceWords.Who>>(emptyList())
        private set

    /** The message being read back, large. */
    var letter by mutableStateOf<String?>(null)
        private set

    /** What the Yes button does here. */
    var yesWord by mutableStateOf("Yes")
        private set

    var over by mutableStateOf(false)
        private set

    /** Something was rung or opened, so the screen can go. */
    var went by mutableStateOf(false)
        private set

    /** The message is being handed over, perhaps to another app. */
    var handing = false
        private set

    private var tap: CompletableDeferred<Reply>? = null

    fun yes() {
        tap?.complete(Reply.Tapped(true))
    }

    fun no() {
        tap?.complete(Reply.Tapped(false))
    }

    fun pick(w: VoiceWords.Who) {
        tap?.complete(Reply.Picked(w))
    }

    private suspend fun ask(words: String, k: Kind): Reply = coroutineScope {
        prompt = words
        kind = k
        val t = CompletableDeferred<Reply>()
        tap = t
        val heard = async {
            phone.say(words)
            Reply.Heard(phone.hear(k == Kind.WORDS))
        }
        select<Reply> {
            t.onAwait {
                heard.cancel()
                it
            }
            heard.onAwait { it }
        }
    }

    private suspend fun tell(words: String) {
        prompt = words
        kind = Kind.DONE
        phone.say(words)
    }

    private suspend fun end(words: String) {
        who = null
        others = emptyList()
        letter = null
        tell(words)
        over = true
    }

    /** It can't go on. */
    suspend fun fail(words: String) = end(words)

    /** Begins: with what was asked for already, or by asking. */
    suspend fun run(first: VoiceWords.Ask? = null) {
        val near = phone.people().firstOrNull { it.near } ?: phone.people().firstOrNull()
        var heard = emptyList<String>()
        var ask = first
        var quiet = 0
        while (ask == null) {
            val r =
                ask(
                    if (quiet == 0) "Who would you like to call?"
                    else "Say a name" + (near?.let { ", like " + it.name.substringBefore(' ') } ?: "") + ".",
                    Kind.NAME,
                )
            when (r) {
                is Reply.Tapped -> {
                    end("Stopped.")
                    return
                }
                is Reply.Picked -> {
                    call(r.who, null)
                    return
                }
                is Reply.Heard -> {
                    heard = r.words
                    val a = heard.firstOrNull()?.let { VoiceWords.parse(it) } ?: VoiceWords.Ask.Nothing
                    if (a != VoiceWords.Ask.Nothing && !(a is VoiceWords.Ask.Call && a.name.isEmpty())) ask = a
                    else if (++quiet >= 3) {
                        end("I didn't hear anyone. Tap the microphone to try again.")
                        return
                    }
                }
            }
        }
        go(ask, heard)
    }

    private suspend fun go(ask: VoiceWords.Ask, heard: List<String>) {
        when (ask) {
            is VoiceWords.Ask.Stop,
            is VoiceWords.Ask.Nothing -> end("Stopped.")
            is VoiceWords.Ask.Read -> read()
            is VoiceWords.Ask.Sos -> {
                went = true
                over = true
                phone.sos(ask.services)
            }
            is VoiceWords.Ask.Call -> {
                val number = VoiceWords.number(ask.name)
                if (number != null) {
                    if (yesNo("Call " + number.toList().joinToString(" ") + "?", "Call")) {
                        tell("Press the green button to call.")
                        phone.dial(number)
                        went = true
                        over = true
                    } else end("Stopped.")
                    return
                }
                // Every way it may have been heard, down to the name in each.
                val names =
                    (listOf(ask.name) +
                            heard.drop(1).mapNotNull { (VoiceWords.parse(it) as? VoiceWords.Ask.Call)?.name })
                        .filter { it.isNotEmpty() }
                val w = choose(names, "Call", "Who would you like to call?") ?: return
                call(w, ask.by)
            }
            is VoiceWords.Ask.Text -> {
                val names =
                    (listOf(ask.name) +
                            heard.drop(1).mapNotNull { (VoiceWords.parse(it) as? VoiceWords.Ask.Text)?.name })
                        .filter { it.isNotEmpty() }
                val w = choose(names, "Send a message to", "Who is the message for?") ?: return
                who = w
                val words =
                    write(ask.body, "What would you like to say to " + w.name.substringBefore(' ') + "?", w.name)
                        ?: return
                kind = Kind.DONE
                prompt = "Sending"
                handing = true
                val after = phone.text(w, words, ask.by)
                who = w
                tell(after)
                over = true
            }
        }
    }

    private suspend fun call(w: VoiceWords.Who, by: String?) {
        who = w
        others = emptyList()
        tell("Calling " + w.name + ".")
        val trouble = phone.call(w, by)
        if (trouble != null) end(trouble)
        else {
            went = true
            over = true
        }
    }

    private suspend fun yesNo(words: String, yes: String): Boolean {
        yesWord = yes
        repeat(2) { n ->
            when (val r = ask(if (n == 0) words else "$words Say yes or no.", Kind.YES_NO)) {
                is Reply.Tapped -> return r.yes
                is Reply.Heard ->
                    r.words
                        .firstNotNullOfOrNull { VoiceWords.yes(it) }
                        ?.let {
                            return it
                        }
                is Reply.Picked -> return false
            }
        }
        return false
    }

    /** The name in each way something was heard, with any yes, no or "call" before it left off. */
    private fun names(heard: List<String>): List<String> =
        heard
            .map { VoiceWords.plain(it).replace(Regex("^(?:(?:no|nope|yes|yeah|not him|not her)(?: |$))+"), "") }
            .filter { it.isNotEmpty() }
            .map { h ->
                when (val a = VoiceWords.parse(h)) {
                    is VoiceWords.Ask.Call -> a.name
                    is VoiceWords.Ask.Text -> a.name
                    else -> ""
                }
            }
            .filter { it.isNotEmpty() }

    /** Who is meant, agreed with a yes; null when it was given up (and that has been said). */
    private suspend fun choose(first: List<String>, does: String, again: String): VoiceWords.Who? {
        val people = phone.people()
        if (people.isEmpty()) {
            end("I can't see your contacts yet.")
            return null
        }
        var names = first
        var missed: String? = null
        repeat(4) { turn ->
            if (names.isEmpty()) {
                who = null
                others = emptyList()
                yesWord = "Yes"
                when (val r = ask(if (turn == 0) again else "Say the name again.", Kind.NAME)) {
                    is Reply.Tapped -> {
                        end("Stopped.")
                        return null
                    }
                    is Reply.Picked -> {
                        missed?.let { phone.learn(it, r.who) }
                        return r.who
                    }
                    is Reply.Heard -> {
                        if (r.words.firstOrNull()?.let { VoiceWords.parse(it) } == VoiceWords.Ask.Stop) {
                            end("Stopped.")
                            return null
                        }
                        names = names(r.words)
                    }
                }
                if (names.isEmpty()) return@repeat
            }
            val known = phone.learned(VoiceWords.plain(names.first()))?.let { id -> people.firstOrNull { it.id == id } }
            val found = (listOfNotNull(known) + VoiceWords.match(people, names)).distinctBy { it.id }
            if (found.isEmpty()) {
                missed = VoiceWords.plain(names.first())
                val heard = names.first()
                names = emptyList()
                prompt = "I don't know $heard."
                phone.say("I don't know $heard.")
                return@repeat
            }
            missed = VoiceWords.plain(names.first())
            names = emptyList()
            for ((i, w) in found.withIndex()) {
                who = w
                others = found.filter { it.id != w.id }
                yesWord = "Yes"
                var q = does + " " + w.name + "?"
                var turns = 0
                while (true) {
                    val r = ask(q, Kind.YES_NO)
                    if (r is Reply.Picked) {
                        phone.learn(missed, r.who)
                        who = r.who
                        others = emptyList()
                        return r.who
                    }
                    if (r is Reply.Tapped && r.yes) {
                        others = emptyList()
                        return w
                    }
                    if (r is Reply.Tapped) break
                    val words = (r as Reply.Heard).words
                    val yes = words.firstNotNullOfOrNull { VoiceWords.yes(it) }
                    if (yes == true) {
                        others = emptyList()
                        return w
                    }
                    if (yes == false) {
                        if (words.any { VoiceWords.parse(it) == VoiceWords.Ask.Stop }) {
                            end("Stopped.")
                            return null
                        }
                        // "No, Mary Jones"
                        val rest = names(words)
                        val other =
                            if (rest.isEmpty()) emptyList() else VoiceWords.match(people, rest).filter { it.id != w.id }
                        if (other.isNotEmpty()) names = rest
                        break
                    }
                    // A name again rather than yes or no.
                    if (words.isNotEmpty()) {
                        val rest = names(words)
                        val said = VoiceWords.match(people, rest)
                        if (said.firstOrNull()?.id == w.id) {
                            others = emptyList()
                            return w
                        }
                        if (said.isNotEmpty()) {
                            names = rest
                            break
                        }
                    }
                    if (++turns >= 2) {
                        end("Stopped. Nobody was called.")
                        return null
                    }
                    q = does + " " + w.name + "? Say yes or no."
                }
                if (names.isNotEmpty() || i == found.lastIndex) break
            }
        }
        end("I couldn't work out who. Tap the microphone to try again.")
        return null
    }

    /** The words of a message, read back and agreed; null when it was given up (and that has been said). */
    private suspend fun write(start: String?, asking: String, to: String): String? {
        var words = start
        repeat(4) {
            if (words == null) {
                letter = null
                val r = ask(asking, Kind.WORDS)
                if (r is Reply.Tapped) {
                    end("Stopped. Nothing was sent.")
                    return null
                }
                val h = (r as? Reply.Heard)?.words?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@repeat
                if (VoiceWords.parse(h) == VoiceWords.Ask.Stop) {
                    end("Stopped. Nothing was sent.")
                    return null
                }
                words = VoiceWords.tidy(h)
            }
            letter = words
            if (
                yesNo(
                    "To $to: " + words + (if (words.last().isLetterOrDigit()) "." else "") + " Shall I send it?",
                    "Send",
                )
            )
                return words
            words = null
        }
        end("Stopped. Nothing was sent.")
        return null
    }

    private suspend fun read() {
        val list = phone.messages()
        if (list == null) {
            end("I can't see your messages yet. Allow notification access.")
            return
        }
        if (list.isEmpty()) {
            end("No new messages.")
            return
        }
        tell(if (list.size == 1) "One new message." else list.size.toString() + " new messages.")
        for (w in list) {
            who = VoiceWords.Who(0, w.from)
            letter = w.lines.joinToString("\n") { (if (w.group != null) it.first + ": " else "") + it.second }
            tell(Messages.spoken(w))
            if (w.answer == null) continue
            if (yesNo("Answer " + (w.group ?: w.from.substringBefore(' ')) + "?", "Answer")) {
                val words = write(null, "What would you like to say?", w.group ?: w.from) ?: return
                tell(if (phone.answer(w, words)) "Sent." else "That didn't send.")
            }
        }
        end("That's all your messages.")
    }
}
