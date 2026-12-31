// v2026.12.31
package kue.parts.sounds

import android.media.audiofx.SoundEffects
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.datasource.DataSource
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.Runnable
import java.lang.Thread
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.Volatile
import kotlin.math.log2
import kotlinx.cinterop.get
import kotlinx.cinterop.set
import kue.base.Phone
import kue.parts.media.Engine
import kue.parts.media.Told
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioEngineConfigurationChangeNotification
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioUnitTimePitch
import platform.AVFAudio.sampleRate
import platform.AVFAudio.setActive
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.darwin.NSObjectProtocol

/**
 * Plays songs, episodes and books. Each is read a little ahead of what is heard, goes through whatever shapes the
 * sound, and is handed to the iPhone's sound engine; the next one's first sound is handed over straight after the last
 * one's end, so there is no gap. A radio station, which never ends, is played by the iPhone's own player instead.
 */
internal class SoundEngine(private val way: DataSource.Way, given: List<AudioProcessor>) : Engine {
    @Volatile override var session = 0
    private val shapes = listOf(Depth { SoundEffects.of(session) }) + given
    override var told: Told? = null
    private val main = Handler(Looper.getMainLooper())
    private val engine = AVAudioEngine()
    private val node = AVAudioPlayerNode()
    private val pace = AVAudioUnitTimePitch()
    private val rate = AVAudioSession.sharedInstance().sampleRate.let { if (it in 8000.0..96000.0) it else 44100.0 }
    private val form = AVAudioFormat(standardFormatWithSampleRate = rate, channels = 2u)
    private var station: Station? = null

    /** One thing's sound as it was handed over: where in the line it begins and ends, in frames. */
    private class Stretch(val item: MediaItem, val begins: Long, val from: Long, val length: Long) {
        var ends = Long.MAX_VALUE
    }

    // Shared with the thread that reads, under the lock
    private val gate = NSCondition()
    private var job: Pair<MediaItem, Long>? = null
    private var next: MediaItem? = null
    private var ready: Pair<MediaItem, Decoder>? = null
    private val stretches = ArrayList<Stretch>()
    private var given = 0L
    private var waiting = 0L
    private var turn = 0
    private var shut = false
    private var over = false

    /** What is being read now, so that it can be stopped even while it waits for the internet. */
    @Volatile private var bytes: Bytes? = null

    // The main thread's own
    private var playing = false
    private var loaded = false
    private var began = false
    private var shown: Stretch? = null
    private var held = 0L
    private var hungry = false
    private var watch: NSObjectProtocol? = null

    override var volume = 1f
        set(to) {
            field = to
            node.volume = to
            station?.volume = to
        }

    override var speed = 1f
        set(to) {
            field = to
            pace.rate = to
            pace.bypass = to == 1f && pitch == 1f
            station?.speed = to
        }

    override var pitch = 1f
        set(to) {
            field = to
            // An iPhone counts it in hundredths of a semitone.
            pace.pitch = 1200 * log2(to.coerceIn(0.25f, 4f))
            pace.bypass = to == 1f && speed == 1f
        }

    init {
        engine.attachNode(node)
        engine.attachNode(pace)
        pace.bypass = true
        // Headphones put in or taken out: the phone stops the engine, and it is started again where it was.
        watch =
            NSNotificationCenter.defaultCenter.addObserverForName(
                AVAudioEngineConfigurationChangeNotification,
                engine,
                NSOperationQueue.mainQueue,
            ) {
                val s = shown
                if (loaded && s != null) load(s.item, position)
            }
        Thread { work() }.start()
    }

    private var joined = false

    /** Joined to the phone's own sound with the first thing there is to play: it is slow to answer as an app opens. */
    private fun connect() {
        if (joined) return
        joined = true
        engine.connect(node, pace, form)
        engine.connect(pace, engine.mainMixerNode, form)
    }

    private inline fun <T> alone(what: () -> T): T {
        gate.lock()
        try {
            return what()
        } finally {
            gate.unlock()
        }
    }

    // What the player asks

