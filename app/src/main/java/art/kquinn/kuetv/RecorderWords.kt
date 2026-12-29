// v2026.12.29
package art.kquinn.kuetv

// The subtitles the cloud recorder makes of its recordings: fetched as it makes them, and shown at their moment.

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.Player
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The subtitles of one recording, as far as the recorder has made them. They come a part at a time while it is still at
 * it, always from the start of the recording on.
 */
@Stable
internal class RecorderWords {
    /** [text] is on the screen from [fromMs] to [toMs] of the recording. */
    class Line(val fromMs: Long, val toMs: Long, val text: String)

    /** One answer: the lines after the last ones asked for, and up to where they go. */
    class Part(val toMs: Long, val whole: Boolean, val never: Boolean, val lines: List<Line>)

    private val lines = ArrayList<Line>()

    /** Up to where it is known what is said. */
    var toMs = 0L
        private set

    /** All of it is here. */
    var whole = false
        private set

    /** None will come, or no more. */
    var never by mutableStateOf(false)
        private set

    /** The recorder is still at it: more will come. */
    var coming by mutableStateOf(false)
        private set

    /** The recorder has said how far it is, or hasn't answered: known one way or the other. */
    var answered by mutableStateOf(false)
        private set

    /** What is being said now; empty for nothing. */
    var now by mutableStateOf("")
        private set

    /** The place being played is one the recorder has got to. */
    var showing by mutableStateOf(false)
        private set

    /** The place being played. */
    private var place = 0L

    val done: Boolean
        get() = whole || never

    fun add(part: Part) {
        val last = lines.lastOrNull()?.fromMs ?: -1
        lines += part.lines.filter { it.fromMs > last }
        toMs = maxOf(toMs, part.toMs)
        whole = part.whole
        never = part.never && lines.isEmpty()
        coming = !done
        answer()
    }

    /** The recorder didn't answer. [again]: it will be asked again. */
    fun missed(again: Boolean) {
        never = !again && lines.isEmpty()
        answer()
    }

    /** Whether the place being played is one it has got to is known together with the answer, not a moment later. */
    private fun answer() {
        at(place)
        answered = true
    }

    private fun after(ms: Long): Int {
        var a = 0
        var b = lines.size
        while (a < b) {
            val m = (a + b) / 2
            if (lines[m].fromMs <= ms) a = m + 1 else b = m
        }
        return a
    }

    fun knows(ms: Long): Boolean = !never && (whole || ms < toMs)

    /** Sets what is said at [ms], and gives how long that stands for, in the recording's own time. */
    fun at(ms: Long): Long {
        place = ms
        showing = knows(ms)
        val next = after(ms)
        val line = lines.getOrNull(next - 1)?.takeIf { showing && ms < it.toMs }
        now = line?.text.orEmpty()
        return (line?.toMs ?: lines.getOrNull(next)?.fromMs ?: Long.MAX_VALUE) - ms
    }

    companion object {
        fun read(text: String): Part {
            val o = JsonParser.parseString(text).asJsonObject
            return Part(
                o.get("to").asLong,
                o.get("whole")?.asBoolean ?: false,
                o.get("never")?.asBoolean ?: false,
                o.getAsJsonArray("lines").map { e ->
                    val x = e.asJsonArray
                    Line(x[0].asLong, x[1].asLong, x[2].asString)
                },
            )
        }
    }
}

/** How the recorder stands with making subtitles, for its row in Settings and the report. */
class WordsStatus(
    val on: Boolean,
    /** The recording it is at now; empty for none. */
    val now: String,
    val left: Int,
    /** Why it can't make any; empty when it can. */
    val why: String,
    /** The server itself: its memory, processors and the model used. */
    val server: String,
) {
    companion object {
        /** Null from a recorder of before it made any. */
        fun read(status: JsonObject): WordsStatus? = runCatching {
            val o = status.getAsJsonObject("words") ?: return null
            WordsStatus(
                o.get("on").asBoolean,
                o.get("now").asString,
                o.get("left").asInt,
                o.get("why").asString,
                o.get("memory").asString +
                    " MB, " +
                    o.get("free").asString +
                    " free, " +
                    o.get("cores").asString +
                    " × " +
                    o.get("kind").asString +
                    if (o.get("large").asBoolean) ", large model" else ", small model",
            )
        }
            .getOrNull()
    }
}

