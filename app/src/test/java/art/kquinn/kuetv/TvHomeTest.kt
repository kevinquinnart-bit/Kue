package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which home screens are switched off when KueTV becomes the TV's home screen. */
class TvHomeTest {
    @Test fun googleTvHomesGoTheSettingsStay() {
        // The home screens Kevin's TCL Google TV listed (KueTV's report, 18 December 2026), as the TV's debugging lists them.
        val answer = """
            com.google.android.apps.tv.launcherx/.home.HomeActivity
            com.google.android.tungsten.setupwraith/.RecoveryActivity
            com.android.tv.settings/.FallbackHome
            art.kquinn.kuetv/.TvHome
        """.trimIndent()
        assertEquals(listOf("com.google.android.apps.tv.launcherx", "com.google.android.tungsten.setupwraith"), TvHome.othersIn(answer))
    }

    @Test fun nothingElseNothingSwitchedOff() {
        assertEquals(emptyList<String>(), TvHome.othersIn("art.kquinn.kuetv/.TvHome\ncom.android.tv.settings/.FallbackHome"))
    }
}
