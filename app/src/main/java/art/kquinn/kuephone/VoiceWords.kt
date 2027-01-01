// v2027.1.1
package art.kquinn.kuephone

import java.text.Normalizer
import java.util.Locale

/** What is said to KuePhone, made sense of. No Android in here, so all of it is tested by itself. */
object VoiceWords {
    sealed class Ask {
        /** Ring [name] (as heard), with an app when one was said. */
        data class Call(val name: String, val by: String? = null, val clear: Boolean = true) : Ask()

        data class Text(val name: String, val by: String? = null, val body: String? = null) : Ask()

        data object Read : Ask()

        /** Help; [services]: the police, an ambulance or the fire service were asked for. */
        data class Sos(val services: Boolean) : Ask()

        data object Stop : Ask()

        data object Nothing : Ask()
    }

    /** One person who can be asked for. */
    data class Who(val id: Long, val name: String, val near: Boolean = false)

    const val WHATSAPP = "com.whatsapp"

    /** Small letters, no accents, no marks. */
    fun plain(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.UK)
            .replace(Regex("['’`]"), "")
            .replace(Regex("[^a-z0-9+ ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private val LEAD =
        Regex(
            "^(?:(?:hey|hello|hi|ok|okay|please|now|um|er|eh|well|kue phone|can you|could you|will you|would you|i want to|i would like to|id like to|i need to|let me|can i|could i|may i) )+"
        )
    private val CALL =
        Regex(
            "^(?:(?:make |do )?(?:a )?(?:video |voice |phone )?(?:call|ring|phone|dial|telephone)(?: up)?(?: to| for)?|speak to|speak with|talk to|talk with|get me|get)(?: |$)(.*)$"
        )
    private val GIVE = Regex("^give (.+?) (?:a |the )?(?:call|ring|bell|phone|phone call)$")
    private val TEXT =
        Regex(
            "^(?:(?:send |write |do |leave )(?:a |an )?(?:text|message|text message|whatsapp|whatsapp message)(?: message)?(?: to| for)?|write to|(?:texts?|messages?|messaged|messaging|massage|whatsapp)(?: to| for)?)(?: |$)(.*)$"
        )
    /** "Send John a message", as it is as often said. */
    private val SEND =
        Regex("^(?:send|write|leave) (.+?) (?:a |an )(?:text|message|text message|whatsapp|whatsapp message)$")
    private val TELL = Regex("^(?:tell|let) (.+?) (?:that|know that|know|to say) (.+)$")
    private val READ =
        Regex(
            "^(?:messages|texts|(?:read|play|hear|check|open)(?: me| out)*(?: my| the| any)*(?: new| last| latest)* ?(?:messages?|texts?|whatsapps?|it|them|that)?(?: out| to me| aloud)*|(?:do i have |have i got |have i |are there |is there )?(?:any|my|new)(?: new)? (?:messages?|texts?))$"
        )
    private val STOP =
        setOf(
            "stop",
            "cancel",
            "never mind",
            "nevermind",
            "nothing",
            "nobody",
            "no one",
            "forget it",
            "close",
            "go away",
            "exit",
            "goodbye",
            "bye",
            "quit",
            "no thanks",
            "no thank you",
        )
    private val HELP =
        setOf(
            "help",
            "help me",
            "sos",
            "s o s",
            "need help",
            "i need help",
            "call for help",
            "get help",
            "ive fallen",
            "i have fallen",
            "ive had a fall",
            "i have had a fall",
            "help help",
            "emergency",
            "its an emergency",
            "this is an emergency",
        )
    private val SERVICES =
        Regex(
            "^(?:(?:call|ring|phone|dial|get|get me|i need|need|send|send for)(?: for)? )?(?:(?:an |the |a )?(?:ambulance|police|fire brigade|fire service|fire engine|emergency services|paramedics?)|9 ?9 ?9|1 ?1 ?2|9 ?1 ?1|nine nine nine)$"
        )
    private val BY =
        Regex(
            " (?:on|by|with|using|over|through|via|in) (?:the )?(whatsapp|whats app|phone|telephone|text|text message)$"
        )

    /**
     * What was asked for, of all the ways it may have been [heard]: the likeliest, unless that is only a name and
     * another way of hearing it says what to do.
     */
    fun best(heard: List<String>): Ask {
        val all = heard.map { parse(it) }
        val first = all.firstOrNull() ?: return Ask.Nothing
        if (first !is Ask.Call || first.clear) return first
        return all.firstOrNull {
            it is Ask.Text || it is Ask.Read || it is Ask.Call && it.clear && it.name.isNotEmpty()
        } ?: first
    }

    /** Only a no, and nobody's name. */
    fun no(heard: String): Boolean = plain(heard) in setOf("no", "nope", "nah", "no no", "not now", "no im fine")

    /** The words of a message are to be said again. */
    fun again(heard: String): Boolean =
        plain(heard).split(' ').any { it in setOf("change", "again", "wrong", "different", "edit", "redo", "repeat") }

    /** There is more of the message to come. */
    fun more(heard: String): Boolean =
        plain(heard) in
            setOf(
                "add",
                "add more",
                "add to it",
                "more",
                "theres more",
                "there is more",
                "not yet",
                "no not yet",
                "not finished",
                "im not finished",
                "no im not finished",
                "no add more",
                "no theres more",
                "no there is more",
                "wait",
                "hold on",
            )

    /** What was said after a no: "No, and bring some milk". */
    fun afterNo(heard: String): String {
        val rest = heard.trim().replace(Regex("^(?:(?:no|nope|nah|not yet)\\b[ ,.]*)+", RegexOption.IGNORE_CASE), "")
        return if (yes(rest) == null && rest.split(' ').size > 1) rest else ""
    }

    /** One more piece of a message put to what there [was]. */
    fun join(was: String, more: String): String {
        val a = was.trim()
        val b = more.trim()
        if (a.isEmpty()) return tidy(b)
        if (b.isEmpty()) return a
        return a + " " + if (a.last() in ".?!") tidy(b) else b
    }

    /** As [join], for what may be the middle of a message: its first word is left as it was heard. */
    fun piece(was: String, more: String): String = if (was.isBlank()) more.trim() else join(was, more)

    /**
     * Whether someone asked about already is to be rung or sent a message, by how that was [heard], with a name when
     * one was said as well; null when it was neither, or both.
     */
    fun which(heard: String): Ask? {
        val s = heard.trim().replace(LEAN, "")
        if (s.isEmpty()) return null
        val by = if (Regex("whats ?app").containsMatchIn(plain(s))) WHATSAPP else null
        fun name(n: String) = n.split(' ').filter { it !in THEM }.joinToString(" ")
        return when (val a = parse(s)) {
            is Ask.Read -> Ask.Text("", by)
            is Ask.Text -> a.takeIf { !BOTH.containsMatchIn(it.name) }?.copy(name = name(a.name), by = a.by ?: by)
            is Ask.Call ->
                a.takeIf { it.clear && !BOTH.containsMatchIn(it.name) }?.copy(name = name(a.name), by = a.by ?: by)
            else -> null
        }
    }

    private val LEAN =
        Regex("^(?:(?:yes|yeah|yep|ok|okay|just|a|an|the|by|oh|um|er)\\b[ ,.]*)+", RegexOption.IGNORE_CASE)
    private val BOTH = Regex("^or (?:call|ring|phone|message|text)")
    private val THEM = setOf("him", "her", "them", "it", "to", "one", "")

    /** What was asked for; a name by itself is someone to ring or to send a message (not [Ask.Call.clear]). */
    fun parse(heard: String): Ask {
        var s =
            plain(heard)
                .replace("whats app", "whatsapp")
                .replace(LEAD, "")
                .replace(Regex(" (?:please|now|for me|thanks|thank you)$"), "")
                .trim()
        if (s.isEmpty()) return Ask.Nothing
        if (s in STOP) return Ask.Stop
        if (s in HELP) return Ask.Sos(false)
        if (SERVICES.matches(s)) return Ask.Sos(true)
        if (READ.matches(s) && s != "open" && s != "play") return Ask.Read
        var by: String? = null
        Regex("^whatsapp (?:call|ring|phone) ").find(s)?.let {
            by = WHATSAPP
            s = "call " + s.substring(it.value.length)
        }
        TELL.matchEntire(s)?.let { m ->
            return Ask.Text(m.groupValues[1], null, said(heard, m.groupValues[2]))
        }
        if (s.startsWith("whatsapp ") || Regex("^(?:send|write) (?:a )?whatsapp").containsMatchIn(s)) by = WHATSAPP
        // Not from the words of the message ("saying I am on the phone").
        if (!Regex(" (?:saying|to say|and say|that says) ").containsMatchIn(s))
            BY.find(s)?.let { m ->
                by =
                    if (m.groupValues[1].startsWith("whats")) WHATSAPP
                    else if (m.groupValues[1].contains("phone")) Calls.PHONE else null
                s = s.removeRange(m.range)
            }
        GIVE.matchEntire(s)?.let {
            return Ask.Call(it.groupValues[1], by)
        }
        SEND.matchEntire(s)?.let {
            return Ask.Text(it.groupValues[1], if ("whatsapp" in it.value) WHATSAPP else by)
        }
        TEXT.matchEntire(s)?.let { m ->
            val rest = m.groupValues[1].trim()
            // "text Mary saying I'll be late"
            val split =
                Regex("^(.+?) (?:saying|to say|and say|that says|and tell (?:him|her|them)) (.+)$").matchEntire(rest)
            return if (split != null) Ask.Text(split.groupValues[1], by, said(heard, split.groupValues[2]))
            else Ask.Text(rest, by)
        }
        CALL.matchEntire(s)?.let { m ->
            return Ask.Call(m.groupValues[1].trim(), by)
        }
        return Ask.Call(s, by, clear = false)
    }

    /**
     * The words of a message as they were heard, capitals and marks kept: the end of [heard] that comes to [plainEnd].
     */
    private fun said(heard: String, plainEnd: String): String {
        val words = heard.trim().split(Regex("\\s+"))
        for (i in words.indices) if (plain(words.drop(i).joinToString(" ")) == plainEnd)
            return tidy(words.drop(i).joinToString(" "))
        return tidy(plainEnd)
    }

    /** "John", "John and Mary", "John, Mary and 2 others". */
    fun list(names: List<String>): String =
        when {
            names.size < 2 -> names.firstOrNull().orEmpty()
            names.size == 2 -> names[0] + " and " + names[1]
            names.size == 3 -> names[0] + ", " + names[1] + " and " + names[2]
            else -> names[0] + ", " + names[1] + " and " + (names.size - 2) + " others"
        }

    fun tidy(s: String): String = s.trim().replaceFirstChar { it.uppercase(Locale.UK) }

    private val YES =
        setOf(
            "yes",
            "yeah",
            "yep",
            "yup",
            "yea",
            "aye",
            "ay",
            "ok",
            "okay",
            "sure",
            "correct",
            "right",
            "please",
            "do",
            "send",
            "ring",
            "call",
            "certainly",
            "absolutely",
            "fine",
            "definitely",
            "course",
            "go",
            "grand",
            "perfect",
        )
    private val WITH_YES =
        setOf(
            "thats",
            "that",
            "it",
            "is",
            "him",
            "her",
            "them",
            "on",
            "ahead",
            "of",
            "the",
            "one",
            "thank",
            "you",
            "thanks",
            "i",
            "would",
            "will",
            "now",
            "and",
            "a",
            "by",
            "all",
            "means",
            "very",
            "good",
            "oh",
            "um",
            "er",
            "im",
            "am",
            "happy",
            "with",
            "full",
            "whole",
            "message",
            "everything",
            "its",
            "great",
            "lovely",
        )
    private val NO =
        setOf(
            "no",
            "nope",
            "nah",
            "not",
            "dont",
            "wrong",
            "cancel",
            "stop",
            "never",
            "neither",
            "naw",
            "different",
            "else",
            "change",
        )

    /** Yes, no, or neither (null). A no anywhere is a no: nobody is rung by mistake. */
    fun yes(heard: String): Boolean? {
        val w = plain(heard).split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty() || w.size > 7) return null
        if (w.any { it in NO }) return false
        // Only a yes: "call Mary" while someone else is asked about isn't one.
        return if (w.any { it in YES } && w.all { it in YES || it in WITH_YES }) true else null
    }

    private val SETTLED =
        Regex(
            "^(?:(?:im|i am) )?(?:very |quite )?(?:happy|done|finished)(?: with (?:that|it))?$|" +
                "^(?:thats|that is|its|it is) (?:it|all|everything|(?:all |the )?(?:full|whole) (?:message|thing)|the lot)$"
        )

    /**
     * The same of a message just shown or read out, which may be agreed to in other words: "That's the full message".
     */
    fun agrees(heard: String): Boolean? = yes(heard) ?: if (SETTLED.matches(plain(heard))) true else null

    private val SAME =
        mapOf(
            "dr" to "doctor",
            "mammy" to "mum",
            "mummy" to "mum",
            "mam" to "mum",
            "mom" to "mum",
            "mommy" to "mum",
            "ma" to "mum",
            "daddy" to "dad",
            "da" to "dad",
            "granny" to "gran",
            "nan" to "gran",
            "nanny" to "gran",
            "grandma" to "gran",
            "st" to "saint",
        )
    private val SMALL = setOf("my", "the", "a", "our", "mr", "mrs", "ms", "miss", "son", "daughter")

    private fun words(s: String): List<String> = plain(s).split(' ').filter { it.isNotEmpty() }.map { SAME[it] ?: it }

    /** Letters to change to make [a] into [b]. */
    private fun apart(a: String, b: String): Int {
        var last = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val now = IntArray(b.length + 1)
            now[0] = i
            for (j in 1..b.length) now[j] =
                minOf(last[j] + 1, now[j - 1] + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            last = now
        }
        return last[b.length]
    }

    /** How a name sounds, roughly: its first letter and the hard sounds after it. */
    internal fun sound(s: String): String {
        val t =
            s.replace("ph", "f")
                .replace("gh", "")
                .replace("ck", "k")
                .replace("sh", "x")
                .replace("ch", "x")
                .replace("th", "t")
                .replace("bh", "v")
                .replace("mh", "v")
                .replace("dh", "")
                .replace("wr", "r")
                .replace("kn", "n")
        if (t.isEmpty()) return ""
        fun code(c: Char): Char? =
            when (c) {
                'b',
                'p' -> 'b'
                'f',
                'v' -> 'f'
                'c',
                'k',
                'q',
                'g' -> 'k'
                's',
                'z' -> 's'
                'x',
                'j' -> 'x'
                'd',
                't' -> 't'
                'l' -> 'l'
                'm',
                'n' -> 'n'
                'r' -> 'r'
                else -> null
            }
        val out = StringBuilder().append(code(t[0]) ?: 'a')
        for (c in t.drop(1)) {
            val k = code(c) ?: continue
            if (out.last() != k) out.append(k)
        }
        return out.toString()
    }

    /** How like one word is to another, 0 to 1. */
    internal fun like(heard: String, word: String): Double {
        if (heard == word) return 1.0
        val most = maxOf(heard.length, word.length)
        val spelt = 1.0 - apart(heard, word).toDouble() / most
        val start =
            if (minOf(heard.length, word.length) >= 3 && (word.startsWith(heard) || heard.startsWith(word))) 0.88
            else 0.0
        val same = if (minOf(heard.length, word.length) >= 3 && sound(heard) == sound(word)) 0.8 + 0.1 * spelt else 0.0
        return maxOf(spelt, start, same)
    }

    private fun score(heard: List<String>, name: List<String>): Double {
        if (heard.isEmpty() || name.isEmpty()) return 0.0
        // Said as one word what is written as two ("Mary Anne", "Maryanne"), or the other way about.
        if (heard.joinToString("") == name.joinToString("")) return 1.02
        if (heard.size > 1 && heard.joinToString("") == name[0]) return 1.0
        val left = name.toMutableList()
        var sum = 0.0
        for (h in heard) {
            val best = left.maxByOrNull { like(h, it) } ?: break
            sum += like(h, best)
            left.remove(best)
        }
        val all = sum / heard.size
        // The first name is what most people are asked for by; the whole name is surest.
        return all +
            (if (like(heard[0], name[0]) >= 0.85) 0.03 else 0.0) +
            if (heard.size == name.size && heard.size > 1) 0.02 else 0.0
    }

    /**
     * Who [heard] (the ways it may have been heard, likeliest first) could mean, the likeliest first and those on quick
     * dial before others as likely. Empty when it is like nobody.
     */
    fun match(people: List<Who>, heard: List<String>, most: Int = 4): List<Who> {
        val tries =
            heard
                .map { h -> words(h).let { w -> w.filter { it !in SMALL }.ifEmpty { w } } }
                .filter { it.isNotEmpty() }
                .distinct()
        val scored =
            people
                .map { p ->
                    val n = words(p.name).let { w -> w.filter { it !in SMALL }.ifEmpty { w } }
                    p to (tries.mapIndexed { i, t -> score(t, n) - 0.02 * i }.maxOrNull() ?: 0.0)
                }
                .filter { it.second >= 0.74 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored
            .filter { it.second >= top - 0.12 }
            .sortedWith(
                compareByDescending<Pair<Who, Double>> {
                        Math.round((it.second + if (it.first.near) 0.04 else 0.0) * 50)
                    }
                    .thenByDescending { it.first.near }
                    .thenBy { it.first.name }
            )
            .map { it.first }
            .take(most)
    }

    /** A telephone number said instead of a name, or null. */
    fun number(heard: String): String? {
        val d = heard.replace(Regex("[ ()-]"), "")
        return d.takeIf { it.matches(Regex("\\+?[0-9]{3,15}")) }
    }

    /** What a message says, as it is best read out: web addresses aren't spelt out. */
    fun aloud(s: String): String =
        s.replace(Regex("(?:https?://|www\\.)\\S+"), "a link").replace(Regex("\\s+"), " ").trim()

    /** A UK number as WhatsApp's own links want it: 44 and no 0, or null when it can't be told. */
    fun world(number: String, country: String = "44"): String? {
        val d = number.filter { it.isDigit() || it == '+' }
        val n =
            when {
                d.startsWith("+") -> d.drop(1)
                d.startsWith("00") -> d.drop(2)
                d.startsWith("0") -> country + d.drop(1)
                else -> return null
            }
        return n.takeIf { it.length in 8..15 && it.all { c -> c.isDigit() } }
    }
}
