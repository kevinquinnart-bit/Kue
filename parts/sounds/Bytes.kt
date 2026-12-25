// v2026.12.25
package kue.parts.sounds

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.lang.System
import java.lang.Thread
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

/** A sound file, wherever it is, read from any place in it. */
internal interface Bytes : Closeable {
    /** How long it is, or -1 while that isn't known. */
    val size: Long

    /** What the place it came from calls it, "audio/mpeg". */
    val kind: String

    /** How much of it is here, counted from [at]. */
    fun ahead(at: Long): Long

    /** Fills [into] from [at]: how many came, fewer only at the end. Waits for them, unless it is shut. */
    fun read(at: Long, into: ByteArray, count: Int): Int
}

internal class FileBytes(private val file: File) : Bytes {
    private val f = RandomAccessFile(file, "r")
    override val size: Long = f.length()
    override val kind = ""

    override fun ahead(at: Long): Long = size - at

    override fun read(at: Long, into: ByteArray, count: Int): Int {
        if (at >= size) return 0
        f.seek(at)
        var n = 0
        while (n < count) {
            val got = f.read(into, n, count - n)
            if (got <= 0) break
            n += got
        }
        return n
    }

    override fun close() = f.close()
}

/**
 * A file on the internet, fetched into the phone's own room as it plays. It is fetched from wherever it is being read,
 * on to the end, and then what was left out. Once it is all here it can be kept, so playing it again fetches nothing.
 */
