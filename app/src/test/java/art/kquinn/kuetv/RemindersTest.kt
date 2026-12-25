// v2026.12.25
package art.kquinn.kuetv

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The notice for a reminded programme, which comes up only where KueTV isn't on the screen to say it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemindersTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun asItWas() {
        Screen.opened = false
        Screen.visible = true
    }

    private fun notices(): Int = shadowOf(app.getSystemService(NotificationManager::class.java)).size()

    @Test
    fun aReminderShowsWithKueTvClosed() {
        val start = System.currentTimeMillis() + 60_000
        val reminder = Reminder.make("101", "BBC One", "The News", start, start + 1_800_000)
        Reminders.add(app, reminder)
        Screen.opened = true
        Screen.visible = true
        Reminders.notify(app, reminder.id)
        assertEquals("on the screen, KueTV says it itself", 0, notices())
        // Started by the alarm, with no screen of its own.
        Screen.opened = false
        Reminders.notify(app, reminder.id)
        assertEquals(1, notices())
    }

    @Test
    fun andWithKueTvBehindAnotherApp() {
        val start = System.currentTimeMillis() + 60_000
        val reminder = Reminder.make("102", "BBC Two", "The Quiz", start, start + 1_800_000)
        Reminders.add(app, reminder)
        Screen.opened = true
        Screen.visible = false
        Reminders.notify(app, reminder.id)
        assertEquals(1, notices())
    }
}
