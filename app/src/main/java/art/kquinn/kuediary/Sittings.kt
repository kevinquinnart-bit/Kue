// v2026.12.27
package art.kquinn.kuediary

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One sitting of Mindfulness. [words]: what was said or written, by the name of what was asked ([Sittings.PRINTED]).
 * [marks]: how high the sun was, 0 to 100, at the start ("sun") and the end ("sunAfter"). [step]: how far it got.
 * [done]: when it was finished (ms), or 0. [outcome]: how a worry in it turned out: 0 not said, 1 it didn't happen, 2
 * it did and was coped with, 3 it did and was hard. [picks]: what was picked from lists in worries kept before
 * Mindfulness, which are kept as they were.
 */
data class Sitting(
    val id: String,
    val started: Long = 0L,
    val updated: Long = 0L,
    val step: Int = 0,
    val done: Long = 0L,
    val outcome: Int = 0,
    val words: Map<String, String> = emptyMap(),
    val marks: Map<String, Int> = emptyMap(),
    val picks: Map<String, List<String>> = emptyMap(),
) {
    val blank: Boolean
        get() = words.values.all { it.isBlank() } && marks.isEmpty() && picks.values.all { it.isEmpty() }

    fun said(name: String): String = words[name].orEmpty()

    fun mark(name: String): Int = marks[name] ?: -1

    fun picked(name: String): List<String> = picks[name].orEmpty()

    fun say(name: String, text: String): Sitting = copy(words = words + (name to text))

    fun rate(name: String, to: Int): Sitting = copy(marks = marks + (name to to.coerceIn(0, 100)))

    /** Something in it was weighing on the person. */
    val heavy: Boolean
        get() = said("weigh") == "yes" || said("belief").isNotBlank()

    /** What to call it in a list. */
    val line: String
        get() =
            listOf("mind", "belief", "what", "well", "treat")
                .map { said(it).trim().replace(Regex("\\s+"), " ") }
                .firstOrNull { it.isNotEmpty() } ?: "A quiet one"
}

/**
 * The sittings, kept on this phone in their own file (worries.json, from when it held worries alone), behind the
 * journal's lock, and in the backup with the journal.
 */
object Sittings {
    /**
     * What comes next, one thing at a time. Somebody with nothing weighing on them isn't asked about it, and there is
     * no suggestion when this week already has one ([treated]).
     */
    fun path(s: Sitting, treated: Boolean): List<String> = buildList {
        add("sun")
        add("mind")
        add("weigh")
        if (s.heavy) addAll(listOf("belief", "known", "other", "fairer", "plan"))
        add("well")
        if (!treated || s.said("treat").isNotBlank()) add("treat")
        add("sunAfter")
    }

    /** What was said, as it reads on the finished page: its name in [Sitting.words] and what is printed over it. */
    val PRINTED =
        listOf(
            "mind" to "On my mind",
            "what" to "What happened",
            "belief" to "The worry",
            "meaning" to "What that would mean",
            "feel" to "How it felt",
            "known" to "What I know, and what I'm guessing",
            "for" to "What backs it up",
            "against" to "What goes against it",
            "worst" to "The worst it could be",
            "best" to "The best",
            "likely" to "Most likely",
            "cope" to "If it did happen",
            "other" to "What I'd say to a friend",
            "fairer" to "A fairer way to put it",
            "plan" to "One small thing",
            "well" to "What went right",
            "treat" to "Something for me",
            "learned" to "What I learned",
        )

    val OUTCOMES = listOf("It didn't happen", "It happened, and I coped", "It happened, and it was hard")

