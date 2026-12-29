// v2026.12.29
package art.kquinn.kuetv

import android.content.Context
import android.os.Process
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import okhttp3.Request

/**
 * Subtitles made on this device from the sound, for anything that carries none: live channels, catch-up and recordings
 * alike. English only. Nothing is sent anywhere: the words are worked out here, by a small model downloaded once.
 */
object AutoSubs {
    private const val FROM = "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetv-subtitles/"

    /** A words model: the file it is fetched as, and the folder it is kept in. */
    private class Model(val name: String, val encoder: String) {
        val files = listOf(encoder, "decoder.onnx", "joiner.onnx", "tokens.txt")
    }

    private val plain = Model("subtitle-model-en", "encoder.onnx")
    /**
     * The same one, with all that doesn't depend on the device worked out beforehand: ready in a seventh of the time.
     */
    private val quick = Model("subtitle-model-en-quick", "encoder.ort")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("player", Context.MODE_PRIVATE)

    private fun folder(context: Context, model: Model) =
        File(context.applicationContext.filesDir, if (model === plain) "subtitle-model" else model.name)

    private fun has(context: Context, model: Model): Boolean =
        model.files.all { File(folder(context, model), it).length() > 0 }

    /**
     * How often getting the quick one ready was begun and never ended. An engine that can't use a model closes the
     * whole app, so after the second time this device keeps to the plain one.
     */
    private fun begun(context: Context) = File(context.applicationContext.filesDir, "subtitle-model.begun")

    private fun best(context: Context): Model = if (begun(context).length() < 2) quick else plain

    /** The one to use now: until the best for this device is here, the one there was before. */
    private fun model(context: Context): Model? = listOf(best(context), plain).firstOrNull { has(context, it) }

    fun on(context: Context): Boolean = prefs(context).getBoolean("autoSubs", false)

    fun ready(context: Context): Boolean = model(context) != null

    /** How the download stands, for its row: a percentage, or -1 when none is going. */
    var progress by mutableIntStateOf(-1)
        private set

    var problem by mutableStateOf("")
        private set

    fun set(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("autoSubs", on).apply()
        Choices.touch()
        if (on && !ready(context)) download(context.applicationContext)
    }

    /** Room for a better model beside the one there is, and some to spare. */
    private const val ROOM = 300L * 1_048_576
    /** Opening KueTV is work enough for a TV: nothing more is fetched and unpacked straight after it. */
    private const val SETTLED_MS = 60_000L

    /**
     * A download cut short (KueTV closed, the TV switched off) starts again when KueTV opens; and a better model than
     * the one here is fetched, where there is room for both.
     */
    fun carryOn(context: Context) {
        if (!on(context) || has(context, best(context))) return
        if (!ready(context)) download(context.applicationContext)
        else if (context.filesDir.usableSpace > ROOM) improve(context.applicationContext)
    }

    /** For Sync: the switch, the same on the phone and the TV. Each fetches the words model for itself. */
    fun export(context: Context): String = if (on(context)) "on" else "-"

    fun import(context: Context, body: String) {
        if ((body == "on") != on(context)) set(context, body == "on")
    }

    fun download(context: Context) {
        if (progress >= 0) return
        progress = 0
        problem = ""
        byItself {
            runCatching { fetch(context, best(context)) { progress = it } }
                .onSuccess { Report.note("Made subtitles", "ready") }
                .onFailure {
                    problem = "Download failed"
                    Report.note("Made subtitles", "download failed: " + it.message)
                }
            progress = -1
            Choices.touch()
        }
    }

    private val improving = AtomicBoolean(false)

    /** Fetches a better model than the one in use, once KueTV has settled. It isn't waited for, so nothing is shown. */
    private fun improve(context: Context) {
        if (improving.getAndSet(true)) return
        byItself {
            Thread.sleep(SETTLED_MS)
            val got = runCatching { fetch(context, best(context)) {} }
            Report.note("Made subtitles", "a quicker model: " + (got.exceptionOrNull()?.message ?: "here"))
            improving.set(false)
        }
    }

    private fun byItself(what: () -> Unit) = Thread(what, "subtitle model").start()

