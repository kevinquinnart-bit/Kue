// v2026.12.25
package art.kquinn.kuephone

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telephony.TelephonyManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Records phone calls, both sides, while KuePhone is the phone's calling app: every one by itself, or one with the
 * button on the call's screen. [CallEar] hears it; here it is written down, kept where no other app can read it. Off
 * until the person sets it up.
 */
object CallTape {
    private fun prefs(c: Context) = c.getSharedPreferences("calltape", Context.MODE_PRIVATE)

    /** Counted up when a choice or the recordings have changed. */
    var changes by mutableIntStateOf(0)

    /** Whether calls are to record by themselves. */
    fun wanted(c: Context): Boolean = prefs(c).getBoolean("on", false)

    fun want(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        changes++
    }

    /** Only calls with numbers that aren't in the contacts. */
    private fun strangers(c: Context): Boolean = prefs(c).getBoolean("strangers", false)

    private val KEEPS = listOf(0 to "Until I delete them", 30 to "30 days", 90 to "3 months", 365 to "A year")

    private fun keep(c: Context): Int = prefs(c).getInt("keep", 0)

    private val WAYS = listOf("The call itself", "Each side apart", "Microphone")

    // The call being recorded

    enum class Phase {
        STARTING,
        ON,
        FAILED,
    }

    /** One stretch of one call. */
    class Job(val one: InCall.One) {
        var phase by mutableStateOf(Phase.STARTING)
            internal set

        var why by mutableStateOf("")
            internal set

        @Volatile internal var over = false
        @Volatile internal var line: Closeable? = null

        internal fun end() {
            over = true
            runCatching { line?.close() }
        }
    }

    var job by mutableStateOf<Job?>(null)
        private set

    /** The calls it has been decided about: begun, or stopped by hand. */
    private val met = HashSet<InCall.One>()

    /** Which call should be recorded now, of all [calls], with [cur] recorded so far. */
    internal fun <T> pick(calls: List<T>, cur: T?, state: (T) -> Int): T? {
        val up = calls.filter { state(it).let { s -> s != Call.STATE_DISCONNECTED && s != Call.STATE_DISCONNECTING } }
        // One on hold is kept to until another is being talked on.
        return up.firstOrNull { state(it) == Call.STATE_ACTIVE } ?: cur?.takeIf { it in up }
    }

    /** The calls have changed: begins, ends, or moves on to the other call. On the main thread. */
    fun follow(c: Context) {
        val calls = InCall.calls.filter { it.call?.parent == null }
        val cur = job
        val on = pick(calls, cur?.one) { it.state }
        if (cur != null && cur.one !== on) {
            cur.end()
            job = null
            // Back to it later is a new recording.
            met -= cur.one
        }
        met.retainAll(InCall.calls.toSet())
        if (on == null || job != null || on in met || on.state != Call.STATE_ACTIVE) return
        if (!Ear.can || !wanted(c) || urgent(c, on.number)) return
        if (strangers(c)) {
            if (!on.looked || on.who != null) return
        }
        begin(c, on)
    }

    private fun urgent(c: Context, n: String?): Boolean = runCatching {
        !n.isNullOrEmpty() && c.getSystemService(TelephonyManager::class.java).isEmergencyNumber(n)
    }
        .getOrDefault(false)

    /** A call is on its way: what hears it is made ready while it rings. */
    fun ready(c: Context) {
        if (Ear.can && wanted(c) && Ear.paired(c)) thread { Ear.ensure(c.applicationContext) }
    }

    /** The button on the call's screen. */
    fun tapped(c: Context, one: InCall.One) {
        val j = job
        if (j != null && j.phase != Phase.FAILED) {
            j.end()
            job = null
            met += one
        } else begin(c, one)
    }

    private fun begin(context: Context, one: InCall.One) {
        val c = context.applicationContext
        val j = Job(one)
        met += one
        job = j
        val at = System.currentTimeMillis()
        val d = one.call?.details
        val out = Build.VERSION.SDK_INT >= 29 && d?.callDirection == Call.Details.DIRECTION_OUTGOING
        val t = Tape(File(""), d?.creationTimeMillis?.takeIf { it > 0 } ?: at, at, out, 0, one.number.orEmpty())
        thread(name = "call recording") { run(c, j, t) }
    }