    override fun load(item: MediaItem, at: Long) {
        connect()
        halt()
        loaded = true
        held = at
        alone {
            job = item to at
            next = null
            gate.broadcast()
        }
        tick()
    }

    /** Everything handed over is dropped, and what was being read is let go of. */
    private fun halt() {
        station?.close()
        station = null
        main.removeCallbacksAndMessages(null)
        alone {
            turn++
            job = null
            stretches.clear()
            given = 0
            waiting = 0
            over = false
            // One waiting for the internet is let go of; one on the phone is only a moment from noticing.
            (bytes as? WebBytes)?.let { b -> Thread { b.close() }.start() }
            gate.broadcast()
        }
        node.stop()
        shown = null
        began = false
        hungry = false
    }

    override fun lineUp(next: MediaItem?) {
        val s = shown
        // Another had already been handed over to come after this one: what is ahead is read again.
        val taken = alone { stretches.lastOrNull()?.item }
        if (s != null && taken != null && taken !== s.item && taken !== next) load(s.item, position)
        alone {
            if (this.next === next) return
            this.next = next
            if (ready?.first !== next) {
                ready?.second?.let { d -> Thread { d.close() }.start() }
                ready = null
            }
            gate.broadcast()
        }
    }

    override fun play() {
        playing = true
        station?.play() ?: go()
        tick()
    }

    private fun go() {
        if (!loaded || !playing || !began) return
        if (!engine.running) {
            AVAudioSession.sharedInstance().setActive(true, null)
            engine.prepare()
            if (!engine.startAndReturnError(null)) return
        }
        if (!node.playing) node.play()
    }

    override fun pause() {
        playing = false
        held = position
        station?.pause()
        if (node.playing) node.pause()
        // Left on for a moment, so that playing again starts at once.
        main.postDelayed(rest, 20_000)
    }

    private val rest = Runnable { if (!playing && engine.running) engine.pause() }

    override fun seek(at: Long) {
        station?.let {
            return it.seek(at)
        }
        val item = shown?.item ?: alone { job?.first ?: stretches.firstOrNull()?.item } ?: return
        val after = alone { next }
        load(item, at)
        lineUp(after)
    }

    override fun stop() {
        halt()
        loaded = false
        playing = false
        alone {
            ready?.second?.let { d -> Thread { d.close() }.start() }
            ready = null
            next = null
        }
        if (engine.running) engine.pause()
    }

    override fun close() {
        stop()
        alone {
            shut = true
            gate.broadcast()
        }
        watch?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        watch = null
        engine.stop()
        for (s in shapes) s.reset()
    }

    // Where it has got to

    /** How many frames of the line have been heard. */
    private fun heard(): Long {
        val t = node.lastRenderTime ?: return -1
        val p = node.playerTimeForNodeTime(t) ?: return -1
        return p.sampleTime
    }

    private fun ms(frames: Long) = (frames * 1000 / rate).toLong()

    override val position: Long
        get() {
            station?.let {
                return it.position
            }
            val s = shown ?: return held
            val h = heard()
            if (h < 0) return held
            return ms(s.from + (h - s.begins).coerceIn(0, s.ends - s.begins)).also { held = it }
        }

    override val duration: Long
        get() = station?.duration ?: (shown ?: alone { stretches.firstOrNull() })?.let { ms(it.length) } ?: 0L

    override val buffered: Long
        get() {
            station?.let {
                return it.position
            }
            val b = bytes ?: return position
            if (b.size <= 0 || duration <= 0) return position
            val at = (b.size * position / duration).coerceIn(0, b.size - 1)
            return position + b.ahead(at) * duration / b.size
        }

    override val live: Boolean
        get() = station != null

    /** Looks at what is being heard a few times a second, and says when another has begun, or the last has ended. */
    private fun tick() {
        main.removeCallbacks(look)
        main.post(look)
    }

    private val look =
        object : Runnable {
            override fun run() {
                if (!loaded || station != null) return
                look()
                main.postDelayed(this, if (playing) 60 else 400)
            }
        }