internal class WebBytes(private val address: Uri, private val way: DataSource.Way, private val room: File) : Bytes {
    private val gate = NSCondition()
    /** The parts that are here, first and last byte, in order and never touching. */
    private val here = ArrayList<LongArray>()
    private var out: RandomAccessFile? = null
    private var wrong: IOException? = null
    private var shut = false
    private var want = 0L
    private var front = 0L
    private var call: Call? = null
    private var known = false
    private val name =
        MessageDigest.getInstance("SHA-1").digest(address.toString().encodeToByteArray()).joinToString("") {
            (it.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    private val part = File(room, "$name.part" + parts++)
    private val whole = File(room, name)
    override var size = -1L
        private set

    override var kind = ""
        private set

    /** Whether it never ends, as a radio station doesn't. */
    var endless = false
        private set

    init {
        room.mkdirs()
        if (whole.exists() && way.keep != null) {
            size = whole.length()
            whole.setLastModified(System.currentTimeMillis())
            out = RandomAccessFile(whole, "r")
            here += longArrayOf(0, size)
            known = true
        } else {
            out = RandomAccessFile(part, "rw")
            Thread { fetchAll() }.start()
        }
    }

    private inline fun <T> alone(what: () -> T): T {
        gate.lock()
        try {
            return what()
        } finally {
            gate.unlock()
        }
    }

    /** Waits until the place it is on has answered. */
    fun head() = alone {
        while (!known && wrong == null && !shut) gate.wait()
        wrong?.let { throw it }
        if (shut) throw IOException("shut")
    }

    private fun held(at: Long): Long = here.firstOrNull { at >= it[0] && at < it[1] }?.let { it[1] - at } ?: 0

    private fun add(from: Long, to: Long) {
        var a = from
        var b = to
        val i = here.iterator()
        while (i.hasNext()) {
            val h = i.next()
            if (h[1] < a || h[0] > b) continue
            a = minOf(a, h[0])
            b = maxOf(b, h[1])
            i.remove()
        }
        here += longArrayOf(a, b)
        here.sortBy { it[0] }
    }

    private fun full() = size >= 0 && (size == 0L || here.firstOrNull()?.let { it[0] == 0L && it[1] >= size } == true)

    /** The first byte that isn't here from [at] on, or before it when everything after is; -1 when all is here. */
    private fun gap(at: Long): Long {
        var p = at
        while (true) {
            val n = held(p)
            if (n == 0L) break
            p += n
        }
        if (size < 0 || p < size) return p
        return if (full()) -1 else if (at == 0L) -1 else gap(0)
    }

    private fun fetchAll() {
        var tries = 0
        while (true) {
            val from = alone { if (shut || full()) -1 else gap(want) }
            if (from < 0) break
            try {
                fetch(from)
                tries = 0
            } catch (e: IOException) {
                val over = alone { shut }
                if (over) break
                // Moved on to another part of the file: that isn't a fault.
                if (alone { front < 0 }) continue
                val refused = (e as? HttpDataSource.InvalidResponseCodeException)?.responseCode in 400..499
                if (refused || ++tries > 4) {
                    alone {
                        wrong = e
                        gate.broadcast()
                    }
                    break
                }
                Thread.sleep(700L * tries)
            }
        }
        alone { if (full() && !shut) finish() }
    }

    private fun fetch(from: Long) {
        val spec = way.turn(DataSpec(address, way.headers))
        val ask = Request.Builder().url(spec.uri.toString())
        for ((k, v) in spec.httpRequestHeaders) ask.header(k, v)
        if (from > 0) ask.header("Range", "bytes=$from-")
        val c = ((way.http as? Call.Factory) ?: http).newCall(ask.build())
        alone {
            if (shut) throw IOException("shut")
            call = c
            front = from
        }
        c.execute().use { r ->
            if (r.code != 200 && r.code != 206) throw HttpDataSource.InvalidResponseCodeException(r.code, r.message)
            // A place that won't give a part of a file gives it all from the start.
            var at = if (r.code == 206) from else 0L
            alone {
                kind = r.header("Content-Type").orEmpty()
                val length = r.body.contentLength()
                if (size < 0) size = if (length >= 0) at + length else -1
                endless =
                    size < 0 &&
                        (r.headers["icy-name"] != null || r.headers["icy-br"] != null || kind.contains("mpegurl", true))
                known = true
                front = at
                gate.broadcast()
            }
            if (endless) return
            val b = ByteArray(64 * 1024)
            r.body.byteStream().use { s ->
                while (true) {
                    val n = s.read(b)
                    if (n < 0) break
                    val stop = alone {
                        out?.let {
                            it.seek(at)
                            it.write(b, 0, n)
                        }
                        add(at, at + n)
                        at += n
                        front = at
                        gate.broadcast()
                        shut || moved(at) || held(at) > 0
                    }
                    if (stop) {
                        alone { if (moved(at)) front = -1 }
                        return
                    }
                }
            }
            alone {
                if (size < 0) size = at
                gate.broadcast()
            }
            if (at < size) throw IOException("cut short at $at of $size")
        }
    }

    /** Whether what is wanted now is somewhere this fetch won't come to soon. */
    private fun moved(at: Long): Boolean =
        held(want) == 0L && (want < at || want > at + SOON) && (size < 0 || want < size)

    private fun finish() {
        if (way.keep == null || part.length() < size) return
        // What is open goes on being read under its new name.
        if (part.renameTo(whole)) tidy()
    }

    /** The oldest kept are let go of until all of them together are no bigger than was asked. */
    private fun tidy() {
        val most = way.keep?.most ?: return
        val all = room.listFiles().orEmpty().filter { "." !in it.name }.sortedByDescending { it.lastModified() }
        var sum = 0L
        for (f in all) {
            sum += f.length()
            if (sum > most && f.name != name) f.delete()
        }
    }

    override fun ahead(at: Long): Long = alone { held(at) }

    /** Reading will be from here soon: fetch it before what comes first in the file. */
    fun soon(at: Long) = alone { if (held(at) == 0L) want = at }

    override fun read(at: Long, into: ByteArray, count: Int): Int = alone {
        while (true) {
            if (shut) throw IOException("shut")
            if (size in 0..at) return 0
            val n = held(at)
            val enough = if (size >= 0) minOf(count.toLong(), size - at) else count.toLong()
            if (n >= enough || n > 0 && wrong != null) {
                val f = out ?: throw IOException("shut")
                f.seek(at)
                val get = minOf(n, count.toLong()).toInt()
                var got = 0
                while (got < get) {
                    val k = f.read(into, got, get - got)
                    if (k <= 0) break
                    got += k
                }
                want = at + got
                return got
            }
            wrong?.let { throw it }
            val far = moved(front)
            want = at + n
            if (far) call?.cancel().also { front = -1 }
            gate.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(1.0))
        }
        @Suppress("UNREACHABLE_CODE") 0
    }

    override fun close() {
        alone {
            if (shut) return
            shut = true
            call?.cancel()
            out?.close()
            out = null
            gate.broadcast()
        }
        part.delete()
    }

    companion object {
        private var parts = 0
        /** Nearer than this, waiting is quicker than asking again. */
        private const val SOON = 512 * 1024L
        private val http by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        }

        fun trouble(e: Throwable): PlaybackException {
            val code =
                when (e) {
                    is HttpDataSource.InvalidResponseCodeException -> PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    is SocketTimeoutException -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                    is UnknownHostException,
                    is ConnectException -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    is FileNotFoundException -> PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                    is IOException -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                    else -> PlaybackException.ERROR_CODE_DECODING_FAILED
                }
            return PlaybackException(e.message, e, code)
        }
    }
}
