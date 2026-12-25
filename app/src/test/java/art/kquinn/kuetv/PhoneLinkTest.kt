// v2026.12.25
package art.kquinn.kuetv

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppTask
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowVpnService

/** The TV using the phone's connection: who is listened to, and what each says to the other. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneLinkTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val key = "0123456789abcdef0123456789abcdef"

    @Before
    fun aTvThatSyncs() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        Sync.setKey(app, key)
        ShadowVpnService.setPrepareResult(null)
        ShadowSettings.setCanDrawOverlays(true)
    }

    @After
    fun off() {
        if (PhoneLink.asking) PhoneLink.answered(app, false)
        PhoneLink.asked(app, "127.0.0.1", mapOf("on" to "0", "k" to PhoneLink.proof(key, "phone")))
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun putOn(pkg: String) {
        val screen = ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(screen)
            addIntentFilterForActivity(
                screen,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
            )
        }
    }

    /** The phone asking. Port 9 answers nobody, so nothing is fetched here. */
    private fun ask(new: Boolean = false, k: String = PhoneLink.proof(key, "phone")) =
        PhoneLink.asked(app, "127.0.0.1", mapOf("on" to "1", "new" to if (new) "1" else "0", "p" to "9", "k" to k))

    @Test
    fun onlyThePhoneItSyncsWithIsListenedTo() {
        assertEquals("Not synced with the TV yet", ask(new = true, k = "something else"))
        assertEquals(
            "the TV's own proof is no good either",
            "Not synced with the TV yet",
            ask(true, PhoneLink.proof(key, "tv")),
        )
        Sync.setKey(app, "")
        assertEquals("Turn on Sync with other device on the TV", ask(new = true))
        assertFalse(PhoneLink.isOn(app))
    }

    @Test
    fun theTvIsAskedOnceWhetherKueTvMayDoIt() {
        putOn("ie.rte.player.tv")
        ShadowVpnService.setPrepareResult(Intent("ask"))
        assertEquals("Press OK on the TV", ask(new = true))
        idle()
        assertTrue("the question is shown", PhoneLink.asking)
        assertEquals("Press OK on the TV", ask())
        ShadowVpnService.setPrepareResult(null)
        PhoneLink.answered(app, true)
        assertFalse(PhoneLink.asking)
        assertEquals("On: RTÉ Player", ask())
        assertTrue(PhoneLink.isOn(app))
    }

    @Test
    fun askedAgainTheQuestionAlreadyUpStays() {
        putOn("ie.rte.player.tv")
        val opened = { shadowOf(app as Application).nextStartedActivity }
        ShadowVpnService.setPrepareResult(Intent("ask"))
        ask(new = true)
        assertEquals(MainActivity::class.java.name, opened()?.component?.className)
        idle()
        val kueTv = ShadowAppTask.newInstance()
        shadowOf(app.getSystemService(ActivityManager::class.java)).setAppTasks(listOf(kueTv))
        assertEquals("Press OK on the TV", ask(new = true))
        assertNull("KueTV isn't opened afresh, which would close the question", opened())
        assertTrue("it comes to the front as it is", shadowOf(kueTv).hasMovedToFront())
        PhoneLink.answered(app, false)
        assertFalse("with no question, KueTV is opened as usual", PhoneLink.raised(app))
    }

    @Test
    fun aTvThatKeepsKueTvBackSaysToOpenIt() {
        putOn("ie.rte.player.tv")
        ShadowSettings.setCanDrawOverlays(false)
        val question = Intent("ask")
        ShadowVpnService.setPrepareResult(question)
        assertEquals("Open KueTV on the TV", ask(new = true))
        assertTrue(PhoneLink.waiting(ask()))
        var shown: Intent? = null
        PhoneLink.ask(app) { shown = it }
        assertEquals("opened, KueTV asks", question, shown)
        assertEquals("Press OK on the TV", ask())
    }

    @Test
    fun sayingNoOrTurningItOffOnTheTvStands() {
        putOn("ie.rte.player.tv")
        ShadowVpnService.setPrepareResult(Intent("ask"))
        ask(new = true)
        idle()
        PhoneLink.answered(app, false)
        assertFalse(PhoneLink.isOn(app))
        assertEquals("the phone asking again changes nothing", "Turned off on the TV", ask())
        ShadowVpnService.setPrepareResult(null)
        assertEquals("turned on again by hand on the phone", "On: RTÉ Player", ask(new = true))
        PhoneLink.turn(app, false)
        assertEquals("Turned off on the TV", ask())
        PhoneLink.turn(app, true)
        assertEquals("On: RTÉ Player", ask())
    }

    @Test
    fun aPhoneSilentForAMomentIsWaitedFor() {
        assertFalse("a sleeping phone misses one or two", PhoneLink.givenUp(2, 2_000, on = false))
        assertTrue("then the TV says so", PhoneLink.givenUp(3, 3_000, on = false))
        assertFalse("with the players on it, it has longer", PhoneLink.givenUp(8, 9_000, on = true))
        assertTrue("…but not for ever", PhoneLink.givenUp(9, 13_000, on = true))
        assertFalse("nor is one slow answer the end of it", PhoneLink.givenUp(1, 13_000, on = true))
    }

    @Test
    fun onlyTheIrishPlayersAreInIt() {
        assertEquals("No Irish player on the TV yet", ask(new = true))
        assertTrue("it is on all the same, for when one is", PhoneLink.isOn(app))
        listOf("com.netflix.ninja", "uk.co.bbc.iplayer", "ie.rte.player.tv", "ie.tg4.player.tv").forEach { putOn(it) }
        assertEquals(setOf("ie.rte.player.tv", "ie.tg4.player.tv"), PhoneLink.players(app).keys)
        assertEquals("On: RTÉ Player, TG4 Player", ask())
    }

    @Test
    fun thePhoneFetchesOnlyForTheTvThatShowsItsProof() {
        assertEquals(PhoneLink.HELLO, PhoneLink.answer(app, "/hello", "192.168.1.50"))
        assertNull(PhoneLink.answer(app, "/tv?k=wrong", "192.168.1.50"))
        assertNull(
            "nor the phone's own",
            PhoneLink.answer(app, "/tv?k=" + PhoneLink.proof(key, "phone"), "192.168.1.50"),
        )
        assertNotEquals("192.168.1.50", PhoneLink.lentTo)
        PhoneLink.place = "Dublin, Ireland"
        assertEquals(
            PhoneLink.HELLO + "\nDublin, Ireland",
            PhoneLink.answer(app, "/tv?k=" + PhoneLink.proof(key, "tv"), "192.168.1.86"),
        )
        assertEquals("192.168.1.86", PhoneLink.lentTo)
        Sync.setKey(app, "")
        assertNull("nobody, with no key", PhoneLink.answer(app, "/tv?k=" + PhoneLink.proof("", "tv"), "192.168.1.50"))
    }
}