    private fun look() {
        val h = heard()
        val here = alone { stretches.lastOrNull { it.begins <= maxOf(h, 0) } }
        if (here != null && here !== shown) {
            val was = shown
            shown = here
            if (was != null) told?.moved() else told?.known()
        }
        val s = shown ?: return
        val last = alone { over && stretches.lastOrNull() === s && s.ends != Long.MAX_VALUE }
        if (last && h >= s.ends) {
            held = ms(s.length.takeIf { it > 0 } ?: (s.from + s.ends - s.begins))
            node.pause()
            loaded = false
            told?.ended()
            return
        }
        val ahead = alone { given } - maxOf(h, 0)
        if (playing && began && !hungry && ahead <= 0 && !last) {
            hungry = true
            told?.waiting()
        } else if (hungry && (ahead > rate / 2 || last)) {
            hungry = false
            told?.ready()
        }
    }

    // The thread that reads

    private fun open(item: MediaItem): Decoder {
        val uri = item.localConfiguration?.uri ?: throw IOException("nothing to play")
        val b: Bytes =
            if (uri.scheme == "http" || uri.scheme == "https") {
                val w = WebBytes(uri, way, way.keep?.folder ?: File(Phone.app.cacheDir, "sounds"))
                bytes = w
                w.head()
                if (w.endless) {
                    w.close()
                    throw Endless()
                }
                w
            } else {
                val file =
                    if (uri.scheme == "file" || uri.scheme == null) File(uri.path.orEmpty())
                    else kue.base.Picked.file(uri)
                if (file == null || !file.exists()) throw FileNotFoundException(uri.toString())
                FileBytes(file)
            }
        bytes = b
        try {
            return Decoder(b, rate.toInt())
        } catch (e: Exception) {
            b.close()
            throw e
        }
    }

    private class Endless : Exception()

    private fun work() {
        while (true) {
            val (item, at, mine) =
                alone {
                    while (job == null && !shut) gate.wait()
                    if (shut) return
                    val j = job!!
                    job = null
                    Triple(j.first, j.second, turn)
                }
            try {
                run(item, at, mine)
            } catch (e: Endless) {
                Phone.onMain { if (alone { mine == turn }) tune(item) }
            } catch (e: Exception) {
                // Stopped by a new thing to play: not a fault.
                if (alone { mine != turn || shut }) continue
                val why =
                    if (e is Decoder.Unreadable)
                        PlaybackException(e.message, e, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)
                    else WebBytes.trouble(e)
                Phone.onMain {
                    if (alone { mine == turn }) {
                        halt()
                        loaded = false
                        told?.failed(why)
                    }
                }
            }
        }
    }

    /** A station: the iPhone's own player, which knows how to wait for one. */
    private fun tune(item: MediaItem) {
        val s = Station(item, way) { told }
        s.volume = volume
        s.speed = speed
        station = s
        if (playing) s.play()
    }

    private fun run(first: MediaItem, at: Long, mine: Int) {
        var item = first
        var from = at * rate.toLong() / 1000 + item.clippingConfiguration.startPositionMs * rate.toLong() / 1000
        var decoder = alone { ready?.takeIf { it.first === item }?.also { ready = null } }?.second ?: open(item)
        for (s in shapes) {
            s.configure(AudioProcessor.AudioFormat(rate.toInt(), 2, C.ENCODING_PCM_16BIT))
            s.flush()
        }
        if (from > 0) decoder.seek(from)
        val room = ByteArray(PIECE * 4)
        try {
            while (true) {
                var stretch = Stretch(item, alone { given }, from, decoder.length)
                alone {
                    if (mine != turn) return
                    stretches += stretch
                }
                val clip = item.clippingConfiguration
                val end = if (clip.endPositionMs > 0) clip.endPositionMs * rate.toLong() / 1000 else Long.MAX_VALUE
                var read = from
                while (true) {
                    val n = if (read >= end) 0 else decoder.read(room, minOf(PIECE.toLong(), end - read).toInt())
                    if (n == 0) break
                    read += n
                    if (!hand(shape(ByteBuffer.wrap(room, 0, n * 4).order(ByteOrder.nativeOrder())), mine)) return
                    readyNext(mine, decoder, read)
                }
                // A length only guessed at is now known.
                val after = alone { next }
                if (after == null) {
                    for (b in rest()) if (!hand(b, mine)) return
                }
                alone { stretch.ends = given }
                if (after == null) {
                    alone { over = true }
                    began(mine)
                    // Something may still be lined up before the last of this has been heard.
                    val late = alone {
                        while (mine == turn && !shut && next == null) gate.wait()
                        if (mine != turn || shut) return
                        over = false
                        for (s in shapes) s.flush()
                        next!!
                    }
                    decoder.close()
                    item = late
                } else {
                    decoder.close()
                    item = after
                }
                from = item.clippingConfiguration.startPositionMs * rate.toLong() / 1000
                decoder = alone { ready?.takeIf { it.first === item }?.also { ready = null } }?.second ?: open(item)
                if (from > 0) decoder.seek(from)
                alone { if (next === item) next = null }
            }
        } finally {
            decoder.close()
        }
    }

