// v2026.12.24
package art.kquinn.kuetv

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/*
 * KueTV's torrent part. The torrent engine runs in a process of its own, as Android can stop it: the player then sees
 * that stream fail and moves to the next one, as it does for any stream that won't play, and the Report says which part
 * Android stopped. The two talk over a connection inside the phone or TV only (127.0.0.1): the player asks for the film
 * from a place in it, and the torrent part sends the film's bytes as they arrive.
 */

/** The film-sending side, in the torrent part. */
object TorrentServer {
    const val PORT_FILE = "torrent-port"

    private var server: ServerSocket? = null
    /** The films being sent now: a newer request replaces them. */
    private val sending = Collections.synchronizedSet(HashSet<Pair<Thread, Socket>>())

    @Synchronized
    fun start(context: Context) {
        if (server?.isClosed == false) return
        val s = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        server = s
        Thread(
                {
                    while (!s.isClosed) {
                        val client =
                            try {
                                s.accept()
                            } catch (e: IOException) {
                                break
                            }
                        Thread({ serve(context, client) }, "kuetv-torrent-send").apply { isDaemon = true }.start()
                    }
                },
                "kuetv-torrent-server",
            )
            .apply { isDaemon = true }
            .start()
        // Where to find it, for KueTV's main part: written whole, then put in place.
        val dir = context.filesDir
        val temp = File(dir, "$PORT_FILE.new")
        temp.writeText(s.localPort.toString())
        temp.renameTo(File(dir, PORT_FILE))
        Report.note("Torrent", "the torrent part started")
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        endSending()
    }

    private fun endSending() {
        val me = Thread.currentThread()
        val all = synchronized(sending) { sending.toList() }
        for ((thread, socket) in all) if (thread != me) {
            thread.interrupt()
            runCatching { socket.close() }
        }
    }

    private fun serve(context: Context, client: Socket) {
        try {
            client.soTimeout = 10_000
            val input = client.getInputStream()
            val out = client.getOutputStream()
            val words = TorrentLink.readLine(input).split(' ')
            client.soTimeout = 0
            when (words.firstOrNull()) {
                "STOP" -> {
                    endSending()
                    Torrents.stopCurrent()
                    answer(out, "OK")
                }
                "CLOSE" -> {
                    endSending()
                    Torrents.close(context)
                    answer(out, "OK")
                }
                "FILM" ->
                    if (words.size >= 4)
                        send(
                            context,
                            client,
                            out,
                            words[1].toLongOrNull() ?: 0L,
                            words[2].toLongOrNull() ?: -1L,
                            URLDecoder.decode(words[3], "UTF-8"),
                        )
            }
        } catch (e: Exception) {
            // The player went, or the request was cut short: nothing to say.
        } finally {
            runCatching { client.close() }
        }
    }

    private fun answer(out: OutputStream, line: String) {
        out.write((line.replace('\n', ' ') + "\n").toByteArray(Charsets.UTF_8))
        out.flush()
    }

    /** Sends the film from [from], [length] bytes of it (-1: to the end), waiting for each part to arrive. */
    private fun send(context: Context, client: Socket, out: OutputStream, from: Long, length: Long, address: String) {
        // A newer request (the player moving within the film, or another stream) replaces any before it.
        endSending()
        val me = Thread.currentThread() to client
        sending += me
        try {
            val torrent =
                try {
                    Torrents.open(context, address)
                } catch (e: InterruptedIOException) {
                    return
                } catch (e: IOException) {
                    answer(out, "NO " + (e.message ?: "The torrent couldn't be started."))
                    return
                }
            if (from > torrent.size) {
                answer(out, "NO Asked to read past the end of the movie.")
                return
            }
            val count = if (length < 0) torrent.size - from else minOf(length, torrent.size - from)
            answer(out, "OK " + torrent.size + " " + count)
            val buffer = ByteArray(64 * 1024)
            var position = from
            var left = count
            while (left > 0) {
                val n = torrent.read(position, buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                out.write(buffer, 0, n)
                position += n
                left -= n
            }
            out.flush()
        } catch (e: InterruptedIOException) {
            // Replaced by a newer request, or the player closed.
        } catch (e: IOException) {
            if (!client.isClosed) Report.note("Torrent", "stopped sending: " + e.message)
        } finally {
            sending -= me
        }
    }
}

/** The torrent part's service: Android keeps the torrent part running while KueTV's player is joined to it. */
class TorrentService : Service() {
    private val binder = Binder()

    override fun onCreate() {
        super.onCreate()
        TorrentServer.start(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        TorrentServer.stop()
        super.onDestroy()
    }
}

/** KueTV's main part joined to the torrent part. */
object TorrentLink {
    @Volatile private var ready = CountDownLatch(1)
    private var bound = false
    private var app: Context? = null

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                ready.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                // Android stopped the torrent part. It starts it again by itself; until then, wait.
                ready = CountDownLatch(1)
                Report.note("Torrent", "the torrent part was stopped by Android; KueTV carries on")
            }

