// v2026.12.25
package art.kquinn.kuephone

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.os.Build
import android.os.Looper
import android.os.Process
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The part of KuePhone that hears a call. Android lets no app listen to a phone call, only its own shell, so this runs
 * there, by itself, started through Wireless debugging ([Ear]). All it can be asked for is the sound of a call, only
 * from inside this phone, and only by who has the secret it was started with. It ends when the phone restarts, or when
 * KuePhone is taken off.
 *
 * How it passes for the shell's own app is as scrcpy does it (Genymobile, Apache licence 2.0).
 */
object CallEar {
    /** Counted up when this file changes what it says or does: an older one running is then replaced. */
    const val VERSION = 1
    const val NAME = "kuephone_calls"
    const val RATE = 48_000

    const val HELLO = 1
    const val LISTEN = 2
    const val STOP = 3

    /** Ways to hear a call, the first that works kept: the call itself, its two sides, or only what the room hears. */
    val WAYS = listOf(AudioSource.VOICE_CALL, BOTH, AudioSource.MIC)
    private const val BOTH = 100

    @JvmStatic
    fun main(args: Array<String>) {
        val port = System.getenv("KUE_PORT")!!.toInt()
        val word = Seal.bytes(System.getenv("KUE_WORD")!!)
        @Suppress("DEPRECATION") Looper.prepareMainLooper()
        val door = ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (true) {
                Thread.sleep(3_600_000)
                if (gone()) exitProcess(0)
            }
        }
        while (true) {
            val s = door.accept()
            thread(isDaemon = true) { runCatching { s.use { serve(it, word) } } }
        }
    }

    /** Whether KuePhone has been taken off the phone. */
    private fun gone(): Boolean = runCatching {
        val p = ProcessBuilder("pm", "path", "art.kquinn.kuephone").start()
        val said = p.inputStream.readBytes().decodeToString()
        p.waitFor() == 1 && "package:" !in said
    }
        .getOrDefault(false)

    private fun serve(s: Socket, word: ByteArray) {
        s.tcpNoDelay = true
        s.soTimeout = 5_000
        val way = DataInputStream(s.inputStream)
        val out = DataOutputStream(s.outputStream.buffered(16_384))
        if (!Seal.answer(way, out, word)) return
        when (way.readByte().toInt()) {
            HELLO -> {
                out.writeInt(VERSION)
                out.flush()
            }
            STOP -> exitProcess(0)
            LISTEN -> listen(way.readInt(), out)
        }
    }

    private val busy = AtomicBoolean(false)

    /** The call's sound until the other end hangs up: each piece with its size before it, one side, 16 bits. */
    private fun listen(source: Int, out: DataOutputStream) {
        // One hanging up as the next begins has a moment to be done.
        var n = 0
        while (!busy.compareAndSet(false, true)) {
            if (n++ > 20) {
                out.writeUTF("already listening")
                out.flush()
                return
            }
            Thread.sleep(100)
        }
        val open = ArrayList<AudioRecord>()
        try {
            for (one in
                if (source == BOTH) listOf(AudioSource.VOICE_UPLINK, AudioSource.VOICE_DOWNLINK)
                else listOf(source)) open += record(one)
            for (r in open) {
                r.startRecording()
                if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("not started")
            }
        } catch (e: Throwable) {
            for (r in open) runCatching { r.release() }
            busy.set(false)
            // What is underneath says more than what it came wrapped in.
            out.writeUTF(generateSequence(e) { it.cause }.last().toString().take(300))
            out.flush()
            return
        }
        try {
            out.writeUTF("")
            out.flush()
            val parts = open.map { ShortArray(PIECE * it.channelCount) }
            val mixed = ByteArray(PIECE * 2)
            while (true) {
                for ((r, b) in open.zip(parts)) {
                    val got = r.read(b, 0, b.size)
                    if (got < 0) throw IllegalStateException("read $got")
                    if (got < b.size) b.fill(0, got, b.size)
                }
                for (i in 0 until PIECE) {
                    var sum = 0
                    for ((r, b) in open.zip(parts)) {
                        val c = r.channelCount
                        var one = 0
                        for (k in 0 until c) one += b[i * c + k]
                        sum += one / c
                    }
                    val v = sum.coerceIn(-32768, 32767)
                    mixed[i * 2] = v.toByte()
                    mixed[i * 2 + 1] = (v shr 8).toByte()
                }
                out.writeInt(mixed.size)
                out.write(mixed)
                out.flush()
            }
        } finally {
            for (r in open) {
                runCatching { r.stop() }
                runCatching { r.release() }
            }
            busy.set(false)
        }
    }

    /** A fiftieth of a second. */
    private const val PIECE = RATE / 50

    @SuppressLint("MissingPermission", "WrongConstant", "NewApi")
    private fun record(source: Int): AudioRecord {
        var last: Throwable? = null
        for (shape in listOf(AudioFormat.CHANNEL_IN_STEREO, AudioFormat.CHANNEL_IN_MONO)) {
            try {
                val least = AudioRecord.getMinBufferSize(RATE, shape, AudioFormat.ENCODING_PCM_16BIT)
                val r =
                    AudioRecord.Builder()
                        .setContext(Shell)
                        .setAudioSource(source)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(RATE)
                                .setChannelMask(shape)
                                .build()
                        )
                        // Two seconds of it, for when the phone is busy.
                        .setBufferSizeInBytes(maxOf(least * 4, RATE * 8))
                        .build()
                if (r.state == AudioRecord.STATE_INITIALIZED) return r
                r.release()
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last ?: IllegalStateException("no way to hear it")
    }

    /** Android's shell as an app, which is who may hear a call. */
    @SuppressLint("NewApi")
    private object Shell : ContextWrapper(Stage.context()) {
        override fun getPackageName() = "com.android.shell"

        override fun getOpPackageName() = "com.android.shell"

        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.SHELL_UID).setPackageName("com.android.shell").build()

        override fun getApplicationContext(): Context = this
    }

    /** What an app has round it when Android starts it, and a program started from the shell hasn't. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
    private object Stage {
        fun context(): Context {
            val kind = Class.forName("android.app.ActivityThread")
            val at = kind.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            fun put(name: String, on: Any?, v: Any?) =
                kind.getDeclaredField(name).apply { isAccessible = true }.set(on, v)
            put("sCurrentActivityThread", null, at)
            put("mSystemThread", at, true)
            // Some phones ask for these on the way; where they don't exist, nothing does.
            if (Build.VERSION.SDK_INT >= 31)
                runCatching {
                    val inside = Class.forName("android.app.ActivityThreadInternal")
                    val c =
                        Class.forName("android.app.ConfigurationController")
                            .getDeclaredConstructor(inside)
                            .apply { isAccessible = true }
                            .newInstance(at)
                    put("mConfigurationController", at, c)
                }
            runCatching {
                val bound = Class.forName("android.app.ActivityThread\$AppBindData")
                val b = bound.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                val info = ApplicationInfo().apply { packageName = "com.android.shell" }
                bound.getDeclaredField("appInfo").apply { isAccessible = true }.set(b, info)
                put("mBoundApplication", at, b)
            }
            return kind.getDeclaredMethod("getSystemContext").invoke(at) as Context
        }
    }
}

/** How the two ends know each other: each proves it has the secret, and neither says it. */
internal object Seal {
    private const val SIZE = 16

