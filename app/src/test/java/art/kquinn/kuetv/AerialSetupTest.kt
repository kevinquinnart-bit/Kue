package art.kquinn.kuetv

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * The fixes from Kevin's JVC Fire TV report (10 December 2026): the aerial set-up's numbers, the list another TV's
 * numbers point to, the inputs that are not the aerial, and switching KueTV's start-up on and off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AerialSetupTest {
    private val plans = AerialLists.parse(File("src/main/assets/aerial-channels.json").readText())
    private val app get() = RuntimeEnvironment.getApplication()

    @After fun clear() = AerialLists.clearSetup(app)

    @Test fun aNumberSetOnThisTvComesFirst() {
        AerialLists.setForChecks(plans, "GB-freeview")
        assertEquals(101, Aerial.numberFor("UK: BBC One HD"))
        AerialLists.setNumber(app, listOf("BBC One", "BBC 1"), 1)
        assertEquals(1, Aerial.numberFor("UK: BBC One HD"))
        assertEquals(1, Aerial.numberFor("BBC 1"))
        assertTrue(AerialLists.setUp(app, "BBC One"))
        assertEquals(1, AerialLists.setUpCount(app))
        // Put right again: the newest number wins, and the channel is counted once.
        AerialLists.setNumber(app, listOf("BBC One", "BBC 1"), 2)
        assertEquals(2, Aerial.numberFor("BBC One"))
        assertEquals(1, AerialLists.setUpCount(app))
        // Other channels keep the list's numbers.
        assertEquals(49, Aerial.numberFor("4seven"))
        AerialLists.clearSetup(app)
        assertEquals(101, Aerial.numberFor("BBC One"))
    }

    @Test fun oneChannelPointsToTheTvsWayOfNumbering() {
        AerialLists.setForChecks(plans, "GB-freeview")
        assertEquals(listOf("GB-freely"), AerialLists.listsWith("BBC One", 1).map { it.id })
        assertEquals(emptyList<String>(), AerialLists.listsWith("BBC One", 777).map { it.id })
    }

    /** The JVC's own list of inputs: no tuner KueTV may take for the aerial. */
    @Test fun newsAndTheSetTopBoxAreNotTheAerial() {
        val jvc = listOf(
            Aerial.Seen("com.tubitv.ott", false),
            Aerial.Seen("com.amazon.hedwig", true),
            Aerial.Seen("org.videolan.vlc", false),
            Aerial.Seen("com.mobileiq.demand5", false),
            Aerial.Seen("com.amazon.tv.devicecontrol", true),
            Aerial.Seen("uk.co.bbc.iplayer", false),
            Aerial.Seen("com.amazon.franktvinput", true),
        )
        assertEquals(null, Aerial.pickTuner(jvc))
        val withTuner = jvc + Aerial.Seen("com.mediatek.tvinput", true)
        assertEquals("com.mediatek.tvinput", Aerial.pickTuner(withTuner)?.pkg)
    }

    @Test fun startingUpSwitchedOnAndOff() {
        val mine = "art.kquinn.kuetv/art.kquinn.kuetv.HomeGuard"
        assertEquals(mine, AutoStart.switched("", mine, true))
        assertEquals("a/b:$mine", AutoStart.switched("a/b", mine, true))
        assertEquals("a/b:$mine", AutoStart.switched("a/b:$mine", mine, true))
        assertEquals("a/b", AutoStart.switched("a/b:$mine", mine, false))
        assertEquals("a/b", AutoStart.switched("art.kquinn.kuetv/.HomeGuard:a/b", mine, false))
    }
}
