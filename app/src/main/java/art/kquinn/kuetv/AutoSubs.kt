package art.kquinn.kuetv

// v1 (22 December 2026, Kevin: the provider's channels carry no subtitles, and his wife is hard of hearing)

import android.content.Context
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
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream

/**
 * Subtitles made on this device from the sound, for anything that carries none: live channels, catch-up and recordings
 * alike. English only. Nothing is sent anywhere: the words are worked out here, by a small model downloaded once.
 */
object AutoSubs {
    private const val MODEL = "https://github.com/kevinquinnart-bit/Kue/releases/download/kuetv-subtitles/subtitle-model-en.zip"
    private val files = listOf("encoder.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("player", Context.MODE_PRIVATE)
    private fun folder(context: Context) = File(context.applicationContext.filesDir, "subtitle-model")

    fun on(context: Context): Boolean = prefs(context).getBoolean("autoSubs", false)
    fun ready(context: Context): Boolean = files.all { File(folder(context), it).length() > 0 }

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

    fun download(context: Context) {
        if (progress >= 0) return
        progress = 0
        problem = ""
        Thread({
            val to = folder(context)
            val part = File(to.parentFile, "subtitle-model.part")
            try {
                part.deleteRecursively()
                part.mkdirs()
                val http = Provider.http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
                http.newCall(Request.Builder().url(MODEL).build()).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("the download answered " + r.code)
                    val all = r.body.contentLength()
                    var got = 0L
                    val counted = object : java.io.FilterInputStream(r.body.byteStream()) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { n ->
                            if (n > 0) { got += n; if (all > 0) progress = (got * 100 / all).toInt().coerceIn(0, 100) }
                        }
                    }
                    ZipInputStream(counted.buffered()).use { zip ->
                        while (true) {
                            val entry = zip.nextEntry ?: break
                            // Only the four files expected, by name.
                            if (entry.name in files) File(part, entry.name).outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
                if (!files.all { File(part, it).length() > 0 }) throw java.io.IOException("the download was incomplete")
                to.deleteRecursively()
                if (!part.renameTo(to)) throw java.io.IOException("no room to keep it")
                Report.note("Made subtitles", "ready")
            } catch (e: Exception) {
                part.deleteRecursively()
                problem = "Download failed"
                Report.note("Made subtitles", "download failed: " + e.message)
            }
            progress = -1
            Choices.touch()
        }, "subtitle model").start()
    }

    // ---- Listening ---------------------------------------------------------------------------------------------

    private class Sound(val samples: FloatArray, val rate: Int)
    private val heard = LinkedBlockingQueue<Sound>()
    private val waitingMs = AtomicInteger(0)
    @Volatile private var worker: Thread? = null
    /** Goes up each time listening starts, so an earlier worker still finishing knows to stop. */
    private val turn = AtomicInteger(0)
    /** What the player's sound passes to; false costs nothing. */
    @Volatile var listening = false
        private set
    /** The words to show now; empty for none. */
    var words by mutableStateOf("")
        private set
    /** Set when this device can't keep up, so it stops trying until KueTV is opened again. */
    var tooSlow by mutableStateOf(false)
        private set

    /** Starts or stops making subtitles for what is playing. */
    fun listen(context: Context, wanted: Boolean) {
        if (wanted == listening) return
        listening = wanted
        words = ""
        if (!wanted) return
        val before = worker
        val app = context.applicationContext
        val mine = turn.incrementAndGet()
        worker = Thread({ runCatching { before?.join() }; if (listening && turn.get() == mine) work(app, mine) }, "subtitles").apply { priority = Thread.NORM_PRIORITY - 1; start() }
    }

    fun hear(samples: FloatArray, rate: Int) {
        heard.add(Sound(samples, rate))
        waitingMs.addAndGet(samples.size * 1000 / rate)
    }

    private fun work(context: Context, mine: Int) {
        heard.clear()
        waitingMs.set(0)
        var engine: OnlineRecognizer? = null
        try {
            val f = folder(context)
            engine = OnlineRecognizer(
                null,
                OnlineRecognizerConfig(
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(File(f, "encoder.onnx").path, File(f, "decoder.onnx").path, File(f, "joiner.onnx").path),
                        tokens = File(f, "tokens.txt").path, numThreads = 2,
                    ),
                    endpointConfig = EndpointConfig(EndpointRule(false, 2.0f, 0f), EndpointRule(true, 0.7f, 0f), EndpointRule(false, 0f, 14f)),
                    enableEndpoint = true,
                ),
            )
            val stream = engine.createStream("")
            // What arrived while the model was loading has been and gone.
            heard.clear()
            waitingMs.set(0)
            var changedAt = 0L
            var behind = 0
            var before = ""
            Report.note("Made subtitles", "listening")
            while (listening && turn.get() == mine) {
                val s = heard.poll(300, TimeUnit.MILLISECONDS)
                val now = System.currentTimeMillis()
                if (s != null) {
                    waitingMs.addAndGet(-(s.samples.size * 1000 / s.rate))
                    // Fallen behind the sound: caught up by leaving some out. Again and again: this device is too slow.
                    if (waitingMs.get() > 4_000) {
                        heard.clear()
                        waitingMs.set(0)
                        behind++
                        Report.note("Made subtitles", "fell behind the sound")
                        if (behind >= 6) { tooSlow = true; listening = false; Report.note("Made subtitles", "stopped: too slow on this device"); break }
                        continue
                    }
                    stream.acceptWaveform(s.samples, s.rate)
                    while (listening && engine.isReady(stream)) engine.decode(stream)
                    val text = engine.getResult(stream).text.trim()
                    if (text.isNotEmpty() && text != before) { before = text; words = CaptionLines.last(text); changedAt = now }
                    if (engine.isEndpoint(stream)) { engine.reset(stream); before = "" }
                }
                // Nothing said for a while: the words go.
                if (words.isNotEmpty() && now - changedAt > 4_000) words = ""
            }
            stream.release()
        } catch (e: Throwable) {
            // A library that won't load is an Error, not an Exception.
            Report.note("Made subtitles", "stopped: " + e.javaClass.simpleName + " " + e.message)
            if (turn.get() == mine) listening = false
        } finally {
            words = ""
            runCatching { engine?.release() }
        }
    }
}

/** Words as they are heard, set in lines that stay put as more arrive: the last two are shown. */
internal object CaptionLines {
    const val WIDTH = 40

    fun last(text: String, width: Int = WIDTH): String {
        val lines = ArrayList<String>()
        var line = StringBuilder()
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + word.length > width) { lines += line.toString(); line = StringBuilder() }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines.takeLast(2).joinToString("\n")
    }

    /** 16-bit sound of any number of channels as one channel, from -1 to 1. */
    fun mono(samples: ShortArray, channels: Int): FloatArray {
        val n = samples.size / channels
        return FloatArray(n) { i -> var sum = 0; for (c in 0 until channels) sum += samples[i * channels + c]; sum / (32768f * channels) }
    }
}

/** Passes the sound to [AutoSubs] on its way to the speakers; changes nothing. */
@OptIn(UnstableApi::class)
class CaptionProcessor(private val wanted: () -> Boolean) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (!wanted() || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) AudioProcessor.AudioFormat.NOT_SET else inputAudioFormat

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (AutoSubs.listening) {
            val shorts = inputBuffer.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
            val samples = ShortArray(shorts.remaining())
            shorts.get(samples)
            AutoSubs.hear(CaptionLines.mono(samples, inputAudioFormat.channelCount.coerceAtLeast(1)), inputAudioFormat.sampleRate)
        }
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }
}