    var all by mutableStateOf<Map<String, Sitting>>(emptyMap())
        private set

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saving: Job? = null
    @Volatile private var waiting = false

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val f = file()
        if (!f.exists()) return
        runCatching { all = fromJson(f.readText()) }
            .onFailure {
                // Never written over: a file that can't be read is put aside.
                Report.note("sittings couldn't be read: " + it.javaClass.simpleName)
                runCatching { f.copyTo(File(f.parentFile, "worries-unread-" + System.currentTimeMillis() + ".json")) }
            }
    }

    private fun file() = File(app.filesDir, "worries.json")

    fun of(id: String): Sitting = all[id] ?: Sitting(id)

    /** Changes a sitting, saved as it is written. One with nothing in it yet isn't kept. */
    fun change(id: String, edit: (Sitting) -> Sitting) {
        val old = of(id)
        val new = edit(old)
        if (new == old || (id !in all && new.blank)) return
        val now = System.currentTimeMillis()
        all = all + (id to new.copy(updated = now, started = if (new.started > 0) new.started else now))
        save()
    }

    fun delete(id: String) {
        if (id !in all) return
        all = all - id
        save()
    }

    /** Sittings from a backup put in; one already here is replaced only by a newer one. */
    fun putBack(list: List<Sitting>) {
        val now = merge(all, list)
        if (now == all) return
        all = now
        save()
    }

    private fun save() {
        waiting = true
        saving?.cancel()
        saving =
            scope.launch {
                delay(600)
                saveNow()
            }
    }

    /** Writes any change still waiting. Safe to call at any time. */
    @Synchronized
    fun saveNow() {
        if (!waiting) return
        waiting = false
        val snapshot = all
        runCatching {
                val f = file()
                val tmp = File(f.parentFile, f.name + ".new")
                tmp.writeText(toJson(snapshot.values))
                if (!tmp.renameTo(f)) {
                    f.delete()
                    check(tmp.renameTo(f)) { "couldn't be put in place" }
                }
            }
            .onFailure {
                waiting = true
                Report.note("sittings save: " + it.message)
            }
        Diary.keepDaily()
    }

    // With nothing of Android in it, tested on a computer

    fun merge(have: Map<String, Sitting>, from: List<Sitting>): Map<String, Sitting> {
        val out = LinkedHashMap(have)
        for (w in from) if (!w.blank && w.updated > (out[w.id]?.updated ?: -1L)) out[w.id] = w
        return out
    }

    private const val DAY = 86_400_000L

    /**
     * The worry to ask after: finished a few days ago and not heard of since; the oldest first, none over two months.
     */
    fun askAfter(list: Collection<Sitting>, now: Long): Sitting? =
        list
            .filter { it.done > 0 && it.outcome == 0 && it.said("belief").isNotBlank() }
            .filter { now - it.done in 4 * DAY..60 * DAY }
            .minByOrNull { it.done }

    /** How worries have turned out, once there are two to go by. */
    fun turnedOut(list: Collection<Sitting>): String {
        val known = list.filter { it.outcome > 0 }
        return if (known.size < 2) ""
        else "" + known.count { it.outcome == 1 } + " of your " + known.size + " worries never happened."
    }

    /** What to say as the sitting ends, from where the sun was and is. */
    fun closing(s: Sitting): String {
        val before = s.mark("sun")
        val after = s.mark("sunAfter")
        return when {
            before < 0 || after < 0 -> "That's it said."
            after - before >= 5 -> "Your sun's come up a little."
            before - after >= 5 ->
                "Your sun's gone down a bit. That happens when things are looked at. Be good to yourself today."
            after >= 70 -> "Still shining."
            else -> "It hasn't moved, and that's all right. It's off your chest and on the page."
        }
    }

    /** How high the sun was on [day]: the last sitting's, or the mood kept in the journal before; -1 for not said. */
    fun sun(list: Collection<Sitting>, moods: Map<LocalDate, JournalDay>, day: LocalDate): Int =
        list
            .filter { it.started > 0 && day(it.started) == day }
            .sortedByDescending { it.started }
            .firstNotNullOfOrNull { s -> listOf("sunAfter", "sun").map { s.mark(it) }.firstOrNull { it >= 0 } }
            ?: moods[day]?.mood?.takeIf { it in 1..5 }?.let { it * 20 - 10 }
            ?: -1

    /** The finished page: what is printed, and what was said under it. */
    fun answers(s: Sitting): List<Pair<String, String>> =
        PRINTED.mapNotNull { (name, printed) ->
            val said = s.said(name).trim()
            val picked = if (name == "feel") (s.picked("feelings") + s.picked("body")).joinToString(", ") else ""
            val both = listOf(picked, said).filter { it.isNotEmpty() }.joinToString("\n")
            if (both.isEmpty()) null else printed to both
        }

    fun day(ms: Long): LocalDate = Say.local(ms).toLocalDate()

    // Kept as JSON

    fun json(w: Sitting): JsonObject =
        JsonObject().apply {
            addProperty("id", w.id)
            addProperty("started", w.started)
            addProperty("updated", w.updated)
            addProperty("step", w.step)
            addProperty("done", w.done)
            addProperty("outcome", w.outcome)
            val words = JsonObject()
            for ((k, v) in w.words) words.addProperty(k, v)
            add("words", words)
            val marks = JsonObject()
            for ((k, v) in w.marks) marks.addProperty(k, v)
            add("marks", marks)
            val picks = JsonObject()
            for ((k, list) in w.picks) {
                val some = JsonArray()
                for (one in list) some.add(one)
                picks.add(k, some)
            }
            add("picks", picks)
        }

    fun sitting(o: JsonObject): Sitting =
        Sitting(
            o["id"].asString,
            o["started"]?.asLong ?: 0L,
            o["updated"]?.asLong ?: 0L,
            (o["step"]?.asInt ?: 0).coerceAtLeast(0),
            o["done"]?.asLong ?: 0L,
            (o["outcome"]?.asInt ?: 0).coerceIn(0, OUTCOMES.size),
            o.getAsJsonObject("words")?.entrySet().orEmpty().associate { it.key to it.value.asString },
            o.getAsJsonObject("marks")?.entrySet().orEmpty().associate { it.key to it.value.asInt },
            o.getAsJsonObject("picks")?.entrySet().orEmpty().associate { e ->
                e.key to e.value.asJsonArray.map { it.asString }
            },
        )

    fun toJson(list: Collection<Sitting>): String {
        val out = JsonArray()
        for (w in list) out.add(json(w))
        return out.toString()
    }

    fun fromJson(text: String): Map<String, Sitting> =
        JsonParser.parseString(text).asJsonArray.map { sitting(it.asJsonObject) }.associateBy { it.id }
}
