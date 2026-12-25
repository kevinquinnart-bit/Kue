// v2026.12.25
package kue.parts.sounds

import java.io.Closeable
import java.io.IOException
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AudioToolbox.AudioFileClose
import platform.AudioToolbox.AudioFileGetProperty
import platform.AudioToolbox.AudioFileID
import platform.AudioToolbox.AudioFileIDVar
import platform.AudioToolbox.AudioFileOpenWithCallbacks
import platform.AudioToolbox.ExtAudioFileDispose
import platform.AudioToolbox.ExtAudioFileGetProperty
import platform.AudioToolbox.ExtAudioFileRead
import platform.AudioToolbox.ExtAudioFileRef
import platform.AudioToolbox.ExtAudioFileRefVar
import platform.AudioToolbox.ExtAudioFileSeek
import platform.AudioToolbox.ExtAudioFileSetProperty
import platform.AudioToolbox.ExtAudioFileWrapAudioFileID
import platform.AudioToolbox.kAudioFileMP3Type
import platform.AudioToolbox.kAudioFilePropertyEstimatedDuration
import platform.AudioToolbox.kExtAudioFileProperty_ClientDataFormat
import platform.AudioToolbox.kExtAudioFileProperty_FileDataFormat
import platform.AudioToolbox.kExtAudioFileProperty_FileLengthFrames
import platform.CoreAudioTypes.AudioBufferList
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatFlagIsPacked
import platform.CoreAudioTypes.kAudioFormatFlagIsSignedInteger
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.posix.memcpy

/** Hands a file's bytes to the iPhone's own reader of sound, from [from] on as if the file began there. */
private class Window(val bytes: Bytes, val from: Long) {
    var wrong: IOException? = null
    var room = ByteArray(0)

    fun read(at: Long, count: Int, into: COpaquePointer?): Int {
        if (room.size < count) room = ByteArray(count)
        val n =
            try {
                bytes.read(from + at, room, count)
            } catch (e: IOException) {
                wrong = e
                0
            }
        if (n > 0) room.usePinned { memcpy(into, it.addressOf(0), n.convert()) }
        return n
    }

    val size: Long
        get() = if (bytes.size < 0) Long.MAX_VALUE / 4 else bytes.size - from
}

/**
 * A sound file turned into plain sound: two channels of 16-bit numbers at [rate]. An MP3 is moved about in by working
 * out where in the file a time is, so a place far into a long one starts without all before it being fetched.
 */
internal class Decoder(private val bytes: Bytes, private val rate: Int) : Closeable {
    private var file: AudioFileID? = null
    private var ext: ExtAudioFileRef? = null
    private var held: StableRef<Window>? = null
    private var mp3: Mp3? = null

    /** How long it lasts, in frames at [rate], or 0 when that isn't known. */
    var length = 0L
        private set

    init {
        val start = ByteArray(12)
        val n = bytes.read(0, start, 12)
        if (n < 4) throw IOException("an empty file")
        mp3 = Mp3.of(bytes)
        open(0)
        mp3?.let { length = (it.seconds * rate).toLong() }
        if (length == 0L) length = lasting()
    }

    private fun check(said: Int, what: String) {
        if (said == 0) return
        held?.get()?.wrong?.let { throw it }
        throw Unreadable("$what: $said")
    }

