// v2026.12.27
package art.kquinn.kuetv

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A recording that doesn't start: why is found out, and said in a few words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecordingCheckTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** The start of a recording: the lists of its streams ([kinds]), then its picture. */
    private fun recording(kinds: List<Int>, packets: Int = 400, locked: Boolean = false): ByteArray {
        val out = ByteArray(packets * 188) { 0xff.toByte() }
        fun put(n: Int, pid: Int, begins: Boolean, vararg body: Int) {
            val head =
                intArrayOf(
                    0x47,
                    (if (begins) 0x40 else 0) or (pid shr 8),
                    pid and 0xff,
                    if (locked && pid > 32) 0x90 else 0x10,
                )
            (head + body).forEachIndexed { i, v -> out[n * 188 + i] = v.toByte() }
        }
        put(0, 0, true, 0, 0, 0xb0, 13, 0, 1, 0xc1, 0, 0, 0, 1, 0xe0 or 0x10, 0x00, 0, 0, 0, 0)
        val streams = kinds.flatMapIndexed { i, k -> listOf(k, 0xe1, i, 0xf0, 0) }
        put(
            1,
            0x1000,
            true,
            *(listOf(0, 2, 0xb0, 13 + streams.size, 0, 1, 0xc1, 0, 0, 0xe1, 0, 0xf0, 0) + streams + listOf(0, 0, 0, 0))
                .toIntArray(),
        )
        for (n in 2 until packets) put(n, 0x100, n % 50 == 10, 0, 0, 1, 0xe0)
        // The first whole picture, in the eleventh packet.
        val at = 10 * 188
        out[at + 3] = (if (locked) 0xb0 else 0x30).toByte()
        out[at + 4] = 7
        out[at + 5] = 0x50
        return out
    }

    private fun serve(answer: (Socket) -> Unit): String {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (true) {
                val c = server.accept()
                thread(isDaemon = true) {
                    runCatching {
                        val from = c.getInputStream().bufferedReader()
                        while (from.readLine().isNotEmpty()) Unit
                        answer(c)
                    }
                    runCatching { c.close() }
                }
            }
        }
        return "http://127.0.0.1:" + server.localPort
    }

    private fun Socket.say(head: String, body: ByteArray = ByteArray(0)) {
        getOutputStream().write(("HTTP/1.0 $head\r\n\r\n").toByteArray() + body)
        getOutputStream().flush()
    }

    @Test
    fun whatIsInItIsRead() {
        val good = recording(listOf(0x1b, 0x0f))
        val seen = RecordingCheck.Ts.read(good, good.size)
        assertEquals(listOf("H.264", "AAC"), seen.kinds)
        assertEquals("packets", 400, seen.packets)
        assertEquals("the first whole picture", 10 * 188, seen.firstPicture)
        assertEquals(0, seen.scrambled)
        val page = "<html>Not found</html>".repeat(100).toByteArray()
        assertEquals(0, RecordingCheck.Ts.read(page, page.size).packets)
    }

    @Test
    fun aGoodOneHasNothingSaidOfIt() {
        val body = recording(listOf(0x1b, 0x0f))
        val url = serve { it.say("206 Partial Content\r\nContent-Range: bytes 0-${body.size - 1}/900000000", body) }
        val found = RecordingCheck.look("$url/v/1-1.ts?key=0123456789abcdef")
        assertEquals("", found.said)
        assertTrue(found.details, found.details.startsWith("858 MB, answered in ") && "H.264+AAC" in found.details)
        assertFalse("no address or key in the report", "127.0.0.1" in found.details || "0123456789" in found.details)
    }

    @Test
    fun whatIsWrongIsSaid() {
        val gone = serve { it.say("404 Not Found\r\nContent-Length: 0") }
        assertEquals("This recording isn't on the cloud recorder any more.", RecordingCheck.look("$gone/v/1.ts").said)
        val empty = serve { it.say("416 Range Not Satisfiable\r\nContent-Length: 0") }
        assertEquals("This recording is empty.", RecordingCheck.look("$empty/v/1.ts").said)
        assertEquals("The cloud recorder isn't answering.", RecordingCheck.look("http://127.0.0.1:1/v/1.ts").said)
        val locked = recording(listOf(0x1b, 0x0f), locked = true)
        val key = serve { it.say("200 OK\r\nContent-Length: ${locked.size}", locked) }
        assertEquals("The channel was locked when this was recorded.", RecordingCheck.look("$key/v/1.ts").said)
        val radio = recording(listOf(0x0f))
        val sound = serve { it.say("200 OK\r\nContent-Length: ${radio.size}", radio) }
        assertEquals("There's no picture in this recording.", RecordingCheck.look("$sound/v/1.ts").said)
        val quiet = serve {
            it.say("200 OK\r\nContent-Length: 900000000")
            Thread.sleep(20_000)
        }
        assertEquals("The cloud recorder isn't sending this.", RecordingCheck.look("$quiet/v/1.ts").said)
    }

    @Test
    fun filesOnTheDeviceToo() {
        val f = File(context.cacheDir, "one.ts")
        val at = Uri.fromFile(f).toString()
        assertTrue(RecordingCheck.isRecording(context, at))
        assertFalse("a film", RecordingCheck.isRecording(context, "http://provider.example/movie/1.mp4"))
        assertEquals("This recording's file has gone.", RecordingCheck.look(at).said)
        f.writeBytes(ByteArray(0))
        assertEquals("This recording is empty.", RecordingCheck.look(at).said)
        f.writeBytes(recording(listOf(0x1b, 0x0f)))
        assertEquals("", RecordingCheck.look(at).said)
        f.writeBytes(ByteArray(50_000))
        assertEquals("This recording is damaged.", RecordingCheck.look(at).said)
    }
}
