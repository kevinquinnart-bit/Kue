// v2026.12.29.3
package art.kquinn.kuetv

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.IntBuffer
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sharing: a recording by a link of its own, a programme or film by its page, from a phone and from a TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi")
class ShareTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val key = "k".repeat(24)
    private val recorder = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val asked = CopyOnWriteArrayList<String>()

    @Volatile private var shared = 0L
    @Volatile private var answer = 200
    @Volatile private var version = 9

    /** What the recorder gives as the whole of a link, as it writes it. */
    @Volatile private var whole = "null"

    /** How the recorder stands with its secure links; a recorder before v9 says nothing of them. */
    @Volatile private var secure = ""

    @Before
    fun start() {
        recorder.createContext("/") { x ->
            val what = x.requestMethod + " " + x.requestURI.path
            asked += what
            val until = System.currentTimeMillis() + 7 * 86_400_000L
            val (code, said) =
                when {
                    what == "GET /api/status" -> 200 to """{"version": $version, "free_gb": 40, "plans": 0$secure}"""
                    what == "GET /api/recordings" ->
                        200 to
                            """[{"id": "7-1", "title": "A Place in the Sun", "channel": "Channel 4", "start": 1766502000000,
                               "stop": 1766505600000, "bytes": 2147483648, "words": "made", "shared": $shared},
                               {"id": "8-1", "title": "Locked one", "channel": "", "start": 1766402000000,
                               "stop": 1766405600000, "bytes": 5, "locked": true}]"""
                    what == "POST /api/recordings/7-1/share" && answer == 200 -> {
                        shared = until
                        200 to """{"path": "/w/abcdefghijklmnopqrstuv", "until": $until, "link": $whole}"""
                    }
                    what == "DELETE /api/recordings/7-1/share" -> {
                        shared = 0
                        200 to """{"ended": true}"""
                    }
                    what.startsWith("POST") -> answer to "{}"
                    else -> 404 to "{}"
                }
            val bytes = said.toByteArray()
            x.sendResponseHeaders(code, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        recorder.start()
        app.getSharedPreferences("cloud", Context.MODE_PRIVATE)
            .edit()
            .putString("address", "http://127.0.0.1:" + recorder.address.port)
            .putString("key", key)
            .commit()
    }

    @After
    fun stop() {
        recorder.stop(0)
        Share.code = null
        CloudRecorder.securePort = 443
        CloudRecorder.knockedAt = 0
        app.getSharedPreferences("cloud", Context.MODE_PRIVATE).edit().clear().commit()
        Recordings.here(app).forEach { it.delete() }
    }

    /** Lets time pass. Changes are passed on by hand, as an earlier test can end with the app's own way of it stuck. */
    private fun settle(ms: Long) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 50).toInt()) {
            looper.idle()
            Snapshot.sendApplyNotifications()
            rule.mainClock.advanceTimeBy(50)
            Thread.sleep(6)
        }
        looper.idle()
    }

    private fun open(phone: Boolean) {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            PartForChecks(
                Library(emptyList(), emptyList(), emptyList(), emptyList()),
                Favourites(rule.activity),
                "Recordings",
                phone = phone,
            )
            ShareCode()
        }
        settle(2_000)
    }

    private fun shown(text: String) =
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun tap(text: String) {
        val all = rule.onAllNodes(hasText(text))
        all[all.fetchSemanticsNodes().size - 1].performClick()
        settle(1_000)
    }

    /** What was handed to the phone's share list last; null when nothing was. */
    private fun sent(): Intent? {
        var last: Intent? = null
        while (true) {
            val next = Shadows.shadowOf(app).nextStartedActivity ?: return last
            if (next.action == Intent.ACTION_CHOOSER)
                last = next.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        }
    }

    private fun picture(name: String): Bitmap {
        val roots = rule.onAllNodes(isRoot())
        val shot = roots[roots.fetchSemanticsNodes().size - 1].captureToImage().asAndroidBitmap()
        System.getenv("KUE_PICTURES")?.let { folder ->
            File(folder).mkdirs()
            File(folder, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return shot
    }

    /** What a phone's camera reads in a picture of the screen. */
    private fun read(shot: Bitmap): String {
        val dots = IntArray(shot.width * shot.height)
        shot.copy(Bitmap.Config.ARGB_8888, false).getPixels(dots, 0, shot.width, 0, 0, shot.width, shot.height)
        val seen = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(shot.width, shot.height, dots)))
        return QRCodeReader().decode(seen).text
    }

    @Test
    fun aRecordingGoesFromAPhoneByItsOwnLink() {
        open(phone = true)
        tap("A Place in the Sun")
        picture("share-menu")
        tap("Share")
        val send = sent()!!
        val text = send.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.startsWith("A Place in the Sun\n"))
        assertTrue(text, text.endsWith("/w/abcdefghijklmnopqrstuv"))
        assertTrue(text, "Channel 4" in text && "until" in text)
        assertFalse("never the recorder's key", key in text)
        settle(500)
        assertTrue("the list says so at once", shown("· Shared"))
        tap("A Place in the Sun")
        picture("share-menu-shared")
        tap("Stop sharing")
        assertTrue("DELETE /api/recordings/7-1/share" in asked)
        settle(500)
        assertFalse(shown("· Shared"))
        tap("Locked one")
        assertTrue(shown("Delete"))
        assertFalse("nothing to share in one that can't be played", shown("Share"))
    }

    @Test
    fun theSecureLinkIsTheOneSentWhenThereIsOne() {
        val old = "http://127.0.0.1:" + recorder.address.port + "/w/abcdefghijklmnopqrstuv"
        assertEquals(old, CloudRecorder.share(app, "7-1").link)
        whole = "\"http://example.com/w/abcdefghijklmnopqrstuv\""
        assertEquals("only a secure one takes its place", old, CloudRecorder.share(app, "7-1").link)
        whole = "\"https://203.0.113.207/w/abcdefghijklmnopqrstuv\""
        assertEquals("https://203.0.113.207/w/abcdefghijklmnopqrstuv", CloudRecorder.share(app, "7-1").link)
        open(phone = true)
        tap("A Place in the Sun")
        tap("Share")
        val text = sent()!!.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.endsWith("https://203.0.113.207/w/abcdefghijklmnopqrstuv"))
        assertFalse(text, "Wi-Fi" in text)
        assertEquals("a recorder before v9", CloudRecorder.whyNotSecure(app))
    }

    @Test
    fun theRecordersSecurePortIsTriedOnceWhenNothingHasComeInByIt() {
        ServerSocket(0).use { door ->
            CloudRecorder.securePort = door.localPort
            door.soTimeout = 700
            fun cameIn(): Int? = runCatching { door.accept().use { it.getInputStream().read() } }.getOrNull()
            CloudRecorder.status(app)
            assertNull("not one of a recorder before v9", cameIn())
            secure = """, "secure": {"until": 1766509200000, "asked": true, "why": ""}"""
            CloudRecorder.status(app)
            assertNull("nor one that has been", cameIn())
            secure = """, "secure": {"until": 0, "asked": false, "why": ""}"""
            CloudRecorder.status(app)
            assertEquals("the way a secure connection begins", 0x16, cameIn())
            CloudRecorder.status(app)
            assertNull("not again and again", cameIn())
            assertEquals("nothing has come in by port 443", CloudRecorder.whyNotSecure(app))
        }
    }

    @Test
    fun aRecorderThatCannotSaysWhy() {
        answer = 507
        assertTrue(CloudRecorder.share(app, "7-1").why.startsWith("The recorder is too full"))
        answer = 404
        assertEquals("The recorder no longer has it.", CloudRecorder.share(app, "7-1").why)
        version = 7
        assertTrue(CloudRecorder.share(app, "7-1").why.startsWith("Your recorder is about to update"))
        assertNull(CloudRecorder.share(app, "7-1").link)
        open(phone = true)
        tap("A Place in the Sun")
        tap("Share")
        assertNull("nothing is sent", sent())
    }

    @Test
    fun oneKeptOnThePhoneGoesAsTheVideo() {
        File(Recordings.folder(app), "Bravo 2026-12-29 20.00.00.ts").writeBytes(ByteArray(2 shl 20))
        open(phone = true)
        tap("Bravo 2026-12-29 20.00.00")
        tap("Share the video")
        val send = sent()
        assertNotNull(send)
        val uri = send!!.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        assertEquals("content", uri?.scheme)
        assertEquals(2L shl 20, app.contentResolver.openInputStream(uri!!)!!.use { it.readBytes().size.toLong() })
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
    fun onATvItIsACodeToScan() {
        Shadows.shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        open(phone = false)
        tap("A Place in the Sun")
        tap("Share")
        settle(500)
        assertNull("nothing to hand it to on a TV", sent())
        assertTrue(shown("Point a phone's camera at this"))
        assertEquals(
            "http://127.0.0.1:" + recorder.address.port + "/w/abcdefghijklmnopqrstuv",
            Share.code?.link,
        )
        assertTrue(rule.onAllNodes(hasContentDescription("Code to scan")).fetchSemanticsNodes().isNotEmpty())
        tap("Close")
        assertNull(Share.code)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
    fun aCameraReadsTheCode() {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1))
        rule.mainClock.autoAdvance = false
        val link = "http://203.0.113.207:8090/w/abcdefghijklmnopqrstuv"
        rule.setContent {
            ShareCard(
                Share.Code("A Place in the Sun", "Tue 23 Dec 15:00 · 60 min · Channel 4\nWorks until Tue 5 Jan", link),
                remember { FocusRequester() },
            ) {}
        }
        settle(500)
        assertEquals(link, read(picture("share-tv")))
    }

    @Test
    fun programmesGoToTheirChannelsOwnPlayer() {
        assertEquals(
            "https://www.bbc.co.uk/iplayer/search?q=Strictly+Come+Dancing",
            Share.programmePage("UK: BBC One HD", "Strictly Come Dancing"),
        )
        assertEquals(
            "https://www.google.com/search?q=Tom+%26+Jerry+Sky+Sports+Main+Event",
            Share.programmePage("Sky Sports Main Event", "Tom & Jerry"),
        )
        assertEquals("https://www.imdb.com/title/tt1109624/", Share.titlePage("Paddington", 2014, "tt1109624", false))
        assertEquals(
            "https://www.google.com/search?q=Paddington+2014+film",
            Share.titlePage("Paddington", 2014, null, false),
        )
        Share.programme(app, "BBC One", "Strictly Come Dancing", 1766502000000)
        settle(500)
        val text = sent()!!.getStringExtra(Intent.EXTRA_TEXT)!!.lines()
        assertEquals("Strictly Come Dancing", text[0])
        assertTrue(text[1], text[1].startsWith("BBC One · "))
        assertEquals(3, text.size)
    }

    @Test
    fun aRecorderAtHomeIsSaidToBeOnlyThere() {
        assertTrue(Share.onlyAtHome("http://192.168.1.20:8090/w/x"))
        assertTrue(Share.onlyAtHome("http://10.0.0.4:8090/w/x"))
        assertTrue(Share.onlyAtHome("http://recorder.local:8090/w/x"))
        assertFalse(Share.onlyAtHome("http://203.0.113.7:8090/w/x"))
        assertFalse(Share.onlyAtHome("https://tv.example.com/w/x"))
    }
}
