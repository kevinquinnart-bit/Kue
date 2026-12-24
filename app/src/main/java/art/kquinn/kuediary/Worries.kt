// v2026.12.24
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
 * One worry. [words]: what was written, by the field's name in [Worries.STEPS]. [marks]: how likely and how strong, 0
 * to 100, by name ("sure", "strong", and each with "After"). [picks]: what was picked from a list. [step]: where it was
 * left. [done]: when it was finished (ms), or 0. [outcome]: 0 not said, 1 it didn't happen, 2 it did and was coped
 * with, 3 it did and was hard.
 */
data class Worry(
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

    fun say(name: String, text: String): Worry = copy(words = words + (name to text))

    fun rate(name: String, to: Int): Worry = copy(marks = marks + (name to to.coerceIn(0, 100)))

    /** [one] of a list picked, or taken off when it was. */
    fun pick(name: String, one: String): Worry =
        copy(picks = picks + (name to if (one in picked(name)) picked(name) - one else picked(name) + one))

    /** What to call it in a list. */
    val line: String
        get() =
            listOf("belief", "what").map { said(it).trim().replace(Regex("\\s+"), " ") }.firstOrNull { it.isNotEmpty() }
                ?: "A worry"
}

/** The worries, kept on this phone in their own file, behind the journal's lock, and in the backup with the journal. */
object Worries {
    /** A field to write in: its name in [Worry.words], its label and its hint. */
    class Field(val name: String, val label: String, val hint: String)

    /** A step: its question and the fields under it. */
    class Step(val title: String, val fields: List<Field>)

    val STEPS =
        listOf(
            Step("What happened?", listOf(Field("what", "", "Where, when, who with"))),
            Step(
                "What's the worry?",
                listOf(
                    Field("belief", "What I think will happen", "Say it as it sounds in your head"),
                    Field("meaning", "What that would mean for me", "The part that stings"),
                ),
            ),
            Step("How does it feel?", listOf(Field("feel", "Anything else", "In your own words"))),
            Step(
                "Is it true?",
                listOf(
                    Field("for", "What backs it up", "Facts, not guesses"),
                    Field("against", "What goes against it", "What doesn't fit"),
                ),
            ),
            Step(
                "How could it go?",
                listOf(
                    Field("worst", "Worst", "At its very worst"),
                    Field("best", "Best", "If it all went right"),
                    Field("likely", "Most likely", "Somewhere in between"),
                ),
            ),
            Step("What if it did happen?", listOf(Field("cope", "", "What I'd do, and who would help"))),
            Step(
                "Another way to see it",
                listOf(
                    Field("other", "What I'd say to a friend with this worry", "Be as kind as you would be to them")
                ),
            ),
            Step("A fairer thought", listOf(Field("fairer", "", "Something true that is easier to live with"))),
            Step("Can you do anything about it?", listOf(Field("plan", "", ""))),
            Step("How is it now?", emptyList()),
        )

    val FEELINGS =
        listOf(
            "Anxious",
            "Angry",
            "Low",
            "Hurt",
            "Disheartened",
            "Unwanted",
            "Embarrassed",
            "Frustrated",
            "Guilty",
            "Scared",
            "Overwhelmed",
        )
    val BODY =
        listOf(
            "Tight chest",
            "Racing heart",
            "Churning stomach",
            "Tense",
            "Restless",
            "Headache",
            "Tired",
            "Can't sleep",
        )
    val HABITS =
        listOf(
            "Guessing what others think",
            "Predicting the future",
            "Expecting the worst",
            "All or nothing",
            "Taking it personally",
            "Shoulds and musts",
        )
    val OUTCOMES = listOf("It didn't happen", "It happened, and I coped", "It happened, and it was hard")