/**
 * Fetches what the recorder has made of the recording at [address], and the rest as it comes; null for anything that
 * isn't one of its recordings. Asked for only while subtitles are wanted.
 */
@Composable
internal fun recorderWords(subs: PlayerSubtitles, address: String): RecorderWords? {
    val context = subs.context
    val id = remember(address, CloudRecorder.changes) { CloudRecorder.idOf(context, address) } ?: return null
    val words = remember(id) { RecorderWords() }
    val wanted = subs.on && subs.english
    LaunchedEffect(words, wanted) {
        var missed = 0
        while (wanted && !words.done) {
            val part =
                withContext(Dispatchers.IO) { runCatching { CloudRecorder.words(context, id, words.toMs) }.getOrNull() }
            if (part != null) words.add(part) else words.missed(again = ++missed < TRIES)
            if (!words.done) delay(ASK_MS)
        }
        if (words.whole) Report.note("Recorder's subtitles", "all of them here, to " + words.toMs / 60_000 + " min")
        else if (words.never) Report.note("Recorder's subtitles", "none for this recording")
    }
    return words
}

/** Keeps [words] at what is being said in [player]. */
@Composable
internal fun FollowWords(words: RecorderWords?, player: Player) {
    LaunchedEffect(words, player) {
        while (words != null) {
            val stands = words.at(player.currentPosition) / player.playbackParameters.speed.coerceAtLeast(0.1f)
            // Never long: it may be wound to another place.
            delay(stands.toLong().coerceIn(10, LOOK_MS))
        }
    }
}

/** Settings › Watching › Subtitles: the switches for those made from the sound, here and by the recorder. */
@Composable
internal fun MadeSubtitlesRows() {
    val context = LocalContext.current
    FocusRow(
        "Make missing subtitles",
        {
            if (!AutoSubs.on(context)) AutoSubs.set(context, true)
            else if (!AutoSubs.ready(context) && AutoSubs.progress < 0) AutoSubs.download(context.applicationContext)
            else AutoSubs.set(context, false)
        },
        look = Look.OTHER,
        switch = remember(Choices.changes) { AutoSubs.on(context) },
        below =
            if (AutoSubs.progress >= 0) "Downloading " + AutoSubs.progress + "%"
            else if (AutoSubs.on(context) && !AutoSubs.ready(context))
                AutoSubs.problem.ifEmpty { "Not downloaded" } + " · OK to try again"
            else "For live TV, films and recordings · English",
    )
    RecorderWordsRow()
}

/** The recorder's own switch for making them, on every device alike; nothing without a recorder. */
@Composable
private fun RecorderWordsRow() {
    val context = LocalContext.current
    if (!remember(CloudRecorder.changes) { CloudRecorder.isSet(context) }) return
    val scope = rememberCoroutineScope()
    var asked by remember { mutableIntStateOf(0) }
    val answer by
        produceState<Result<WordsStatus?>?>(null, CloudRecorder.changes, asked) {
            value = withContext(Dispatchers.IO) { runCatching { CloudRecorder.status(context).words } }
        }
    val stands = answer?.getOrNull()
    FocusRow(
        "Subtitles for cloud recordings",
        {
            scope.launch {
                if (stands != null) withContext(Dispatchers.IO) { CloudRecorder.makeWords(context, !stands.on) }
                asked++
            }
        },
        look = Look.OTHER,
        switch = stands?.on,
        below =
            when {
                answer == null -> "Asking the recorder…"
                answer?.isFailure == true -> "The recorder isn't answering · OK to try again"
                stands == null -> "Once the recorder has updated itself, within the hour"
                !stands.on -> "Made by the recorder, ready before you watch · English"
                stands.why.isNotEmpty() -> "Not made: " + stands.why
                stands.now.isNotEmpty() -> "Being made: " + stands.now
                stands.left == 1 -> "1 recording to go"
                stands.left > 0 -> stands.left.toString() + " recordings to go"
                else -> "Ready for every recording · English"
            },
    )
}

/** Between one asking and the next, while the recorder is still making them. */
private const val ASK_MS = 12_000L
/** So often without an answer, and it isn't asked again for this recording. */
private const val TRIES = 5
private const val LOOK_MS = 200L
