// v2027.1.1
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

        /** The person has tapped that they are done: what was heard so far is taken, with no more waiting. */
        fun enough() {}

        /** The app [who] would be rung by, by name; empty for the phone. */
        suspend fun how(who: VoiceWords.Who, by: String?): String = ""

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

    /** What the Yes button does here, and the No button. */
    var yesWord by mutableStateOf("Yes")
        private set

    var noWord by mutableStateOf("No")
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

    /** All of it has been said. */
    fun enough() = phone.enough()

    /**
     * Asks [words], and waits for the answer. [cue] is spoken after them and not shown: how to answer, or that it is
     * their turn. [aloud]: what is spoken in place of [words], where that is more.
     */
    private suspend fun ask(
        words: String,
        k: Kind,
        cue: String = CUES.getValue(k),
        aloud: String = words,
    ): Reply = coroutineScope {
        prompt = words
        kind = k
        val t = CompletableDeferred<Reply>()
        tap = t
        val heard = async {
            phone.say("$aloud $cue")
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
            val q = "Who would you like to call or message?"
            val name = near?.name?.substringBefore(' ') ?: "Mary"
            val r =
                if (quiet == 0) ask(q, Kind.NAME)
                else ask(q, Kind.NAME, "You can say, call $name. Or, message $name. Speak now.", SORRY + q)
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
                    else if (++quiet >= TIMES) {
                        done("I didn't hear a name, so I've stopped.")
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
        answers("Read")
        val q = "Would you like me to read " + (if (n == 1) "it?" else "them?")
        val all =
            (if (n == 1) "You have a new message from " else "You have $n new messages from ") +
                VoiceWords.list(from) +
                ". " +
                q
        repeat(TIMES) { turn ->
            when (val r = if (turn == 0) ask(all, Kind.YES_NO) else ask(q, Kind.YES_NO, aloud = SORRY + q)) {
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
                    if (yesNo("Would you like to call " + number.toList().joinToString(" ") + "?", "Call") == true) {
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
                    val w = choose(names, "Who would you like to call?") { toCall(it) } ?: return
                    call(w, ask.by)
                    return
                }
                // A name and nothing else: which of the two is asked along with whether it is them.
                val w =
                    choose(names, "Who would you like to call or message?", either = true) {
                        "Would you like to call $it, or send a message?"
                    } ?: return
                val to = way
                if (to is VoiceWords.Ask.Text) message(w, to.body, to.by ?: ask.by)
                else call(w, (to as? VoiceWords.Ask.Call)?.by ?: ask.by)
            }
            is VoiceWords.Ask.Text -> {
                val names =
                    (listOf(ask.name) + heard.mapNotNull { (VoiceWords.parse(it) as? VoiceWords.Ask.Text)?.name })
                        .filter { it.isNotEmpty() }
                        .distinct()
                val w = choose(names, "Who would you like to message?") { toWrite(it) } ?: return
                message(w, ask.body, ask.by)
            }
        }
    }

    private fun toCall(name: String) = "Would you like to call $name?"

    private fun toWrite(name: String) = "Would you like to send a message to $name?"

    /** What the buttons for yes and no are called for the next question. */
    private fun answers(yes: String, no: String = "No") {
        yesWord = yes
        noWord = no
    }

    /** A message to [w], who is agreed: its words, if they aren't known yet, then a yes, and it goes. */
    private suspend fun message(w: VoiceWords.Who, body: String?, by: String?) {
        who = w
        others = emptyList()
        val words = write(body, w.name) ?: return
        went = give(w, words, by)
        over = true
    }

    /** A message to [w], who is known already, sent by [go]. */
    suspend fun write(w: VoiceWords.Who, go: suspend (String) -> Sent) {
        who = w
        val words = write(null, w.name) ?: return
        went = give(w, words, go)
        over = true
    }

    private suspend fun give(w: VoiceWords.Who, words: String, by: String?): Boolean =
        give(w, words) { phone.text(w, it, by) }

    /** Hands the message over and says how it went. */
    private suspend fun give(w: VoiceWords.Who, words: String, go: suspend (String) -> Sent): Boolean {
        tell("Sending your message to " + w.name + " now.")
        handing = true
        val sent = go(words)
        who = w
        // Said even with the app it went to in front.
        tell(sent.say)
        handing = false
        return sent.ok
    }

    private suspend fun call(w: VoiceWords.Who, by: String?) {
        who = w
        others = emptyList()
        val how = phone.how(w, by)
        tell("Calling " + w.name + (if (how.isEmpty()) "" else " by $how") + " now.")
        val trouble = phone.call(w, by)
        if (trouble != null) end(trouble)
        else {
            went = true
            over = true
        }
    }

    /** Yes, no, or null when it was to stop altogether. Hearing neither is a no. */
    private suspend fun yesNo(words: String, yes: String): Boolean? {
        answers(yes)
        repeat(TIMES) { n ->
            when (val r = ask(words, Kind.YES_NO, aloud = if (n == 0) words else SORRY + words)) {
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
                is VoiceWords.Ask.Text -> toWrite(name)
                else -> toCall(name)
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
                answers("Yes")
                when (val r = ask(if (turn == 0) again else "Please say the name again.", Kind.NAME)) {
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
                prompt = "I can't find $heard in your contacts."
                phone.say(prompt)
                return@repeat
            }
            missed = VoiceWords.plain(names.first())
            names = emptyList()
            for ((i, one) in found.withIndex()) {
                var w = one
                who = w
                others = found.filter { it.id != w.id }
                answers("Yes")
                var q = question(w.name)
                var turns = 0
                while (true) {
                    val r = ask(q, if (both()) Kind.WHICH else Kind.YES_NO, aloud = if (turns == 0) q else SORRY + q)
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
                    if (++turns >= TIMES) {
                        done("I didn't hear " + (if (both()) "call or message" else "yes or no") + ", so I've stopped.")
                        return null
                    }
                    q = question(w.name)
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

    /** The words of a message to [to], all there, read back and agreed; null when it was given up. */
    private suspend fun write(start: String?, to: String): String? {
        val name = to.substringBefore(' ')
        var words = start
        while (true) {
            val all = words ?: dictated(name) ?: return null
            when (agreed(all, name)) {
                After.GOOD -> return all
                After.AFRESH -> words = null
                else -> return null
            }
        }
    }

    /** What comes of a question about the message. */
    private enum class After {
        GOOD,
        MORE,
        AFRESH,
        STOP,
    }

    /** Takes the message down, a piece at a time, until it is all there; null when it was given up. */
    private suspend fun dictated(name: String): String? {
        var words = ""
        var quiet = 0
        while (true) {
            letter = words.ifEmpty { null }
            val q = if (words.isEmpty()) "What would you like to say to $name?" else "What would you like to add?"
            val r = ask(q, Kind.WORDS, aloud = if (quiet == 0) q else SORRY + q)
            val h = (r as? Reply.Heard)?.words?.firstOrNull().orEmpty()
            if (r !is Reply.Heard || VoiceWords.parse(h) == VoiceWords.Ask.Stop) {
                leave()
                return null
            }
            if (h.isBlank() && words.isEmpty()) {
                if (++quiet < TIMES) continue
                done("I didn't hear a message, so nothing was sent.")
                return null
            }
            quiet = 0
            words = VoiceWords.join(words, h)
            var after = After.MORE
            // More of it said in place of a yes or a no is put with the rest, and it is asked again.
            while (after == After.MORE) {
                val (then, more) = whole(words)
                after = then
                if (more.isEmpty()) break
                words = VoiceWords.join(words, more)
            }
            when (after) {
                After.GOOD -> return words
                After.MORE -> {}
                After.AFRESH -> words = ""
                After.STOP -> {
                    leave()
                    return null
                }
            }
        }
    }

    /**
     * Whether the message is all there, with any more of it that was said instead. Nothing said is taken as a yes: it
     * is read back next, and goes nowhere without one.
     */
    private suspend fun whole(words: String): Pair<After, String> {
        letter = words
        answers("Yes", "Add more")
        val q = "Is that the full message?"
        repeat(2) { n ->
            when (
                val r = ask(q, Kind.YES_NO, "Say yes, or no to add more.", if (n == 0) q else SORRY + q)
            ) {
                is Reply.Tapped -> return (if (r.yes) After.GOOD else After.MORE) to ""
                is Reply.Heard -> {
                    val h = r.words.firstOrNull().orEmpty()
                    if (VoiceWords.parse(h) == VoiceWords.Ask.Stop) return After.STOP to ""
                    if (r.words.any { VoiceWords.more(it) }) return After.MORE to ""
                    if (VoiceWords.again(h) && h.split(' ').size < 5) return After.AFRESH to ""
                    val yes = r.words.firstNotNullOfOrNull { VoiceWords.agrees(it) }
                    if (yes == true) return After.GOOD to ""
                    return@repeat if (h.isBlank()) Unit else return After.MORE to VoiceWords.afterNo(h)
                }
                else -> return After.AFRESH to ""
            }
        }
        return After.GOOD to ""
    }

    /** Reads [words] back to them: whether they are to go to [name] as they are. */
    private suspend fun agreed(words: String, name: String): After {
        letter = words
        answers("Send")
        retry = true
        try {
            val q = "Are you happy with that?"
            val back = "Your message to $name says: " + words + (if (words.last().isLetterOrDigit()) ". " else " ")
            repeat(TIMES) { n ->
                when (
                    val r =
                        ask(
                            q,
                            Kind.YES_NO,
                            "Say yes to send it, or no to change it.",
                            if (n == 0) back + q else SORRY + q,
                        )
                ) {
                    is Reply.Again -> return After.AFRESH
                    is Reply.Tapped -> return if (r.yes) After.GOOD else afresh()
                    is Reply.Heard -> {
                        if (r.words.any { VoiceWords.parse(it) == VoiceWords.Ask.Stop }) {
                            leave()
                            return After.STOP
                        }
                        if (r.words.any { VoiceWords.again(it) }) return After.AFRESH
                        val yes = r.words.firstNotNullOfOrNull { VoiceWords.agrees(it) }
                        if (yes != null) return if (yes) After.GOOD else afresh()
                    }
                    is Reply.Way,
                    is Reply.Picked -> return After.STOP
                }
            }
            done("I didn't hear yes, so nothing was sent.")
            return After.STOP
        } finally {
            retry = false
        }
    }

    /** Not happy with it: whether to say it again, or to leave it. */
    private suspend fun afresh(): After {
        retry = false
        if (yesNo("Would you like to say it again?", "Yes") == true) return After.AFRESH
        done("OK. Nothing was sent.")
        return After.STOP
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
                    else tell(if (phone.answer(w, words)) "Your message has been sent." else "That didn't send.")
                }
            }
        }
        done("That's all your messages.")
    }

    private companion object {
        /** How many times one thing is asked when nothing is heard. */
        const val TIMES = 3
        const val SORRY = "Sorry, I didn't hear you. "
        val CUES =
            mapOf(
                Kind.NAME to "Speak now.",
                Kind.WORDS to "Speak now.",
                Kind.YES_NO to "Say yes or no.",
                Kind.WHICH to "Say call, or say message.",
            )
    }
}
