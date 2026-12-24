// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The signs among KueTV's words, and what a phone says in place of the remote's words. */
class SignsTest {
    @Test
    fun aPhoneIsTappedNotPressed() {
        assertEquals("Cloud: not answering · Tap to try again", Signs.touched("Cloud: not answering · OK to try again"))
        assertEquals("not installed, tap to get it", Signs.touched("not installed, OK to get it"))
        assertEquals("Tap a channel to hide it or show it.", Signs.touched("OK on a channel hides or shows it."))
        assertEquals(
            "Tap for 15 min later · press and hold for 15 min earlier",
            Signs.touched("OK 15 min later · hold OK 15 min earlier"),
        )
        assertEquals(
            "Press and hold a channel in Live TV to star it.",
            Signs.touched("Hold OK on a channel in Live TV to star it."),
        )
        assertEquals("press and hold for more", Signs.touched("hold OK for more"))
    }

    @Test
    fun otherWordsAreLeftAlone() {
        assertEquals(
            "About, then press OK on the TV's name 7 times.",
            Signs.touched("About, then press OK on the TV's name 7 times."),
        )
        for (t in listOf("OK", "OK Computer", "It's OK", "BBC One", "OK! TV")) assertEquals(t, Signs.touched(t))
    }

    @Test
    fun aSignInFrontIsTakenOff() {
        assertEquals("Download to watch offline", Signs.lead("⬇ Download to watch offline").second)
        assertNull(Signs.lead("Download").first)
        assertEquals("Recording", Signs.plain("● Recording"))
    }
}