    /** Has the next one opened, its first sound on its way, before this one's end. */
    private fun readyNext(mine: Int, now: Decoder, read: Long) {
        val n = alone { if (mine == turn && ready == null) next else null } ?: return
        if (now.length > 0 && now.length - read > rate * 25) return
        val was = bytes
        val d = runCatching { open(n) }.getOrNull()
        bytes = was
        d ?: return
        alone { if (mine == turn && next === n && ready == null) ready = n to d else d.close() }
    }

    private fun shape(b: ByteBuffer): ByteBuffer {
        var now = b
        for (s in shapes) if (s.isActive()) {
            s.queueInput(now)
            now = s.getOutput()
        }
        return now
    }

    /** What the shapes still hold back, at the very end. */
    private fun rest(): List<ByteBuffer> {
        val out = ArrayList<ByteBuffer>()
        shapes.forEachIndexed { i, s ->
            if (!s.isActive()) return@forEachIndexed
            s.queueEndOfStream()
            var now = s.getOutput()
            if (!now.hasRemaining()) return@forEachIndexed
            for (t in shapes.drop(i + 1)) if (t.isActive()) {
                t.queueInput(now)
                now = t.getOutput()
            }
            // Copied, as the next one's answer may be written in the same place.
            out += ByteBuffer.wrap(ByteArray(now.remaining()).also { now.get(it) }).order(ByteOrder.nativeOrder())
        }
        return out
    }

    /**
     * Hands sound over, first waiting until less than half a second is still to be heard. False when no longer wanted.
     */
    private fun hand(b: ByteBuffer, mine: Int): Boolean {
        val n = b.remaining() / 4
        if (n == 0) return true
        val room = AVAudioPCMBuffer(form, n.toUInt())
        val left = room.floatChannelData!![0]!!
        val right = room.floatChannelData!![1]!!
        for (i in 0 until n) {
            left[i] = b.getShort() / 32768f
            right[i] = b.getShort() / 32768f
        }
        room.frameLength = n.toUInt()
        alone {
            while (mine == turn && !shut && waiting > rate * AHEAD) gate.waitUntilDate(
                NSDate.dateWithTimeIntervalSinceNow(1.0)
            )
            if (mine != turn || shut) return false
            waiting += n
            given += n
        }
        node.scheduleBuffer(room) {
            alone {
                if (mine == turn) waiting -= n
                gate.broadcast()
            }
        }
        if (alone { given > rate * AHEAD / 2 }) began(mine)
        return true
    }

    @Volatile private var saidFor = -1

    /** Enough is handed over to begin. */
    private fun began(mine: Int) {
        if (saidFor == mine) return
        saidFor = mine
        Phone.onMain {
            if (alone { mine != turn }) return@onMain
            began = true
            look()
            told?.ready()
            go()
        }
    }

    private companion object {
        /** Frames read at a time, and how many seconds are handed over ahead of what is heard. */
        const val PIECE = 4096
        const val AHEAD = 0.5
    }
}