    private fun open(from: Long) {
        shut()
        val window = StableRef.create(Window(bytes, from))
        held = window
        memScoped {
            val f = alloc<AudioFileIDVar>()
            check(
                AudioFileOpenWithCallbacks(
                    window.asCPointer(),
                    staticCFunction { data, at, count, into, came -> give(data, at, count, into, came) },
                    null,
                    staticCFunction { data -> data!!.asStableRef<Window>().get().size },
                    null,
                    if (mp3 != null) kAudioFileMP3Type else 0u,
                    f.ptr,
                ),
                "not a sound file",
            )
            file = f.value
            val e = alloc<ExtAudioFileRefVar>()
            check(ExtAudioFileWrapAudioFileID(file, false, e.ptr), "can't be opened")
            ext = e.value
            val plain = alloc<AudioStreamBasicDescription>()
            plain.mSampleRate = rate.toDouble()
            plain.mFormatID = kAudioFormatLinearPCM
            plain.mFormatFlags = kAudioFormatFlagIsSignedInteger or kAudioFormatFlagIsPacked
            plain.mBytesPerPacket = 4u
            plain.mFramesPerPacket = 1u
            plain.mBytesPerFrame = 4u
            plain.mChannelsPerFrame = 2u
            plain.mBitsPerChannel = 16u
            check(
                ExtAudioFileSetProperty(
                    ext,
                    kExtAudioFileProperty_ClientDataFormat,
                    sizeOf<AudioStreamBasicDescription>().convert(),
                    plain.ptr,
                ),
                "a kind of sound this iPhone can't play",
            )
        }
    }

    private fun lasting(): Long = memScoped {
        val size = alloc<UIntVar>()
        val seconds = alloc<DoubleVar>()
        size.value = sizeOf<DoubleVar>().convert()
        if (
            AudioFileGetProperty(file, kAudioFilePropertyEstimatedDuration, size.ptr, seconds.ptr) == 0 &&
                seconds.value > 0
        )
            return (seconds.value * rate).toLong()
        val frames = alloc<LongVar>()
        size.value = sizeOf<LongVar>().convert()
        val own = own()
        if (own > 0 && ExtAudioFileGetProperty(ext, kExtAudioFileProperty_FileLengthFrames, size.ptr, frames.ptr) == 0)
            (frames.value * (rate / own)).toLong()
        else 0
    }

    /** The file's own rate. */
    private fun own(): Double = memScoped {
        val size = alloc<UIntVar>()
        val d = alloc<AudioStreamBasicDescription>()
        size.value = sizeOf<AudioStreamBasicDescription>().convert()
        if (ExtAudioFileGetProperty(ext, kExtAudioFileProperty_FileDataFormat, size.ptr, d.ptr) == 0) d.mSampleRate
        else 0.0
    }

    /** Goes to [frame], counted at [rate]. */
    fun seek(frame: Long) {
        val m = mp3
        if (m != null) {
            val at = if (frame <= 0) 0L else m.place(frame.toDouble() / rate)
            (bytes as? WebBytes)?.soon(at)
            open(at)
            return
        }
        val own = own()
        check(ExtAudioFileSeek(ext, (frame * (if (own > 0) own / rate else 1.0)).toLong()), "can't go there")
    }

    /** Fills [into] with up to [frames] frames, four bytes each: how many came, 0 at the end. */
    fun read(into: ByteArray, frames: Int): Int = memScoped {
        val list = alloc<AudioBufferList>()
        val n = alloc<UIntVar>()
        n.value = frames.toUInt()
        into.usePinned { p ->
            list.mNumberBuffers = 1u
            list.mBuffers[0].mNumberChannels = 2u
            list.mBuffers[0].mDataByteSize = (frames * 4).toUInt()
            list.mBuffers[0].mData = p.addressOf(0)
            val said = ExtAudioFileRead(ext, n.ptr, list.ptr)
            held?.get()?.wrong?.let { throw it }
            check(said, "can't be read")
        }
        n.value.toInt()
    }

    private fun shut() {
        ext?.let { ExtAudioFileDispose(it) }
        file?.let { AudioFileClose(it) }
        held?.dispose()
        ext = null
        file = null
        held = null
    }

    override fun close() {
        shut()
        bytes.close()
    }

    class Unreadable(message: String) : Exception(message)
}

private fun give(
    data: COpaquePointer?,
    at: Long,
    count: UInt,
    into: COpaquePointer?,
    came: CPointer<UIntVar>?,
): Int {
    val w = data!!.asStableRef<Window>().get()
    came!!.pointed.value = w.read(at, count.toInt(), into).toUInt()
    return if (w.wrong == null) 0 else -1
}