    /**
     * Fetches [model] and puts it in its folder, all of it or nothing. [told] is given how much of it has come, in %.
     */
    private fun fetch(context: Context, model: Model, told: (Int) -> Unit) {
        val to = folder(context, model)
        val part = File(to.parentFile, "subtitle-model.part")
        try {
            part.deleteRecursively()
            part.mkdirs()
            val http = Provider.http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
            http.newCall(Request.Builder().url(FROM + model.name + ".zip").build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("the download answered " + r.code)
                val all = r.body.contentLength()
                var got = 0L
                val counted =
                    object : FilterInputStream(r.body.byteStream()) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int =
                            super.read(b, off, len).also { n ->
                                if (n > 0) {
                                    got += n
                                    if (all > 0) told((got * 100 / all).toInt().coerceIn(0, 100))
                                }
                            }
                    }
                ZipInputStream(counted.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        // Only the four files expected, by name.
                        if (entry.name in model.files) File(part, entry.name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            if (!model.files.all { File(part, it).length() > 0 }) throw IOException("the download was incomplete")
            to.deleteRecursively()
            if (!part.renameTo(to)) throw IOException("no room to keep it")
        } finally {
            part.deleteRecursively()
        }
    }

    // Listening

    private class Sound(val samples: FloatArray, val rate: Int)

    private val heard = LinkedBlockingQueue<Sound>()
    private val waitingMs = AtomicInteger(0)
    @Volatile private var worker: Thread? = null
    /** Goes up each time listening starts, so an earlier worker still finishing knows to stop. */
    private val turn = AtomicInteger(0)
    /** What the player's sound passes to; false costs nothing. */
    @Volatile
    var listening = false
        private set

    /** The words to show now; empty for none. */
    var words by mutableStateOf("")
        private set

    /**
     * Set while making subtitles is resting: the picture lost frames, or the words fell behind. It tries again after
     * [REST_MS], three times, and afresh on each channel or programme.
     */
    var tooSlow by mutableStateOf(false)
        private set

    private var rests = 0
    /** Whether it gave up for this programme. */
    val givenUp: Boolean
        get() = tooSlow && rests > 3

    const val REST_MS = 40_000L

    internal fun rest() {
        rests++
        tooSlow = true
        listening = false
    }

    /** After a rest: tried again, unless it has been given up for this programme. */
    fun again() {
        if (rests <= 3) tooSlow = false
    }

    /** Another channel or programme: tried from new. */
    fun fresh() {
        rests = 0
        tooSlow = false
    }

    /** Starts or stops making subtitles for what is playing. */
    fun listen(context: Context, wanted: Boolean) {
        if (wanted == listening) return
        listening = wanted
        words = ""
        if (!wanted) return
        val before = worker
        val app = context.applicationContext
        val mine = turn.incrementAndGet()
        worker =
            Thread(
                    {
                        runCatching { before?.join() }
                        if (listening && turn.get() == mine) work(app, mine)
                    },
                    "subtitles",
                )
                .apply {
                    priority = Thread.NORM_PRIORITY - 1
                    start()
                }
    }

    /** The picture is losing frames while subtitles are made: the picture comes first. */
    fun giveWay() {
        if (!listening) return
        rest()
        Report.note("Made subtitles", "resting: the picture was losing frames")
    }

    /** Paused: the words being read stay up. */
    @Volatile var held = false

    /** Goes up when the sound jumps, to another place or another stream. */
    private val jumps = AtomicInteger(0)

    /** The sound goes on from somewhere else: what was heard before it has nothing to do with it. */
    fun jumped() {
        heard.clear()
        waitingMs.set(0)
        jumps.incrementAndGet()
    }

    fun hear(samples: FloatArray, rate: Int) {
        heard.add(Sound(samples, rate))
        waitingMs.addAndGet(samples.size * 1000 / rate)
    }

    private fun work(context: Context, mine: Int) {
        // Behind the picture and the sound in the queue for the processor.
        runCatching { Process.setThreadPriority(6) }
        heard.clear()
        waitingMs.set(0)
        var engine: OnlineRecognizer? = kept
        kept = null
        var whole = false
        val from = System.currentTimeMillis()
        try {
            // A while on a TV, with nothing on screen to say so.
            if (engine == null) words = "Subtitles starting…"
            engine = engine ?: made(context)
            var stream = engine.createStream("")
            var rate = 0
            // What arrived while the model was loading has been and gone.
            heard.clear()
            waitingMs.set(0)
            var changedAt = 0L
            var behind = 0
            var before = ""
            // What the stretch being heard goes on from, so that its lines do too.
            var carried = ""
            var place = jumps.get()
            words = ""
            Report.note("Made subtitles", "listening, ready in " + (System.currentTimeMillis() - from) / 1000 + " s")
            var began = System.currentTimeMillis()
            var anySound = false
            var anyWords = false
            var told = false
            while (listening && turn.get() == mine) {
                val s = heard.poll(300, TimeUnit.MILLISECONDS)
                val now = System.currentTimeMillis()
                if (held) {
                    changedAt = now
                    if (!told) began = now
                }
                if (jumps.get() != place) {
                    place = jumps.get()
                    stream.release()
                    stream = engine.createStream("")
                    before = ""
                    carried = ""
                    words = ""
                }
                // For the report: whether the sound reaches here, and when the first words come.
                if (s != null) anySound = true
                if (!told && now - began > 20_000) {
                    told = true
                    if (!anySound) Report.note("Made subtitles", "no sound has reached them in 20 seconds")
                    else if (!anyWords) Report.note("Made subtitles", "sound heard, no words made out in 20 seconds")
                }
                if (s != null) {
                    waitingMs.addAndGet(-(s.samples.size * 1000 / s.rate))
                    // Fallen behind the sound: caught up by leaving some out. Again and again: this device is too slow.
                    if (waitingMs.get() > 4_000) {
                        heard.clear()
                        waitingMs.set(0)
                        behind++
                        Report.note("Made subtitles", "fell behind the sound")
                        if (behind >= 6) {
                            rest()
                            Report.note("Made subtitles", "resting: couldn't keep up with the sound")
                            break
                        }
                        continue
                    }
                    // Another channel, or another stream of it, can send its sound at another rate. The words library
                    // closes the whole app when the rate changes part way through, so each rate starts afresh.
                    if (rate != 0 && s.rate != rate) {
                        stream.release()
                        stream = engine.createStream("")
                        before = ""
                        carried = ""
                        Report.note("Made subtitles", "the sound went from $rate to ${s.rate}; started afresh")
                    }
                    rate = s.rate
                    stream.acceptWaveform(s.samples, s.rate)
                    while (listening && engine.isReady(stream)) engine.decode(stream)
                    val text = engine.getResult(stream).text
                    if (text.isNotBlank() && text != before) {
                        if (!anyWords) {
                            anyWords = true
                            Report.note(
                                "Made subtitles",
                                "first words " + (now - began) / 1000 + " s after listening began",
                            )
                        }
                        before = text
                        words = CaptionLines.last(carried + text)
                        changedAt = now
                    }
                    if (engine.isEndpoint(stream)) {
                        engine.reset(stream)
                        carried = CaptionLines.carried(carried + before)
                        before = ""
                    }
                }
                // Nothing said for a while: the words go.
                if (words.isNotEmpty() && now - changedAt > 4_000) {
                    words = ""
                    carried = ""
                }
            }
            stream.release()
            whole = true
        } catch (e: Throwable) {
            // A library that won't load is an Error, not an Exception.
            Report.note("Made subtitles", "stopped: " + e.javaClass.simpleName + " " + e.message)
            if (turn.get() == mine) rest()
        } finally {
            words = ""
            // Kept for three minutes, so the next channel's subtitles start at once; let go sooner when KueTV is left.
            val until = System.currentTimeMillis() + KEEP_MS
            if (whole)
                while (turn.get() == mine && System.currentTimeMillis() < until && Screen.visible) Thread.sleep(100)
            if (whole && turn.get() != mine) kept = engine else runCatching { engine?.release() }
        }
    }

    private fun made(context: Context): OnlineRecognizer {
        val model = model(context) ?: throw IOException("no words model here")
        val f = folder(context, model)
        val begun = begun(context)
        if (model === quick) begun.appendText("1")
        val engine =
            OnlineRecognizer(
                null,
                OnlineRecognizerConfig(
                    modelConfig =
                        OnlineModelConfig(
                            transducer =
                                OnlineTransducerModelConfig(
                                    File(f, model.encoder).path,
                                    File(f, "decoder.onnx").path,
                                    File(f, "joiner.onnx").path,
                                ),
                            tokens = File(f, "tokens.txt").path,
                            numThreads = 1,
                            // Said here, or the model is loaded twice: once only to find out.
                            modelType = "zipformer2",
                        ),
                    endpointConfig =
                        EndpointConfig(
                            EndpointRule(false, 2.0f, 0f),
                            EndpointRule(true, 0.7f, 0f),
                            EndpointRule(false, 0f, 14f),
                        ),
                    enableEndpoint = true,
                ),
            )
        if (model === quick) begun.delete()
        if (model === best(context))
            listOf(quick, plain).filter { it !== model }.forEach { folder(context, it).deleteRecursively() }
        return engine
    }

    /** The engine between one channel and the next, as making it takes a while. Each worker waits for the last. */
    @Volatile private var kept: OnlineRecognizer? = null
    const val KEEP_MS = 3 * 60_000L
}

/** Words as they are heard, set in lines that stay put as more arrive: the last two are shown. */
internal object CaptionLines {
    const val WIDTH = 40

    fun last(text: String, width: Int = WIDTH): String {
        val lines = ArrayList<String>()
        var line = StringBuilder()
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + word.length > width) {
                lines += line.toString()
                line = StringBuilder()
            }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines.takeLast(2).joinToString("\n")
    }

    /**
     * What of [text] the next stretch goes on from. A stretch can end anywhere, inside a word too: only one that begins
     * with a space begins a word. From the start of a line, so that no line breaks in another place.
     */
    fun carried(text: String): String = last(text).replace('\n', ' ')

    /** 16-bit sound of any number of channels as one channel, from -1 to 1. */
    fun mono(samples: ShortArray, channels: Int): FloatArray {
        val n = samples.size / channels
        return FloatArray(n) { i ->
            var sum = 0
            for (c in 0 until channels) sum += samples[i * channels + c]
            sum / (32768f * channels)
        }
    }
}

/** Passes the sound to [AutoSubs] on its way to the speakers; changes nothing. */
@OptIn(UnstableApi::class)
class CaptionProcessor(private val wanted: () -> Boolean) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (!wanted() || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) AudioProcessor.AudioFormat.NOT_SET
        else inputAudioFormat

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (AutoSubs.listening) {
            val shorts = inputBuffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val samples = ShortArray(shorts.remaining())
            shorts.get(samples)
            AutoSubs.hear(
                CaptionLines.mono(samples, inputAudioFormat.channelCount.coerceAtLeast(1)),
                inputAudioFormat.sampleRate,
            )
        }
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) = AutoSubs.jumped()
}