            override fun onBindingDied(name: ComponentName?) {
                synchronized(this@TorrentLink) {
                    runCatching { app?.unbindService(this) }
                    bound = false
                    ready = CountDownLatch(1)
                }
            }
        }

    /** Where the torrent part is listening, once it is running. Call off the main thread. */
    private fun port(context: Context): Int {
        val app = context.applicationContext
        synchronized(this) {
            if (!bound) {
                this.app = app
                ready = CountDownLatch(1)
                bound =
                    app.bindService(
                        Intent(app, TorrentService::class.java),
                        connection,
                        Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT,
                    )
                if (!bound) throw FileNotFoundException("The torrent part of KueTV couldn't be started.")
            }
        }
        if (!ready.await(20, TimeUnit.SECONDS)) throw FileNotFoundException("The torrent part of KueTV didn't start.")
        return File(app.filesDir, TorrentServer.PORT_FILE).readText().trim().toIntOrNull()
            ?: throw FileNotFoundException("The torrent part of KueTV didn't say where it is.")
    }

    /**
     * A connection to the torrent part, starting it if needed. Throws a FileNotFoundException when it can't be reached.
     */
    fun connect(context: Context): Socket {
        var last: IOException? = null
        for (attempt in 0 until 3) {
            val port = port(context)
            try {
                return Socket().apply { connect(InetSocketAddress("127.0.0.1", port), 3000) }
            } catch (e: IOException) {
                // Just stopped and starting again: give it a moment.
                last = e
                try {
                    Thread.sleep(1500)
                } catch (x: InterruptedException) {
                    throw InterruptedIOException()
                }
            }
        }
        throw FileNotFoundException(
            "The torrent part of KueTV couldn't be reached (" + last?.javaClass?.simpleName + ")."
        )
    }

    private fun tell(word: String) {
        val context = synchronized(this) { if (bound) app else null } ?: return
        runCatching {
            connect(context).use { s ->
                s.soTimeout = 15_000
                s.getOutputStream().write((word + "\n").toByteArray(Charsets.UTF_8))
                readLine(s.getInputStream())
            }
        }
    }

    /** The player moved on to something that isn't a torrent: stop fetching. Call off the main thread. */
    fun stop() = tell("STOP")

    /**
     * The player closed: stop fetching, remove what was fetched, and let the torrent part go. Call off the main thread.
     */
    fun close(context: Context) {
        tell("CLOSE")
        synchronized(this) {
            if (bound) runCatching { context.applicationContext.unbindService(connection) }
            bound = false
            ready = CountDownLatch(1)
        }
    }

    /** One line, read a byte at a time so nothing after it is taken. */
    fun readLine(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() < 8192) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            bytes.write(b)
        }
        return bytes.toString("UTF-8")
    }
}

/** Lets the player read a film out of a torrent as if it were a file on the internet, from KueTV's torrent part. */
@OptIn(UnstableApi::class)
class TorrentSource(private val context: Context) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var socket: Socket? = null
    private var input: InputStream? = null
    private var left = 0L
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val s = TorrentLink.connect(context)
        socket = s
        // Finding the torrent can take 35 seconds, and each part up to 90.
        s.soTimeout = 150_000
        val inStream = BufferedInputStream(s.getInputStream(), 64 * 1024)
        input = inStream
        val length = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else -1L
        val answer =
            try {
                s.getOutputStream().apply {
                    write(
                        ("FILM " +
                                dataSpec.position +
                                " " +
                                length +
                                " " +
                                URLEncoder.encode(dataSpec.uri.toString(), "UTF-8") +
                                "\n")
                            .toByteArray(Charsets.UTF_8)
                    )
                    flush()
                }
                TorrentLink.readLine(inStream)
            } catch (e: SocketTimeoutException) {
                throw FileNotFoundException("Nobody was found sharing this torrent.")
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                throw FileNotFoundException("The torrent part of KueTV stopped while starting it.")
            }
        when {
            answer.startsWith("OK ") ->
                left =
                    answer.split(' ').getOrNull(2)?.toLongOrNull()
                        ?: throw FileNotFoundException("The torrent part's answer couldn't be read.")
            answer.startsWith("NO ") -> throw FileNotFoundException(answer.removePrefix("NO "))
            else -> throw FileNotFoundException("The torrent part of KueTV stopped while starting it.")
        }
        started = true
        transferStarted(dataSpec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left <= 0L) return C.RESULT_END_OF_INPUT
        val from = input ?: throw IOException("Nothing is open.")
        val count =
            try {
                from.read(buffer, offset, minOf(length.toLong(), left).toInt())
            } catch (e: SocketTimeoutException) {
                throw FileNotFoundException("The torrent is arriving too slowly to play.")
            } catch (e: InterruptedIOException) {
                throw e
            } catch (e: IOException) {
                throw FileNotFoundException("The torrent part of KueTV stopped.")
            }
        // Ended early: the torrent part stopped, or gave up waiting for a part of the film.
        if (count < 0) throw FileNotFoundException("The torrent stopped arriving.")
        left -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        runCatching { socket?.close() }
        socket = null
        input = null
        if (started) {
            started = false
            transferEnded()
        }
    }
}
