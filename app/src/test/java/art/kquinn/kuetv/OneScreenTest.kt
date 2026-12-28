// v2026.12.28
package art.kquinn.kuetv

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** KueTV opening itself: the same way every time, whichever way the TV has it, and never as a second screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OneScreenTest {
    private val context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun opensInTheOrdinaryWayWhereTheTvHasItsOwnHomeScreen() {
        for (home in listOf(true, false)) {
            val intent = OneScreen.intent(context, home)
            assertEquals(ComponentName(context, MainActivity::class.java), intent.component)
            assertFalse("not as the TV's home screen", intent.hasCategory(Intent.CATEGORY_HOME))
            assertEquals(home, OneScreen.asksHome(intent))
        }
    }

    @Test
    fun opensAsTheHomeScreenWhereItIsTheTvs() {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context.packageName, "art.kquinn.kuetv.TvHome"),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        assertTrue(TvHome.isOn(context))
        for (home in listOf(true, false)) {
            val intent = OneScreen.intent(context, home)
            assertEquals(setOf(Intent.CATEGORY_HOME), intent.categories)
            assertEquals(null, intent.component)
            assertEquals(context.packageName, intent.`package`)
            assertEquals("asked for only when it was meant", home, OneScreen.asksHome(intent))
        }
    }

    @Test
    fun theTvsOwnHomeButtonAsksForHome() {
        val main = Intent(Intent.ACTION_MAIN)
        assertTrue(OneScreen.asksHome(Intent(main).addCategory(Intent.CATEGORY_HOME)))
        assertFalse(OneScreen.asksHome(Intent(main).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)))
    }

    @Test
    fun aSecondScreenClosesTheFirst() {
        val first = Robolectric.buildActivity(MainActivity::class.java).get()
        val second = Robolectric.buildActivity(MainActivity::class.java).get()
        OneScreen.starting(first)
        assertTrue(OneScreen.isInUse(first))
        OneScreen.starting(second)
        assertTrue("the first is closed", first.isFinishing)
        assertFalse(second.isFinishing)
        assertTrue(OneScreen.isInUse(second))
        assertFalse(OneScreen.isInUse(first))
    }
}
