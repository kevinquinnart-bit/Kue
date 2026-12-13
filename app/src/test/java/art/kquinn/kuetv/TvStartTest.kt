package art.kquinn.kuetv

// v1 (13 December 2026): switching on "open KueTV with the TV" from the phone; and the aerial on a Fire TV Stick.

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvStartTest {
    @Test fun nothingOnBefore() {
        val c = TvStart.commands("null")
        assertEquals("settings put secure enabled_accessibility_services " + TvStart.WATCHER, c[2])
    }

    @Test fun othersKeptAndNoDouble() {
        val c = TvStart.commands("com.other/.Svc:" + TvStart.WATCHER + "\n")
        assertEquals("settings put secure enabled_accessibility_services com.other/.Svc:" + TvStart.WATCHER, c[2])
        assertTrue(c[0].startsWith("pm grant art.kquinn.kuetv android.permission.WRITE_SECURE_SETTINGS"))
    }

    @Test fun amazonInputsThatAreNotAnAerial() {
        // From the Fire TV Stick's report, 13 December 2026.
        assertTrue(Aerial.notAerial("com.amazon.hedwig"))
        assertTrue(Aerial.notAerial("com.amazon.tv.devicecontrol"))
        assertFalse(Aerial.notAerial("com.mediatek.tvinput"))
    }
}