/** What an MP3's first pieces say of it: how long it lasts, and where in the file each time is. */
internal class Mp3
private constructor(
    private val from: Long,
    private val size: Long,
    val seconds: Double,
    private val table: IntArray?,
) {
    fun place(seconds: Double): Long {
        val part = (seconds / this.seconds).coerceIn(0.0, 1.0)
        val far =
            if (table == null) part
            else {
                val i = (part * 100).toInt().coerceIn(0, 99)
                val a = table[i]
                val b = if (i < 99) table[i + 1] else 256
                (a + (b - a) * (part * 100 - i)) / 256
            }
        return from + (far * size).toLong()
    }

    companion object {
        private val RATES =
            arrayOf(intArrayOf(44100, 48000, 32000), intArrayOf(22050, 24000, 16000), intArrayOf(11025, 12000, 8000))
        private val ONE = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val TWO = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)

        private fun ByteArray.at(i: Int) = this[i].toInt() and 0xFF

        private fun ByteArray.four(i: Int) = (at(i) shl 24) or (at(i + 1) shl 16) or (at(i + 2) shl 8) or at(i + 3)

        /** Reads the start of a file; null when it isn't an MP3. */
        fun of(bytes: Bytes): Mp3? {
            val b = ByteArray(10)
            if (bytes.read(0, b, 10) < 10) return null
            var at = 0L
            // The song's name, cover and the rest come first, in a block that says how long it is.
            if (b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte())
                at =
                    10L +
                        ((b.at(6) shl 21) or (b.at(7) shl 14) or (b.at(8) shl 7) or b.at(9)) +
                        (if (b.at(5) and 16 != 0) 10 else 0)
            else if (b.at(0) != 0xFF || b.at(1) and 0xE0 != 0xE0) return null
            val r = ByteArray(16 * 1024)
            val n = bytes.read(at, r, r.size)
            for (i in 0 until n - 200) {
                if (r.at(i) != 0xFF || r.at(i + 1) and 0xE0 != 0xE0) continue
                val version = r.at(i + 1) shr 3 and 3
                val layer = r.at(i + 1) shr 1 and 3
                val bit = r.at(i + 2) shr 4
                val rate = r.at(i + 2) shr 2 and 3
                if (version == 1 || layer != 1 || bit !in 1..14 || rate == 3) continue
                val first = version == 3
                val hz = RATES[if (first) 0 else if (version == 2) 1 else 2][rate]
                val kbps = (if (first) ONE else TWO)[bit]
                val frames = if (first) 1152 else 576
                val long = (if (first) 144 else 72) * kbps * 1000 / hz + (r.at(i + 2) shr 1 and 1)
                // The next piece must start where this one says it ends, or this wasn't one.
                if (i + long + 1 < n && (r.at(i + long) != 0xFF || r.at(i + long + 1) and 0xE0 != 0xE0)) continue
                val start = at + i
                val size = if (bytes.size > 0) bytes.size - start else 0
                val one = r.at(i + 3) shr 6 == 3
                val x = i + 4 + (if (first) (if (one) 17 else 32) else (if (one) 9 else 17))
                val word = if (x + 120 < n) r.decodeToString(x, x + 4) else ""
                if (word == "Xing" || word == "Info") {
                    val has = r.four(x + 4)
                    var p = x + 8
                    val count = if (has and 1 != 0) r.four(p).also { p += 4 } else 0
                    val whole = if (has and 2 != 0) r.four(p).also { p += 4 }.toLong() else size
                    val table = if (has and 4 != 0) IntArray(100) { r.at(p + it) } else null
                    if (count > 0) return Mp3(start, whole, count.toDouble() * frames / hz, table)
                }
                if (i + 62 < n && r.decodeToString(i + 36, i + 40) == "VBRI") {
                    val count = r.four(i + 36 + 14)
                    if (count > 0) return Mp3(start, size, count.toDouble() * frames / hz, null)
                }
                return if (size <= 0) null else Mp3(start, size, size * 8.0 / (kbps * 1000), null)
            }
            return null
        }
    }
}
