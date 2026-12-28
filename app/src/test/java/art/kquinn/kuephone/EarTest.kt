// v2026.12.25
package art.kquinn.kuephone

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Setting up recording: the way to Android's page, what a tap on KuePhone's notification does, and all of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EarTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val notices = app.getSystemService(NotificationManager::class.java)

    @Before
    fun up() {
        Report.init(app)
        FakePhone.onAComputer()
        Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1)
        Settings.Global.putInt(app.contentResolver, "adb_enabled", 1)
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val wifi = ShadowNetworkCapabilities.newInstance()
        shadowOf(wifi).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        for (n in cm.allNetworks) shadowOf(cm).setNetworkCapabilities(n, wifi)
    }

    @After
    fun down() {
        Ear.instead = null
        Ear.forget(app)
    }

    private fun settle(done: () -> Boolean) {
        for (n in 1..400) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(50)
        }
        throw AssertionError("it never got there: " + Ear.at + ", " + Ear.now + ", " + Ear.trouble)
    }

    private fun shown(): Notification = shadowOf(notices).getNotification(7004)

    private fun title() = shown().extras.getString(Notification.EXTRA_TITLE)

    private fun phoneSettings(tile: String?) {
        val pm = shadowOf(app.packageManager)
        val page = ComponentName("com.android.settings", "com.android.settings.Settings\$DevelopmentSettingsActivity")
        pm.addActivityIfNotPresent(page)
        for (n in listOfNotNull("com.android.settings.Other", tile)) pm.addServiceIfNotPresent(
            ComponentName(page.packageName, n)
        )
        for (does in
            listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, TileService.ACTION_QS_TILE_PREFERENCES)) pm
            .addIntentFilterForActivity(page, IntentFilter(does).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }

    private fun straight(name: String) {
        val tile = "com.android.settings.development.qstile.$name"
        phoneSettings(tile)
        assertTrue(Ear.openPage(app))
        val i = shadowOf(app).nextStartedActivity
        assertEquals("android.service.quicksettings.action.QS_TILE_PREFERENCES", i.action)
        assertEquals("com.android.settings", i.`package`)
        @Suppress("DEPRECATION")
        assertEquals(
            ComponentName("com.android.settings", tile),
            i.getParcelableExtra<ComponentName>(Intent.EXTRA_COMPONENT_NAME),
        )
        // From its start, not as it was left.
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }

    @Test fun straightToThePageWhereThereIsAWay() = straight("DevelopmentTiles\$WirelessDebugging")

    @Test fun andByWhatAndroid17CallsIt() = straight("AdbWirelessDebuggingDevelopmentTile")

    @Test
    fun elseToItsLineInDeveloperOptions() {
        phoneSettings(null)
        assertNull(Ear.tilePage(app))
        assertTrue(Ear.openPage(app))
        val i = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, i.action)
        assertEquals("toggle_adb_wireless", i.getStringExtra(":settings:fragment_args_key"))
        assertEquals(
            "toggle_adb_wireless",
            i.getBundleExtra(":settings:show_fragment_args")!!.getString(":settings:fragment_args_key"),
        )
    }

    /** It never opens KuePhone while the digits are waited for: Android's page with them closes when anything does. */
    @Test
    fun aTapOnTheNotificationNeverGoesRound() {
        phoneSettings("com.android.settings.development.qstile.DevelopmentTiles\$WirelessDebugging")
        Ear.hunt(app)
        assertEquals(Ear.At.LOOKING, Ear.at)
        val waiting = shown()
        assertEquals(NotificationManager.IMPORTANCE_LOW, notices.getNotificationChannel(waiting.channelId).importance)
        assertEquals("com.android.settings", shadowOf(waiting.contentIntent).savedIntent.`package`)
        Ear.ask(app, 40_123)
        assertEquals(Ear.At.CODE, Ear.at)
        val n = shown()
        assertTrue(shadowOf(n.contentIntent).isBroadcastIntent)
        assertTrue(shadowOf(n.fullScreenIntent).isBroadcastIntent)
        assertEquals("Type the 6 digits", n.actions.single().title)
        assertEquals("code", n.actions.single().remoteInputs.single().resultKey)
        // A tap beside the button only shows it again.
        EarCode().onReceive(app, shadowOf(n.contentIntent).savedIntent)
        assertEquals("Type the 6 digits here", title())
        // Too few of them, and it asks again for the same page.
        Ear.typed(app, "12 34", 40_123)
        assertEquals("It needs all 6 digits", title())
        assertEquals(Ear.At.CODE, Ear.at)
        // Android's page closes once KuePhone is opened: new digits then.
        Ear.back(app)
        assertEquals(Ear.At.LOOKING, Ear.at)
    }

    /** What the phone starts when it is asked to, here: it only says that it is there. */
    private fun listener(command: String) {
        val port = Regex("KUE_PORT=(\\d+)").find(command)!!.groupValues[1].toInt()
        val word = Seal.bytes(Regex("KUE_WORD=(\\w+)").find(command)!!.groupValues[1])
        val door = ServerSocket(port, 5, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (true) {
                val s = door.accept()
                runCatching {
                    s.use {
                        val way = DataInputStream(it.inputStream)
                        val out = DataOutputStream(it.outputStream)
                        if (Seal.answer(way, out, word) && way.readByte().toInt() == CallEar.HELLO)
                            out.writeInt(CallEar.VERSION)
                        else door.close()
                    }
                }
            }
        }
    }

    @Test
    fun theDigitsAndItIsOn() {
        val asked = ArrayList<String>()
        var key = ""
        var seen = 0
        FakePhone.shell(
            // It is a moment before the phone has written the pairing down.
            knows = { ++seen > 2 },
            run = { c ->
                asked += c
                if ("app_process" in c) listener(c)
                if ("pm grant" in c) shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
                ""
            },
        ) { port ->
            Ear.instead = { port }
            FakePhone.pairing("048213", { key = it }) {
                Ear.typed(app, "048 213", it)
                settle { key.isNotEmpty() }
            }
            settle { Ear.at == Ear.At.NOWHERE && Ear.now == Ear.Now.READY }
            assertTrue(key.endsWith(" KuePhone@phone"))
            assertTrue(Ear.paired(app))
            assertTrue(CallTape.wanted(app))
            assertTrue(asked.any { "pm grant art.kquinn.kuephone android.permission.WRITE_SECURE_SETTINGS" in it })
            settle { title() == "Call recording is on" }
            // Android's seven days are lifted for it, and are back once it is switched off.
            assertEquals("0", Settings.Global.getString(app.contentResolver, "adb_allowed_connection_time"))
            assertEquals("", Ear.ensure(app))
            Ear.forget(app)
            assertNull(Settings.Global.getString(app.contentResolver, "adb_allowed_connection_time"))
            assertEquals(1, Settings.Global.getInt(app.contentResolver, "adb_enabled", 0))
            assertFalse(Ear.paired(app))
        }
    }

    @Test
    fun theWrongDigitsAreAskedForAgain() {
        FakePhone.pairing("048213", {}) { port ->
            Ear.typed(app, "048214", port)
            assertEquals(Ear.At.WORKING, Ear.at)
            settle { Ear.at == Ear.At.LOOKING }
        }
        assertEquals("Those digits didn't work. Try new ones", title())
        assertFalse(Ear.paired(app))
    }

    /** With USB debugging off it goes when Wireless debugging does: one more tap, asked for in KuePhone. */
    @Test
    fun andForWhenTheyAreOut() {
        Settings.Global.putInt(app.contentResolver, "adb_enabled", 0)
        assertFalse(Ear.stays(app))
        assertFalse("not let", Ear.stay(app))
        shadowOf(app).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        assertTrue(Ear.stay(app))
        assertTrue(Ear.stays(app))
        assertEquals(1, Settings.Global.getInt(app.contentResolver, "adb_enabled", 0))
        Ear.forget(app)
        assertEquals("as it was", 0, Settings.Global.getInt(app.contentResolver, "adb_enabled", 1))
        assertNotNull(Ear.trouble)
    }
}
