// v2027.1.1
package art.kquinn.kuetv

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the TV and the phone tell each other can't be read, changed or passed on by anybody else on the Wi-Fi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SealedTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val low = "1".repeat(32)
    private val high = "f".repeat(32)
    private val open = ArrayList<() -> Unit>()

    /** All that went over the Wi-Fi, both ways. */
    private val heard = CopyOnWriteArrayList<String>()

    @After
    fun end() {
        open.forEach { it() }
        Sync.published = ""
    }

    private fun free() = ServerSocket(0).use { it.localPort }

    /** A device answering with [key], with somebody listening in between; its port. */
    private fun device(key: String, onAgree: (String) -> String): Int {
        val port = free()
        val server = SyncServer(key, port, onAgree)
        assertTrue(server.start())
        open += server::stop
        val tap = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        open += tap::close
        thread(isDaemon = true) {
            while (true) {
                val near = runCatching { tap.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    val far = Socket("127.0.0.1", port)
                    val one = thread { copy(near, far) }
                    copy(far, near)
                    runCatching { near.close() }
                    runCatching { far.close() }
                    one.join()
                }
            }
        }
        return tap.localPort
    }

    private fun copy(from: Socket, to: Socket) {
        runCatching {
            val b = ByteArray(8192)
            while (true) {
                val n = from.getInputStream().read(b)
                if (n < 0) break
                heard += String(b, 0, n, Charsets.ISO_8859_1)
                to.getOutputStream().write(b, 0, n)
            }
        }
    }

    private val parts =
        mapOf("account" to Sync.Part(5, "http://tv.example\nanna\ns3cretPass\n"), "free" to Sync.Part(1, "é"))

    @Test
    fun onlyTheSameKeyReadsWhatItHas() {
        Sync.published = Sync.pack(parts)
        val port = device(low) { it }
        val said = Sync.answerOf("127.0.0.1", low, port)
        assertEquals(parts, (said as Sync.Said.Parts).parts)
        assertEquals(Sync.Said.OtherKey, Sync.answerOf("127.0.0.1", high, port))
        val all = heard.joinToString("")
        for (secret in listOf("s3cretPass", "anna", "tv.example", "account", low, high)) assertFalse(
            secret,
            secret in all,
        )
    }

    @Test
    fun anOldAnswerIsNotTakenForANewOne() {
        val first = Sealed.seal(low, "then", Sync.about("one"))
        assertEquals("then", Sealed.open(low, first, Sync.about("one")))
        assertNull(Sealed.open(low, first, Sync.about("two")))
        val changed = Sealed.read(first)!!.also { it[20] = (it[20] + 1).toByte() }
        assertNull(Sealed.open(low, Sealed.written(changed), Sync.about("one")))
        assertNull(Sealed.open(low, "no", Sync.about("one")))
        assertNotEquals("never the same twice", first, Sealed.seal(low, "then", Sync.about("one")))
    }

    @Test
    fun twoThatHaveNeverMetEndOnTheLowerKey() {
        val agreed = CopyOnWriteArrayList<String>()
        val theirs =
            device(low) {
                agreed += it
                minOf(it, low)
            }
        assertEquals("the lower is theirs", low, Sync.meet("127.0.0.1", high, theirs))
        agreed.clear()
        val other =
            device(high) {
                agreed += it
                minOf(it, high)
            }
        assertEquals("the lower is ours", low, Sync.meet("127.0.0.1", low, other))
        assertTrue("and they are told it", low in agreed)
        val all = heard.joinToString("")
        assertFalse("neither key was ever sent as it is", low in all || high in all)
    }

    @Test
    fun oneThatDoesNotSyncAgreesNothing() {
        val port = device(high) { "" }
        assertEquals("", Sync.meet("127.0.0.1", low, port))
        Sync.published = ""
        assertEquals("nothing gathered yet", Sync.Said.Nothing, Sync.answerOf("127.0.0.1", high, port))
    }

    @Test
    fun theWayItWasAskedBeforeIsRefused() {
        Sync.published = Sync.pack(parts)
        val port = device(low) { it }
        for (path in
            listOf("/sync?key=$low", "/pair?key=$low", "/", "/what", "/meet?h=", "/meet?h=abc", "/agree?h=a&k=b")) {
            val r = Neighbours.ask("127.0.0.1", port, path, 2_000)
            assertEquals(path, 403 to "no", r)
        }
    }

    @Test
    fun aKeySentInTheOpenIsNotUsedAgain() {
        app.getSharedPreferences("sync", Context.MODE_PRIVATE)
            .edit()
            .putString("key", low)
            .putString("direction", "send")
            .commit()
        val now = Sync.key(app)
        assertEquals(32, now.length)
        assertNotEquals(low, now)
        assertEquals("the same from then on", now, Sync.key(app))
        assertEquals("send", Sync.direction(app))
        assertTrue(Sync.isOn(app))
        // Switched off stays off.
        app.getSharedPreferences("sync", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("key", "")
            .putString("lastKey", low)
            .commit()
        assertFalse(Sync.isOn(app))
        Sync.turnOn(app)
        assertNotEquals(low, Sync.key(app))
        assertEquals(32, Sync.key(app).length)
    }

    @Test
    fun theDoorOpensAgainAsTheOneBeforeCloses() {
        val port = free()
        val before = ServerSocket(port)
        thread {
            Thread.sleep(400)
            before.close()
        }
        val server = SyncServer(low, port)
        assertTrue(server.start())
        open += server::stop
        assertEquals(200 to Sync.HELLO, Neighbours.ask("127.0.0.1", port, "/hello", 2_000))
    }

    @Test
    fun aMeetingNeedsARealHalf() {
        val a = Meeting()
        val b = Meeting()
        assertEquals(a.secret(b.mine, asked = a.mine), b.secret(a.mine, asked = a.mine))
        assertNotEquals(a.secret(b.mine, asked = a.mine), Meeting().secret(b.mine, asked = a.mine))
        assertNull(a.secret("nothing", asked = a.mine))
        // A point that isn't on the curve is refused.
        val bad = Sealed.read(b.mine)!!.also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNull(a.secret(Sealed.written(bad), asked = a.mine))
    }
}
