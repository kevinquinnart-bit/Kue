package art.kquinn.kuehealth

// v1 (18 December 2026): the "KueHealth … is on" notice (Kevin: "app didn't popup with installed notification like the others").

import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    @Test fun askedOnceOnly() {
        assertTrue(Reopen.mayAsk(context))
        assertFalse(Reopen.mayAsk(context))
    }

    @Test fun anUpdateBeforeTheYesShowsItsNoticeAfterIt() {
        shadowOf(manager).setNotificationsEnabled(false)
        Reopen.afterUpdate(context)
        assertEquals(0, shadowOf(manager).size())
        shadowOf(manager).setNotificationsEnabled(true)
        Reopen.catchUp(context)
        assertEquals(1, shadowOf(manager).size())
        // Only the once.
        manager.cancelAll()
        Reopen.catchUp(context)
        assertEquals(0, shadowOf(manager).size())
    }

    @Test fun everyUpdateShowsItAndATapOpensKueHealth() {
        shadowOf(manager).setNotificationsEnabled(true)
        Reopen.afterUpdate(context)
        val tap = shadowOf(manager).allNotifications.single().contentIntent
        assertNotNull(tap)
        assertEquals(MainActivity::class.java.name, shadowOf(tap).savedIntent.component!!.className)
    }
}