    private fun failed(c: Context, j: Job, why: String) {
        if (j.over) return
        Report.note("call not recorded: $why")
        Handler(Looper.getMainLooper()).post {
            j.why = why
            j.phase = Phase.FAILED
        }
        notice(c, "This call isn't being recorded", why)
    }

    /** Silence, to the last bit, for this long means that way of listening hears nothing on this phone. */
    private const val DEAF = 6 * 50

    private fun run(c: Context, j: Job, t: Tape) {
        val why = Ear.ensure(c)
        if (why.isNotEmpty()) {
            failed(c, j, why)
            return
        }
        if (j.over) return
        val part = File(Tapes.dir(c), t.name("part"))
        val p = prefs(c)
        val chosen = p.getInt("way", 0).coerceIn(CallEar.WAYS.indices)
        val fixed = p.getBoolean("wayFixed", false)
        var way = chosen
        var heard = false
        var drops = 0
        var secs = 0
        var last = ""
        try {
            Writer(part).use { w ->
                while (!j.over) {
                    var quiet = 0
                    var next = false
                    runCatching {
                        val l = Ear.line(c) ?: throw IllegalStateException("the listener has gone")
                        l.use {
                            j.line = l
                            if (j.over) return@use
                            l.out.writeByte(CallEar.LISTEN)
                            l.out.writeInt(CallEar.WAYS[way])
                            l.out.flush()
                            val no = l.way.readUTF()
                            if (no.isNotEmpty()) {
                                last = no
                                Report.note("call sound, " + WAYS[way] + ": " + no)
                                next = true
                                return@use
                            }
                            Handler(Looper.getMainLooper()).post { if (!j.over) j.phase = Phase.ON }
                            var b = ByteArray(0)
                            while (!j.over && !next) {
                                val n = l.way.readInt()
                                if (b.size != n) b = ByteArray(n)
                                l.way.readFully(b)
                                w.put(b, n)
                                if (heard) continue
                                if (b.any { it != 0.toByte() }) {
                                    heard = true
                                    if (way != chosen) p.edit().putInt("way", way).apply()
                                } else if (++quiet > DEAF && !fixed && way < CallEar.WAYS.lastIndex) next = true
                            }
                        }
                    }
                        .onFailure {
                            if (j.over) return@onFailure
                            Report.note("call sound stopped: $it")
                            if (++drops > 3 || Ear.ensure(c).isNotEmpty()) next = true
                        }
                    if (j.over) break
                    if (next && (fixed || way == CallEar.WAYS.lastIndex)) {
                        failed(c, j, "This phone wouldn't let it listen")
                        break
                    }
                    if (next) {
                        way++
                        Report.note("call sound: nothing by one way, trying " + WAYS[way])
                    }
                }
                secs = w.secs
            }
        } catch (e: Exception) {
            Report.note("call recording: $e")
            failed(c, j, "It couldn't be written down")
        }
        if (secs < 1) part.delete() else Tapes.finish(part, t.copy(secs = secs))
        Report.note(
            "call recorded: " +
                secs +
                " seconds, " +
                WAYS[way] +
                (if (heard) "" else ", nothing heard") +
                (if (last.isEmpty()) "" else ", $last")
        )
        if (secs >= 1 && !heard) notice(c, "The recording has no sound", "Tap to try another way of listening")
        Tapes.old(c, keep(c))
        changes++
    }

    /** The sound written down as it comes, in pieces that can each be played: a phone going off loses none of it. */
    internal class Writer(file: File) : Closeable {
        private val out = BufferedOutputStream(FileOutputStream(file), 32_768)
        private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        private val info = MediaCodec.BufferInfo()
        private var pcm = 0L
        private var closed = false
        val secs: Int
            get() = (pcm / 2 / CallEar.RATE).toInt()

        init {
            codec.configure(
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, CallEar.RATE, 1).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                },
                null,
                null,
                MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            codec.start()
        }

        private fun time() = pcm / 2 * 1_000_000 / CallEar.RATE

