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
 * SOS, what is asked and what follows. Each question is answered by speaking or by a tap. Said nothing to, it rings the
 * first person, so someone who can't speak still gets help.
 */
class SosTalk(private val phone: Doer) {
    interface Doer {
        suspend fun say(words: String)

        /** What was heard; empty after a while of nothing. */
        suspend fun hear(): List<String>

        /** Those to ring, the first first. */
        suspend fun people(): List<VoiceWords.Who>

        /** Rings, and comes back when the call is over; false when it couldn't be rung. */
        suspend fun call(who: VoiceWords.Who): Boolean

        /**
         * Texts everyone where this phone is, without holding up the call; what to say about it, or null. Only the
         * first time.
         */
        suspend fun tellAll(): String?

        /** The phone's own calling app with [number] in it: only a person can press call for an emergency number. */
        fun dial(number: String)

        /** The emergency number where the phone is now. */
        val emergency: String
        /** Rings the first person when nothing is said. */
        val anyway: Boolean
    }

    enum class Said {
        YES,
        NO,
        EMERGENCY,
        STOP,
        NOTHING,
        OTHER,
    }

    companion object {
        private val HELP =
            setOf(
                "999",
                "112",
                "911",
                "000",
                "111",
                "ambulance",
                "police",
                "fire",
                "emergency",
                "emergencies",
                "paramedic",
                "paramedics",
            )
        private val END = setOf("stop", "cancel")

        fun said(heard: List<String>): Said {
            if (heard.isEmpty()) return Said.NOTHING
            for (h in heard) {
                val p = VoiceWords.plain(h)
                if (
                    p.replace(" ", "").contains("999") ||
                        p.contains("nine nine nine") ||
                        p.split(' ').any { it in HELP }
                )
                    return Said.EMERGENCY
            }
            for (h in heard) {
                val p = VoiceWords.plain(h)
                if (p.split(' ').any { it in END } || p == "never mind" || p == "go away") return Said.STOP
                VoiceWords.yes(h)?.let {
                    return if (it) Said.YES else Said.NO
                }
            }
            return Said.OTHER
        }

        /**
         * The number for the emergency services in country [iso] ("gb"); 112 reaches them from a mobile nearly
         * everywhere.
         */
        fun number(iso: String): String =
            when (iso.lowercase()) {
                "gb",
                "ie",
                "im",
                "je",
                "gg" -> "999"
                "us",
                "ca",
                "mx",
                "pr",
                "do",
                "cr",
                "pa",
                "bs",
                "jm",
                "ph" -> "911"
                "au" -> "000"
                "nz" -> "111"
                else -> "112"
            }

        /** The text sent to everyone chosen. */
        fun message(place: String?, link: String?, near: Int?): String =
            "SOS. I need help. This was sent from my phone." +
                (if (place != null) " I am near $place." else "") +
                (if (link != null) " Map: $link" + (if (near != null) " (within $near metres)" else "")
                else " My phone could not find where I am.")
    }

    var prompt by mutableStateOf("SOS")
        private set

    var who by mutableStateOf<VoiceWords.Who?>(null)
        private set

    /** Yes and No are for the question showing. */
    var asking by mutableStateOf(false)
        private set

    var over by mutableStateOf(false)
        private set

    /** Ringing someone, or the calling app is up. */
    var away by mutableStateOf(false)
        private set

    private var tap: CompletableDeferred<Said>? = null

    fun yes() {
        tap?.complete(Said.YES)
    }

    fun no() {
        tap?.complete(Said.NO)
    }

    fun emergency() {
        tap?.complete(Said.EMERGENCY)
    }

    private suspend fun ask(words: String): Said = coroutineScope {
        prompt = words
        asking = true
        val t = CompletableDeferred<Said>()
        tap = t
        val heard = async {
            phone.say(words)
            said(phone.hear())
        }
        select<Said> {
                t.onAwait {
                    heard.cancel()
                    it
                }
                heard.onAwait { it }
            }
            .also { asking = false }
    }

    private suspend fun tell(words: String) {
        prompt = words
        phone.say(words)
    }

    private suspend fun end(words: String) {
        who = null
        away = false
        tell(words)
        over = true
    }

    /** [first]: the emergency services were asked for by name. */
    suspend fun run(first: Boolean = false) {
        if (first && services()) return
        val people = phone.people()
        for ((i, w) in people.withIndex()) {
            who = w
            val name = w.name.substringBefore(' ')
            var a = ask((if (i == 0) "S O S. " else "") + "Shall I call $name?")
            if (a == Said.NOTHING || a == Said.OTHER)
                a =
                    ask(
                        "Shall I call $name? Say yes or no." +
                            if (i == 0 && phone.anyway) " If I hear nothing, I will call $name." else ""
                    )
            if (a == Said.EMERGENCY) {
                if (services()) return
                continue
            }
            if (a == Said.STOP) {
                end("Stopped. Nobody was called.")
                return
            }
            if (a == Said.NO || a != Said.YES && !(i == 0 && phone.anyway)) continue
            val told = phone.tellAll()
            tell("Calling $name." + if (told != null) " $told" else "")
            away = true
            val rang = phone.call(w)
            away = false
            if (rang) {
                val through = ask("Did you get through to $name?")
                if (through == Said.YES) {
                    end("Good.")
                    return
                }
                if (through == Said.STOP) {
                    end("Stopped.")
                    return
                }
                if (through == Said.EMERGENCY && services()) return
            } else tell("That didn't ring.")
        }
        who = null
        val n = phone.emergency.toList().joinToString(" ")
        val a = ask("Shall I call $n, for an ambulance, the police or the fire service?")
        // With nobody to ring and nothing said, the number is made ready: it still takes a press to call it.
        if (a == Said.YES || a == Said.EMERGENCY || a == Said.NOTHING && people.isEmpty()) {
            ready()
            return
        }
        end("Stopped.")
    }

    /** The emergency services, once that is agreed; false when it isn't. */
    private suspend fun services(): Boolean {
        who = null
        val n = phone.emergency.toList().joinToString(" ")
        val a = ask("Call $n now?")
        if (a == Said.NO || a == Said.STOP) return false
        ready()
        return true
    }

    private suspend fun ready() {
        val n = phone.emergency.toList().joinToString(" ")
        away = true
        phone.dial(phone.emergency)
        // The calling app is in front already, so nothing waits on this.
        tell("Press the green button to call $n.")
        val told = phone.tellAll()
        prompt = "Press the green button to call $n." + if (told != null) " $told" else ""
        over = true
    }
}