    var all by mutableStateOf<Map<String, Worry>>(emptyMap())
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
                Report.note("worries couldn't be read: " + it.javaClass.simpleName)
                runCatching { f.copyTo(File(f.parentFile, "worries-unread-" + System.currentTimeMillis() + ".json")) }
            }
    }

    private fun file() = File(app.filesDir, "worries.json")

    fun of(id: String): Worry = all[id] ?: Worry(id)

    /** Changes a worry, saved as it is written. One with nothing in it yet isn't kept. */
    fun change(id: String, edit: (Worry) -> Worry) {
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

    /** Worries from a backup put in; one already here is replaced only by a newer one. */
    fun putBack(list: List<Worry>) {
        val now = merge(all, list)
        if (now == all) return
        all = now
        save()
    }

    private fun save() {
        waiting = true
        saving?.cancel()
        saving = scope.launch {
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
                Report.note("worries save: " + it.message)
            }
        Diary.keepDaily()
    }

    // With nothing of Android in it, tested on a computer

    fun merge(have: Map<String, Worry>, from: List<Worry>): Map<String, Worry> {
        val out = LinkedHashMap(have)
        for (w in from) if (!w.blank && w.updated > (out[w.id]?.updated ?: -1L)) out[w.id] = w
        return out
    }

    /** What the finished ones show, once there are two to go by. */
    fun summary(list: Collection<Worry>): List<String> {
        val out = ArrayList<String>()
        val known = list.filter { it.outcome > 0 }
        if (known.size > 1) out += "" + known.count { it.outcome == 1 } + " of " + known.size + " never happened."
        val rated = list.filter { it.done > 0 && it.mark("sure") >= 0 && it.mark("sureAfter") >= 0 }
        if (rated.size > 1)
            out +=
                "How likely they felt: " +
                    rated.sumOf { it.mark("sure") } / rated.size +
                    "% before, " +
                    rated.sumOf { it.mark("sureAfter") } / rated.size +
                    "% after."
        return out
    }

    /** What was put at step [n], as label and words, for the finished sheet. */
    fun answers(w: Worry, n: Int): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        fun add(label: String, text: String) {
            if (text.isNotBlank()) out += label to text.trim()
        }
        fun rating(label: String, name: String) {
            if (w.mark(name) >= 0) out += label to "" + w.mark(name) + "%"
        }
        if (n == 2) add("", w.picked("feelings").joinToString(", "))
        if (n == 6) add("My mind was", w.picked("habits").joinToString(", "))
        if (n == 8)
            add(
                "",
                when (w.said("control")) {
                    "now" -> "Yes, now"
                    "later" -> "Yes, later"
                    "no" -> "No, so I'll leave it be"
                    else -> ""
                },
            )
        for (f in STEPS[n].fields) add(if (f.name == "feel") "" else f.label, w.said(f.name))
        when (n) {
            1 -> rating("How likely it felt", "sure")
            2 -> {
                rating("How strong", "strong")
                add("In the body", w.picked("body").joinToString(", "))
            }
            9 -> {
                rating("How likely it feels", "sureAfter")
                rating("How strong", "strongAfter")
            }
        }
        return out
    }

    fun day(ms: Long): LocalDate = Say.local(ms).toLocalDate()

    // Kept as JSON

    fun json(w: Worry): JsonObject =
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

    fun worry(o: JsonObject): Worry =
        Worry(
            o["id"].asString,
            o["started"]?.asLong ?: 0L,
            o["updated"]?.asLong ?: 0L,
            (o["step"]?.asInt ?: 0).coerceIn(0, STEPS.size - 1),
            o["done"]?.asLong ?: 0L,
            (o["outcome"]?.asInt ?: 0).coerceIn(0, OUTCOMES.size),
            o.getAsJsonObject("words")?.entrySet().orEmpty().associate { it.key to it.value.asString },
            o.getAsJsonObject("marks")?.entrySet().orEmpty().associate { it.key to it.value.asInt },
            o.getAsJsonObject("picks")?.entrySet().orEmpty().associate { e ->
                e.key to e.value.asJsonArray.map { it.asString }
            },
        )

    fun toJson(list: Collection<Worry>): String {
        val out = JsonArray()
        for (w in list) out.add(json(w))
        return out.toString()
    }

    fun fromJson(text: String): Map<String, Worry> =
        JsonParser.parseString(text).asJsonArray.map { worry(it.asJsonObject) }.associateBy { it.id }
}