        fun put(b: ByteArray, n: Int) {
            var from = 0
            while (from < n) {
                val i = codec.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val to = codec.getInputBuffer(i)!!
                    val some = minOf(n - from, to.remaining())
                    to.put(b, from, some)
                    codec.queueInputBuffer(i, 0, some, time(), 0)
                    from += some
                    pcm += some
                }
                drain(0)
            }
        }

        private fun drain(wait: Long): Boolean {
            while (true) {
                val o = codec.dequeueOutputBuffer(info, wait)
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return false
                if (o < 0) continue
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val piece = ByteArray(info.size)
                    codec.getOutputBuffer(o)!!.apply { position(info.offset) }.get(piece)
                    out.write(head(piece.size))
                    out.write(piece)
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
            }
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching {
                var i = -1
                for (n in 1..50) {
                    i = codec.dequeueInputBuffer(20_000)
                    if (i >= 0) break
                    drain(0)
                }
                if (i >= 0) {
                    codec.queueInputBuffer(i, 0, 0, time(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    for (n in 1..50) if (drain(20_000)) break
                }
            }
            runCatching { codec.stop() }
            codec.release()
            out.close()
        }
    }

    /** What stands before each piece of [size] bytes of AAC: one side, 48,000 a second. */
    internal fun head(size: Int): ByteArray {
        val n = size + 7
        return byteArrayOf(
            0xff.toByte(),
            0xf1.toByte(),
            ((1 shl 6) or (3 shl 2)).toByte(),
            ((1 shl 6) or (n shr 11)).toByte(),
            (n shr 3).toByte(),
            (((n and 7) shl 5) or 0x1f).toByte(),
            0xfc.toByte(),
        )
    }

    // Telling the person

    private const val NOTE = 7005

    fun settings(c: Context): PendingIntent =
        PendingIntent.getActivity(
            c,
            NOTE,
            Intent(c, MainActivity::class.java).putExtra(OPEN, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    const val OPEN = "callRecording"

    @SuppressLint("MissingPermission")
    private fun notice(c: Context, title: String, text: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("calltape", "Call recording problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
            }
        )
        val b =
            NotificationCompat.Builder(c, "calltape")
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .kueLook(c)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(settings(c))
                .setAutoCancel(true)
        runCatching { nm.notify(NOTE, b.build()) }
    }

    // Its settings

    /** How it stands, in a few words. */
    fun standing(c: Context): String =
        when {
            !Ear.can -> ""
            !Ear.paired(c) -> "Off"
            !wanted(c) -> "Off"
            else -> "On"
        }

    /** One step at a time: what is still to do, and the button that does it. */
    @Composable
    fun Settings() {
        val c = LocalContext.current
        val look = K.look
        LaunchedEffect(Nav.resumes, changes) { withContext(Dispatchers.IO) { Ear.look(c) } }
        if (!Ear.can) {
            KueSettings.Note("Recording calls needs Android 12 or newer.", look)
            return
        }
        val main = remember(Dialler.seen, Nav.resumes) { Dialler.main(c) }
        val notices =
            remember(Nav.resumes) {
                Build.VERSION.SDK_INT < 33 ||
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            }
        val developer = remember(Nav.resumes, changes) { Ear.developer(c) ?: prefs(c).getBoolean("developer", false) }
        val paired = remember(Ear.now, changes, Nav.resumes) { Ear.paired(c) }
        val stays = remember(Ear.now, changes, Nav.resumes) { Ear.stays(c) }
        val of = if (stays) 4 else 5
        fun lost(opened: Boolean) {
            if (!opened) Ui.say("That page wouldn't open: look in the phone's settings")
        }
        when {
            !main -> {
                Step(1, of, "Make KuePhone your calling app", "It can only record calls it shows.", "Do it") {
                    Dialler.become(c)
                }
            }
            paired && !stays && !remember(changes) { prefs(c).getBoolean("homeOnly", false) } -> {
                Step(
                    5,
                    of,
                    "Keep it on when you go out",
                    "Away from this Wi-Fi, Android stops it unless USB debugging is on too.",
                    "Switch it on",
                ) {
                    if (!Ear.stay(c)) lost(runCatching { c.startActivity(Ear.optionsPage("enable_adb")) }.isSuccess)
                    changes++
                }
                Button("Not now") {
                    prefs(c).edit().putBoolean("homeOnly", true).apply()
                    changes++
                }
            }
            paired -> Ready(stays)
            !notices -> {
                Step(2, of, "Allow notifications", "You type a code in one, once.", "Allow") { Host.askNotices() }
            }
            !developer -> {
                Step(
                    3,
                    of,
                    "Switch on Developer options",
                    "In About phone, tap Build number 7 times. Then come back here.",
                    "Open About phone",
                ) {
                    val about = Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
                    lost(runCatching { c.startActivity(about.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
                }
                // Where Android won't say whether they are.
                if (remember(Nav.resumes) { Ear.developer(c) } == null)
                    Button("They are on") {
                        prefs(c).edit().putBoolean("developer", true).apply()
                        changes++
                    }
            }
            Ear.at == Ear.At.WORKING -> Working("Setting up")
            else -> {
                val waits = Ear.at != Ear.At.NOWHERE
                val on = remember(Nav.resumes, Ear.at) { Ear.wireless(c) } == true
                val steps =
                    listOfNotNull(
                        "Switch on Wireless debugging and tick Always allow on this network.".takeIf { !on },
                        "Tap Pair device with pairing code.",
                        "Type the 6 digits in the box KuePhone puts at the top of the screen.",
                    )
                if (Ear.trouble.isNotEmpty() && Ear.now == Ear.Now.NOT_SET && Ear.trouble != "Not set up")
                    KueSettings.Note(Ear.trouble, look)
                Step(
                    4,
                    of,
                    if (waits) "Waiting for the 6 digits" else "Pair with your phone",
                    (if (on) "Wireless debugging is on. On its page:\n" else "On the page that opens:\n") +
                        steps.withIndex().joinToString("\n") { (n, s) -> (n + 1).toString() + ". " + s },
                    if (waits) "Open the page" else "Start",
                ) {
                    Ear.hunt(c)
                    lost(Ear.openPage(c))
                }
                KueSettings.Note(
                    "If a long list opens instead, scroll down to Wireless debugging and tap the words, not the " +
                        "switch. You need to be on Wi-Fi. This is done once.",
                    look,
                )
            }
        }
    }

    @Composable
    private fun Step(n: Int, of: Int, what: String, how: String, button: String, onTap: () -> Unit) {
        Words("Step $n of $of", 13, K.Soft)
        Words(what, 17, K.Ink, bold = true)
        KueSettings.Note(how, K.look)
        Button(button, main = true, onClick = onTap)
    }

    @Composable
    private fun Ready(stays: Boolean) {
        val c = LocalContext.current
        val look = K.look
        val p = remember(changes) { prefs(c) }
        KueSettings.Toggle("Record calls by itself", "", remember(changes) { wanted(c) }, look) {
            want(c, it)
            if (it) {
                Ear.follow(c)
                thread { Ear.ensure(c, true) }
            }
        }
        KueSettings.Choices(
            "Which calls",
            listOf("Every call", "Not in my contacts"),
            if (remember(changes) { strangers(c) }) 1 else 0,
            look,
        ) {
            p.edit().putBoolean("strangers", it == 1).apply()
            changes++
        }
        val days = remember(changes) { keep(c) }
        KueSettings.Choices("Keep them", KEEPS.map { it.second }, KEEPS.indexOfFirst { it.first == days }, look) {
            p.edit().putInt("keep", KEEPS[it].first).apply()
            changes++
            thread { Tapes.old(c, KEEPS[it].first) }
        }
        KueSettings.Go("Recordings", "", look) {
            Nav.sheet = null
            Dialler.open(c, tab = 0, recorded = true)
        }
        when (Ear.now) {
            Ear.Now.READY -> KueSettings.Fact("Now", "Ready", look)
            Ear.Now.STARTING -> KueSettings.Fact("Now", "Starting…", look)
            else ->
                KueSettings.Go("Now", Ear.trouble.ifEmpty { "Not running" } + ". Try again", look) {
                    thread { Ear.ensure(c, true) }
                }
        }
        if (!stays)
            KueSettings.Go("When you are out", "Doesn't record", look) {
                prefs(c).edit().putBoolean("homeOnly", false).apply()
                changes++
            }
        // For a phone where the first way that seems to work leaves the other person out.
        KueSettings.Choices(
            "Can't hear one side?",
            WAYS,
            p.getInt("way", 0).coerceIn(WAYS.indices),
            look,
        ) {
            p.edit().putInt("way", it).putBoolean("wayFixed", true).apply()
            changes++
        }
        KueSettings.Do("Switch off and forget the pairing", look, KueSettings.Icons.CROSS) {
            want(c, false)
            thread { Ear.forget(c) }
        }
        KueSettings.Note("For your own use. Ask the other person before you share one.", look)
    }
}

/** One recording. [created]: when the call began to be made, as in the recent calls; [at]: when recording began. */
internal data class Tape(
    val file: File,
    val created: Long,
    val at: Long,
    val out: Boolean,
    val secs: Int,
    val number: String,
) {
    fun name(end: String): String =
        listOf(created, at, if (out) "out" else "in", secs, number.filter { it.isDigit() || it == '+' })
            .joinToString("_") + "." + end

    companion object {
        fun of(f: File): Tape? {
            val p = f.name.substringBeforeLast('.').split('_')
            if (p.size != 5) return null
            return Tape(
                f,
                p[0].toLongOrNull() ?: return null,
                p[1].toLongOrNull() ?: return null,
                p[2] == "out",
                p[3].toIntOrNull() ?: return null,
                p[4],
            )
        }
    }
}

/** The recordings: files of KuePhone's own, which other apps can't see and which aren't in any backup. */
internal object Tapes {
    fun dir(c: Context) = File(c.filesDir, "calls").apply { mkdirs() }

    /** All of them, the newest first. */
    fun all(c: Context): List<Tape> =
        dir(c)
            .listFiles()
            .orEmpty()
            .filter { it.extension in setOf("m4a", "aac") }
            .mapNotNull { Tape.of(it) }
            .sortedByDescending { it.at }

    /** Those of the call in the recent calls made or come in at [date], with [number]. */
    fun of(all: List<Tape>, date: Long, number: String): List<Tape> =
        all.filter { abs(it.created - date) < 5_000 && (it.number.isEmpty() || same(it.number, number)) }.reversed()

    private fun same(a: String, b: String): Boolean =
        a.filter { it.isDigit() }.takeLast(7) == b.filter { it.isDigit() }.takeLast(7)

    /** Made into a file any app can play, once the call is over; kept as it is when that doesn't go. */
    fun finish(part: File, t: Tape) {
        val whole = File(part.parentFile, t.name("m4a"))
        val ok = runCatching { packed(part, whole) }.onFailure { Report.note("call recording, packing: $it") }.isSuccess
        if (ok && whole.length() > 0) part.delete()
        else {
            whole.delete()
            part.renameTo(File(part.parentFile, t.name("aac")))
        }
    }

    private fun packed(from: File, to: File) {
        val x = MediaExtractor()
        try {
            x.setDataSource(from.path)
            x.selectTrack(0)
            val m = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = m.addTrack(x.getTrackFormat(0))
                m.start()
                val b = ByteBuffer.allocate(64 * 1024)
                val info = MediaCodec.BufferInfo()
                var n = 0L
                while (true) {
                    val size = x.readSampleData(b, 0)
                    if (size < 0) break
                    // Each piece is 1,024 of the 48,000 a second.
                    info.set(0, size, n++ * 1024 * 1_000_000 / CallEar.RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    m.writeSampleData(track, b, info)
                    x.advance()
                }
                m.stop()
            } finally {
                m.release()
            }
        } finally {
            x.release()
        }
    }

    /** One the phone went off in the middle of: finished now, as far as it got. */
    fun rescue(c: Context) {
        val busy = CallTape.job != null
        for (f in dir(c).listFiles().orEmpty()) {
            if (f.extension != "part" || busy || System.currentTimeMillis() - f.lastModified() < 60_000) continue
            val t = Tape.of(f) ?: continue
            // 64,000 bits a second.
            val secs = (f.length() / 8_000).toInt()
            if (secs < 1) f.delete() else finish(f, t.copy(secs = secs))
        }
    }

    /** Those older than [days] deleted; 0 keeps them. */
    fun old(c: Context, days: Int, now: Long = System.currentTimeMillis()) {
        if (days <= 0) return
        for (t in all(c)) if (now - t.at > days * 86_400_000L) t.file.delete()
    }
}