    fun made(size: Int = 32): String = text(ByteArray(size).also { SecureRandom().nextBytes(it) })

    fun text(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun bytes(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun proof(word: ByteArray, who: Byte, a: ByteArray, b: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256")
            .apply { init(SecretKeySpec(word, "HmacSHA256")) }
            .doFinal(byteArrayOf(who) + a + b)

    private fun some() = ByteArray(SIZE).also { SecureRandom().nextBytes(it) }

    private fun DataInputStream.take(n: Int) = ByteArray(n).also { readFully(it) }

    /** The end that is there first. */
    fun answer(way: DataInputStream, out: DataOutputStream, word: ByteArray): Boolean {
        val mine = some()
        out.write(mine)
        out.flush()
        val theirs = way.take(SIZE)
        if (!MessageDigest.isEqual(way.take(32), proof(word, 1, mine, theirs))) return false
        out.write(proof(word, 2, mine, theirs))
        out.flush()
        return true
    }

    /** The end that calls. */
    fun call(way: DataInputStream, out: DataOutputStream, word: ByteArray): Boolean {
        val theirs = way.take(SIZE)
        val mine = some()
        out.write(mine)
        out.write(proof(word, 1, theirs, mine))
        out.flush()
        return MessageDigest.isEqual(way.take(32), proof(word, 2, theirs, mine))
    }
}
