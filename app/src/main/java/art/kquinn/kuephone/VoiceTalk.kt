// v2026.12.26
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
        suspend fun text(who: VoiceWords.Who, words: String, by: String?): Sent

        /** SOS: help was asked for, or ([services]) the emergency services by name. */
        fun sos(services: Boolean)

        /** All that are waiting, or null when it may not see them. */
        fun messages(): List<Messages.Waiting>?

        /** Those not offered or read out yet, each with only what is new in it. */
        fun unheard(): List<Messages.Waiting>

        /** Read out, or offered and not wanted: not offered again. */
        fun wasHeard(list: List<Messages.Waiting>)

        fun answer(w: Messages.Waiting, words: String): Boolean

        /** Someone picked by hand after being misheard as [heard]: known by it from now on. */
        fun learn(heard: String, who: VoiceWords.Who)

        fun learned(heard: String): Long?
    }

    /** How a message went: what to say, and whether it did. */
    data class Sent(val say: String, val ok: Boolean)

    enum class Kind {
        NAME,
        YES_NO,

        /** To ring them or to send them a message. */
        WHICH,
        WORDS,
        DONE,
    }

    private sealed class Reply {
        data class Heard(val words: List<String>) : Reply()

        data class Tapped(val yes: Boolean) : Reply()

        data class Way(val text: Boolean) : Reply()

        data object Again : Reply()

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

    /** All is done, so the screen can go in a moment. */
    var went by mutableStateOf(false)
        private set

    /** Stopped, or told no: the screen goes there and then. */
    var cleared by mutableStateOf(false)
        private set

    /** It ended because it may not see the phone's messages. */
    var unseen by mutableStateOf(false)
        private set

    /** The words of the message can be said again. */
    var retry by mutableStateOf(false)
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

    /** To send them a message ([text]), or to ring them. */
    fun way(text: Boolean) {
        tap?.complete(Reply.Way(text))
    }

    /** The words of the message are to be said again. */
    fun again() {
        tap?.complete(Reply.Again)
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

    /** Stopped, or told no: nothing more is said. */
    private fun leave() {
        kind = Kind.DONE
        cleared = true
        over = true
    }

    /** Done: said, and then it goes. */
    private suspend fun done(words: String) {
        end(words)
        went = true
    }

    /** It can't go on. */
    suspend fun fail(words: String) = end(words)

    /** Begins: with what was asked for already, by offering what has come in, or by asking. */
    suspend fun run(first: VoiceWords.Ask? = null) {
        var heard = emptyList<String>()
        var ask = first
        val new = if (first == null) phone.unheard() else emptyList()
        if (new.isNotEmpty()) {
            val r = offer(new) ?: return
            heard = r.first
            ask = r.second
            if (ask == VoiceWords.Ask.Read) {
                read(new)
                return
            }
        }
        val near = if (ask != null) null else phone.people().let { p -> p.firstOrNull { it.near } ?: p.firstOrNull() }
        var quiet = 0
        while (ask == null) {
            val r =
                ask(
                    if (quiet == 0) "Who would you like to call or message?"
                    else {
                        val name = near?.name?.substringBefore(' ') ?: "Mary"
                        "Say call or message, and a name, like call $name."
                    },
                    Kind.NAME,
                )
            when (r) {
                is Reply.Tapped,
                is Reply.Way,
                is Reply.Again,
                is Reply.Picked -> {
                    leave()
                    return
                }
                is Reply.Heard -> {
                    heard = r.words
                    if (heard.firstOrNull()?.let { VoiceWords.no(it) } == true) {
                        leave()
                        return
                    }
                    val a = VoiceWords.best(heard)
                    if (a != VoiceWords.Ask.Nothing) ask = a
                    else if (++quiet >= 3) {
                        done("I didn't hear anyone, so I've stopped.")
                        return
                    }
                }
            }
        }
        go(ask, heard)
    }

    /** The contact of that name, for their photo, or only the name. */
    private suspend fun person(name: String): VoiceWords.Who {
        val plain = VoiceWords.plain(name)
        return phone.people().firstOrNull { VoiceWords.plain(it.name) == plain } ?: VoiceWords.Who(0, name)
    }

    /**
     * Says who [new] messages are from and offers to read them. What is to be done and how that was heard: to read
     * them, or something else asked for instead; null when it is done with.
     */
    private suspend fun offer(new: List<Messages.Waiting>): Pair<List<String>, VoiceWords.Ask>? {
        val from = new.map { it.group ?: it.from }.distinct()
        val n = new.sumOf { it.lines.size }
        who = if (from.size == 1) person(from[0]) else null
        yesWord = "Read"
        val q =
            (if (n == 1) "You have a new message from " else "You have $n new messages from ") +
                VoiceWords.list(from) +
                (if (n == 1) ". Shall I read it?" else ". Shall I read them?")
        repeat(2) { turn ->
            when (
                val r =
                    ask(
                        if (turn == 0) q else (if (n == 1) "Shall I read it?" else "Shall I read them?") + SAY,
                        Kind.YES_NO,
                    )
            ) {
                is Reply.Tapped -> {
                    if (r.yes) return emptyList<String>() to VoiceWords.Ask.Read
                    phone.wasHeard(new)
                    leave()
                    return null
                }
                is Reply.Heard -> {
                    val yes = r.words.firstNotNullOfOrNull { VoiceWords.yes(it) }
                    if (yes == true) return r.words to VoiceWords.Ask.Read
                    val a = VoiceWords.best(r.words)
                    if (a == VoiceWords.Ask.Stop || yes == false) {
                        phone.wasHeard(new)
                        leave()
                        return null
                    }
                    if (a != VoiceWords.Ask.Nothing && !(a is VoiceWords.Ask.Call && !a.clear)) {
                        who = null
                        return r.words to a
                    }
                }
                else -> {}
            }
        }
        leave()
        return null
    }

    private suspend fun go(ask: VoiceWords.Ask, heard: List<String>) {
        when (ask) {
            is VoiceWords.Ask.Stop,
            is VoiceWords.Ask.Nothing -> leave()
            is VoiceWords.Ask.Read -> read()
            is VoiceWords.Ask.Sos -> {
                went = true
                over = true
                phone.sos(ask.services)
            }
            is VoiceWords.Ask.Call -> {
                val number = VoiceWords.number(ask.name)
                if (number != null) {
                    if (yesNo("Call " + number.toList().joinToString(" ") + "?", "Call") == true) {
                        tell("Press the green button to call.")
                        phone.dial(number)
                        went = true
                        over = true
                    } else leave()
                    return
                }
                // Every way it may have been heard, down to the name in each.
                val names =
                    (listOf(ask.name) +
                            heard.drop(1).mapNotNull { (VoiceWords.parse(it) as? VoiceWords.Ask.Call)?.name })
                        .filter { it.isNotEmpty() }
                if (ask.clear) {
                    val w = choose(names, "Who would you like to call?") { "Call $it?" } ?: return
                    call(w, ask.by)
                    return
                }
                // A name and nothing else: which of the two is asked along with whether it is them.
                val w =
                    choose(names, "Who would you like to call or message?", either = true) { "Call or message $it?" }
                        ?: return
                val to = way
                if (to is VoiceWords.Ask.Text) message(w, to.body, to.by ?: ask.by)
                else call(w, (to as? VoiceWords.Ask.Call)?.by ?: ask.by)
            }
            is VoiceWords.Ask.Text -> {
                val names =
                    (listOf(ask.name) + heard.mapNotNull { (VoiceWords.parse(it) as? VoiceWords.Ask.Text)?.name })
                        .filter { it.isNotEmpty() }
                        .distinct()
                val w = choose(names, "Who would you like to message?") { "Would you like to message $it?" } ?: return
                message(w, ask.body, ask.by)
            }
        }
    }

    /** A message to [w], who is agreed: its words, if they aren't known yet, then a yes, and it goes. */
    private suspend fun message(w: VoiceWords.Who, body: String?, by: String?) {
        who = w
        others = emptyList()
        val words = write(body, w.name) ?: return
        went = give(w, words, by)
        over = true
    }

    /** Hands the message over and says how it went. */
    private suspend fun give(w: VoiceWords.Who, words: String, by: String?): Boolean {
        kind = Kind.DONE
        prompt = "Sending"
        handing = true
        val sent = phone.text(w, words, by)
        who = w
        // Said even with the app it went to in front.
        tell(sent.say)
        handing = false
        return sent.ok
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

    /** Yes, no, or null when it was to stop altogether. Hearing neither is a no. */
    private suspend fun yesNo(words: String, yes: String): Boolean? {
        yesWord = yes
        repeat(2) { n ->
            when (val r = ask(if (n == 0) words else words + SAY, Kind.YES_NO)) {
                is Reply.Tapped -> return r.yes
                is Reply.Heard -> {
                    if (r.words.firstOrNull()?.let { VoiceWords.parse(it) } == VoiceWords.Ask.Stop) return null
                    r.words
                        .firstNotNullOfOrNull { VoiceWords.yes(it) }
                        ?.let {
                            return it
                        }
                }
                else -> return false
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

    /** Whether the one [choose] settled on is to be rung or sent a message, where that was asked too. */
    private var way: VoiceWords.Ask? = null

    /**
     * Who is meant, agreed with a yes; null when it was given up (and that has been said). [either]: with "call" or
     * "message" in place of the yes, kept in [way].
     */
    private suspend fun choose(
        first: List<String>,
        again: String,
        either: Boolean = false,
        asks: (String) -> String,
    ): VoiceWords.Who? {
        way = null
        /** Still to be asked, along with who. */
        fun both() = either && way == null
        fun question(name: String) =
            when (way) {
                null -> asks(name)
                is VoiceWords.Ask.Text -> "Would you like to message $name?"
                else -> "Call $name?"
            }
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
                    is Reply.Tapped,
                    is Reply.Way,
                    is Reply.Again,
                    is Reply.Picked -> {
                        leave()
                        return null
                    }
                    is Reply.Heard -> {
                        val h = r.words.firstOrNull().orEmpty()
                        if (VoiceWords.parse(h) == VoiceWords.Ask.Stop || VoiceWords.no(h)) {
                            leave()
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
            for ((i, one) in found.withIndex()) {
                var w = one
                who = w
                others = found.filter { it.id != w.id }
                yesWord = "Yes"
                var q = question(w.name)
                var turns = 0
                while (true) {
                    val r = ask(q, if (both()) Kind.WHICH else Kind.YES_NO)
                    if (r is Reply.Picked) {
                        phone.learn(missed, r.who)
                        who = r.who
                        others = emptyList()
                        if (!both()) return r.who
                        w = r.who
                        q = question(w.name)
                        continue
                    }
                    if (r is Reply.Way) {
                        way = if (r.text) VoiceWords.Ask.Text("") else VoiceWords.Ask.Call("")
                        others = emptyList()
                        return w
                    }
                    if (r is Reply.Tapped && r.yes) {
                        others = emptyList()
                        return w
                    }
                    if (r !is Reply.Heard) break
                    val words = r.words
                    val to = if (both()) words.firstNotNullOfOrNull { VoiceWords.which(it) } else null
                    if (to != null) {
                        val said = (to as? VoiceWords.Ask.Text)?.name ?: (to as? VoiceWords.Ask.Call)?.name.orEmpty()
                        val them = if (said.isEmpty()) emptyList() else VoiceWords.match(people, listOf(said))
                        way = to
                        // Someone else by name: they are asked about instead.
                        if (them.isNotEmpty() && them.none { it.id == w.id }) {
                            names = listOf(said)
                            break
                        }
                        others = emptyList()
                        return w
                    }
                    val yes = words.firstNotNullOfOrNull { VoiceWords.yes(it) }
                    if (yes == true && !both()) {
                        others = emptyList()
                        return w
                    }
                    if (yes == false) {
                        if (words.any { VoiceWords.parse(it) == VoiceWords.Ask.Stop }) {
                            leave()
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
                        if (said.firstOrNull()?.id == w.id && !both()) {
                            others = emptyList()
                            return w
                        }
                        if (said.isNotEmpty() && said.first().id != w.id) {
                            names = rest
                            break
                        }
                    }
                    if (++turns >= 2) {
                        done("I didn't hear " + (if (both()) "call or message" else "yes or no") + ", so I've stopped.")
                        return null
                    }
                    q = if (both()) "Say call, or say message." else question(w.name) + SAY
                }
                if (names.isNotEmpty()) break
                // No to everyone it could have been.
                if (i == found.lastIndex) {
                    leave()
                    return null
                }
            }
        }
        end("I couldn't work out who. Tap the microphone to try again.")
        return null
    }

    /** The words of a message to [to], read back and agreed; null when it was given up. */
    private suspend fun write(start: String?, to: String): String? {
        val name = to.substringBefore(' ')
        var words = start
        repeat(4) {
            if (words == null) {
                letter = null
                val r = ask("Say your message to $name.", Kind.WORDS)
                if (r is Reply.Tapped) {
                    leave()
                    return null
                }
                val h = (r as? Reply.Heard)?.words?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@repeat
                if (VoiceWords.parse(h) == VoiceWords.Ask.Stop) {
                    leave()
                    return null
                }
                words = VoiceWords.tidy(h)
            }
            letter = words
            when (agreed(words, to)) {
                true -> return words
                false -> {
                    leave()
                    return null
                }
                null -> words = null
            }
        }
        done("Nothing was sent.")
        return null
    }

    /** Whether [words] are to go to [to]; null: they are to be said again. */
    private suspend fun agreed(words: String, to: String): Boolean? {
        yesWord = "Send"
        retry = true
        try {
            val back = "Your message is: " + words + (if (words.last().isLetterOrDigit()) "." else "")
            val q = " Would you like to send this message to $to?"
            repeat(2) { n ->
                when (
                    val r = ask(if (n == 0) back + q else "Say yes to send it, no to stop, or change.", Kind.YES_NO)
                ) {
                    is Reply.Again -> return null
                    is Reply.Tapped -> return r.yes
                    is Reply.Heard -> {
                        if (r.words.any { VoiceWords.again(it) }) return null
                        if (r.words.any { VoiceWords.parse(it) == VoiceWords.Ask.Stop }) return false
                        r.words
                            .firstNotNullOfOrNull { VoiceWords.yes(it) }
                            ?.let {
                                return it
                            }
                    }
                    is Reply.Way,
                    is Reply.Picked -> return false
                }
            }
            return false
        } finally {
            retry = false
        }
    }

    /** Reads out [offered], agreed to already, or else all that are waiting. */
    private suspend fun read(offered: List<Messages.Waiting>? = null) {
        val list = offered ?: phone.messages()
        if (list == null) {
            end("I can't see your messages yet. Allow notification access.")
            unseen = true
            return
        }
        if (list.isEmpty()) {
            done("No new messages.")
            return
        }
        if (offered == null) tell(if (list.size == 1) "One new message." else list.size.toString() + " new messages.")
        for (w in list) {
            val p = person(w.from)
            who = p
            letter = w.lines.joinToString("\n") { (if (w.group != null) it.first + ": " else "") + it.second }
            tell(Messages.spoken(w))
            phone.wasHeard(listOf(w))
            // A text found with no notification is answered as any text is.
            val byText = w.pkg == Messages.TEXT && p.id > 0
            if (w.answer == null && !byText) continue
            val to = w.group ?: w.from
            when (yesNo("Would you like to reply to " + (w.group ?: w.from.substringBefore(' ')) + "?", "Reply")) {
                null -> {
                    leave()
                    return
                }
                false -> continue
                true -> {
                    val words = write(null, to) ?: return
                    if (byText) give(p, words, Calls.PHONE)
                    else tell(if (phone.answer(w, words)) "Sent." else "That didn't send.")
                }
            }
        }
        done("That's all your messages.")
    }

    private companion object {
        const val SAY = " Say yes or no."
    }
}
